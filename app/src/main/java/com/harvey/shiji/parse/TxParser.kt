package com.harvey.shiji.parse

import com.harvey.shiji.data.Channel
import com.harvey.shiji.data.Fmt
import com.harvey.shiji.data.TxType
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.roundToLong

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

    private val amountPrimary = Regex(
        """(?:支付|付款|消费|支出|扣款|转账|入账|到账|实付|金额|合计|总计|退款|收款|还款|充值|缴费)(?:金额)?[为:：]?\s*(?:¥|￥|RMB|人民币|CNY)?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
    )
    private val amountSymbol = Regex("""(?:¥|￥|RMB|人民币|CNY)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""")
    private val amountYuan = Regex("""([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*元""")
    private val amountLoose =
        Regex("""(?:红包|转账|收款|付款|金额|消费)[^0-9¥￥]{0,10}(?:¥|￥)?\s*([0-9]{1,6}(?:\.[0-9]{1,2})?)""")

    private val timePatterns = listOf(
        Regex("""(\d{1,2})月(\d{1,2})日\s*(\d{1,2})[:：](\d{2})"""),
        Regex("""(\d{1,2})-(\d{1,2})\s+(\d{1,2}):(\d{2})"""),
        Regex("""(\d{4})-(\d{2})-(\d{2})\s+(\d{1,2}):(\d{2})""")
    )

    private val merchantPatterns = listOf(
        Regex("""(?:收款方|收款单位|商户名称|商户|商家|对方户名|对方|付款给|转账给)[:：]?\s*([^\s，,。;；、）)（(【】\[\]]{2,22})"""),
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
    private val strongTemplate = Regex("""尾号\d{4}|您账户|储蓄卡|信用卡|借记卡|账户\d+""")

    private val junkPatterns = listOf(
        Regex("""验证码|校验码|动态码|激活码|登录码"""),
        Regex("""优惠券|立减券|满减|抽奖|开抢|预约|下载(?:App|APP)|退订|回复T"""),
        Regex("""账单已出|账单分期|额度提升|提额""")
    )

    /** 快速预筛：避免把营销、验证码、聊天消息当交易。 */
    fun looksLikeTransaction(text: String): Boolean {
        if (text.length < 6) return false
        val hasMoney = amountPrimary.containsMatchIn(text) ||
            amountSymbol.containsMatchIn(text) ||
            amountYuan.containsMatchIn(text) ||
            amountLoose.containsMatchIn(text)
        val hasVerb = expenseWords.containsMatchIn(text) || incomeWords.containsMatchIn(text) ||
            text.contains("转账") || text.contains("红包") || text.contains("还款")
        if (!hasMoney || !hasVerb) return false
        if (junkPatterns.any { it.containsMatchIn(text) } &&
            !text.contains("支付成功") && !text.contains("已支付") && !text.contains("扣款")
        ) return false
        return true
    }

    fun parse(raw: String, pkg: String?, fallbackTs: Long): Result? {
        val text = raw.replace('\u00A0', ' ')
            .replace(Regex("""[\r\n]+"""), " ")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
        if (!looksLikeTransaction(text)) return null

        val (amount, symbolHit) = extractAmount(text) ?: return null
        if (amount <= 0L || amount > 10_000_000_00L) return null

        val pkgChannel = ChannelMap.ofPackage(pkg)
        val textChannel = detectChannelFromText(text)
        val channel = pkgChannel ?: textChannel ?: Channel.OTHER

        val merchantFromDict = MerchantDict.match(text)
        val explicitMerchant = extractMerchant(text)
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
        if (type == TxType.TRANSFER && !internalWords.containsMatchIn(text) && !text.contains("账户之间")) {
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

    private fun extractAmount(text: String): Pair<Long, Boolean>? {
        fun toCents(s: String): Long? =
            s.replace(",", "").toDoubleOrNull()?.times(100)?.roundToLong()

        amountPrimary.find(text)?.groupValues?.get(1)?.let { v ->
            toCents(v)?.let { return it to true }
        }
        amountSymbol.find(text)?.groupValues?.get(1)?.let { v ->
            toCents(v)?.let { return it to true }
        }
        amountYuan.find(text)?.groupValues?.get(1)?.let { v ->
            toCents(v)?.let { return it to true }
        }
        amountLoose.find(text)?.groupValues?.get(1)?.let { v ->
            toCents(v)?.let { return it to false }
        }
        return null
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
        if (Regex("""转账|汇款|转出|转入""").containsMatchIn(text)) {
            // 「微信转账 · 待确认收款」是收钱，不能按支出记
            val receiving = Regex("""确认收款|待确认收款|已收款|收款到账|转入|收到转账|已到账""")
                .containsMatchIn(text)
            val paying = Regex("""转账给|转出|已付款""").containsMatchIn(text)
            return if (receiving && !paying) TxType.INCOME else TxType.TRANSFER
        }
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
        val now = LocalDateTime.now()
        for ((idx, p) in timePatterns.withIndex()) {
            val m = p.find(text) ?: continue
            val dt = try {
                when (idx) {
                    0, 1 -> now
                        .withMonth(m.groupValues[1].toInt())
                        .withDayOfMonth(m.groupValues[2].toInt())
                        .withHour(m.groupValues[3].toInt())
                        .withMinute(m.groupValues[4].toInt())
                    else -> LocalDate.of(
                        m.groupValues[1].toInt(),
                        m.groupValues[2].toInt(),
                        m.groupValues[3].toInt()
                    ).atTime(m.groupValues[4].toInt(), m.groupValues[5].toInt())
                }
            } catch (e: Exception) {
                continue
            }
            val ts = dt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            // 只接受「近 14 天内、且不晚于收到时间 1 分钟」的解析结果
            if (ts in (fallback - 14L * 86400_000L)..(fallback + 60_000L)) return ts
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
