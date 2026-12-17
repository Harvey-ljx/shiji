package com.harvey.shiji

import com.harvey.shiji.capture.CapturePipeline
import com.harvey.shiji.data.Channel
import com.harvey.shiji.data.Txn
import com.harvey.shiji.data.TxType
import com.harvey.shiji.parse.ScreenGate
import com.harvey.shiji.parse.ScreenGate.ImageLine
import com.harvey.shiji.parse.TxParser
import org.junit.Assert.*
import org.junit.Test

/** 模拟无障碍节点 / 本机识字行。所有坐标和文案均为合成数据。 */
class ScreenResultTest {
    private val wx = "com.tencent.mm"
    private val ali = "com.eg.android.AlipayGphone"
    private val time = 1_797_300_000_000L
    private fun line(text: String, y: Int, x: Int = 540) = ImageLine(text, x, y)
    private fun read(vararg lines: ImageLine, pkg: String = wx) = ScreenGate.findResult(
        lines.joinToString("\n") { it.text }, pkg, lines.toList(), 1080, 2400
    )
    private fun hit(title: String, amount: String, pkg: String = wx) =
        read(line(title, 500), line(amount, 720), pkg = pkg)
    private fun parse(hit: ScreenGate.Match, pkg: String = wx) = TxParser.parseScreen(hit, pkg, time)

    @Test fun symbolAndYuanAreEquivalent() {
        for (s in listOf("¥27.50", "27.50元", "￥ 27.50", "￥２７．５０", "27.50 元", "CNY 27.5", "RMB 27.50", "人民币27.50")) {
            val result = hit("支付成功", s)!!
            assertEquals(s, 2750L, parse(result).amountCents)
            assertFalse(s, result.needsReview)
        }
    }

    @Test fun noLayoutNoMatch() {
        assertNull(ScreenGate.findResult("支付成功 ¥27.50", wx, emptyList(), 1080, 2400))
        assertNull(ScreenGate.findResult("支付成功 ¥27.50", wx, listOf(line("支付成功", 500)), 0, 2400))
        assertNull(read(line("支付成功", 60), line("¥27.50", 310)))
        assertNull(read(line("支付成功", 620), line("¥27.50", 430)))
        assertNull(read(line("支付成功", 610), line("¥27.50", 1700)))
        assertNull(read(line("支付成功", 610), line("¥27.50", 700, 90)))
    }

    @Test fun onlyRetryBlankOrIncompleteResults() {
        for (s in listOf("", "微信", "支 付 成 功", "已完成 支付成功 查看商户详情", "支付结果")) {
            assertTrue(s, ScreenGate.mayNeedOcr(s, wx))
        }
        for (s in listOf("待支付", "确认付款", "聊天", "支付失败", "商品 ¥20", "聊天记录 支付成功 ¥27.50", "输入支付密码")) {
            assertFalse(s, ScreenGate.mayNeedOcr(s, wx))
        }
        assertFalse(ScreenGate.mayNeedOcr("", "my.bank.wallet"))
        assertFalse(ScreenGate.mayNeedOcr("", "com.tencent.mm.copy"))
    }

    @Test fun currencySplitIntoNeighboringBoxes() {
        val result = read(line("支 付 成 功", 500), line("￥", 718, 380), line("27.50", 725))!!
        assertEquals(2750L, result.amountCents)
        assertFalse(result.needsReview)
        assertFalse(read(line("|支付成功", 500), line("27.50", 722), line("元", 720, 760))!!.needsReview)
    }

    @Test fun bareNumbersRequireReviewAndExactScale() {
        assertTrue(hit("支付成功", "27.50")!!.needsReview)
        for (s in listOf("27", "2750", "零", "27.5", "0.00", "12:30", "20261215", "17.888", "3G", "27.50积分")) {
            assertNull(s, hit("支付成功", s))
        }
        assertNull(read(line("支付成功", 500), line("27.50", 905)))
    }

    @Test fun malformedAmountsAreNeverPartiallyParsed() {
        for (s in listOf("¥27.501", "￥0.00", "¥27 50", "¥1,23.40", "¥12,34", "¥10,000,000.01", "¥1O.00", "¥NaN", "¥-5.00", "¥12.0.0", "¥12.00 ¥5.00")) {
            assertNull(s, hit("支付成功", s))
        }
        assertEquals(123456L, hit("支付成功", "¥1,234.56")?.amountCents)
        assertEquals(1L, hit("支付成功", "0.01元")?.amountCents)
    }

    @Test fun amountSelectedByLayoutSurvivesParsing() {
        val result = read(
            line("原价 ¥49.90", 565), line("账户余额 ¥8300.00", 1490), line("支付成功", 530),
            line("¥32.80", 705), line("优惠券 17.10元", 840), line("收款方 星巴克", 940),
            line("某会员自动续费", 1800), line("12:53", 42), line("其他通知内容", 1650), pkg = ali
        )!!
        val parsed = parse(result, ali)
        assertEquals(3280L, parsed.amountCents)
        assertEquals(TxType.EXPENSE, parsed.type)
        assertEquals(Channel.ALIPAY, parsed.channel)
        assertEquals("drink", parsed.categoryKey)
        assertEquals("星巴克", parsed.merchant)
        assertEquals(time, parsed.ts)
        assertEquals("支付成功\n¥32.80\n收款方 星巴克", result.evidence)
    }

