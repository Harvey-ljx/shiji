package com.harvey.shiji

import com.harvey.shiji.data.Channel
import com.harvey.shiji.data.TxType
import com.harvey.shiji.parse.TxParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 规则引擎回归测试：覆盖微信、支付宝、银行、云闪付、退款、红包、工资、还款、订阅与噪声过滤。
 */
class ParserTest {

    private val base = LocalDateTime.of(2026, 11, 8, 15, 0)
        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun parse(text: String, pkg: String? = null) = TxParser.parse(text, pkg, base)

    @Test
    fun wechatBill() {
        val r = parse("微信支付凭证 付款金额 28.00元 收款方 瑞幸咖啡国贸店", "com.tencent.mm")
        assertNotNull(r)
        r!!
        assertEquals(TxType.EXPENSE, r.type)
        assertEquals(2800L, r.amountCents)
        assertEquals("drink", r.categoryKey)
        assertEquals("瑞幸咖啡", r.merchant)
        assertEquals(Channel.WECHAT, r.channel)
        assertTrue(r.confidence > 0.8f)
    }

    @Test
    fun bankSmsWithTime() {
        val r = parse(
            "【招商银行】您尾号6688的储蓄卡于11月08日14:32在星巴克消费人民币45.00元，余额12,345.67元。",
            "sms"
        )
        assertNotNull(r)
        r!!
        assertEquals(TxType.EXPENSE, r.type)
        assertEquals(4500L, r.amountCents)
        assertEquals("drink", r.categoryKey)   // 星巴克归入「咖啡饮品」
        assertEquals("星巴克", r.merchant)
        val hour = java.time.Instant.ofEpochMilli(r.ts).atZone(ZoneId.systemDefault()).hour
        assertEquals(14, hour)
    }

    @Test
    fun alipayTakeaway() {
        val r = parse("支付宝支付成功 付款金额 12.50元 收款方 美团外卖", "com.eg.android.AlipayGphone")
        assertNotNull(r)
        r!!
        assertEquals(TxType.EXPENSE, r.type)
        assertEquals(1250L, r.amountCents)
        assertEquals("food", r.categoryKey)
    }

    @Test
    fun refund() {
        val r = parse("退款到账 36.00元 已退回零钱", "com.tencent.mm")
        assertNotNull(r)
        r!!
        assertEquals(TxType.REFUND, r.type)
        assertEquals(3600L, r.amountCents)
        assertEquals("refund", r.categoryKey)
    }

    @Test
    fun redPacketIn() {
        val r = parse("你领取了表姐的红包 8.88元", "com.tencent.mm")
        assertNotNull(r)
        r!!
        assertEquals(TxType.RED_PACKET_IN, r.type)
        assertEquals(888L, r.amountCents)
        assertEquals("redpacket", r.categoryKey)
    }

    @Test
    fun salary() {
        val r = parse("【招商银行】工资代发 人民币16,800.00元 已入账", "sms")
        assertNotNull(r)
        r!!
        assertEquals(TxType.INCOME, r.type)
        assertEquals(1680000L, r.amountCents)
        assertEquals("salary", r.categoryKey)
    }

    @Test
    fun repayment() {
        val r = parse("信用卡还款成功 人民币5,000.00元", "sms")
        assertNotNull(r)
        assertEquals(TxType.REPAYMENT, r?.type)
        assertEquals(500000L, r?.amountCents)
    }

    @Test
    fun transferToPerson() {
        val r = parse("向张三转账 500.00元", null)
        assertNotNull(r)
        r!!
        // 对外转账按支出处理，避免「钱出去了但不算支出」
        assertEquals(TxType.EXPENSE, r.type)
        assertEquals(50000L, r.amountCents)
    }

    @Test
    fun subscription() {
        val r = parse("Apple 订阅扣款 ¥15.00 网易云音乐会员连续包月", "com.apple.android.music")
        assertNotNull(r)
        r!!
        assertEquals(TxType.EXPENSE, r.type)
        assertEquals(1500L, r.amountCents)
        assertEquals("sub", r.categoryKey)
    }

    @Test
    fun cloudUnionPay() {
        val r = parse("【云闪付】您有一笔新的消费，金额158.00元，点击查看详情", "com.unionpay")
        assertNotNull(r)
        r!!
        assertEquals(15800L, r.amountCents)
        assertTrue("置信度应低于默认阈值", r.confidence < 0.78f)
    }

    @Test
    fun screenTransferToPerson() {
        // 识屏读到的转账结果页：不能因为出现「零钱」就当成账户互转
        val r = parse("转账成功 已存入对方零钱 ¥200.00 收款方 张三", "com.tencent.mm")
        assertNotNull(r)
        r!!
        assertEquals(TxType.EXPENSE, r.type)
        assertEquals(20000L, r.amountCents)
        assertNotNull(r.categoryKey)
    }

