package com.automatetasks.app.runtime.privilege

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.automatetasks.app.core.model.AutomationRuleAST
import com.automatetasks.app.core.model.PrivilegeLevel
import com.automatetasks.app.core.registry.BlockRegistry
import com.automatetasks.app.runtime.service.KriyaNotificationListenerService
import com.automatetasks.app.runtime.service.OptInAccessibilityService

enum class AppPermissionKind {
    RUNTIME_GROUP,
    BATTERY_OPTIMIZATION,
    SYSTEM_WRITE_SETTINGS,
    DND_POLICY_ACCESS,
    OVERLAY_WINDOW,
    EXACT_ALARMS,
    NOTIFICATION_LISTENER,
    ACCESSIBILITY,
}

data class AppPermissionStatus(
    val id: String,
    val title: String,
    val description: String,
    val granted: Boolean,
    val kind: AppPermissionKind,
    val manifestPermissions: List<String> = emptyList(),
)

object AppPermissionManager {

    fun evaluateAll(context: Context): List<AppPermissionStatus> = listOf(
        notificationsStatus(context),
        locationStatus(context),
        bluetoothStatus(context),
        cameraMicStatus(context),
        calendarStatus(context),
        phoneStateStatus(context),
        smsStatus(context),
        batteryOptimizationStatus(context),
        dndPolicyStatus(context),
        writeSettingsStatus(context),
        overlayWindowStatus(context),
        exactAlarmsStatus(context),
        notificationListenerStatus(context),
        accessibilityStatus(),
    )

    fun missingRuntimePermissions(context: Context): List<String> =
        evaluateAll(context)
            .filter { it.kind == AppPermissionKind.RUNTIME_GROUP && !it.granted }
            .flatMap { it.manifestPermissions }
            .distinct()

    fun requiredForRule(context: Context, rule: AutomationRuleAST): List<AppPermissionStatus> {
        val allById = evaluateAll(context).associateBy { it.id }
        val neededIds = LinkedHashSet<String>()

        // Active rules benefit from notification alerts when running or logging.
        neededIds.add("notifications")

        fun inspectBlock(blockTypeKey: String) {
            val lower = blockTypeKey.lowercase()
            val def = BlockRegistry.getByKey(blockTypeKey)
            if (lower.contains("location") ||
                lower.contains("geofence") ||
                lower.contains("wifi") ||
                lower.contains("gps")
            ) {
                neededIds.add("location")
            }
            if (lower.contains("bluetooth") || lower.contains("_bt_") || lower.startsWith("trg_bt_") || lower.startsWith("act_bt_")) {
                neededIds.add("bluetooth")
            }
            if (lower.contains("dnd") || lower.contains("do_not_disturb")) {
                neededIds.add("dnd_policy")
            }
            if (lower.contains("brightness") ||
                lower.contains("volume") ||
                lower.contains("rotation") ||
                lower.contains("timeout") ||
                lower.contains("ringtone")
            ) {
                neededIds.add("write_settings")
            }
            if (lower.contains("torch") ||
                lower.contains("flashlight") ||
                lower.contains("camera") ||
                lower.contains("voice") ||
                lower.contains("audio") ||
                lower.contains("mic") ||
                lower.contains("record")
            ) {
                neededIds.add("camera_mic")
            }
            if (lower.contains("calendar") || lower.contains("agenda")) {
                neededIds.add("calendar")
            }
            if (lower.contains("call") || lower.contains("phone") || lower.contains("sms")) {
                neededIds.add("phone_state")
            }
            if (lower.contains("time_exact") || lower.contains("schedule") || lower.contains("alarm")) {
                neededIds.add("exact_alarm")
            }
            if (lower.contains("overlay") || lower.contains("dialog") || lower.contains("prompt") || lower.contains("scene")) {
                neededIds.add("overlay")
            }
            if (lower.contains("notification_posted") ||
                lower.contains("instagram_dm") ||
                lower.contains("gmail_received") ||
                lower.contains("whatsapp_message") ||
                lower.contains("slack_mention") ||
                lower.contains("discord_server_ping") ||
                lower.contains("telegram_channel")
            ) {
                neededIds.add("notification_listener")
            }
            if (lower.contains("sms")) {
                neededIds.add("sms")
            }
            if (def?.requiredPrivilege == PrivilegeLevel.ACCESSIBILITY_SERVICE ||
                lower.contains("ui_interact") ||
                lower.contains("inspect_layout") ||
                lower.contains("ocr_screen") ||
                lower.contains("accessibility")
            ) {
                neededIds.add("accessibility")
            }
        }

        rule.triggers.forEach { inspectBlock(it.blockTypeKey) }
        rule.constraints.forEach { inspectBlock(it.blockTypeKey) }
        rule.executionGraph.nodes.forEach { inspectBlock(it.blockTypeKey) }

        return neededIds.mapNotNull { allById[it] }
    }

