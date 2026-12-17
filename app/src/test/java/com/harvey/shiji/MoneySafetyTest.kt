package com.harvey.shiji

import com.harvey.shiji.data.Account
import com.harvey.shiji.data.AccType
import com.harvey.shiji.data.CatKind
import com.harvey.shiji.data.Fmt
import com.harvey.shiji.data.Renewals
import com.harvey.shiji.data.Txn
import com.harvey.shiji.data.TxType
import com.harvey.shiji.parse.TxParser
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class MoneySafetyTest {
    private fun stamp(s: String) = LocalDateTime.parse(s).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val now = stamp("2026-01-01T00:01:05")
    private fun parse(text: String) = TxParser.parse(text, "sms", now)

    @Test fun excludeBalanceLimitAndFeesBeforeAndAfterThePayment() {
        assertEquals(2819L, parse("账户余额1,880.99元，消费28.19元，手续费0.20元")?.amountCents)
        assertEquals(3819L, parse("可用额度人民币5,880.99元，您在星巴克消费38.19元")?.amountCents)
        assertNull(parse("微信支付凭证，当前余额12,000.50元"))
        assertNull(parse("消费通知，信用卡可用额度 ¥1999.00"))
        val sms = parse("【模拟银行】账户余额3,288.00元，储蓄卡在瑞幸咖啡消费人民币32.17元，手续费0.20元。")
        assertEquals(3217L, sms?.amountCents)
        assertEquals("瑞幸咖啡", sms?.merchant)
        assertEquals("drink", sms?.categoryKey)
    }

    @Test fun actualPaymentTakesPrecedenceOverOrderPrice() {
        assertEquals(3050L, parse("支付宝付款成功，订单金额45.50元 优惠15元 实际支付￥30.50")?.amountCents)
        assertEquals(2799L, parse("微信支付 订单金额45元 实付金额 ２７．９９元")?.amountCents)
        assertNull(parse("支付成功 订单金额45元 实际支付￥0.00"))
        assertNull(parse("支付成功，原价36.00元，已优惠6.00元"))
    }

    @Test fun conflictingAmountsAndMalformedNumbersAreRejected() {
        listOf("支付成功 ¥17.01 ¥28.99", "支付成功 33.333元", "支付成功 ¥1,23.80",
            "微信支付 ¥10,000,000.01", "支付成功 1.2.3元", "微信支付 2026-01-01 14:55", "收款成功 3笔").forEach {
            assertNull(it, parse(it))
        }
        assertEquals(5082L, parse("支付成功 50.82元，支付成功 50.82元")?.amountCents)
    }

    @Test fun remindersDoNotCountAsSettlement() {
        listOf("微信支付，请支付19.90元","退款33.00元尚未到账","还款提醒 本期应还人民币150.00元",
            "消费失败 71.01元，余额10.00元", "消费被拒绝 81.22元", "消费已撤销 52.20元", "支付中 50元", "转账 120.00元 预计明日到账", "支付 60元 余额不足", "您的短信口令000000，扣款100元")
            .forEach { assertNull(it, parse(it)) }
        assertEquals(TxType.EXPENSE, parse("信用卡消费已入账 ¥68.00，额度1,800.00元")?.type)
    }

    @Test fun transactionTimeUsesArrivalYearAndHandlesNewYear() {
        assertEquals(stamp("2025-12-31T23:59:12"), parse("12月31日23:59:12 消费28.66元")?.ts)
        assertEquals(stamp("2025-12-31T23:59:00"), parse("2025-12-31 23:59 消费28.66元")?.ts)
        assertEquals(now, parse("2018-12-31 23:59 消费28.66元")?.ts)
        assertEquals(now, parse("02月31日19:11 消费28.66元")?.ts)
        assertEquals(now, parse("01月01日00:03 消费28.66元")?.ts)
    }

    @Test fun transfersAndRepaymentsRequireTwoValidAccounts() {
        for (type in listOf(TxType.REPAYMENT, TxType.TRANSFER)) {
            val t = Txn(type = type, accountId = 1)
            assertTrue(t.missingTransferAccount)
            assertTrue(t.copy(toAccountId = 0).missingTransferAccount)
            assertTrue(t.copy(toAccountId = 1).missingTransferAccount)
            assertTrue(t.copy(accountId = 0, toAccountId = 2).missingTransferAccount)
            assertFalse(t.copy(toAccountId = 2).missingTransferAccount)
        }
        assertFalse(Txn(type = TxType.EXPENSE, accountId = 1).missingTransferAccount)
    }

    @Test fun ownTransfersAreNotSpending() {
        assertEquals(TxType.TRANSFER, parse("微信零钱提现到银行卡成功 88.80元")?.type)
        assertEquals(TxType.TRANSFER, parse("账户之间转账成功 58.39元")?.type)
        assertEquals(TxType.EXPENSE, parse("转账给张三 已转入对方银行卡 78.20元")?.type)
        assertNull(parse("快速充值到账户 20.00元"))
    }

    @Test fun feeIsNotASubscription() {
        assertFalse(Renewals.matches("消费人民币32.17元，手续费0.20元。"))
        assertFalse(Renewals.matches("会员折扣 5.00元"))
        assertTrue(Renewals.matches("影音会员自动续费"))
        assertTrue(Renewals.matches("连续包月扣款"))
    }

    @Test fun pendingAndArchivedEntriesNeverInflateDayTotals() {
        val entries = listOf(
            Txn(amountCents = 716), Txn(amountCents = 3456),
            Txn(amountCents = 1890, status = Txn.STATUS_PENDING),
            Txn(amountCents = 108, status = Txn.STATUS_DELETED),
            Txn(amountCents = 101, status = Txn.STATUS_IGNORED),
            Txn(type = TxType.INCOME, amountCents = 158850),
            Txn(type = TxType.REFUND, amountCents = 350),
            Txn(type = TxType.REPAYMENT, amountCents = 8020),
            Txn(type = TxType.TRANSFER, amountCents = 8884)
        )
        assertEquals(4172L, entries.filter { it.countsToward(CatKind.EXPENSE) }.sumOf { it.amountCents })
        assertEquals(159200L, entries.filter { it.countsToward(CatKind.INCOME) }.sumOf { it.amountCents })
        assertFalse(Txn(type = TxType.REFUND, status = Txn.STATUS_PENDING).countsToward(CatKind.INCOME))
        assertTrue(Txn(type = TxType.RED_PACKET_IN).countsToward(CatKind.INCOME))
        assertTrue(Txn(type = TxType.RED_PACKET_OUT).countsToward(CatKind.EXPENSE))
    }

    @Test fun movementsIdentifyBothAccountsAndPurpose() {
        val names = listOf(Account(1, "储蓄卡", AccType.DEBIT), Account(2, "信用卡", AccType.CREDIT))
            .associateBy { it.id }
        val t = Txn(type = TxType.REPAYMENT, accountId = 1, toAccountId = 2)
        assertEquals("信用卡还款", t.movementLabel)
        assertEquals("储蓄卡 → 信用卡", t.accountLabel(names))
        assertEquals("账户互转", t.copy(type = TxType.TRANSFER).movementLabel)
        assertEquals("储蓄卡", t.copy(type = TxType.EXPENSE).accountLabel(names))
        assertEquals("储蓄卡", t.copy(toAccountId = null).accountLabel(names))
    }

    @Test fun nonZeroSharesDoNotDisplayAsZero() {
        assertEquals("0.2%", Fmt.sharePercent(350,159200))
        assertEquals("99.8%", Fmt.sharePercent(158850,159200))
        assertEquals("<0.1%", Fmt.sharePercent(1,1000000))
        assertEquals(">99.9%", Fmt.sharePercent(999999,1000000))
        assertEquals("100%", Fmt.sharePercent(10,10))
        assertEquals("0%", Fmt.sharePercent(0,0))
    }

    @Test fun recurringChargesFollowCalendarMonthsQuartersAndYears() {
        val t = Txn(ts = stamp("2024-01-31T19:11:00"), amountCents = 2300, merchant = "会员", accountId = 88,
            rawText = "会员连续包月自动续费")
        val next = requireNotNull(Renewals.next(t))
        assertEquals(stamp("2024-02-29T19:11:00"), next.nextTs)
        assertEquals(29, next.cycleDays)
        assertEquals(88L, next.accountId)
        assertEquals(stamp("2024-04-30T19:11:00"), Renewals.next(t.copy(rawText = "会员连续包季"))?.nextTs)
        assertEquals(stamp("2025-01-31T19:11:00"), Renewals.next(t.copy(rawText = "会员连续包年"))?.nextTs)
    }

    @Test fun unconfirmedOrUnrelatedPaymentsCannotCreateSubscriptions() {
        val t = Txn(amountCents = 2999, merchant = "示例", rawText = "已自动续费")
        assertNull(Renewals.next(t.copy(status = Txn.STATUS_PENDING)))
        assertNull(Renewals.next(t.copy(status = Txn.STATUS_DELETED)))
        assertNull(Renewals.next(t.copy(type = TxType.REFUND)))
        assertNull(Renewals.next(t.copy(merchant = "")))
        assertNull(Renewals.next(t.copy(rawText = "手续费0.2元")))
    }
}
