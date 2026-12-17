package com.harvey.shiji.capture

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.util.Log
import com.harvey.shiji.IShizukuShell
import com.harvey.shiji.data.Settings
import rikka.shizuku.Shizuku

/**
 * 免电脑授权：通过 Shizuku（shell 身份）写入系统设置。
 *
 * 做四件事：
 * 1. 把本应用的识屏服务追加进「已启用的无障碍服务」，并打开无障碍总开关；
 * 2. 授予通知使用权（与手动在设置里勾选等价）；
 * 3. 加入 Doze 白名单、设为 active 待机桶、放行后台运行；
 * 4. 开机后可再次执行（Shizuku 若已自启），用于厂商 ROM 重置无障碍的场景。
 *
 * 没有 Shizuku 时全部方法返回失败，界面会退回「复制 ADB 命令」。
 */
object ShellGrant {

    private const val TAG = "ShijiGrant"
    private const val REQ = 0x5A11
    private const val SERVICE_SUFFIX = "capture.ScreenReaderService"
    private const val LISTENER_SUFFIX = "capture.NotificationCaptureService"

    @Volatile
    private var shell: IShizukuShell? = null
    private var connection: ServiceConnection? = null
    private var listenerRegistered = false
    private var permissionCallback: ((Boolean) -> Unit)? = null
    private val lock = Object()

    // ------------------------------------------------------------ 基础状态

    fun isShizukuInstalled(ctx: Context): Boolean = isShizukuRunning() || runCatching {
        ctx.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
        true
    }.getOrDefault(false)

    fun isShizukuRunning(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun hasPermission(): Boolean {
        if (!isShizukuRunning()) return false
        return runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun requestPermission(onResult: (Boolean) -> Unit) {
        permissionCallback = onResult
        if (!listenerRegistered) {
            listenerRegistered = true
            runCatching {
                Shizuku.addRequestPermissionResultListener { code, result ->
                    if (code == REQ) {
                        val ok = result == PackageManager.PERMISSION_GRANTED
                        permissionCallback?.invoke(ok)
                        permissionCallback = null
                    }
                }
            }
        }
        runCatching { Shizuku.requestPermission(REQ) }
            .onFailure {
                permissionCallback?.invoke(false)
                permissionCallback = null
            }
    }

    // ------------------------------------------------------------ 命令

    fun accessibilityComponent(ctx: Context) =
        "${ctx.packageName}/${ctx.packageName}.$SERVICE_SUFFIX"

    fun listenerComponent(ctx: Context) =
        "${ctx.packageName}/${ctx.packageName}.$LISTENER_SUFFIX"

    /**
     * 追加式授予通知使用权。
     *
     * 不用 `cmd notification allow_listener`：它的写入不是即时生效——实测一加 PLK110（ColorOS）
     * 上返回 0 之后，`settings get` 仍有几分钟读不到新值，命令本身也不告诉你成功与否。
     * 直写 settings 是立即的，写完整条回读就能判定，失败不会静默。追加而非覆盖，不影响已有监听器。
     */
    fun listenerOneLiner(ctx: Context): String =
        "c=${listenerComponent(ctx)}; " +
            "L=\$(settings get secure enabled_notification_listeners); " +
            "case \":\$L:\" in *\":\$c:\"*) ;; *) " +
            "if [ -z \"\$L\" ] || [ \"\$L\" = \"null\" ]; then " +
            "settings put secure enabled_notification_listeners \"\$c\"; else " +
            "settings put secure enabled_notification_listeners \"\$L:\$c\"; fi;; esac"

    /** 单行版：读取现值→追加（不覆盖其它无障碍服务）→打开总开关。适合 ADB 复制粘贴。 */
    fun accessOneLiner(ctx: Context): String {
        val c = accessibilityComponent(ctx)
        return "C=$c; V=\$(settings get secure enabled_accessibility_services); " +
            "case \":\$V:\" in *\":\$C:\"*) ;; *) " +
            "if [ -z \"\$V\" ] || [ \"\$V\" = \"null\" ]; then settings put secure " +
            "enabled_accessibility_services \"\$C\"; else settings put secure " +
            "enabled_accessibility_services \"\$V:\$C\"; fi;; esac; " +
            "settings put secure accessibility_enabled 1"
    }

    /**
     * 回读校验：两个列表都必须真的写进去，否则以非 0 退出并打出标记，
     * 让上层能区分「命令没报错但没生效」这种最坑的情况。
     */
    fun verifyOneLiner(ctx: Context): String {
        val p = ctx.packageName
        return "L=\$(settings get secure enabled_notification_listeners); " +
            "A=\$(settings get secure enabled_accessibility_services); " +
            "case \"\$L\" in *$p/*) ;; *) echo LISTENER_MISSING; exit 2;; esac; " +
            "case \"\$A\" in *$p/*) ;; *) echo A11Y_MISSING; exit 3;; esac; " +
            "echo verified"
    }

    fun fullScript(ctx: Context): String = listOf(
        listenerOneLiner(ctx),
        accessOneLiner(ctx),
        "dumpsys deviceidle whitelist +${ctx.packageName}",
        "am set-standby-bucket ${ctx.packageName} active",
        "cmd appops set ${ctx.packageName} RUN_IN_BACKGROUND allow",
        verifyOneLiner(ctx)
    ).joinToString("\n")

    /**
     * 给设置页「查看 ADB 命令」用：每条都能直接粘到 macOS/Linux 终端。
     * 用单引号包住，交给设备端 sh 求值，避免本地 shell 提前展开 $L / $V。
     * 最后一条是自检，跑完能直接看到两个列表的真实内容。
     */
    fun adbCommands(ctx: Context): String = listOf(
        "adb shell '${listenerOneLiner(ctx)}'",
        "adb shell '${accessOneLiner(ctx)}'",
        "adb shell dumpsys deviceidle whitelist +${ctx.packageName}",
        "adb shell am set-standby-bucket ${ctx.packageName} active",
        "adb shell cmd appops set ${ctx.packageName} RUN_IN_BACKGROUND allow",
        "adb shell 'echo listener=\$(settings get secure enabled_notification_listeners); " +
            "echo a11y=\$(settings get secure enabled_accessibility_services); " +
            "echo enabled=\$(settings get secure accessibility_enabled)'"
    ).joinToString("\n")

    // ------------------------------------------------------------ 执行

    private fun ensureBound(ctx: Context): Boolean {
        shell?.let { return true }
        if (!isShizukuRunning()) return false
        synchronized(lock) {
            shell?.let { return true }
            val conn = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                    shell = service?.let { IShizukuShell.Stub.asInterface(it) }
                    Log.d(TAG, "user service connected: ${shell != null}")
                    synchronized(lock) { lock.notifyAll() }
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    shell = null
                }
            }
            connection = conn
            val args = Shizuku.UserServiceArgs(
                ComponentName(ctx.packageName, ShizukuShellService::class.java.name)
            ).daemon(false).processNameSuffix("shell").debuggable(false).version(1)
            return runCatching {
                Shizuku.bindUserService(args, conn)
                lock.wait(6_000)
                shell != null
            }.getOrDefault(false)
        }
    }

