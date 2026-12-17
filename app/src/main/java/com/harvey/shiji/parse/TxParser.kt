package com.harvey.shiji.parse

import com.harvey.shiji.data.Channel
import java.text.Normalizer
import com.harvey.shiji.data.TxType
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId

/**
 * 规则引擎：把通知 / 短信 / 分享文本解析成结构化交易。
 * 只做「能确定」的判断，不确定的部分交给 [com.harvey.shiji.capture.AiClassifier]。
 */
object TxParser {

    data class Result(
        val amountCents: Long,
        val type: TxType,
        val categoryKey: String?,
        val merchant: String,
        val channel: Channel,
        val ts: Long,
        val confidence: Float,
        val note: String,
        val rule: String,
        val channelFromSource: Boolean
    )

    private val candidate = Regex(
        """(?<![\d.])((?:¥|RMB|人民币|CNY)\s*)?(\d+(?:,\d+)*(?:\.\d+)?)(\s*元)?""",
        RegexOption.IGNORE_CASE
    )
    private val moneyNumber = Regex("""(?:\d{1,8}|\d{1,3}(?:,\d{3}){1,2})(?:\.\d{1,2})?""")
    private val actual = Regex("""(?:实付|实际支付|实际付款|实际扣款|实收)(?:金额)?(?:为|:)?$""")
    private val primary = Regex(
        """(?:支付|付款|消费|支出|扣款|转账|汇款|入账|到账|退款|收款|还款|充值|缴费|扣费|交易)""" +
            """(?:成功|完成)?(?:金额)?(?:为|:)?$"""
    )
    private val secondary = Regex(
        """(?:余额|余款|原价|原订单金额|额度|可用金额|手续费|服务费|积分|抵扣|""" +
            """优惠|优惠券|已优惠|立减|节省|满减|红包抵扣|奖励|最高|低至|限额|待还|应还)(?:金额)?(?:为|:)?$"""
    )
    private val explicitAmount = Regex("""金额(?:为|:)?$""")
    private val generic = Regex("""(?:金额|合计|总计|红包)(?:为|:)?$""")
    private val dateOrCode = Regex("""^(?:[-:/.]\d|年|月|日|点|时|分|秒|笔|次|张|个|%|折|号|积分|万|亿)""")
    private val timePattern = Regex(
        """(?<!\d)(?:(\d{4})-)?(\d{1,2})[月-](\d{1,2})(?:日\s*|\s+)(\d{1,2}):(\d{2})(?::(\d{2}))?"""
    )

    private val merchantPatterns = listOf(
        Regex("""(?:收款方|付款方|付款人|收款单位|商户名称|商户|商家|对方户名|对方|付款给|转账给)[:：]?\s*([^\s，,。;；、）)（(【】\[\]]{2,22})"""),
        Regex("""(?:向|给)\s*([^\s，,。;；、）)（(【】\[\]]{2,22})\s*(?:付款|转账|支付|汇款)"""),
        Regex("""在\s*([^\s，,。;；、）)（(【】\[\]]{2,22})\s*(?:消费|支付|购买|用餐|购)"""),
        Regex("""(?:领取了|收到|来自)\s*([^\s，,。;；、）)（(【】\[\]]{1,14})\s*的?红包""")
    )

    private val incomeWords = Regex("""工资|薪资|代发|奖金|绩效|年终|报销|退款|收益|分红|利息|入账|到账|收入|佣金|稿费|兼职|返现|返利""")
    /** 真正的收入提示词；刻意不含裸的「收款」，否则「收款方 XXX」会被误判为收入 */
    private val incomeCue = Regex(
        """入账|到账|收入|工资|薪资|奖金|退款|收益|利息|报销|收款成功|收款到账|已收款|""" +
            """确认收款|待确认收款|收到一笔|收到转账"""
    )
    private val expenseWords = Regex("""支付成功|付款|消费|支出|扣款|缴费|购买|已付|扣费|付款成功|支付""")
    private val platformWords = Regex("""微信支付|财付通|支付宝|云闪付|银联|快捷支付|扫码支付|美团|京东|拼多多""")
    private val bankWords = Regex("""招商银行|工商银行|建设银行|农业银行|中国银行|交通银行|中信银行|浦发银行|民生银行|兴业银行|光大银行|平安银行|华夏银行|广发银行|邮储银行|银行""")
    /** 只有「转入/转出/提现 + 自己的账户」才算账户互转；「存入对方零钱」仍是对外支出。 */
    private val internalWords =
        Regex("""(?:转入|转出|提现|充值)[^。，,]{0,8}?(?:零钱|余额|余额宝|银行卡|储蓄卡|账户)""")
    private fun internalTransfer(text: String) =
        !text.contains("对方") && !text.contains("转账给") &&
            (text.contains("账户之间") || internalWords.containsMatchIn(text))