    @Test fun actualAmountOutranksOtherCurrencyRows() {
        val result = read(line("交易成功", 400), line("¥89.00", 550), line("实付金额：60.70元", 680))!!
        assertEquals(6070L, parse(result).amountCents)
        assertEquals(TxType.EXPENSE, parse(result).type)
        assertNull(read(line("支付成功", 400), line("¥89.00", 550), line("¥60.70", 680)))
        assertNull(read(line("支付成功", 400), line("实付金额：60.70元", 550), line("支付金额 64.00元", 680)))
        assertNull(read(line("支付成功", 400), line("优惠", 549, 340), line("¥12.00", 550, 670)))
    }

    @Test fun secondAmountJustBeyondThePrimaryAreaIsStillAConflict() {
        assertNull(read(line("支付成功", 640), line("¥55.00", 903), line("¥65.00", 1245)))
        assertNull(read(line("支付成功", 640), line("¥65.00", 1245)))
        assertNull(read(line("支付成功", 640), line("55.00", 903), line("¥65.00", 1110)))
        assertEquals(5500L, read(line("支付成功", 640), line("¥55.00", 903), line("原价 ¥65.00", 1245))?.amountCents)
    }

    @Test fun rejectMisleadingPagesAndConflictingStatuses() {
        for (title in listOf("订单待支付", "转账已提交", "订单已完成", "红包已被领取", "收款方", "交易处理中",
            "待确认收款", "支付成功后返券", "未支付成功", "刚才支付成功了吗", "转发：支付成功", "支付失败", "支付截图")) {
            assertNull(title, hit(title, "¥27.50"))
        }
        for (other in listOf("按住说话", "聊天记录", "历史账单", "支付失败", "确认付款", "退款处理中", "转账成功", "输入支付密码")) {
            assertNull(other, read(line(other, 1300), line("支付成功", 500), line("¥27.50", 820)))
        }
        assertNull(hit("支付成功", "优惠券 27.50元"))
    }

    @Test fun recognizeTransfersReceiptsPacketsAndRefunds() {
        assertEquals(TxType.EXPENSE, parse(hit("转账成功", "¥28.00")!!).type)
        assertEquals(TxType.INCOME, parse(hit("收款成功", "¥28.00")!!).type)
        assertEquals(TxType.INCOME, parse(hit("微信转账 已收款", "¥30.00")!!).type)
        assertEquals(TxType.RED_PACKET_IN, parse(read(line("微信红包", 240),
            line("8.88元", 530), line("已存入零钱", 690))!!).type)
        assertEquals(TxType.RED_PACKET_OUT, parse(hit("红包已发出", "¥8.88")!!).type)
        assertEquals(TxType.REFUND, parse(hit("退款到账", "¥33.50")!!).type)
        assertEquals(TxType.REPAYMENT, parse(hit("信用卡还款成功", "¥55.66", ali)!!, ali).type)
    }

    @Test fun matchAllSupportedGroupsWithoutPackageGuessing() {
        val cases = mapOf(
            wx to Channel.WECHAT, ali to Channel.ALIPAY, "com.unionpay" to Channel.UNIONPAY,
            "com.sdu.didi.psnger" to Channel.DIDI, "com.jingdong.app.mall" to Channel.JD,
            "com.taobao.taobao" to Channel.TAOBAO, "com.sankuai.meituan" to Channel.MEITUAN,
            "com.xunmeng.pinduoduo" to Channel.PDD, "com.ss.android.ugc.aweme" to Channel.DOUYIN,
            "cmb.pb" to Channel.BANK, "com.chinamworld.main" to Channel.BANK
        )
        for ((pkg, channel) in cases) {
            val result = hit("付款成功", "¥44.90", pkg)!!
            assertEquals(pkg, channel, parse(result, pkg).channel)
            assertNull(pkg, hit("确认付款", "¥44.90", pkg))
        }
        assertNull(hit("支付成功", "¥44.90", "com.unknown.bank"))
        assertNull(hit("转账成功", "¥44.90", "com.taobao.taobao"))
    }

    @Test fun recheckCannotChangeTheAmountOrDirection() {
        val first = hit("支付成功", "36.70")!!
        assertTrue(ScreenGate.verifyUnit(first, null)!!.needsReview)
        assertFalse(ScreenGate.verifyUnit(first, hit("支付成功", "¥36.70"))!!.needsReview)
        assertNull(ScreenGate.verifyUnit(first, hit("支付成功", "¥86.70")))
        assertNull(ScreenGate.verifyUnit(first, hit("退款成功", "¥36.70")))
    }

