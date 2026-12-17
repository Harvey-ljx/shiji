package com.harvey.shiji.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 全局设置。使用 Compose 可观察状态，写入即持久化。
 */
object Settings {
    private lateinit var sp: SharedPreferences
    private lateinit var secrets: SharedPreferences

    var autoCapture by mutableStateOf(true)
        private set
    var keepAlive by mutableStateOf(true)
        private set
    var hideRecentTask by mutableStateOf(true)
        private set
    var screenCapture by mutableStateOf(true)
        private set
    var localOcr by mutableStateOf(true)
        private set
    var aiProvider by mutableStateOf("openai")
        private set
    var autoGrant by mutableStateOf(false)
        private set
    var lastGrantAt by mutableStateOf(0L)
        private set
    var lastGrantOk by mutableStateOf(false)
        private set
    var lastGrantMsg by mutableStateOf("")
        private set
    var aiEnabled by mutableStateOf(false)
        private set
    var aiBaseUrl by mutableStateOf("https://api.openai.com/v1")
        private set
    var aiModel by mutableStateOf("gpt-4o-mini")
        private set
    var aiKey by mutableStateOf("")
        private set
    var aiThreshold by mutableFloatStateOf(0.78f)
        private set
    var maskSensitive by mutableStateOf(true)
        private set
    var budgetCents by mutableStateOf(0L)
        private set
    var monthlyBudgetOn by mutableStateOf(false)
        private set
    var lastCaptureAt by mutableStateOf(0L)
        private set

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("shiji_prefs", Context.MODE_PRIVATE)
        secrets = ctx.getSharedPreferences("shiji_secrets", Context.MODE_PRIVATE)
        autoCapture = sp.getBoolean("auto_capture", true)
        keepAlive = sp.getBoolean("keep_alive", true)
        hideRecentTask = sp.getBoolean("hide_recent_task", true)
        screenCapture = sp.getBoolean("screen_capture", true)
        localOcr = sp.getBoolean("local_ocr", true)
        aiProvider = sp.getString("ai_provider", "openai") ?: "openai"
        autoGrant = sp.getBoolean("auto_grant", false)
        lastGrantAt = sp.getLong("last_grant_at", 0L)
        lastGrantOk = sp.getBoolean("last_grant_ok", false)
        lastGrantMsg = sp.getString("last_grant_msg", "") ?: ""
        aiEnabled = sp.getBoolean("ai_enabled", false)
        aiBaseUrl = sp.getString("ai_base", "https://api.openai.com/v1") ?: "https://api.openai.com/v1"
        aiModel = sp.getString("ai_model", "gpt-4o-mini") ?: "gpt-4o-mini"
        val oldAiKey = sp.getString("ai_key", "").orEmpty()
        aiKey = secrets.getString("ai_key", null) ?: oldAiKey
        if (sp.contains("ai_key") &&
            (secrets.contains("ai_key") || secrets.edit().putString("ai_key", oldAiKey).commit())) {
            sp.edit().remove("ai_key").apply()
        }
        aiThreshold = sp.getFloat("ai_threshold", 0.78f)
        maskSensitive = sp.getBoolean("mask", true)
        budgetCents = sp.getLong("budget", 0L)
        monthlyBudgetOn = budgetCents > 0L && sp.getBoolean("budget_on", true)
        lastCaptureAt = sp.getLong("last_capture", 0L)
    }

    fun updateAutoCapture(v: Boolean) { autoCapture = v; sp.edit().putBoolean("auto_capture", v).apply() }
    fun updateKeepAlive(v: Boolean) { keepAlive = v; sp.edit().putBoolean("keep_alive", v).apply() }
    fun updateHideRecentTask(v: Boolean) { hideRecentTask = v; sp.edit().putBoolean("hide_recent_task", v).apply() }
    fun updateScreenCapture(v: Boolean) { screenCapture = v; sp.edit().putBoolean("screen_capture", v).apply() }
    fun updateLocalOcr(v: Boolean) { localOcr = v; sp.edit().putBoolean("local_ocr", v).apply() }
    fun updateAiProvider(v: String) { aiProvider = v; sp.edit().putString("ai_provider", v).apply() }
    fun updateAutoGrant(v: Boolean) { autoGrant = v; sp.edit().putBoolean("auto_grant", v).apply() }
    fun touchGrant(ok: Boolean, msg: String) {
        lastGrantAt = System.currentTimeMillis()
        lastGrantOk = ok
        lastGrantMsg = msg
        sp.edit().putLong("last_grant_at", lastGrantAt).putBoolean("last_grant_ok", ok)
            .putString("last_grant_msg", msg).apply()
    }
    fun updateAiEnabled(v: Boolean) { aiEnabled = v; sp.edit().putBoolean("ai_enabled", v).apply() }
    fun updateAiBaseUrl(v: String) { aiBaseUrl = v; sp.edit().putString("ai_base", v).apply() }
    fun updateAiModel(v: String) { aiModel = v; sp.edit().putString("ai_model", v).apply() }
    fun updateAiKey(v: String) { aiKey = v; secrets.edit().putString("ai_key", v).apply() }
    fun updateAiThreshold(v: Float) { aiThreshold = v; sp.edit().putFloat("ai_threshold", v).apply() }
    fun updateMaskSensitive(v: Boolean) { maskSensitive = v; sp.edit().putBoolean("mask", v).apply() }
    fun updateBudget(cents: Long, enabled: Boolean = true) {
        budgetCents = cents.coerceAtLeast(0L)
        monthlyBudgetOn = enabled && budgetCents > 0
        sp.edit().putLong("budget", budgetCents).putBoolean("budget_on", monthlyBudgetOn).apply()
    }
    fun touchCapture() {
        lastCaptureAt = System.currentTimeMillis()
        sp.edit().putLong("last_capture", lastCaptureAt).apply()
    }

    val aiReady: Boolean get() = aiEnabled && aiKey.isNotBlank() && aiBaseUrl.isNotBlank()
}
