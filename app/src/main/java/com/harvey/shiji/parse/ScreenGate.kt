package com.harvey.shiji.parse

import kotlin.math.abs

/** 按支付应用和结果页类型分别准入；未知页面不从屏幕自动记账。 */
object ScreenGate {
    data class ImageLine(val text: String, val centerX: Int, val centerY: Int)
    private val money = Regex("""(?:¥|￥|RMB|人民币)\s*[0-9]|[0-9]{1,6}(?:\.[0-9]{1,2})?\s*元""")
    private val paymentDone = Regex("""支付成功|付款成功|交易成功|支付完成|付款完成""")
    private val transferDone = Regex("""转账成功|转账完成|汇款成功""")
    private val receivedTransfer = Regex("""收款成功|已收款|收款到账""")
    private val redPacket = Regex("""红包.{0,30}(?:已领取|已发出|已被领取|已存入零钱)|""" +
        """(?:已领取|已发出|已被领取|已存入零钱).{0,30}红包""")
    private val looseAmount = Regex("""(?:红包|转账)[^0-9¥￥]{0,12}(?:¥|￥)?\s*[0-9]{1,6}(?:\.[0-9]{1,2})?""")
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

    fun looksLikePayment(text: String, pkg: String?): Boolean = when (pkg) {
        "com.tencent.mm" ->
            (paymentDone.containsMatchIn(text) && money.containsMatchIn(text)) ||
                (transferDone.containsMatchIn(text) &&
                    (money.containsMatchIn(text) || looseAmount.containsMatchIn(text))) ||
                (text.contains("转账") && receivedTransfer.containsMatchIn(text) &&
                    money.containsMatchIn(text)) ||
                (redPacket.containsMatchIn(text) &&
                    (money.containsMatchIn(text) || looseAmount.containsMatchIn(text)))
        "com.eg.android.AlipayGphone" ->
            ((paymentDone.containsMatchIn(text) || transferDone.containsMatchIn(text) ||
                receivedTransfer.containsMatchIn(text)) && money.containsMatchIn(text))
        "com.unionpay" -> paymentDone.containsMatchIn(text) && money.containsMatchIn(text)
        in merchantApps -> paymentDone.containsMatchIn(text) && money.containsMatchIn(text)
        in bankApps ->
            (paymentDone.containsMatchIn(text) || transferDone.containsMatchIn(text)) &&
                money.containsMatchIn(text)
        else -> false
    }

    /** 截图路径还要求结果状态和金额出现在同一块上半屏区域。 */
    fun looksLikeResultImage(
        text: String, pkg: String?, lines: List<ImageLine>, width: Int, height: Int
    ): Boolean {
        if (width <= 0 || height <= 0 || !looksLikePayment(text, pkg)) return false
        val result = lines.filter { line ->
            val cue = when (pkg) {
                "com.tencent.mm" -> paymentDone.containsMatchIn(line.text) ||
                    transferDone.containsMatchIn(line.text) || receivedTransfer.containsMatchIn(line.text) ||
                    line.text.contains("已领取") || line.text.contains("已发出")
                else -> paymentDone.containsMatchIn(line.text) || transferDone.containsMatchIn(line.text) ||
                    receivedTransfer.containsMatchIn(line.text)
            }
            cue && line.centerY in (height / 10)..(height * 2 / 3) &&
                abs(line.centerX - width / 2) < width / 3
        }
        return result.any { status ->
            lines.any { amount ->
                (money.containsMatchIn(amount.text) ||
                    (pkg == "com.tencent.mm" && transferDone.containsMatchIn(text) &&
                        Regex("""^[0-9]{1,6}\.[0-9]{2}$""").matches(amount.text.trim()))) &&
                    amount.centerY >= status.centerY &&
                    amount.centerY - status.centerY < height / 4 &&
                    abs(amount.centerX - width / 2) < width / 3
            }
        }
    }
}
