package com.harvey.shiji.capture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.harvey.shiji.data.Settings

/** 周期唤醒：重绑监听服务，顺带确认前台服务存活。 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!Settings.keepAlive || !Settings.autoCapture) return
        KeepAliveService.requestListenerRebind(context)
        KeepAliveService.start(context)
    }
}