    @Test fun differentWalletsAreNotDuplicates() {
        val outgoing = parse(hit("支付成功", "¥23.40", ali)!!, ali)
        val prior = Txn(type = TxType.EXPENSE, amountCents = 2340, accountId = 1, ts = time - 252_000,
            source = "SCREEN", channel = Channel.WECHAT.name)
        assertFalse(CapturePipeline.isDuplicate(prior, outgoing))
        assertFalse(CapturePipeline.isDuplicate(prior.copy(ts = time), outgoing))
        assertTrue(CapturePipeline.isDuplicate(prior.copy(ts = time, channel = Channel.JD.name), outgoing))
        assertTrue(CapturePipeline.isDuplicate(prior.copy(ts = time, source = "SMS", channel = Channel.BANK.name), outgoing))
    }

    @Test fun notificationAndSmsNoise() {
        for (s in listOf("您正在支付金额88.00元 验证码123456", "支付成功 ¥22.00 动态码234",
            "退款处理中 45元", "订单待支付 ¥33.00", "支付失败 ¥90.00", "将于12月15日扣款20元")) {
            assertNull(s, TxParser.parse(s, wx, time))
        }
    }

    @Test fun equalAmountOppositeDirectionIsNotDuplicate() {
        val past = Txn(type = TxType.EXPENSE, amountCents = 2750, categoryKey = "drink",
            accountId = 1, ts = time, channel = Channel.WECHAT.name, merchant = "星巴克")
        val outgoing = parse(hit("支付成功", "¥27.50")!!)
        assertTrue(CapturePipeline.isDuplicate(past, outgoing))
        assertFalse(CapturePipeline.isDuplicate(past, outgoing.copy(type = TxType.INCOME)))
        assertFalse(CapturePipeline.isDuplicate(past, outgoing.copy(type = TxType.REFUND)))
        assertFalse(CapturePipeline.isDuplicate(past, outgoing.copy(merchant = "美团外卖")))
        assertFalse(CapturePipeline.isDuplicate(past, outgoing.copy(ts = time + 21_000L)))
    }

    @Test fun doNotDropIndependentTransactionsWithSameValue() {
        val out = parse(hit("支付成功", "¥88.00")!!).copy(merchant = "星巴克")
        val previous = Txn(amountCents = 8800, merchant = "星巴克", ts = time,
            source = "SMS", channel = Channel.BANK.name)
        assertTrue(CapturePipeline.isDuplicate(previous.copy(ts = time - 65_000), out))
        assertFalse(CapturePipeline.isDuplicate(previous.copy(ts = time - 91_000), out))
        assertFalse(CapturePipeline.isDuplicate(previous.copy(merchant = "瑞幸咖啡"), out))
        assertFalse(CapturePipeline.isDuplicate(previous.copy(type = TxType.REPAYMENT), out))
        assertFalse(CapturePipeline.isDuplicate(previous.copy(type = TxType.TRANSFER), out))
        assertFalse(CapturePipeline.isDuplicate(previous.copy(source = "MANUAL"), out))
        assertFalse(CapturePipeline.isDuplicate(previous.copy(amountCents = 8801), out))
    }

    private fun inspect(vararg lines: ImageLine) = ScreenGate.inspectResult(
        lines.joinToString("\n") { it.text }, wx, lines.toList(), 1080, 2400
    )

    @Test fun conflictDoesNotBecomeAnOcrRetry() {
        val status = line("支付成功", 640)
        val first = line("¥55.00", 903)
        for (other in listOf("¥65.00", "65.00", "65.00元", "￥６５．００")) {
            val result = inspect(status, first, line(other, 1245))
            assertTrue(other, result.conflict)
            assertNull(other, result.hit)
        }
        assertTrue(inspect(line("支付成功 ¥55.00 ¥65.00", 640)).conflict)
        assertTrue(inspect(status, line("支付金额 9.00元", 700), line("实付 8.00元", 890)).conflict)
    }

    @Test fun incompleteFramesAndAmountsWithLabelsStayUsable() {
        val status = line("支付成功", 640)
        val first = line("¥55.00", 903)
        assertFalse(inspect(status).conflict)
        assertNull(inspect(status).hit)
        assertNull(inspect(status, line("65.00", 1245)).hit)
        assertEquals(5500L, inspect(status, first, line("原价 ¥65.00", 1245)).hit?.amountCents)
        assertEquals(5500L, inspect(status, first, line("55.00", 1245)).hit?.amountCents)
        assertEquals(5500L, inspect(status, first, line("优惠 10.00元", 1020)).hit?.amountCents)
    }

    @Test fun clearFirstPassStillHasToAgreeWithSecondPass() {
        val primary = hit("支付成功", "¥55.00")!!
        assertNull(ScreenGate.verifyUnit(primary, hit("支付成功", "¥65.00")))
        assertNull(ScreenGate.verifyUnit(primary, hit("退款成功", "¥55.00")))
        assertEquals(primary, ScreenGate.verifyUnit(primary, hit("支付成功", "55.00")))
        assertEquals(primary, ScreenGate.verifyUnit(primary, null))
    }
}
