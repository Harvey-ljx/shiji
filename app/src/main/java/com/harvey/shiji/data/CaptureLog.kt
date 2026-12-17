package com.harvey.shiji.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 识别诊断日志。
 *
 * 解决的问题：自动记账「没记上」时，用户看不到任何线索 —— 是没收到通知、收到但不是交易文本、
 * 解析出了但置信度太低进了待确认、还是被去重挡掉了，这四种情况的修法完全不同。
 * 以前只能连电脑抓 logcat，现在在应用内就能看到。
 *
 * 存储：SharedPreferences 环形 [MAX] 条，序列化为 JSON。
 * 写入发生在捕获线程（单线程），读取在 UI 线程，用 [lock] 保护。
 */
object CaptureLog {

    const val STATUS_BOOKED = "booked"
    const val STATUS_PENDING = "pending"
    const val STATUS_SKIPPED = "skipped"

    data class Entry(
        val at: Long,
        val source: String,
        val pkg: String,
        val text: String,
        val status: String,
        val reason: String,
        val amountCents: Long = 0L,
        val merchant: String = "",
        val categoryKey: String = "",
        val confidence: Float = 0f
    ) {
        val isSuccess: Boolean get() = status != STATUS_SKIPPED
    }

    private const val PREFS = "shiji_diagnostics"
    private const val KEY = "capture_entries_v1"
    private const val MAX = 80

    /** 同一条文本反复被跳过时（识屏每 700ms 就可能刷一次）不重复记录。 */
    private const val DEDUPE_MS = 60_000L

    private val lock = Any()
    private var cache: MutableList<Entry>? = null
    private val recentKeys = HashMap<String, Long>()

    private fun prefs(ctx: Context = Repo.appContext) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 记录一次捕获尝试。status 用本类的三个常量。 */
    fun record(entry: Entry) {
        val dedupeKey = listOf(entry.pkg, entry.source, entry.status, entry.reason, entry.text.take(80)).joinToString("|")
        synchronized(lock) {
            val now = System.currentTimeMillis()
            recentKeys.entries.removeAll { now - it.value > DEDUPE_MS }
            if (entry.status == STATUS_SKIPPED) {
                val last = recentKeys[dedupeKey]
                if (last != null && now - last < DEDUPE_MS) return
            }
            recentKeys[dedupeKey] = now

            val list = loadLocked()
            list.add(0, entry)
            while (list.size > MAX) list.removeAt(list.size - 1)
            saveLocked(list)
        }
    }

    fun all(): List<Entry> = synchronized(lock) { loadLocked().toList() }

    fun clear() = synchronized(lock) {
        cache = mutableListOf()
        recentKeys.clear()
        prefs().edit().remove(KEY).apply()
    }

    // ------------------------------------------------------------ 序列化

    private fun loadLocked(): MutableList<Entry> {
        cache?.let { return it }
        val raw = prefs().getString(KEY, null)
        val out = mutableListOf<Entry>()
        if (!raw.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    out += Entry(
                        at = o.optLong("at"),
                        source = o.optString("source"),
                        pkg = o.optString("pkg"),
                        text = o.optString("text"),
                        status = o.optString("status", STATUS_SKIPPED),
                        reason = o.optString("reason"),
                        amountCents = o.optLong("amount"),
                        merchant = o.optString("merchant"),
                        categoryKey = o.optString("cat"),
                        confidence = o.optDouble("conf", 0.0).toFloat()
                    )
                }
            }
        }
        cache = out
        return out
    }

    private fun saveLocked(list: List<Entry>) {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(
                JSONObject()
                    .put("at", e.at)
                    .put("source", e.source)
                    .put("pkg", e.pkg)
                    .put("text", e.text)
                    .put("status", e.status)
                    .put("reason", e.reason)
                    .put("amount", e.amountCents)
                    .put("merchant", e.merchant)
                    .put("cat", e.categoryKey)
                    .put("conf", e.confidence.toDouble())
            )
        }
        prefs().edit().putString(KEY, arr.toString()).apply()
    }
}
