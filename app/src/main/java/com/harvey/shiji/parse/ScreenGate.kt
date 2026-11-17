package com.harvey.shiji.parse

/**
 * 识屏闸门：屏幕文案噪声远高于通知。
 * - 强命中（结果页专有措辞）→ 正常进流程，按置信度决定直接入账还是待确认；
 * - 弱命中（出现红包/转账/收款等词 + 带金额）→ 一律进「待确认」，避免漏记又不污染账本；
 * - 都不命中 → 丢弃。
 */
object ScreenGate {

    private val strong = Regex(
        """支付成功|付款成功|已支付|支付完成|交易成功|转账成功|转账金额|转账收款|收款成功|""" +
            """收款到账|确认收款|待确认收款|已收款|到账|已存入零钱|支付金额|付款金额|消费金额|""" +
            """账单详情|红包金额|已领取|已发出|已被领取|待对方领取"""
    )

    private val hint = Regex("""红包|转账|收款|付款|支付|消费|到账""")

    private val money = Regex("""(?:¥|￥)\s*[0-9]|[0-9]{1,6}(?:\.[0-9]{1,2})?\s*元""")

    fun looksLikePayment(text: String): Boolean = strong.containsMatchIn(text)

    fun looksLikePaymentLoose(text: String): Boolean =
        hint.containsMatchIn(text) && money.containsMatchIn(text)
}
