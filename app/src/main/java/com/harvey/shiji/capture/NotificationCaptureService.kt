package com.harvey.shiji.capture

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.harvey.shiji.data.Source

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

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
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
        Log.d(TAG, "post pkg=${sbn.packageName} len=${text.length} text=${text.take(120)}")
        if (text.length < 6) return
        CapturePipeline.submit(text, sbn.packageName, Source.NOTIFICATION, sbn.postTime)
    }
}

private const val TAG = "ShijiCapture"

object ListenerState {
    @Volatile
    var connected: Boolean = false
}
