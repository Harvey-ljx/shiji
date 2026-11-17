package com.harvey.shiji.capture

import com.harvey.shiji.data.AccType
import com.harvey.shiji.data.CaptureLog
import com.harvey.shiji.data.Channel
import com.harvey.shiji.data.Repo
import com.harvey.shiji.data.Settings
import com.harvey.shiji.data.Source
import com.harvey.shiji.data.Store
import com.harvey.shiji.data.Txn
import com.harvey.shiji.data.TxType
import android.util.Log
import com.harvey.shiji.parse.ScreenGate
import com.harvey.shiji.parse.TxParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 捕获流水线：通知 / 短信 / 分享 → 规则解析 → 去重 → 落库 →（必要时）云端补全。
 * 这是「自动记账」的唯一入口，保证所有来源口径一致。
 */
object CapturePipeline {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "shiji-capture").apply { priority = Thread.NORM_PRIORITY - 1 }
    }

    /** 供系统回调（通知 / 短信）使用：不阻塞主线程。 */
    fun submit(raw: String, pkg: String?, source: Source, ts: Long = System.currentTimeMillis()) {
        worker.execute {
            runCatching { handle(raw, pkg, source, ts) }
                .onFailure { error ->
                    Log.e("ShijiCapture", "capture failed source=$source pkg=$pkg", error)
                    skip(raw, pkg, source, "识别处理失败：${error.javaClass.simpleName}")
                }
        }
    }
    private val recentHashes = LinkedHashMap<String, Long>()

    data class Outcome(
        val inserted: Boolean,
        val txnId: Long = 0,
        val reason: String = "",
        val pending: Boolean = false
    )

    /** 记一条「没入账」的诊断，并返回对应的 Outcome。原因要写人能看懂的话。 */
    private fun skip(raw: String, pkg: String?, source: Source, reason: String): Outcome {
        CaptureLog.record(
            CaptureLog.Entry(
                at = System.currentTimeMillis(),
                source = source.label,
                pkg = pkg.orEmpty(),
                text = raw.take(400),
                status = CaptureLog.STATUS_SKIPPED,
                reason = reason
            )
        )
        return Outcome(false, reason = reason)
    }

    fun handle(
        raw: String,
        pkg: String?,
        source: Source,
        ts: Long = System.currentTimeMillis()
    ): Outcome {
        if (!Settings.autoCapture) return skip(raw, pkg, source, "自动记账已关闭")
        if (raw.isBlank() || raw.length < 6) return skip(raw, pkg, source, "文本过短（不足 6 字）")
        var screenLoose = false
        if (source == Source.SCREEN) {
            when {
                ScreenGate.looksLikePayment(raw) -> Unit
                ScreenGate.looksLikePaymentLoose(raw) -> screenLoose = true
                else -> return skip(raw, pkg, source, "屏幕内容不含支付结果（未命中支付成功/转账等字样）")
            }
        }

        val key = source.name + "|" + (pkg ?: "") + "|" + raw
        synchronized(recentHashes) {
            val now = System.currentTimeMillis()
            recentHashes.entries.removeAll { now - it.value > 120_000L }
            val ttl = if (source == Source.SCREEN) 15_000L else 120_000L
            if (recentHashes[key]?.let { now - it < ttl } == true) {
                return skip(raw, pkg, source, "同一内容 ${ttl / 1000} 秒内重复出现")
            }
        }

        val parsed = TxParser.parse(raw, pkg, ts) ?: run {
            Log.d("ShijiCapture", "skip(not-txn) pkg=$pkg ts=$ts text=${raw.take(80)}")
            return skip(raw, pkg, source, notTxnReason(raw, pkg, source))
        }
        synchronized(recentHashes) { recentHashes[key] = System.currentTimeMillis() }

        // 识屏页面的文案会停留较久，去重窗口放宽到 5 分钟
        val dedupeWindow = if (source == Source.SCREEN) 300_000L else 150_000L
        // 跨渠道去重：同一笔钱在微信通知与银行短信里各出现一次。
        // 但同渠道、相隔 20 秒以上的两笔同金额是真实场景（连买两杯咖啡），不能判重。
        val sameChannelGap = 20_000L
        Repo.findNearDuplicate(parsed.amountCents, parsed.ts, dedupeWindow)
            ?.takeIf { dup ->
                !(dup.channel == parsed.channel.name &&
                    kotlin.math.abs(dup.ts - parsed.ts) > sameChannelGap)
            }?.let {
            Log.d("ShijiCapture", "skip(dup) amount=${parsed.amountCents} ts=${parsed.ts} dupId=${it.id} dupTs=${it.ts}")
            return skip(
                raw, pkg, source,
                "与已有记录重复：${Channel.of(it.channel).label} 里已有一笔 " +
                    "${parsed.amountCents / 100.0} 元（相差 ${(kotlin.math.abs(it.ts - parsed.ts) / 1000)} 秒）"
            )
        }

        val accountId = pickAccount(parsed.channel, raw)
        var toAccountId: Long? = null
        var type = parsed.type
        if (type == TxType.REPAYMENT) {
            val credit = Repo.accounts().firstOrNull { it.type.isCredit }
            if (credit != null) toAccountId = credit.id
            else type = TxType.EXPENSE
        }
        // 解析出的转账若没有对手账户，说明钱转给了外部主体，按支出记账才不会账实不符
        if (type == TxType.TRANSFER && toAccountId == null) {
            type = TxType.EXPENSE
        }

        // 识屏文案噪声更多：强命中折价后判断，弱命中一律压到待确认
        val confidence = when {
            source != Source.SCREEN -> parsed.confidence
            screenLoose -> (parsed.confidence * 0.6f).coerceAtMost(0.55f)
            else -> (parsed.confidence * 0.92f).coerceAtMost(0.9f)
        }

        val needsAi = parsed.categoryKey == null ||
            parsed.merchant.isBlank() ||
            confidence < Settings.aiThreshold

        val txn = Txn(
            type = type,
            amountCents = parsed.amountCents,
            categoryKey = parsed.categoryKey ?: if (type.isIncomeSide) "other_in" else "other",
            accountId = accountId,
            toAccountId = toAccountId,
            merchant = parsed.merchant,
            note = parsed.note,
            ts = parsed.ts,
            channel = parsed.channel.name,
            source = source.name,
            rawText = raw.take(800),
            confidence = confidence,
            status = if (needsAi) Txn.STATUS_PENDING else Txn.STATUS_BOOKED,
            aiFilled = false
        )
        val id = Repo.insert(txn)
        Log.d("ShijiCapture", "insert id=$id ${txn.type} ${txn.amountCents} ${txn.merchant} cat=${txn.categoryKey} conf=${txn.confidence} ts=${txn.ts}")
        CaptureLog.record(
            CaptureLog.Entry(
                at = System.currentTimeMillis(),
                source = source.label,
                pkg = pkg.orEmpty(),
                text = raw.take(400),
                status = if (needsAi) CaptureLog.STATUS_PENDING else CaptureLog.STATUS_BOOKED,
                reason = if (needsAi) {
                    when {
                        parsed.categoryKey == null -> "缺分类，已进待确认"
                        parsed.merchant.isBlank() -> "缺商户，已进待确认"
                        else -> "置信度 ${(confidence * 100).toInt()}% 低于阈值 " +
                            "${(Settings.aiThreshold * 100).toInt()}%，已进待确认"
                    }
                } else {
                    "已记账 · " + parsed.type.label +
                        (parsed.categoryKey?.let { k -> " · " + com.harvey.shiji.data.Cats.byKey(k).name }
                            ?: "")
                },
                amountCents = txn.amountCents,
                merchant = txn.merchant,
                categoryKey = txn.categoryKey,
                confidence = confidence
            )
        )
        Settings.touchCapture()

        if (type == TxType.EXPENSE && parsed.merchant.isNotBlank() && isSubscription(raw)) {
            Repo.upsertSubscription(parsed.merchant, parsed.amountCents, parsed.ts)
        }

        if (needsAi && Settings.aiReady) {
            val saved = txn.copy(id = id, status = Txn.STATUS_PENDING)
            Notifier.postCapture(Repo.appContext, saved, pending = true)
            scope.launch { enrichWithAi(id, raw) }
        } else {
            Notifier.postCapture(Repo.appContext, txn.copy(id = id), pending = false)
        }

        return Outcome(true, id, if (needsAi) "已记录，待确认" else "已记账", needsAi)
    }

    /**
     * 解析失败时给一句能指导行动的原因。
     *
     * 微信 / 支付宝的支付通知经常只有「微信支付凭证」这类字样，本身不带金额 ——
     * 这时候告诉用户「不是交易文本」毫无帮助，他会以为应用坏了。
     * 明确指出去开识屏，才是可执行的下一步。
     */
    private fun notTxnReason(raw: String, pkg: String?, source: Source): String {
        val looksLikePay = Regex("""支付|付款|收款|凭证|消费""").containsMatchIn(raw)
        val hasDigit = raw.any { it.isDigit() }
        val isPayApp = pkg == "com.tencent.mm" || pkg == "com.eg.android.AlipayGphone"
        return when {
            source == Source.NOTIFICATION && isPayApp && looksLikePay && !hasDigit ->
                "这条通知原文里没有金额 —— 微信/支付宝的支付通知常只写「支付凭证」，" +
                    "属正常现象。这类交易要靠「支付识屏」：在支付成功页停留约 1 秒即可"
            !looksLikePay && !hasDigit -> "普通消息：既没有金额，也没有支付/收款措辞"
            !hasDigit -> "出现了支付措辞，但原文里没有金额"
            !looksLikePay -> "有金额，但没有支付/收款措辞"
            else -> "有金额但缺少可识别的交易结构（既没有方向词也没有商户）"
        }
    }

    private fun isSubscription(text: String): Boolean =
        Regex("""自动续费|连续包月|订阅|会员|续费|包年""").containsMatchIn(text)

    private fun pickAccount(channel: Channel, text: String): Long {
        val accounts = Repo.accounts()
        fun byType(t: AccType) = accounts.firstOrNull { it.type == t }?.id
        if (text.contains("花呗")) byType(AccType.HUABEI)?.let { return it }
        if (text.contains("白条")) byType(AccType.BAITIAO)?.let { return it }
        if (text.contains("信用卡")) byType(AccType.CREDIT)?.let { return it }
        val preferred = when (channel) {
            Channel.WECHAT -> byType(AccType.WECHAT)
            Channel.ALIPAY -> byType(AccType.ALIPAY)
            Channel.BANK, Channel.UNIONPAY -> byType(AccType.DEBIT)
            else -> null
        }
        return preferred ?: byType(AccType.DEBIT)
        ?: accounts.firstOrNull()?.id ?: 0L
    }

    /** 仅补全「缺失项」，不覆盖规则引擎已确定的金额。 */
    private suspend fun enrichWithAi(id: Long, raw: String) {
        val t = Repo.txn(id) ?: return
        val ai = AiClassifier.enrich(raw) ?: run {
            Store.bump()
            return
        }
        val merged = t.copy(
            amountCents = if (t.amountCents > 0) t.amountCents else (ai.amountCents ?: t.amountCents),
            merchant = t.merchant.ifBlank { ai.merchant.orEmpty() },
            categoryKey = if (t.categoryKey == "other" || t.categoryKey == "other_in")
                ai.categoryKey ?: t.categoryKey else t.categoryKey,
            type = t.type,
            confidence = maxOf(t.confidence, ai.confidence),
            aiFilled = true,
            status = if (maxOf(t.confidence, ai.confidence) >= Settings.aiThreshold &&
                (t.merchant.isNotBlank() || !ai.merchant.isNullOrBlank()) &&
                (t.categoryKey != "other" && t.categoryKey != "other_in" || ai.categoryKey != null))
                Txn.STATUS_BOOKED else Txn.STATUS_PENDING
        )
        Repo.update(merged)
        if (merged.status == Txn.STATUS_BOOKED) {
            Notifier.postCapture(Repo.appContext, merged, pending = false)
        }
    }
}
