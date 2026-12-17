package com.harvey.shiji.capture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.harvey.shiji.data.Source
import com.harvey.shiji.data.Settings
import com.harvey.shiji.parse.TxParser

/** 银行 / 支付短信兜底通道：通知被系统折叠或银行 App 关闭通知时仍可识别。 */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!Settings.autoCapture || intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = runCatching { Telephony.Sms.Intents.getMessagesFromIntent(intent) }.getOrNull()?.filterNotNull() ?: return
        if (messages.isEmpty()) return
        val body = messages.joinToString("") { it.messageBody.orEmpty() }
        val sender = messages.firstOrNull()?.originatingAddress.orEmpty()
        if (!TxParser.looksLikeTransaction(body)) return
        val now = System.currentTimeMillis()
        val ts = messages.first().timestampMillis.takeIf { it in 1..(now + 60_000L) } ?: now
        // 在完成本地去重和写入之前保留广播，云端补全不阻塞广播结束。
        val pending = goAsync()
        try {
            CapturePipeline.submit("$sender $body", "sms", Source.SMS, ts) { pending?.finish() }
        } catch (e: java.util.concurrent.RejectedExecutionException) {
            pending?.finish()
        }
    }
}