    private val transferCompleted = Regex("""成功|完成|已到账(?!户)|已(?:转入|转出|提现|充值|扣款)""")
    private val strongTemplate = Regex("""尾号\d{4}|您账户|储蓄卡|信用卡|借记卡|账户\d+""")

    private val junkPatterns = listOf(
        Regex("""验证码|校验码|动态码|激活码|登录码"""),
        Regex("""优惠券|立减券|满减|抽奖|开抢|预约|下载(?:App|APP)|退订|回复T"""),
        Regex("""账单已出|账单分期|额度提升|提额""")
    )

    private val incomplete = Regex(
        """待支付|待付款|待扣款|待还款|等待支付|请尽快支付|请确认支付|请付款|付款提醒|支付提醒|""" +
            """(?:支付|付款|交易|消费|转账|汇款|收款|扣款|扣费|退款|还款)(?:已?失败|未成功|已?取消|处理中|已?关闭|被拒绝?|已?撤销|已?冲正)|""" +
            """未支付成功|未扣款|未付款|支付未完成|未完成支付|退款中|退款申请|转账已提交|支付成功后|即将扣款|将于.{0,24}扣款|""" +
            """未到账|尚未到账|预计.{0,16}到账|付款中|支付中|待到账|等待到账|请支付|请还款|还款提醒|扣款提醒|请确认收款|余额不足|待确认支付"""
    )
    private val validation = Regex("""验证码|校验码|动态码|激活码|登录码|短信口令""")

    fun isSensitiveCode(text: String) = validation.containsMatchIn(text)

    /** 快速预筛：避免把营销、验证码、聊天消息当交易。 */
    private fun normalize(raw: String) = Normalizer.normalize(raw.take(8192), Normalizer.Form.NFKC)
        .replace(Regex("""[\s\p{Z}\u200B\uFEFF]+"""), " ").trim()

    fun looksLikeTransaction(text: String): Boolean {
        val normalized = normalize(text)
        return eligible(normalized) && extractAmount(normalized) != null
    }

    private fun eligible(text: String): Boolean {
        if (text.length < 6 || isSensitiveCode(text) || incomplete.containsMatchIn(text)) return false
        if (internalTransfer(text)) return transferCompleted.containsMatchIn(text) &&
            junkPatterns.none { it.containsMatchIn(text) }
        val hasVerb = expenseWords.containsMatchIn(text) || incomeWords.containsMatchIn(text) ||
            text.contains("转账") || text.contains("红包") || text.contains("还款") ||
            text.contains("收款成功") || text.contains("汇款成功")
        if (!hasVerb) return false
        if (junkPatterns.any { it.containsMatchIn(text) } &&
            !text.contains("支付成功") && !text.contains("已支付") && !text.contains("扣款")
        ) return false
        return true
    }

    /** 屏幕上的收支方向和金额只来自同一结果区，不再扫描整页猜测。 */
    fun parseScreen(hit: ScreenGate.Match, pkg: String, ts: Long): Result {
        val type = hit.scene.type
        val dict = MerchantDict.match(hit.merchantLine)
        val merchant = dict?.merchant.orEmpty().ifBlank {
            extractMerchant(hit.merchantLine).orEmpty()
        }.ifBlank {
            when (hit.scene) {
                ScreenGate.Scene.PACKET_IN, ScreenGate.Scene.PACKET_OUT -> "红包"
                ScreenGate.Scene.TRANSFER, ScreenGate.Scene.RECEIPT -> "转账"
                else -> ""
            }
        }
        val category = when (hit.scene) {
            ScreenGate.Scene.REFUND -> "refund"
            ScreenGate.Scene.PACKET_IN -> "redpacket"
            ScreenGate.Scene.PACKET_OUT -> "social"
            ScreenGate.Scene.RECEIPT -> "other_in"
            ScreenGate.Scene.TRANSFER -> "other"
            ScreenGate.Scene.REPAYMENT -> null
            ScreenGate.Scene.PAYMENT -> dict?.cat?.takeUnless { com.harvey.shiji.data.Cats.byKey(it).isIncome }
        }
        val channel = ChannelMap.ofPackage(pkg)
        val confidence = computeConfidence(hit.amountCents, !hit.needsReview, merchant, category,
            channel != null, hit.evidence)
        return Result(hit.amountCents, type, category, merchant, channel ?: Channel.OTHER, ts,
            if (hit.needsReview) minOf(confidence, 0.65f) else confidence,
            if (hit.scene == ScreenGate.Scene.TRANSFER) "对外转账" else "",
            "结果页 · " + hit.scene.name, channel != null)
    }

