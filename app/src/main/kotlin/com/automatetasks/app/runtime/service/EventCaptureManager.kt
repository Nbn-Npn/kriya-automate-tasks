package com.automatetasks.app.runtime.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.automatetasks.app.core.model.PrivilegeLevel
import com.automatetasks.app.runtime.privilege.PrivilegeManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

class EventCaptureManager(
    private val context: Context,
    private val privilegeManager: PrivilegeManager = PrivilegeManager(context),
    private val onTriggerEvent: (triggerBlockKey: String, payload: Map<String, String>) -> Unit = { _, _ -> },
) {
    private val appContext = context.applicationContext
    private val receiverRegistered = AtomicBoolean(false)
    private val logcatScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var logcatJob: Job? = null

    @Volatile
    private var logcatProcess: Process? = null

    private val systemEventReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            handleBroadcastIntent(action, intent)
        }
    }

    fun start() {
        if (!receiverRegistered.compareAndSet(false, true)) return

        @Suppress("DEPRECATION")
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_HEADSET_PLUG)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(ConnectivityManager.CONNECTIVITY_ACTION)
        }

        try {
            ContextCompat.registerReceiver(
                appContext,
                systemEventReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED,
            )
        } catch (t: Throwable) {
            receiverRegistered.set(false)
            throw t
        }
    }

    fun stop() {
        stopLogcatFilter()
        if (!receiverRegistered.compareAndSet(true, false)) return
        try {
            appContext.unregisterReceiver(systemEventReceiver)
        } catch (_: IllegalArgumentException) {
            // Receiver was already unregistered.
        }
    }

    fun isStarted(): Boolean = receiverRegistered.get()

    fun scheduleNextTriggerAlarm(
        triggerAtMillis: Long,
        ruleId: String,
        exact: Boolean = false,
        requestCode: Int = ruleId.hashCode(),
    ): Boolean {
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        val pendingIntent = buildAlarmPendingIntent(
            ruleId = ruleId,
            requestCode = requestCode,
            flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return false

        return try {
            val canScheduleExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                alarmManager.canScheduleExactAlarms()
            } else {
                true
            }

            if (exact && canScheduleExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent,
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent,
                )
            }
            true
        } catch (_: SecurityException) {
            try {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent,
                )
                true
            } catch (_: Throwable) {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun cancelTriggerAlarm(
        ruleId: String,
        requestCode: Int = ruleId.hashCode(),
    ) {
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = buildAlarmPendingIntent(
            ruleId = ruleId,
            requestCode = requestCode,
            flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return

        try {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        } catch (_: Throwable) {
            // Ignore cancellation errors if PendingIntent is already absent.
        }
    }

    fun startShizukuLogcatFilter(
        pattern: Regex,
        triggerBlockKey: String = TRIGGER_LOGCAT_MATCH,
    ): Boolean {
        val privilegeLevel = privilegeManager.getExecutionPrivilegeLevel()
        if (privilegeLevel.ordinal < PrivilegeLevel.SHIZUKU_ADB_SHELL.ordinal) {
            return false
        }

        stopLogcatFilter()

        val process = openLogcatProcess(privilegeLevel) ?: return false
        logcatProcess = process

        logcatJob = logcatScope.launch {
            try {
                process.inputStream.bufferedReader().use { reader ->
                    while (isActive) {
                        val line = reader.readLine() ?: break
                        if (pattern.containsMatchIn(line)) {
                            onTriggerEvent(
                                triggerBlockKey,
                                mapOf(
                                    "line" to line,
                                    "pattern" to pattern.pattern,
                                    "privilegeTier" to privilegeLevel.name,
                                ),
                            )
                        }
                    }
                }
            } catch (_: Throwable) {
                // Stream closed or cancelled cleanly.
            } finally {
                destroyLogcatProcess(process)
            }
        }
        return true
    }

    fun stopLogcatFilter() {
        logcatJob?.cancel()
        logcatJob = null
        val process = logcatProcess
        logcatProcess = null
        if (process != null) {
            destroyLogcatProcess(process)
        }
    }

    @Suppress("DEPRECATION")
    private fun handleBroadcastIntent(action: String, intent: Intent) {
        when (action) {
            Intent.ACTION_BATTERY_CHANGED -> {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                val pct = if (level >= 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else -1
                val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
                onTriggerEvent(
                    TRIGGER_BATTERY_LEVEL,
                    mapOf(
                        "level" to pct.toString(),
                        "rawLevel" to level.toString(),
                        "scale" to scale.toString(),
                        "plugged" to plugged.toString(),
                        "status" to status.toString(),
                    ),
                )
            }

            Intent.ACTION_POWER_CONNECTED -> {
                onTriggerEvent(
                    TRIGGER_CHARGING_STATE,
                    mapOf("connected" to "true", "action" to action),
                )
            }

            Intent.ACTION_POWER_DISCONNECTED -> {
                onTriggerEvent(
                    TRIGGER_CHARGING_STATE,
                    mapOf("connected" to "false", "action" to action),
                )
            }

            Intent.ACTION_SCREEN_ON -> {
                onTriggerEvent(
                    TRIGGER_SCREEN_ON,
                    mapOf("screenOn" to "true", "action" to action),
                )
            }

            Intent.ACTION_SCREEN_OFF -> {
                onTriggerEvent(
                    TRIGGER_SCREEN_OFF,
                    mapOf("screenOn" to "false", "action" to action),
                )
            }

            Intent.ACTION_USER_PRESENT -> {
                onTriggerEvent(
                    "trg_screen_unlock",
                    mapOf("unlocked" to "true", "action" to action),
                )
            }

            Intent.ACTION_HEADSET_PLUG -> {
                val state = intent.getIntExtra("state", -1)
                onTriggerEvent(
                    "trg_headset_plugged",
                    mapOf("connected" to (state == 1).toString(), "state" to state.toString()),
                )
            }

            BluetoothDevice.ACTION_ACL_CONNECTED,
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                @Suppress("DEPRECATION")
                val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                val deviceName = runCatching { device?.name }.getOrNull().orEmpty()
                val deviceAddress = runCatching { device?.address }.getOrNull().orEmpty()
                onTriggerEvent(
                    "trg_bt_connected",
                    mapOf(
                        "connected" to (action == BluetoothDevice.ACTION_ACL_CONNECTED).toString(),
                        "deviceName" to deviceName,
                        "deviceAddress" to deviceAddress,
                    ),
                )
            }

            ConnectivityManager.CONNECTIVITY_ACTION -> {
                val noConnectivity = intent.getBooleanExtra(ConnectivityManager.EXTRA_NO_CONNECTIVITY, false)
                val transport = resolveActiveTransport()
                val isConnected = !noConnectivity && transport != "none"
                val triggerKey = when {
                    isConnected && transport == "wifi" -> TRIGGER_WIFI_CONNECTED
                    !isConnected -> TRIGGER_WIFI_DISCONNECTED
                    else -> TRIGGER_CONNECTIVITY_CHANGED
                }
                onTriggerEvent(
                    triggerKey,
                    mapOf(
                        "connected" to isConnected.toString(),
                        "transport" to transport,
                        "noConnectivity" to noConnectivity.toString(),
                        "action" to action,
                    ),
                )
            }
        }
    }

    private fun resolveActiveTransport(): String = try {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "none"
        val activeNetwork = cm.activeNetwork ?: return "none"
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return "none"
        when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "vpn"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) -> "bluetooth"
            else -> "other"
        }
    } catch (_: Throwable) {
        "unknown"
    }

    private fun buildAlarmPendingIntent(
        ruleId: String,
        requestCode: Int,
        flags: Int,
    ): PendingIntent? {
        val intent = Intent(appContext, SystemEventReceiver::class.java).apply {
            action = ACTION_ALARM_TRIGGER
            putExtra(EXTRA_RULE_ID, ruleId)
        }
        return PendingIntent.getBroadcast(appContext, requestCode, intent, flags)
    }

    private fun openLogcatProcess(privilegeLevel: PrivilegeLevel): Process? {
        return when (privilegeLevel) {
            PrivilegeLevel.SUPERUSER_ROOT -> try {
                ProcessBuilder("su", "-c", LOGCAT_COMMAND).start()
            } catch (_: Throwable) {
                null
            }

            PrivilegeLevel.SHIZUKU_ADB_SHELL -> try {
                val shizukuClass = Class.forName(SHIZUKU_CLASS_NAME)
                val newProcess = shizukuClass.getDeclaredMethod(
                    "newProcess",
                    Array<String>::class.java,
                    Array<String>::class.java,
                    String::class.java,
                ).apply { isAccessible = true }

                newProcess.invoke(
                    null,
                    arrayOf("sh", "-c", LOGCAT_COMMAND),
                    null,
                    null,
                ) as? Process
            } catch (_: Throwable) {
                null
            }

            else -> null
        }
    }

    private fun destroyLogcatProcess(process: Process) {
        try {
            process.destroy()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && process.isAlive) {
                process.destroyForcibly()
            }
        } catch (_: Throwable) {
            // Ignore shutdown races.
        }
    }

    companion object {
        const val ACTION_ALARM_TRIGGER = "com.automatetasks.app.ACTION_ALARM_TRIGGER"
        const val EXTRA_RULE_ID = "extra_rule_id"

        const val TRIGGER_BATTERY_LEVEL = "trg_battery_level"
        const val TRIGGER_CHARGING_STATE = "trg_charging_state"
        const val TRIGGER_SCREEN_ON = "trg_screen_on"
        const val TRIGGER_SCREEN_OFF = "trg_screen_off"
        const val TRIGGER_WIFI_CONNECTED = "trg_wifi_connected"
        const val TRIGGER_WIFI_DISCONNECTED = "trg_wifi_disconnected"
        const val TRIGGER_CONNECTIVITY_CHANGED = "trg_connectivity_changed"
        const val TRIGGER_LOGCAT_MATCH = "trg_logcat_match"

        private const val SHIZUKU_CLASS_NAME = "rikka.shizuku.Shizuku"
        private const val LOGCAT_COMMAND = "logcat -v brief"
    }
}
