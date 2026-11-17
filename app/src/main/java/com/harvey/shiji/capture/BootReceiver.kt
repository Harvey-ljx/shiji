package com.harvey.shiji.capture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.harvey.shiji.data.Settings

/** 开机 / 应用更新后恢复监听与唤醒。 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // 部分 ROM 重启后会清掉无障碍授权；若 Shizuku 已自启则静默恢复
        ShellGrant.applyQuietly(context)
        if (!Settings.keepAlive) return
        KeepAliveService.requestListenerRebind(context)
        AlarmScheduler.schedule(context)
        KeepAliveService.start(context)
    }
}
