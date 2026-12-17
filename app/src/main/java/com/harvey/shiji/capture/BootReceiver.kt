package com.harvey.shiji.capture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.harvey.shiji.data.Settings

/** 开机 / 应用更新后恢复监听与唤醒。 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
                "android.intent.action.QUICKBOOT_POWERON") || !Settings.autoCapture) return
        // 部分 ROM 重启后会清掉无障碍授权；若 Shizuku 已自启则静默恢复
        ShellGrant.applyQuietly(context)
        if (!Settings.keepAlive) return
        KeepAliveService.requestListenerRebind(context)
        AlarmScheduler.schedule(context)
        if (Build.VERSION.SDK_INT < 35 || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            KeepAliveService.start(context)
        }
    }
}
