package com.harvey.shiji.capture

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.harvey.shiji.MainActivity
import com.harvey.shiji.data.Fmt
import com.harvey.shiji.data.Txn
import com.harvey.shiji.data.TxType

object Notifier {
    const val CH_CAPTURE = "capture"
    const val CH_SERVICE = "service"
    private const val ID_CAPTURE = 0x51
    private const val ID_SERVICE = 0x52

    fun ensureChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CH_CAPTURE) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CH_CAPTURE, "自动记账结果", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "识别成功或待确认时提示"
                    enableVibration(false)
                }
            )
        }
        if (nm.getNotificationChannel(CH_SERVICE) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CH_SERVICE, "监听常驻", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "保活服务的常驻通知，可随时关闭"
                    setShowBadge(false)
                }
            )
        }
    }

    private fun contentIntent(ctx: Context, screen: String): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("screen", screen)
        }
        return PendingIntent.getActivity(
            ctx, screen.hashCode(), i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun postCapture(ctx: Context, txn: Txn) {
        val pending = txn.status == Txn.STATUS_PENDING
        if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return
        ensureChannels(ctx)
        val title = if (pending) "有一笔待确认" else "已自动记账"
        val amount = Fmt.money(txn.amountCents)
        val body = buildString {
            append(amount)
            if (txn.merchant.isNotBlank()) append(" · ").append(txn.merchant)
            if (pending) append("  · 点按核对账单")
        }
        val n = NotificationCompat.Builder(ctx, CH_CAPTURE)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(contentIntent(ctx, if (pending) "inbox" else "records"))
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(ID_CAPTURE, n) }
    }

    fun serviceNotification(ctx: Context): android.app.Notification {
        ensureChannels(ctx)
        val open = contentIntent(ctx, "home")
        return NotificationCompat.Builder(ctx, CH_SERVICE)
            .setSmallIcon(android.R.drawable.stat_notify_sync_noanim)
            .setContentTitle("拾记正在监听账单")
            .setContentText("来自微信、支付宝、银行的通知会在此自动记账")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(open)
            .build()
    }

    const val SERVICE_ID = ID_SERVICE

    fun cancelService(ctx: Context) {
        NotificationManagerCompat.from(ctx).cancel(ID_SERVICE)
    }

    fun typeLabel(type: TxType): String = type.label
}
