package com.harvey.shiji.capture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.harvey.shiji.data.Source

/** 银行 / 支付短信兜底通道：通知被系统折叠或银行 App 关闭通知时仍可识别。 */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return
        val body = messages.joinToString("") { it.messageBody.orEmpty() }
        val sender = messages.firstOrNull()?.originatingAddress.orEmpty()
        if (body.isBlank()) return
        val ts = messages.firstOrNull()?.timestampMillis ?: System.currentTimeMillis()
        CapturePipeline.submit("$sender $body", "sms", Source.SMS, ts)
    }
}
