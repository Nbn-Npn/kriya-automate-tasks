package com.automatetasks.app.runtime.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class KriyaNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isRunning.value = true
    }

    override fun onListenerDisconnected() {
        _isRunning.value = false
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName.orEmpty()
        if (pkg.isBlank() || pkg == applicationContext.packageName) return

        val extras = sbn.notification?.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?: extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: ""

        val payload = buildMap {
            put("packageName", pkg)
            put("title", title)
            put("text", text)
            put("postTime", sbn.postTime.toString())
        }

        AutomationForegroundService.onTriggerDispatched?.invoke("trg_notification_posted", payload)

        PACKAGE_TRIGGER_MAP[pkg]?.let { appTriggerKey ->
            AutomationForegroundService.onTriggerDispatched?.invoke(appTriggerKey, payload)
        }
    }

    companion object {
        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val PACKAGE_TRIGGER_MAP = mapOf(
            "com.instagram.android" to "trg_instagram_dm",
            "com.google.android.gm" to "trg_gmail_received",
            "com.whatsapp" to "trg_whatsapp_message",
            "com.Slack" to "trg_slack_mention",
            "com.discord" to "trg_discord_server_ping",
            "org.telegram.messenger" to "trg_telegram_channel_update",
        )
    }
}