    fun openSpecialPermissionSettings(context: Context, kind: AppPermissionKind) {
        val pkgUri = Uri.parse("package:${context.packageName}")
        val intent = when (kind) {
            AppPermissionKind.BATTERY_OPTIMIZATION -> Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                pkgUri,
            )

            AppPermissionKind.SYSTEM_WRITE_SETTINGS -> Intent(
                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                pkgUri,
            )

            AppPermissionKind.DND_POLICY_ACCESS -> Intent(
                Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS,
            )

            AppPermissionKind.OVERLAY_WINDOW -> Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                pkgUri,
            )

            AppPermissionKind.EXACT_ALARMS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkgUri)
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
            }

            AppPermissionKind.NOTIFICATION_LISTENER -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)

            AppPermissionKind.ACCESSIBILITY -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)

            AppPermissionKind.RUNTIME_GROUP -> Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                pkgUri,
            )
        }.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        runCatching { context.startActivity(intent) }.onFailure {
            val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(fallback) }
        }
    }

    private fun hasAllPermissions(context: Context, permissions: List<String>): Boolean =
        permissions.all { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }

    private fun notificationsStatus(context: Context): AppPermissionStatus {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listOf(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            emptyList()
        }
        val granted = perms.isEmpty() || hasAllPermissions(context, perms)
        return AppPermissionStatus(
            id = "notifications",
            title = "Notifications",
            description = "Foreground automation status, alerts, and run results",
            granted = granted,
            kind = AppPermissionKind.RUNTIME_GROUP,
            manifestPermissions = perms,
        )
    }

    private fun locationStatus(context: Context): AppPermissionStatus {
        val perms = listOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        return AppPermissionStatus(
            id = "location",
            title = "Location & Wi-Fi SSID",
            description = "GPS geofence triggers and nearby Wi-Fi network matching",
            granted = hasAllPermissions(context, perms),
            kind = AppPermissionKind.RUNTIME_GROUP,
            manifestPermissions = perms,
        )
    }

    private fun bluetoothStatus(context: Context): AppPermissionStatus {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
            )
        } else {
            emptyList()
        }
        return AppPermissionStatus(
            id = "bluetooth",
            title = "Bluetooth Devices",
            description = "Detect Bluetooth connections and toggle Bluetooth hardware",
            granted = perms.isEmpty() || hasAllPermissions(context, perms),
            kind = AppPermissionKind.RUNTIME_GROUP,
            manifestPermissions = perms,
        )
    }

    private fun smsStatus(context: Context): AppPermissionStatus {
        val perms = listOf(
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.SEND_SMS,
        )
        return AppPermissionStatus(
            id = "sms",
            title = "SMS Messaging",
            description = "Receive SMS triggers and send automated text messages",
            granted = hasAllPermissions(context, perms),
            kind = AppPermissionKind.RUNTIME_GROUP,
            manifestPermissions = perms,
        )
    }

    private fun cameraMicStatus(context: Context): AppPermissionStatus {
        val perms = listOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
        )
        return AppPermissionStatus(
            id = "camera_mic",
            title = "Camera & Microphone",
            description = "Flashlight/torch control and voice trigger blocks",
            granted = hasAllPermissions(context, perms),
            kind = AppPermissionKind.RUNTIME_GROUP,
            manifestPermissions = perms,
        )
    }

    private fun calendarStatus(context: Context): AppPermissionStatus {
        val perms = listOf(
            Manifest.permission.READ_CALENDAR,
            Manifest.permission.WRITE_CALENDAR,
        )
        return AppPermissionStatus(
            id = "calendar",
            title = "Calendar Events",
            description = "Schedule checks and calendar event automation triggers",
            granted = hasAllPermissions(context, perms),
            kind = AppPermissionKind.RUNTIME_GROUP,
            manifestPermissions = perms,
        )
    }

    private fun phoneStateStatus(context: Context): AppPermissionStatus {
        val perms = listOf(Manifest.permission.READ_PHONE_STATE)
        return AppPermissionStatus(
            id = "phone_state",
            title = "Phone & Call State",
            description = "Detect incoming calls for focus and auto-reply flows",
            granted = hasAllPermissions(context, perms),
            kind = AppPermissionKind.RUNTIME_GROUP,
            manifestPermissions = perms,
        )
    }

    private fun batteryOptimizationStatus(context: Context): AppPermissionStatus {
        val power = context.getSystemService(PowerManager::class.java)
        val granted = power?.isIgnoringBatteryOptimizations(context.packageName) ?: false
        return AppPermissionStatus(
            id = "battery_opt",
            title = "Unrestricted Battery",
            description = "Prevents the OS from sleeping background automations",
            granted = granted,
            kind = AppPermissionKind.BATTERY_OPTIMIZATION,
        )
    }

    private fun dndPolicyStatus(context: Context): AppPermissionStatus {
        val nm = context.getSystemService(NotificationManager::class.java)
        val granted = nm?.isNotificationPolicyAccessGranted ?: false
        return AppPermissionStatus(
            id = "dnd_policy",
            title = "Do Not Disturb Control",
            description = "Allows flows to toggle silent or priority DND modes",
            granted = granted,
            kind = AppPermissionKind.DND_POLICY_ACCESS,
        )
    }

    private fun writeSettingsStatus(context: Context): AppPermissionStatus {
        val granted = Settings.System.canWrite(context)
        return AppPermissionStatus(
            id = "write_settings",
            title = "Modify System Settings",
            description = "Controls brightness, volume levels, and display rotation",
            granted = granted,
            kind = AppPermissionKind.SYSTEM_WRITE_SETTINGS,
        )
    }

    private fun overlayWindowStatus(context: Context): AppPermissionStatus {
        val granted = Settings.canDrawOverlays(context)
        return AppPermissionStatus(
            id = "overlay",
            title = "Display Over Other Apps",
            description = "Shows floating scenes and interactive prompt dialogs",
            granted = granted,
            kind = AppPermissionKind.OVERLAY_WINDOW,
        )
    }

    private fun exactAlarmsStatus(context: Context): AppPermissionStatus {
        val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarm = context.getSystemService(AlarmManager::class.java)
            alarm?.canScheduleExactAlarms() ?: false
        } else {
            true
        }
        return AppPermissionStatus(
            id = "exact_alarm",
            title = "Alarms & Exact Schedules",
            description = "Fires time-based automations at the exact configured minute",
            granted = granted,
            kind = AppPermissionKind.EXACT_ALARMS,
        )
    }

    private fun notificationListenerStatus(context: Context): AppPermissionStatus {
        val enabled = KriyaNotificationListenerService.isRunning.value ||
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        return AppPermissionStatus(
            id = "notification_listener",
            title = "Notification Access",
            description = "Triggers flows from incoming Instagram, Gmail, WhatsApp, Slack, or Discord notifications",
            granted = enabled,
            kind = AppPermissionKind.NOTIFICATION_LISTENER,
        )
    }

    private fun accessibilityStatus(): AppPermissionStatus = AppPermissionStatus(
        id = "accessibility",
        title = "Accessibility Service",
        description = "Optional UI automation, layout inspection, and app launch detection",
        granted = OptInAccessibilityService.isRunning.value,
        kind = AppPermissionKind.ACCESSIBILITY,
    )
}