    fun parse(raw: String, pkg: String?, fallbackTs: Long): Result? {
        val text = normalize(raw)
        if (!eligible(text)) return null

        val (amount, symbolHit) = extractAmount(text) ?: return null
        if (amount <= 0L || amount > 10_000_000_00L) return null

        val pkgChannel = ChannelMap.ofPackage(pkg)
        val textChannel = detectChannelFromText(text)
        val channel = pkgChannel ?: textChannel ?: Channel.OTHER

        val explicitMerchant = extractMerchant(text)
        // 短信末尾的“手续费”可能比商户关键字更长，优先按交易对象匹配。
        val merchantFromDict = explicitMerchant?.let(MerchantDict::match) ?: MerchantDict.match(text)
        var merchant = merchantFromDict?.merchant.orEmpty()
        if (merchant.isBlank()) merchant = explicitMerchant.orEmpty()

        var type = detectType(text, merchant)
        if ((type == TxType.RED_PACKET_IN || type == TxType.RED_PACKET_OUT) &&
            !explicitMerchant.isNullOrBlank()
        ) {
            // 红包用「谁发的」比用「红包」两个字更有信息量
            merchant = explicitMerchant.trim().trimEnd('的')
        }
        var note = ""
        if (type == TxType.EXPENSE && Regex("""转账|汇款""").containsMatchIn(text)) {
            note = if (merchant.isNotBlank()) "转账给 $merchant" else "转账"
        }
        if (type == TxType.TRANSFER && !internalTransfer(text)) {
            // 对外转账 = 支出，避免出现「钱出去了但不算支出」的账实不符
            type = TxType.EXPENSE
            note = if (merchant.isNotBlank()) "转账给 $merchant" else "对外转账"
        }

        val category = when (type) {
            TxType.REFUND -> "refund"
            TxType.RED_PACKET_IN -> "redpacket"
            TxType.RED_PACKET_OUT -> "social"
            TxType.INCOME -> merchantFromDict?.cat ?: "other_in"
            else -> merchantFromDict?.cat
        }?.takeIf { key ->
            val c = com.harvey.shiji.data.Cats.byKey(key)
            if (type.isIncomeSide) c.kind == com.harvey.shiji.data.CatKind.INCOME
            else c.kind == com.harvey.shiji.data.CatKind.EXPENSE
        }.let { cat ->
            // 对外转账没有命中商户词库时落到「其他支出」，避免整条记录因缺分类卡在待确认
            if (cat == null && type == TxType.EXPENSE && Regex("转账|汇款").containsMatchIn(text)) "other" else cat
        }

        if (merchant.isBlank()) {
            merchant = when {
                text.contains("红包") -> "红包"
                Regex("""转账|汇款|收款""").containsMatchIn(text) -> "转账"
                else -> ""
            }
        }

        if (category == null && type == TxType.INCOME) {
            // 有收入动词但词库未命中，仍可先落到「其他收入」
            return Result(
                amount, type, "other_in", merchant, channel, extractTs(text, fallbackTs),
                computeConfidence(amount, symbolHit, merchant, "other_in", pkgChannel != null, text),
                note, "收入-兜底", pkgChannel != null
            )
        }

        return Result(
            amountCents = amount,
            type = type,
            categoryKey = category,
            merchant = merchant,
            channel = channel,
            ts = extractTs(text, fallbackTs),
            confidence = computeConfidence(amount, symbolHit, merchant, category, pkgChannel != null, text),
            note = note,
            rule = "规则引擎" + if (merchantFromDict != null) " · 商户词库" else "",
            channelFromSource = pkgChannel != null
        )
    }

    /** 实付优先。余额、优惠、服务费和时间均不作交易金额。同级的不同金额无法消歧。 */
    private fun extractAmount(text: String): Pair<Long, Boolean>? {
        var best = 0
        var cents = 0L
        var ambiguous = false
        for (m in candidate.findAll(text)) {
            val number = m.groupValues[2]
            if (!moneyNumber.matches(number)) continue
            val i = m.range.first
            val before = text.substring(maxOf(0, i - 24), i).replace(" ", "")
            if (secondary.containsMatchIn(before)) continue
            val unit = m.groupValues[1].isNotBlank() || m.groupValues[3].isNotBlank()
            val end = m.range.last + 1
            val after = text.substring(end, minOf(text.length, end + 5)).trimStart()
            if (m.groupValues[3].isBlank() && dateOrCode.containsMatchIn(after)) continue
            val label = actual.containsMatchIn(before)
            val main = primary.containsMatchIn(before)
            val other = generic.containsMatchIn(before)
            if (!unit && !label && !main && !other) continue
            val amountLabel = explicitAmount.containsMatchIn(before)
            if (!unit && !label && !amountLabel && '.' !in number) continue
            val score = when {
                label -> 5
                main && amountLabel -> 4
                main || unit -> 2
                else -> 1
            }
            val value = number.replace(",", "").toBigDecimal().movePointRight(2).longValueExact()
            if (score > best) {
                cents = value
                ambiguous = false
                best = score
            } else if (score == best && cents != value) ambiguous = true
        }
        if (best == 0 || ambiguous || cents !in 1..1_000_000_000L) return null
        return cents to (best > 1)
    }

