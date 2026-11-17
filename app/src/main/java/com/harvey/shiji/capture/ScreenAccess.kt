package com.harvey.shiji.capture

import android.content.Context
import android.content.Intent
import android.provider.Settings as AndroidSettings

/** 无障碍（识屏）通道的授权状态与跳转。 */
object ScreenAccess {

    fun isEnabled(ctx: Context): Boolean {
        val expected = "${ctx.packageName}/${ScreenReaderService::class.java.name}"
        val short = "${ctx.packageName}/.capture.ScreenReaderService"
        val enabled = AndroidSettings.Secure.getString(
            ctx.contentResolver,
            AndroidSettings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        if (enabled.isBlank()) return false
        return enabled.split(':').any {
            it.equals(expected, ignoreCase = true) || it.equals(short, ignoreCase = true)
        }
    }

    fun openSettings(ctx: Context) {
        val intents = listOf(
            Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS),
            Intent(AndroidSettings.ACTION_SETTINGS)
        )
        for (i in intents) {
            val intent = Intent(i).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { ctx.startActivity(intent); true }.getOrDefault(false)) return
        }
    }
}
