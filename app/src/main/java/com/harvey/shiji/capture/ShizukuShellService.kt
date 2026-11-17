package com.harvey.shiji.capture

import com.harvey.shiji.IShizukuShell

/**
 * 运行在 Shizuku 提供的 shell 进程里的用户服务，用来执行授权类命令。
 * 只有用户安装并启动 Shizuku、且在本应用内授权后才会被绑定。
 */
class ShizukuShellService : IShizukuShell.Stub() {
    override fun exec(command: String): String = try {
        val p = Runtime.getRuntime().exec(arrayOf("sh", "-c", command))
        val out = p.inputStream.bufferedReader().use { it.readText() }
        val err = p.errorStream.bufferedReader().use { it.readText() }
        val code = p.waitFor()
        "$code|${out.trim()}|${err.trim()}"
    } catch (e: Exception) {
        "1||${e.message ?: "exec failed"}"
    }
}
