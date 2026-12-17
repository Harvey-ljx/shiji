package com.harvey.shiji.parse

import com.harvey.shiji.data.TxType
import java.text.Normalizer
import kotlin.math.abs

/** 先定位结果，再把同一区域的金额和必要文字交给记账流程。两条识屏路径共用此规则。 */
object ScreenGate {
    data class ImageLine(val text: String, val centerX: Int, val centerY: Int)
    enum class Scene(val type: TxType) {
        PAYMENT(TxType.EXPENSE), TRANSFER(TxType.EXPENSE), RECEIPT(TxType.INCOME),
        PACKET_IN(TxType.RED_PACKET_IN), PACKET_OUT(TxType.RED_PACKET_OUT),
        REFUND(TxType.REFUND), REPAYMENT(TxType.REPAYMENT)
    }

    data class Match(
        val scene: Scene,
        val amountCents: Long,
        val evidence: String,
        val merchantLine: String,
        val needsReview: Boolean
    )

    /** 金额冲突是明确的拒绝结果，不能当作文字不足继续尝试其他识别路径。 */
    data class Inspection(val hit: Match? = null, val conflict: Boolean = false)
    private val incomplete = Inspection()
    private val conflicting = Inspection(conflict = true)

    private const val WECHAT = "com.tencent.mm"
    private const val ALIPAY = "com.eg.android.AlipayGphone"
    private const val UNIONPAY = "com.unionpay"
    private val merchantApps = setOf(
        "com.jingdong.app.mall", "com.taobao.taobao", "com.tmall.wireless",
        "com.sankuai.meituan", "com.sankuai.meituan.takeoutnew",
        "com.xunmeng.pinduoduo", "com.sdu.didi.psnger", "com.ss.android.ugc.aweme"
    )
    private val bankApps = setOf(
        "com.icbc", "com.icbc.iphoneclient", "cmb.pb", "com.chinamworld.main",
        "com.android.bankabc", "com.bankcomm.Bankcomm", "com.spdb.mobilebank.per",
        "com.cib.cibmb", "com.cmbc.cc.mbank", "cn.com.cmbc.newmbank",
        "com.pingan.paces.ccms", "com.ecitic.bank.mobile", "com.cebbank.mobile.cemb",
        "com.psbc.mobilebank", "com.hxb.mobile.client", "com.cgbchina.xpt",
        "com.bank.ecitic", "com.boc.bocsoft.mobile.bocmobile"
    )

    fun supports(pkg: String?): Boolean = pkg == WECHAT || pkg == ALIPAY ||
        pkg == UNIONPAY || pkg in merchantApps || pkg in bankApps

    fun isBank(pkg: String) = pkg in bankApps

