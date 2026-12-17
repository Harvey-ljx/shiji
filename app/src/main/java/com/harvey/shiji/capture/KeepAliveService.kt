package com.harvey.shiji.capture

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.service.notification.NotificationListenerService
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.harvey.shiji.data.Settings

/**
 * 常驻通知 + 周期重绑，降低被系统回收的概率。
 *
 * 注意：Android 14/15 对 dataSync 类型前台服务有启动限制与每日时长上限，
 * 因此这里所有启动都做了兜底 —— 失败时退回纯闹钟唤醒，不影响主流程。
 */
class KeepAliveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Notifier.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.keepAlive || !Settings.autoCapture) {
            stopSelf()
            return START_NOT_STICKY
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        val started = runCatching {
            ServiceCompat.startForeground(this, Notifier.SERVICE_ID, Notifier.serviceNotification(this), type)
        }.isSuccess
        running = started
        requestListenerRebind(this)
        AlarmScheduler.schedule(this)
        if (!started) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15 限额到期后及时退出；系统绑定的通知与识屏服务独立工作。
        running = false
        stopSelf()
    }

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (Settings.keepAlive && Settings.autoCapture) AlarmScheduler.schedule(this)
        super.onTaskRemoved(rootIntent)
    }

    companion object {
        @Volatile var running = false
            private set

        fun requestListenerRebind(ctx: Context) {
            if (ListenerState.connected || !Settings.autoCapture || !Permissions.hasNotificationAccess(ctx)) return
            runCatching {
                NotificationListenerService.requestRebind(
                    ComponentName(ctx.packageName, NotificationCaptureService::class.java.name)
                )
            }
        }

        /** 从界面或开机广播启动；失败不抛出。 */
        fun start(ctx: Context) {
            if (!Settings.keepAlive || !Settings.autoCapture || running) return
            AlarmScheduler.schedule(ctx)
            runCatching {
                ContextCompat.startForegroundService(
                    ctx, Intent(ctx, KeepAliveService::class.java)
                )
            }
        }

        fun stop(ctx: Context) {
            runCatching { ctx.stopService(Intent(ctx, KeepAliveService::class.java)) }
            AlarmScheduler.cancel(ctx)
            Notifier.cancelService(ctx)
        }
    }
}
