package com.automatetasks.app.runtime.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony

/**
 * Captures inbound SMS and data SMS broadcasts and forwards them to the runtime trigger bus.
 */
class SmsEventReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        val action = intent.action ?: return
        if (action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION &&
            action != Telephony.Sms.Intents.DATA_SMS_RECEIVED_ACTION
        ) {
            return
        }

        val messages = runCatching { Telephony.Sms.Intents.getMessagesFromIntent(intent) }
            .getOrNull()
            .orEmpty()
        if (messages.isEmpty()) return

        val sender = messages.firstOrNull()?.originatingAddress.orEmpty()
        val body = messages.joinToString(separator = "") { it.messageBody.orEmpty() }
        val triggerKey = if (action == Telephony.Sms.Intents.DATA_SMS_RECEIVED_ACTION) {
            TRIGGER_DATA_SMS_RECEIVED
        } else {
            TRIGGER_SMS_RECEIVED
        }
        val payload = mapOf(
            "sender" to sender,
            "message" to body,
            "action" to action,
        )
        AutomationForegroundService.onTriggerDispatched?.invoke(triggerKey, payload)
    }

    private companion object {
        const val TRIGGER_SMS_RECEIVED = "trg_sms_received"
        const val TRIGGER_DATA_SMS_RECEIVED = "trg_data_sms_received"
    }
}