    private val space = Regex("""[\s\p{Z}\u200B\uFEFF]+""")
    private val gapInNumber = Regex("""\d[\s\p{Z}]+\d""")
    private val nonResult = Regex(
        """待支付|等待付款|待付款|确认支付|确认付款|立即支付|输入支付密码|确认转账|待确认收款|""" +
            """等待对方收款|待对方确认|支付中|付款中|处理中|等待到账|转账已提交|转账申请已提交|""" +
            """(?:支付|交易|付款|转账|收款|汇款|还款|退款)(?:未成功|失败|已?取消|已?关闭)|""" +
            """(?:尚未|未|没有|并未)(?:支付|付款|交易|转账)成功|(?:支付|付款|转账)成功后|""" +
            """聊天记录|历史账单|账单详情|交易记录|交易明细|支付截图|转发给朋友|按住说话|查看更多消息|""" +
            """(?:积分|优惠券|优惠红包|奖励红包)已到账|红包已被领取|对方已收款|对方已领取"""
    )
    private val payment = Regex("""支付成功|付款成功|交易成功|支付完成|付款完成""")
    private val transfer = Regex("""转账成功|转账完成|汇款成功""")
    private val receipt = Regex("""收款成功|已收款|收款到账|转账已到账""")
    private val refund = Regex("""退款成功|退款已?到账|退款已退回""")
    private val repayment = Regex("""还款成功|还款完成""")
    private val packetIn = Regex("""已领取|已存入零钱|已存入你的零钱|领取成功""")
    private val packetOut = Regex("""已发出|发送成功|已发送""")
    private val resultTitle = Regex(
        """^(?:微信支付|微信转账|微信红包|支付宝|云闪付|银行卡|信用卡|微信|转账|红包|发出红包)?""" +
            """(?:支付成功|付款成功|交易成功|支付完成|付款完成|转账成功|转账完成|汇款成功|""" +
            """收款成功|已收款|收款到账|转账已到账|退款成功|退款已?到账|退款已退回|还款成功|还款完成|""" +
            """已领取|已发出|已存入(?:你的)?零钱|领取成功|发送成功|已发送)"""
    )
    private val paymentLabel = Regex("""^(?:实际支付(?:金额)?|实付(?:金额)?|支付金额|付款金额|交易金额|转账金额|汇款金额|收款金额|退款金额|还款金额|到账金额|金额)[:：]?""")
    private val sparseLabels = setOf("微信", "支付宝", "云闪付", "返回", "完成", "支付结果", "微信支付", "返回更多")
    private val currency = Regex("""^(?:¥|人民币|RMB|CNY)$""", RegexOption.IGNORE_CASE)
    private val value = Regex(
        """^(¥|人民币|RMB|CNY)?((?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]{1,8})(?:\.[0-9]{1,2})?)(元)?$""",
        RegexOption.IGNORE_CASE
    )
    private val moneyInText = Regex(
        """(?:¥|人民币|RMB|CNY)[0-9]|[0-9]元|(?:转账|红包)[^0-9]{0,14}[0-9]{1,7}\.[0-9]{2}(?![0-9])""",
        RegexOption.IGNORE_CASE
    )
    private val inlineAmount = Regex(
        """(?<![\d.,])(?:¥|人民币|RMB|CNY)?((?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]{1,8})\.[0-9]{2})(?:元)?(?![0-9.])""",
        RegexOption.IGNORE_CASE
    )
    private val secondary = Regex("""原价|优惠|立减|折扣|返现|手续费|补贴|积分|已省|折后|可用余额|账户余额|剩余|奖励|红包抵扣|满减|券包|最高可得""")
    private val merchantLabel = Regex("""^(?:收款方|收款单位|商户名称|商户|商家|付款给|转账给|对方户名|对方|付款方|付款人|来自)[:：]?""")
    private val method = Regex("""^(?:付款方式|支付方式|扣款方式)[:：]?(?:微信)?(?:零钱通?|银行卡|信用卡|储蓄卡|花呗|白条|余额宝?)""")
    private val marketing = Regex("""活动|广告|推荐|会员|领取|去看看|去购买|开通|省钱|返利""")
    private val decoration = Regex("""^[|丨✓✔√·•☑:：!！]+|[!！。:：]+$""")
    private fun compact(s: String) = Normalizer.normalize(s, Normalizer.Form.NFKC)
        .replace(space, "").replace(decoration, "")

    /** 纯文字预筛不能用于入账；最终必须匹配具体行的位置。 */
    private fun scene(text: String, pkg: String?): Scene? {
        if (!supports(pkg) || nonResult.containsMatchIn(text)) return null
        val wallet = pkg == WECHAT || pkg == ALIPAY
        val choices = buildList {
            if (payment.containsMatchIn(text)) add(Scene.PAYMENT)
            if ((wallet || pkg in bankApps || pkg == UNIONPAY) && transfer.containsMatchIn(text)) add(Scene.TRANSFER)
            if (wallet && receipt.containsMatchIn(text) &&
                (pkg == ALIPAY || text.contains("转账") || text.contains("收款成功") || text.contains("收款到账"))) {
                add(Scene.RECEIPT)
            }
            if (pkg == WECHAT && "红包" in text && !secondary.containsMatchIn(text)) {
                if (packetOut.containsMatchIn(text)) add(Scene.PACKET_OUT)
                else if (packetIn.containsMatchIn(text)) add(Scene.PACKET_IN)
            }
            if (refund.containsMatchIn(text)) add(Scene.REFUND)
            if ((wallet || pkg == UNIONPAY || pkg in bankApps) && repayment.containsMatchIn(text)) add(Scene.REPAYMENT)
        }
        return choices.singleOrNull()
    }

