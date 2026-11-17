package com.harvey.shiji.capture

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock

/**
 * 周期唤醒：每 15 分钟检查一次监听状态并重新绑定。
 * Android 会对后台唤醒做批量合并（Doze / 厂商省电），实际间隔可能更长。
 */
object AlarmScheduler {
    private const val REQ = 0x7A11
    private const val INTERVAL = 15 * 60 * 1000L

    private fun pending(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, REQ, Intent(ctx, AlarmReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(ctx)
        runCatching { am.cancel(pi) }
        runCatching {
            am.setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + INTERVAL,
                INTERVAL,
                pi
            )
        }
    }

    fun cancel(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        runCatching { am.cancel(pending(ctx)) }
    }
}
