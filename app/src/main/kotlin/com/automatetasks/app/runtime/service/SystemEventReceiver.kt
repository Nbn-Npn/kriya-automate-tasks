package com.automatetasks.app.runtime.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class SystemEventReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        val action = intent.action ?: return

        when (action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            -> {
                startRuntimeServiceSafely(context)
                val triggerKey = if (action == Intent.ACTION_BOOT_COMPLETED) {
                    TRIGGER_BOOT_COMPLETED
                } else {
                    TRIGGER_PACKAGE_REPLACED
                }
                val payload = mapOf("action" to action)
                onSystemEvent?.invoke(action, payload)
                AutomationForegroundService.onTriggerDispatched?.invoke(triggerKey, payload)
            }

            ACTION_LOCALE_REQUEST_QUERY -> {
                val activityClass = intent.getStringExtra(EXTRA_LOCALE_ACTIVITY).orEmpty()
                val payload = buildMap {
                    put("action", action)
                    if (activityClass.isNotEmpty()) {
                        put("activity", activityClass)
                    }
                }
                onSystemEvent?.invoke(action, payload)
                AutomationForegroundService.onTriggerDispatched?.invoke(TRIGGER_LOCALE_EVENT, payload)
            }

            EventCaptureManager.ACTION_ALARM_TRIGGER -> {
                val ruleId = intent.getStringExtra(EventCaptureManager.EXTRA_RULE_ID).orEmpty()
                val payload = buildMap {
                    put("action", action)
                    if (ruleId.isNotEmpty()) {
                        put("ruleId", ruleId)
                    }
                }
                onSystemEvent?.invoke(action, payload)
                AutomationForegroundService.onTriggerDispatched?.invoke(TRIGGER_TIME_EXACT, payload)
                AutomationForegroundService.onTriggerDispatched?.invoke(TRIGGER_TIME_WINDOW, payload)
            }
        }
    }

    private fun startRuntimeServiceSafely(context: Context) {
        val serviceIntent = Intent(context, AutomationForegroundService::class.java).apply {
            this.action = AutomationForegroundService.ACTION_START
        }
        try {
            ContextCompat.startForegroundService(context, serviceIntent)
        } catch (_: Throwable) {
            // Android 12+/15+ may restrict background FGS starts depending on standby/exemption state.
        }
    }

    companion object {
        const val ACTION_LOCALE_REQUEST_QUERY = "com.twofortyfouram.locale.intent.action.REQUEST_QUERY"
        private const val EXTRA_LOCALE_ACTIVITY = "com.twofortyfouram.locale.intent.extra.ACTIVITY"

        private const val TRIGGER_BOOT_COMPLETED = "trg_boot_completed"
        private const val TRIGGER_PACKAGE_REPLACED = "trg_package_replaced"
        private const val TRIGGER_LOCALE_EVENT = "plg_locale_event"
        private const val TRIGGER_TIME_EXACT = "trg_time_exact"
        private const val TRIGGER_TIME_WINDOW = "trg_time_window"

        @Volatile
        var onSystemEvent: ((action: String, payload: Map<String, String>) -> Unit)? = null
    }
}