    fun looksLikePayment(text: String, pkg: String?): Boolean {
        val normalized = compact(text)
        return scene(normalized, pkg) != null && moneyInText.containsMatchIn(normalized)
    }

    /** 没有可读内容，或存在结果提示但关键字段没读全时才允许尝试本机识字。 */
    fun mayNeedOcr(text: String, pkg: String?): Boolean {
        if (!supports(pkg)) return false
        val normalized = compact(text)
        if (nonResult.containsMatchIn(normalized)) return false
        return normalized.isBlank() || normalized in sparseLabels ||
            scene(normalized, pkg) != null
    }

    private data class Amount(val line: ImageLine, val cents: Long, val rank: Int)
    private fun amount(
        line: ImageLine, status: ImageLine, lines: List<ImageLine>, width: Int, height: Int, packet: Boolean
    ): Amount? {
        if (abs(line.centerX - width / 2) >= width / 3) return null
        val offset = line.centerY - status.centerY
        // 比可入账区域多检查一段，避免刚越过边界的第二笔金额被忽略。
        if (offset !in (if (packet) -height / 5 else 0) until height / 3) return null
        if (gapInNumber.containsMatchIn(line.text)) return null
        var token = compact(line.text)
        if (line == status) token = token.replaceFirst(resultTitle, "").trimStart(':', '：', '!')
        val label = paymentLabel.find(token)
        if (label != null) token = token.substring(label.value.length)
        val match = value.matchEntire(token) ?: return null
        val number = match.groupValues[2].replace(",", "")
        val cents = number.toBigDecimalOrNull()?.movePointRight(2)?.toLong() ?: return null
        if (cents !in 1..1_000_000_000L) return null

        // 有的识字引擎会把货币符号、数字和“元”分为同一行的多个框。
        val adjacent = lines.filter {
            it !== line && abs(it.centerY - line.centerY) <= height / 60 &&
                abs(it.centerX - line.centerX) < width * 2 / 5
        }
        if (adjacent.any { secondary.containsMatchIn(it.text) }) return null
        val hasLabel = label != null || adjacent.any { it.centerX < line.centerX && paymentLabel.matches(compact(it.text)) }
        val hasUnit = match.groupValues[1].isNotEmpty() || match.groupValues[3].isNotEmpty() ||
            adjacent.any {
                if (it.centerX < line.centerX) currency.matches(compact(it.text))
                else compact(it.text) == "元"
            }
        val rank = when {
            hasLabel -> 3
            hasUnit -> 2
            // 仅允许紧贴成功标题、居中的两位小数。没有货币单位必须人工确认。
            number.substringAfter('.', "").length == 2 &&
                abs(line.centerX - width / 2) <= width / 6 &&
                abs(offset) < height / 6 -> 1
            // 小字号的第二个金额可能被识字引擎漏掉货币单位。它只能否决，不能单独入账。
            number.substringAfter('.', "").length == 2 -> 0
            else -> return null
        }
        return Amount(line, cents, rank)
    }

    fun findResult(text: String, pkg: String?, lines: List<ImageLine>, width: Int, height: Int): Match? =
        inspectResult(text, pkg, lines, width, height).hit

