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
    fun submit(
        raw: String, pkg: String?, source: Source, ts: Long = System.currentTimeMillis(),
        onComplete: (() -> Unit)? = null
    ) {
        enqueue(raw, pkg, source, ts, null, onComplete)
    }

    fun submitScreen(pkg: String, match: ScreenGate.Match, ocr: Boolean) {
        enqueue(match.evidence, pkg, if (ocr) Source.OCR else Source.SCREEN, System.currentTimeMillis(), match)
    }

    private fun enqueue(
        raw: String, pkg: String?, source: Source, ts: Long, match: ScreenGate.Match?,
        onComplete: (() -> Unit)? = null
    ) {
        worker.execute {
            try {
                handle(raw, pkg, source, ts, match)
            } catch (error: Exception) {
                Log.e("ShijiCapture", "capture failed source=$source type=${error.javaClass.simpleName}")
                skip(raw, pkg, source, "识别处理失败：${error.javaClass.simpleName}")
            } finally {
                onComplete?.invoke()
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
                text = if (source == Source.SHARE) raw.take(400) else "",
                status = CaptureLog.STATUS_SKIPPED,
                reason = reason
            )
        )
        return Outcome(false, reason = reason)
    }

    @Synchronized
    fun handle(
        raw: String,
        pkg: String?,
        source: Source,
        ts: Long = System.currentTimeMillis(),
        match: ScreenGate.Match? = null
    ): Outcome {
        if (source != Source.SHARE && !Settings.autoCapture) return Outcome(false, reason = "自动记账已关闭")
        if (source.isScreen && (!Settings.screenCapture || source == Source.OCR && !Settings.localOcr)) {
            return Outcome(false, reason = "识屏已关闭")
        }
        if (TxParser.isSensitiveCode(raw)) return Outcome(false, reason = "已排除验证码")
        if (raw.isBlank() || !source.isScreen && raw.length < 6) return skip(raw, pkg, source, "文本过短（不足 6 字）")
        val parsed = if (source.isScreen) {
            if (pkg == null || !ScreenGate.supports(pkg) || match == null || match.evidence != raw) {
                return skip(raw, pkg, source, "未匹配交易结果区域")
            }
            TxParser.parseScreen(match, pkg, ts)
        } else {
            // 等待确认的转账卡片和收款请求并不表示资金已入账。
            if (Regex("""待确认收款|待对方收款|等待对方收款|收款请求|向你发起收款""").containsMatchIn(raw)) {
                return skip(raw, pkg, source, "交易尚未确认")
            }
            TxParser.parse(raw, pkg, ts) ?: return skip(raw, pkg, source, notTxnReason(raw, pkg, source))
        }
        val now = System.currentTimeMillis()
        val key = if (source.isScreen) "screen|$pkg|${match?.scene}|${parsed.amountCents}|${parsed.merchant}"
            else source.name + "|" + (pkg ?: "") + "|" + raw
        recentHashes.entries.removeAll { now - it.value > 120_000L }
        val ttl = if (source.isScreen) 15_000L else 120_000L
        if (recentHashes[key]?.let { now - it < ttl } == true) {
            return skip(raw, pkg, source, "同一内容 ${ttl / 1000} 秒内重复出现")
        }
        val dedupeWindow = if (source.isScreen) 300_000L else 150_000L
        Repo.findNearDuplicate(parsed.amountCents, parsed.ts, dedupeWindow) { previous ->
            isDuplicate(previous, parsed, source)
        }?.let {
            return skip(
                raw, pkg, source,
                "与已有记录重复：${Channel.of(it.channel).label} 里已有一笔 " +
                    "${parsed.amountCents / 100.0} 元（相差 ${(kotlin.math.abs(it.ts - parsed.ts) / 1000)} 秒）"
            )
        }

        val type = parsed.type
        val repayment = type == TxType.REPAYMENT
        val internalTransfer = type == TxType.TRANSFER
        val accounts = Repo.accounts()
        val accountId = if (repayment || internalTransfer) accounts.firstOrNull { !it.type.isCredit }?.id ?: 0L
            else pickAccount(parsed.channel, raw)
        val toAccountId = if (repayment) accounts.singleOrNull { it.type.isCredit }?.id else null
        // 对外付款由解析器归类为支出。账户互转必须先明确转出和转入账户。
        val reviewAccounts = internalTransfer || repayment && (toAccountId == null || accountId <= 0L)

        // 识屏文案噪声更多，降低置信度后再判断。
        val confidence = when {
            !source.isScreen -> parsed.confidence
            else -> (parsed.confidence * 0.92f).coerceAtMost(0.9f)
        }

        val reviewAmount = match?.needsReview == true
        val pending = reviewAmount || reviewAccounts || parsed.categoryKey == null ||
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
            status = if (pending) Txn.STATUS_PENDING else Txn.STATUS_BOOKED,
            aiFilled = false
        )
        val id = Repo.insert(txn)
        recentHashes[key] = now
        CaptureLog.record(
            CaptureLog.Entry(
                at = System.currentTimeMillis(),
                source = source.label,
                pkg = pkg.orEmpty(),
                text = raw.take(400),
                status = if (pending) CaptureLog.STATUS_PENDING else CaptureLog.STATUS_BOOKED,
                reason = if (pending) {
                    when {
                        internalTransfer -> "请先选择转出账户与转入账户"
                        reviewAccounts -> "请先选择还款账户与信用账户"
                        reviewAmount -> "金额缺少货币单位，请核对后入账"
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

        Notifier.postCapture(Repo.appContext, txn.copy(id = id))
        if (pending && !reviewAmount && !reviewAccounts && Settings.aiReady) scope.launch { enrichWithAi(id, raw) }
        return Outcome(true, id, if (pending) "已记录，待确认" else "已记账", pending)
    }

    internal fun isDuplicate(previous: Txn, parsed: TxParser.Result, source: Source = Source.SCREEN): Boolean {
        if (previous.amountCents != parsed.amountCents || previous.type != parsed.type) return false
        val gap = kotlin.math.abs(previous.ts - parsed.ts)
        val previousChannel = Channel.of(previous.channel)
        val previousSource = Source.of(previous.source)
        val wallets = setOf(Channel.WECHAT, Channel.ALIPAY, Channel.UNIONPAY)
        // 两个平台的独立支付不能只按金额合并。允许商城与钱包对同一笔支付分别回传结果。
        if (previousChannel != parsed.channel && previousChannel in wallets && parsed.channel in wallets) return false
        if (previous.merchant.isNotBlank() && parsed.merchant.isNotBlank() &&
            !previous.merchant.contains(parsed.merchant) && !parsed.merchant.contains(previous.merchant)) return false
        if (previousSource == Source.MANUAL && previousChannel != parsed.channel) return false
        // 银行短信常仅提供到分钟的时间，且可能在钱包结果之后才到达。
        val bankRelay = previousSource == Source.SMS || source == Source.SMS ||
            (previousChannel != parsed.channel && (previousChannel == Channel.BANK || parsed.channel == Channel.BANK))
        return gap <= if (bankRelay && previousSource != source) 90_000L else 20_000L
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
        val t = Repo.txn(id)?.takeIf { it.status == Txn.STATUS_PENDING } ?: return
        if (!Settings.autoCapture && t.source != Source.SHARE.name) return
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
        if (!Repo.applyAi(t, merged)) return
        if (merged.status == Txn.STATUS_BOOKED) {
            Notifier.postCapture(Repo.appContext, merged)
        }
    }
}