    fun exec(ctx: Context, command: String): Result<String> {
        if (!hasPermission()) {
            return Result.failure(IllegalStateException("Shizuku 未连接或未授权"))
        }
        if (!ensureBound(ctx)) {
            return Result.failure(IllegalStateException("无法连接 Shizuku 服务，请确认 Shizuku 正在运行"))
        }
        val service = shell ?: return Result.failure(IllegalStateException("Shizuku 服务已断开"))
        return runCatching {
            val raw = service.exec(command)
            val code = raw.substringBefore('|').trim().toIntOrNull() ?: -1
            val rest = raw.substringAfter('|').replace('|', '\n').trim()
            if (code == 0) rest else throw IllegalStateException(rest.take(160).ifBlank { "命令执行失败" })
        }
    }

    /** 一次性写入全部授权，并对回读结果做判定，返回可直接展示的结果文案。 */
    fun applyAll(ctx: Context): Result<String> = exec(ctx, fullScript(ctx))
        .map { "授权已生效：通知使用权 + 支付识屏" }
        .recoverCatching { e ->
            val msg = e.message.orEmpty()
            throw IllegalStateException(
                when {
                    msg.contains("LISTENER_MISSING") ->
                        "系统拦截了通知使用权写入，请手动开启（设置 → 通知与状态栏 → 通知使用权）"
                    msg.contains("A11Y_MISSING") ->
                        "无障碍写入未生效，请手动开启（设置 → 无障碍 → 拾记 · 支付识屏）"
                    else -> msg.ifBlank { "授权失败" }
                }
            )
        }
        .onSuccess { Settings.touchGrant(true, it) }
        .onFailure { Settings.touchGrant(false, it.message ?: "授权失败") }

    /** 开机 / 启动时静默重试；未开启自动恢复或 Shizuku 不在线时直接跳过。 */
    fun applyQuietly(ctx: Context) {
        if (!Settings.autoGrant || !Settings.autoCapture || !Settings.screenCapture) return
        if (!isShizukuRunning()) return
        Thread {
            runCatching { applyAll(ctx) }
                .onFailure { Log.d(TAG, "quiet grant failed: ${it.message}") }
        }.start()
    }

}