    fun inspectResult(text: String, pkg: String?, lines: List<ImageLine>, width: Int, height: Int): Inspection {
        if (width <= 0 || height <= 0 || !supports(pkg) || lines.isEmpty()) return incomplete
        val visible = lines.filter { it.centerX in 0 until width && it.centerY in 0 until height && it.text.isNotBlank() }
            .sortedWith(compareBy({ it.centerY }, { it.centerX })).distinct()
        if (nonResult.containsMatchIn(compact(text))) return incomplete
        val joined = visible.joinToString(" ") { it.text }
        val kind = scene(compact(joined), pkg) ?: return incomplete
        val packet = kind == Scene.PACKET_IN || kind == Scene.PACKET_OUT
        // 一行中同时读到两个金额时，无法靠重新截图选择其中之一。
        if (visible.any { line ->
                val token = Normalizer.normalize(line.text, Normalizer.Form.NFKC)
                !secondary.containsMatchIn(token) && inlineAmount.findAll(token)
                    .map { it.groupValues[1].replace(",", "") }.distinct().take(2).count() > 1
            }) return conflicting
        val status = visible.firstOrNull { line ->
            val token = compact(line.text)
            val title = resultTitle.find(token)?.value ?: return@firstOrNull false
            val suffix = token.removePrefix(title).trimStart(':', '：', '!')
            val sameKind = when (kind) {
                Scene.PAYMENT -> payment.containsMatchIn(title)
                Scene.TRANSFER -> transfer.containsMatchIn(title)
                Scene.RECEIPT -> receipt.containsMatchIn(title)
                Scene.PACKET_IN -> packetIn.containsMatchIn(title)
                Scene.PACKET_OUT -> packetOut.containsMatchIn(title)
                Scene.REFUND -> refund.containsMatchIn(title)
                Scene.REPAYMENT -> repayment.containsMatchIn(title)
            }
            sameKind && (suffix.isEmpty() || value.matches(suffix) || paymentLabel.containsMatchIn(suffix)) &&
                line.centerY in (height / 10)..(height * 2 / 3) &&
                abs(line.centerX - width / 2) < width / 3
        } ?: return incomplete
        val amounts = visible.mapNotNull { amount(it, status, visible, width, height, packet) }
        val topRank = amounts.maxOfOrNull { it.rank } ?: return incomplete
        val competing = if (topRank == 3) amounts.filter { it.rank == 3 } else amounts
        if (competing.map { it.cents }.distinct().size != 1) return conflicting
        if (topRank == 0) return incomplete
        val selected = competing.firstOrNull { it.rank == topRank && it.line.centerY - status.centerY < height / 4 }
            ?: return incomplete
        // 不将广告、聊天、系统栏文字或其它金额传给解析、诊断和可选的云端补全。
        val nearby = visible.asSequence().filter {
            abs(it.centerY - selected.line.centerY) < height / 4 && it !== status && it !== selected.line
        }.map { it.text.trim() }.filter { it.length in 2..44 && !secondary.containsMatchIn(it) &&
            !moneyInText.containsMatchIn(compact(it)) }.toList()
        val merchant = nearby.firstOrNull { merchantLabel.containsMatchIn(it) && !merchantLabel.matches(it) }
            ?: nearby.firstOrNull { MerchantDict.match(it)?.merchant?.isNotEmpty() == true &&
                !it.contains("红包") && !it.contains("退款") && it.length <= 22 &&
                !marketing.containsMatchIn(it) }
            ?: ""
        val evidence = listOfNotNull(
            status.text.trim(), selected.line.text.trim(), merchant.takeIf { it.isNotBlank() },
            nearby.firstNotNullOfOrNull { method.find(compact(it))?.value },
            if (packet) nearby.firstOrNull { it == "微信红包" || it == "红包" } else null
        ).distinct().joinToString("\n")
        return Inspection(hit = Match(kind, selected.cents, evidence, merchant, selected.rank == 1))
    }

    /** 第二次缩放识字只用于核对缺失的货币符号。数字或方向不一致时不能自动入账。 */
    fun verifyUnit(first: Match, check: Match?): Match? {
        if (check == null) return first
        if (first.scene != check.scene || first.amountCents != check.amountCents) return null
        if (!first.needsReview || check.needsReview) return first
        return check
    }

    fun looksLikeResultImage(
        text: String, pkg: String?, lines: List<ImageLine>, width: Int, height: Int
    ): Boolean = findResult(text, pkg, lines, width, height) != null
}