    @Test
    fun wechatRedPacketOpened() {
        // 微信「红包已领取」页：没有 ¥，金额是裸数字
        val r = parse("微信红包 8.88 已存入零钱 已领取", "com.tencent.mm")
        assertNotNull(r)
        r!!
        assertEquals(TxType.RED_PACKET_IN, r.type)
        assertEquals(888L, r.amountCents)
        assertEquals("redpacket", r.categoryKey)
    }

    @Test
    fun wechatRedPacketSent() {
        val r = parse("发出红包 ¥100.00 待对方领取", "com.tencent.mm")
        assertNotNull(r)
        r!!
        assertEquals(TxType.RED_PACKET_OUT, r.type)
        assertEquals(10000L, r.amountCents)
    }

    @Test
    fun wechatTransferReceive() {
        // 「待确认收款」是收钱，不能记成支出
        val r = parse("微信转账 ¥200.00 待确认收款 确认收款", "com.tencent.mm")
        assertNotNull(r)
        r!!
        assertEquals(TxType.INCOME, r.type)
        assertEquals(20000L, r.amountCents)
        assertNotNull(r.categoryKey)
    }

    @Test
    fun screenGate() {
        val gate = com.harvey.shiji.parse.ScreenGate::looksLikePayment
        val wechat = "com.tencent.mm"
        val alipay = "com.eg.android.AlipayGphone"
        assertTrue(gate("支付成功 ¥66.00 收款方 星巴克", wechat))
        assertTrue(gate("转账成功 已存入对方零钱 200.00", wechat))
        assertTrue(gate("发出红包 ¥100.00 已发出", wechat))
        assertTrue(gate("微信转账 ¥200.00 已收款", wechat))
        assertTrue(gate("支付成功 ¥19.00 北山连锁店", alipay))
        assertTrue(gate("支付成功 ¥39.90", "com.unionpay"))
        assertTrue(gate("支付成功 ¥41.90 查看订单", "com.jingdong.app.mall"))
        assertTrue(gate("转账成功 ¥200.00 交易流水号", "cmb.pb"))
        assertTrue(!gate("今天午饭 66 元 一起吃吗", wechat))
        assertTrue(!gate("账单列表 本月共 12 笔", wechat))
        assertTrue(!gate("商品价格 ¥66.00 立即支付", wechat))
        assertTrue(!gate("转账金额 ¥200.00 确认转账", wechat))
        assertTrue(!gate("微信转账 ¥200.00 待确认收款", wechat))
        assertTrue(!gate("支付成功，请返回商店继续选购", wechat))
        assertTrue(!gate("优惠券已到账 100 元", wechat))
        assertTrue(gate("支付成功 ¥39.90", "com.sdu.didi.psnger"))
        assertTrue(!gate("订单已完成 ¥39.90", "com.sankuai.meituan"))
        assertTrue(!gate("转账已提交 ¥200.00", "cmb.pb"))
        assertTrue(!gate("支付成功 ¥39.90", "com.unknown.app"))
    }

    @Test
    fun screenImageLayout() {
        val gate = com.harvey.shiji.parse.ScreenGate
        val pkg = "com.tencent.mm"
        val text = "支付成功 ¥66.00 收款方 星巴克"
        assertTrue(gate.looksLikeResultImage(text, pkg, listOf(
            com.harvey.shiji.parse.ScreenGate.ImageLine("支付成功", 540, 500),
            com.harvey.shiji.parse.ScreenGate.ImageLine("¥66.00", 540, 700)
        ), 1080, 2400))
        assertTrue(!gate.looksLikeResultImage(text, pkg, listOf(
            com.harvey.shiji.parse.ScreenGate.ImageLine("支付成功", 160, 1500),
            com.harvey.shiji.parse.ScreenGate.ImageLine("¥66.00", 170, 1700)
        ), 1080, 2400))
        assertTrue(!gate.looksLikeResultImage(text, pkg, listOf(
            com.harvey.shiji.parse.ScreenGate.ImageLine("支付成功", 540, 500),
            com.harvey.shiji.parse.ScreenGate.ImageLine("¥66.00", 540, 1700)
        ), 1080, 2400))
    }

    @Test
    fun marketingIgnored() {
        assertNull(parse("双11大促 优惠券已到账，最高立减100元"))
        assertNull(parse("【银行】您的验证码是 8231，5分钟内有效"))
        assertNull(parse("在吗"))
    }

    @Test
    fun amountFromBalanceNotPicked() {
        val r = parse("您尾号1234的储蓄卡消费人民币35.00元，余额1,234.56元。", "sms")
        assertEquals(3500L, r?.amountCents)
    }
}
