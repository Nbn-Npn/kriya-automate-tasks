package com.automatetasks.app.runtime.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.automatetasks.app.MainActivity
import com.automatetasks.app.R
import com.automatetasks.app.runtime.privilege.PrivilegeManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AutomationForegroundService : Service() {

    private lateinit var eventCaptureManager: EventCaptureManager

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()

        val privilegeManager = PrivilegeManager(
            context = applicationContext,
            isAccessibilityActiveProvider = { OptInAccessibilityService.isRunning.value },
        )
        eventCaptureManager = EventCaptureManager(
            context = applicationContext,
            privilegeManager = privilegeManager,
            onTriggerEvent = { triggerBlockKey, payload ->
                onTriggerDispatched?.invoke(triggerBlockKey, payload)
            },
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildForegroundNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        eventCaptureManager.start()
        _isRunning.value = true
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        if (::eventCaptureManager.isInitialized) {
            eventCaptureManager.stop()
        }
        _isRunning.value = false
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Keeps local device automation triggers active"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildForegroundNotification(): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("Automation runtime active")
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "automate_runtime"
        const val CHANNEL_NAME = "Automation Runtime"
        const val NOTIFICATION_ID = 1001

        const val ACTION_START = "com.automatetasks.app.ACTION_START_RUNTIME"
        const val ACTION_STOP = "com.automatetasks.app.ACTION_STOP_RUNTIME"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        @Volatile
        var onTriggerDispatched: ((triggerBlockKey: String, payload: Map<String, String>) -> Unit)? = null
    }
}
