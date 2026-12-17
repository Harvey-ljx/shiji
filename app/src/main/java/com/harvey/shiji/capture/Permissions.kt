package com.harvey.shiji.capture

import android.Manifest
import android.app.ActivityManager
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.harvey.shiji.data.Settings

/** 权限状态检测与跳转。所有跳转都做了「无对应界面」兜底。 */
object Permissions {

    fun hasNotificationAccess(ctx: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

    fun openNotificationAccess(ctx: Context) {
        val intents = listOf(
            Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"),
            Intent(AndroidSettings.ACTION_SETTINGS)
        )
        launchFirst(ctx, intents)
    }

    fun hasSms(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECEIVE_SMS) ==
            PackageManager.PERMISSION_GRANTED

    fun hasPostNotifications(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 33)
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        else NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    fun ignoringBatteryOptimizations(ctx: Context): Boolean {
        val pm = ctx.getSystemService(PowerManager::class.java) ?: return false
        return pm.isIgnoringBatteryOptimizations(ctx.packageName)
    }

    fun requestIgnoreBattery(ctx: Context) {
        val direct = Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${ctx.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val fallback = Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val ok = runCatching { ctx.startActivity(direct); true }.getOrDefault(false)
        if (!ok) runCatching { ctx.startActivity(fallback) }
    }

    /** 各家 ROM 的自启动管理页，尽量直达，找不到就退回应用详情。 */
    fun openAutoStart(ctx: Context) {
        val candidates = listOf(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            ComponentName("com.letv.android.letvsafe", "com.letv.android.letvsafe.AutobootManageActivity"),
            ComponentName("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity")
        )
        for (c in candidates) {
            val i = Intent().setComponent(c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (ctx.packageManager.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY) != null) {
                if (runCatching { ctx.startActivity(i); true }.getOrDefault(false)) return
            }
        }
        openAppDetails(ctx)
    }

    fun openAppDetails(ctx: Context) {
        val i = Intent(
            AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${ctx.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(i) }
    }

    fun openSmsSettings(ctx: Context) {
        val i = Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.parse("package:${ctx.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(i) }
    }

    private fun launchFirst(ctx: Context, list: List<Intent>) {
        for (i in list) {
            val intent = Intent(i).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { ctx.startActivity(intent); true }.getOrDefault(false)) return
        }
    }

    /** 综合健康度，用于设置页展示。 */
    data class Health(
        val notificationAccess: Boolean,
        val screenAccess: Boolean,
        val notificationConnected: Boolean,
        val screenConnected: Boolean,
        val postNotifications: Boolean,
        val batteryFree: Boolean,
        val sms: Boolean,
        val keepAliveOn: Boolean,
        val standby: String,
        val background: String,
        val aiReady: Boolean
    ) {
        val score: Int
            get() {
                if (!Settings.autoCapture) return 0
                var s = 0
                if (notificationAccess && notificationConnected) s += 30
                if (screenAccess && screenConnected && Settings.screenCapture) s += 25
                if (batteryFree) s += 20
                if (sms) s += 10
                if (keepAliveOn) s += 10
                if (postNotifications) s += 5
                return s
            }
    }

    private fun standby(ctx: Context): String {
        if (Build.VERSION.SDK_INT < 28) return "当前系统不提供待机分组"
        return runCatching {
            when (ctx.getSystemService(UsageStatsManager::class.java).appStandbyBucket) {
                UsageStatsManager.STANDBY_BUCKET_ACTIVE -> "活跃"
                UsageStatsManager.STANDBY_BUCKET_WORKING_SET -> "工作集"
                UsageStatsManager.STANDBY_BUCKET_FREQUENT -> "常用"
                UsageStatsManager.STANDBY_BUCKET_RARE -> "较少使用"
                UsageStatsManager.STANDBY_BUCKET_RESTRICTED -> "受限"
                else -> "系统管理"
            }
        }.getOrDefault("未能读取")
    }

    private fun background(ctx: Context): String {
        if (Build.VERSION.SDK_INT < 28) return "当前系统不提供后台状态"
        return runCatching {
            if (ctx.getSystemService(ActivityManager::class.java).isBackgroundRestricted)
                "系统限制后台运行" else "未检测到系统后台限制"
        }.getOrDefault("未能读取后台状态")
    }

    fun health(ctx: Context) = Health(
        notificationAccess = hasNotificationAccess(ctx),
        screenAccess = ScreenAccess.isEnabled(ctx),
        notificationConnected = ListenerState.connected,
        screenConnected = ScreenReaderService.connected,
        postNotifications = hasPostNotifications(ctx),
        batteryFree = ignoringBatteryOptimizations(ctx),
        sms = hasSms(ctx),
        keepAliveOn = Settings.keepAlive && KeepAliveService.running,
        standby = standby(ctx),
        background = background(ctx),
        aiReady = Settings.aiReady
    )
}
