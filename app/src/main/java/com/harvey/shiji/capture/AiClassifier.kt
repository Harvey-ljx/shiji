package com.harvey.shiji.capture

import com.harvey.shiji.data.CatKind
import com.harvey.shiji.data.Cats
import com.harvey.shiji.data.Settings
import com.harvey.shiji.data.TxType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToLong

/**
 * 云端语义识别：仅在规则引擎「金额/商户/分类」缺失或置信度低于阈值时触发。
 * 兼容 OpenAI Chat Completions 协议，可指向任意兼容网关（DeepSeek / 通义 / 自建）。
 */
object AiClassifier {

    data class AiResult(
        val amountCents: Long?,
        val type: TxType?,
        val categoryKey: String?,
        val merchant: String?,
        val confidence: Float
    )

    private val catList: String by lazy {
        Cats.expense.joinToString("；") { "${it.key}=${it.name}" } + "；" +
            Cats.income.joinToString("；") { "${it.key}=${it.name}" }
    }

    private val systemPrompt: String by lazy {
        """
你是中文消费账单解析器。输入是一条来自支付应用、银行或短信的通知文本，请抽取一笔交易。
只输出 JSON，不要解释。字段：
{"is_transaction":true,"type":"EXPENSE|INCOME|TRANSFER|REFUND|RED_PACKET_IN|RED_PACKET_OUT|REPAYMENT","amount":数字(元),"merchant":"商户或对方名称","category":"分类key","confidence":0到1}
规则：
1. amount 只填本次交易金额，不要填余额、可用额度、积分。
2. merchant 取最具体的品牌或商户名，去掉「快捷支付」「消费」等泛化词；无法确定时留空字符串。
3. category 必须从给定 key 中选择，不要自造。
4. 若不是交易（营销、验证码、账单提醒、聊天），输出 {"is_transaction":false}。
5. 不确定时降低 confidence，不要编造金额。
可用分类：$catList
""".trimIndent()
    }

    suspend fun enrich(rawText: String): AiResult? = withContext(Dispatchers.IO) {
        if (!Settings.aiReady) return@withContext null
        val payload = buildPayload(mask(rawText), withJsonMode = true)
        runCatching { post(payload) }.getOrNull()
            ?: runCatching { post(buildPayload(mask(rawText), withJsonMode = false)) }.getOrNull()
    }

    private fun mask(text: String): String {
        if (!Settings.maskSensitive) return text
        return text
            .replace(Regex("""\d{8,}"""), "****")
            .replace(Regex("""尾号\d{4}"""), "尾号****")
            .take(600)
    }

    private fun buildPayload(text: String, withJsonMode: Boolean): String {
        val msgs = org.json.JSONArray()
            .put(JSONObject().put("role", "system").put("content", systemPrompt))
            .put(JSONObject().put("role", "user").put("content", text))
        val body = JSONObject()
            .put("model", Settings.aiModel)
            .put("temperature", 0)
            .put("messages", msgs)
        if (withJsonMode) body.put("response_format", JSONObject().put("type", "json_object"))
        return body.toString()
    }

    private fun endpoint(): String {
        val base = Settings.aiBaseUrl.trim().trimEnd('/')
        return if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
    }

    private fun request(url: String, key: String, payload: String, timeoutMs: Int = 20_000): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8_000
            readTimeout = timeoutMs
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Authorization", "Bearer $key")
        }
        return try {
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            code to (stream?.bufferedReader()?.use { it.readText() }.orEmpty())
        } finally {
            conn.disconnect()
        }
    }

    private fun post(payload: String): AiResult? {
        val (code, text) = request(endpoint(), Settings.aiKey, payload)
        if (code !in 200..299) return null
        val content = JSONObject(text)
            .optJSONArray("choices")?.optJSONObject(0)
            ?.optJSONObject("message")?.optString("content").orEmpty()
        if (content.isBlank()) return null
        return parseJson(content)
    }

    data class TestResult(val ok: Boolean, val message: String)

    /** 设置页「测试连接」：用一个最小请求验证地址 / 模型 / Key 是否可用。 */
    suspend fun testConnection(baseUrl: String, model: String, key: String): TestResult =
        withContext(Dispatchers.IO) {
            if (key.isBlank()) return@withContext TestResult(false, "请先填写 API Key")
            if (baseUrl.isBlank()) return@withContext TestResult(false, "请先填写调用地址")
            val base = baseUrl.trim().trimEnd('/')
            val url = if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
            val body = JSONObject()
                .put("model", model.ifBlank { "gpt-4o-mini" })
                .put("max_tokens", 8)
                .put("temperature", 0)
                .put(
                    "messages",
                    org.json.JSONArray().put(JSONObject().put("role", "user").put("content", "ping"))
                )
                .toString()
            try {
                val (code, text) = request(url, key, body, 15_000)
                if (code in 200..299) TestResult(true, "连接成功 · ${model.ifBlank { "默认模型" }}")
                else TestResult(false, "HTTP $code · ${errorText(text)}")
            } catch (e: Exception) {
                TestResult(false, e.message?.take(120) ?: "网络不可用")
            }
        }

    private fun errorText(body: String): String {
        val o = runCatching { JSONObject(body) }.getOrNull() ?: return body.take(80)
        val msg = o.optJSONObject("error")?.optString("message").orEmpty()
        return (if (msg.isBlank()) o.optString("message") else msg).take(80).ifBlank { "请求失败" }
    }

    private fun parseJson(content: String): AiResult? {
        val jsonText = content.substringAfter('{', "").let { if (it.isEmpty()) "" else "{$it" }
            .substringBeforeLast('}', "").let { if (it.isEmpty()) "" else "$it}" }
        if (jsonText.isBlank()) return null
        val o = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
        if (!o.optBoolean("is_transaction", true)) return null
        val amount = if (o.has("amount") && !o.isNull("amount"))
            (o.optDouble("amount", 0.0) * 100).roundToLong().takeIf { it > 0 } else null
        val type = o.optString("type").takeIf { it.isNotBlank() }
            ?.let { k -> TxType.entries.firstOrNull { it.name == k } }
        val cat = o.optString("category").takeIf { it.isNotBlank() }
            ?.takeIf { key -> Cats.let { c -> c.byKey(key).key == key } }
            ?.takeIf { key ->
                val k = Cats.byKey(key).kind
                if (type != null && type.isIncomeSide) k == CatKind.INCOME else k == CatKind.EXPENSE
            }
        val merchant = o.optString("merchant").takeIf { it.isNotBlank() && it != "null" }
        val conf = o.optDouble("confidence", 0.6).toFloat().coerceIn(0f, 1f)
        return AiResult(amount, type, cat, merchant, conf)
    }
}