    private fun detectChannelFromText(text: String): Channel? = when {
        text.contains("微信支付") || text.contains("财付通") || text.contains("微信零钱") -> Channel.WECHAT
        text.contains("支付宝") || text.contains("余额宝") || text.contains("花呗") -> Channel.ALIPAY
        text.contains("云闪付") || text.contains("银联") -> Channel.UNIONPAY
        text.contains("京东") -> Channel.JD
        text.contains("美团") -> Channel.MEITUAN
        text.contains("淘宝") || text.contains("天猫") -> Channel.TAOBAO
        text.contains("拼多多") -> Channel.PDD
        text.contains("滴滴") -> Channel.DIDI
        text.contains("抖音") -> Channel.DOUYIN
        text.contains("Apple") || text.contains("App Store") -> Channel.APPLE
        bankWords.containsMatchIn(text) -> Channel.BANK
        else -> null
    }

    private fun detectType(text: String, merchant: String): TxType {
        if (Regex("""退款|退回|已退|退货""").containsMatchIn(text)) return TxType.REFUND
        if (text.contains("红包")) {
            val outgoing = Regex("""已发出|发出红包|已发送|待对方领取|对方未领取""").containsMatchIn(text)
            val incoming = Regex("""领取|收到|已收|存入|收红包|收到的红包|已到账""").containsMatchIn(text)
            return if (incoming && !outgoing) TxType.RED_PACKET_IN else TxType.RED_PACKET_OUT
        }
        if (Regex("""还款|自动还款""").containsMatchIn(text)) return TxType.REPAYMENT
        if (internalTransfer(text)) return TxType.TRANSFER
        if (Regex("""转账|汇款|转出|转入""").containsMatchIn(text)) {
            // 「微信转账 · 待确认收款」是收钱，不能按支出记
            val receiving = Regex("""确认收款|待确认收款|已收款|收款成功|收款到账|转入|收到转账|已到账""")
                .containsMatchIn(text)
            val paying = Regex("""转账给|转出|已付款""").containsMatchIn(text)
            return if (receiving && !paying) TxType.INCOME else TxType.TRANSFER
        }
        if (Regex("""(?:消费|支出|扣款|付款)(?:交易|金额)?(?:已)?入账""").containsMatchIn(text)) return TxType.EXPENSE
        if (incomeCue.containsMatchIn(text)) return TxType.INCOME
        return TxType.EXPENSE
    }

    private fun extractMerchant(text: String): String? {
        merchantPatterns.forEach { p ->
            p.find(text)?.groupValues?.get(1)?.trim()?.let { m ->
                val cleaned = m.trim(' ', '-', '·', '，', ',', '。', '：', ':')
                if (cleaned.length in 2..22 && !cleaned.all { it.isDigit() }) return cleaned
            }
        }
        return null
    }

    private fun extractTs(text: String, fallback: Long): Long {
        val zone = ZoneId.systemDefault()
        val year = Instant.ofEpochMilli(fallback).atZone(zone).year
        for (match in timePattern.findAll(text)) {
            val (explicitYear, month, day, hour, minute, second) = match.destructured
            val years = explicitYear.toIntOrNull()?.let { listOf(it) } ?: listOf(year, year - 1)
            for (y in years) {
                val ts = runCatching {
                    LocalDate.of(y, month.toInt(), day.toInt())
                        .atTime(hour.toInt(), minute.toInt(), second.toIntOrNull() ?: 0)
                        .atZone(zone).toInstant().toEpochMilli()
                }.getOrNull() ?: continue
                if (ts in (fallback - 14L * 86_400_000L)..(fallback + 60_000L)) return ts
            }
        }
        return fallback
    }

    private fun computeConfidence(
        amount: Long,
        symbolHit: Boolean,
        merchant: String,
        category: String?,
        channelFromSource: Boolean,
        text: String
    ): Float {
        var c = 0.42f
        if (amount > 0) c += 0.20f
        if (symbolHit) c += 0.07f
        if (merchant.isNotBlank()) c += 0.10f
        if (category != null) c += 0.09f
        if (channelFromSource) c += 0.04f
        if (strongTemplate.containsMatchIn(text)) c += 0.05f
        if (text.length < 12) c -= 0.05f
        return c.coerceIn(0.2f, 0.97f)
    }

    fun describeMissing(r: Result): String = buildString {
        if (r.amountCents <= 0) append("金额 ")
        if (r.merchant.isBlank()) append("商户 ")
        if (r.categoryKey == null) append("分类 ")
    }.trim()
}
