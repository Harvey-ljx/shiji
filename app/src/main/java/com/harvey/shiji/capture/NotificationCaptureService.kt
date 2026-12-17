package com.harvey.shiji.capture

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.harvey.shiji.data.Source
import com.harvey.shiji.data.Settings
import com.harvey.shiji.parse.TxParser
import com.harvey.shiji.parse.ScreenGate

/**
 * 读取系统通知中的账单信息。
 *
 * 说明：NotificationListenerService 由系统在用户授予「通知使用权」后绑定，
 * 本身比普通后台进程更不容易被杀；前台服务只是进一步降低被回收概率。
 */
class NotificationCaptureService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        ListenerState.connected = true
        Log.d(TAG, "listener connected")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        ListenerState.connected = false
        Log.d(TAG, "listener disconnected")
    }

    override fun onDestroy() {
        ListenerState.connected = false
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (!Settings.autoCapture) return
        val sbn = sbn ?: return
        if (sbn.packageName == packageName) return
        if (sbn.packageName == "android" || sbn.packageName == "com.android.systemui") return
        val n: Notification = sbn.notification ?: return
        val extras = n.extras ?: return

        val parts = ArrayList<String>(6)
        fun add(cs: CharSequence?) {
            val s = cs?.toString()?.trim()
            if (!s.isNullOrBlank()) parts += s
        }
        add(extras.getCharSequence(Notification.EXTRA_TITLE))
        add(extras.getCharSequence(Notification.EXTRA_SUB_TEXT))
        add(extras.getCharSequence(Notification.EXTRA_TEXT))
        add(extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
        add(extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT))
        extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach { add(it) }

        val text = parts.distinct().joinToString(" ")
        if (text.length < 6 || TxParser.isSensitiveCode(text)) return
        if (!ScreenGate.supports(sbn.packageName) && !TxParser.looksLikeTransaction(text)) return
        if (n.category == Notification.CATEGORY_MESSAGE &&
            !Regex("""微信支付|微信收款助手|支付宝|收款到账|转账通知""").containsMatchIn(parts.firstOrNull().orEmpty())) return
        CapturePipeline.submit(text, sbn.packageName, Source.NOTIFICATION, sbn.postTime)
    }
}

private const val TAG = "ShijiCapture"

object ListenerState {
    @Volatile
    var connected: Boolean = false
}
