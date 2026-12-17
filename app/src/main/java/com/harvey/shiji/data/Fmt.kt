package com.harvey.shiji.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Fmt {
    private val zone: ZoneId get() = ZoneId.systemDefault()

    fun money(cents: Long, symbol: Boolean = true, decimals: Boolean = true): String {
        val neg = cents < 0
        val abs = kotlin.math.abs(cents)
        val yuan = abs / 100
        val fen = abs % 100
        val intPart = String.format(Locale.CHINA, "%,d", yuan)
        val body = if (decimals) "$intPart.${String.format(Locale.CHINA, "%02d", fen)}" else intPart
        return (if (neg) "-" else "") + (if (symbol) "¥$body" else body)
    }

    fun sharePercent(part: Long, total: Long): String {
        if (part <= 0L || total <= 0L) return "0%"
        if (part == total) return "100%"
        val pct = part.toDouble() / total * 100.0
        if (pct < 0.1) return "<0.1%"
        if (pct > 99.9) return ">99.9%"
        return String.format(Locale.CHINA, "%.1f", pct).removeSuffix(".0") + "%"
    }

    fun moneyShort(cents: Long): String {
        val yuan = cents / 100.0
        return when {
            kotlin.math.abs(yuan) >= 10000 -> String.format(Locale.CHINA, "%.1f万", yuan / 10000)
            else -> String.format(Locale.CHINA, "%,.0f", yuan)
        }
    }

    fun signed(type: TxType, cents: Long): String = when {
        type.isIncomeSide -> "+" + money(cents)
        type.isExpenseSide -> "-" + money(cents)
        else -> money(cents)
    }

    fun ldt(ts: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(ts), zone)
    fun date(ts: Long): LocalDate = Instant.ofEpochMilli(ts).atZone(zone).toLocalDate()

    fun toMillis(d: LocalDate): Long = d.atStartOfDay(zone).toInstant().toEpochMilli()

    fun monthLabel(ts: Long): String = "${date(ts).year} 年 ${date(ts).monthValue} 月"
    fun monthShort(ts: Long): String = "${date(ts).monthValue} 月"
    fun monthKey(ts: Long): String =
        "${date(ts).year}-${String.format(Locale.CHINA, "%02d", date(ts).monthValue)}"

    fun time(ts: Long): String = ldt(ts).format(DateTimeFormatter.ofPattern("HH:mm"))

    fun dayTitle(ts: Long): String {
        val d = date(ts)
        val today = LocalDate.now()
        return when (d) {
            today -> "今天"
            today.minusDays(1) -> "昨天"
            today.minusDays(2) -> "前天"
            else -> "${d.monthValue} 月 ${d.dayOfMonth} 日"
        }
    }

    fun weekday(ts: Long): String {
        val w = date(ts).dayOfWeek.value
        return listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")[w - 1]
    }

    fun fullDate(ts: Long): String {
        val d = date(ts)
        return "${d.year}/${d.monthValue}/${d.dayOfMonth} ${time(ts)}"
    }

    fun hour(ts: Long): Int = ldt(ts).hour
    fun minute(ts: Long): Int = ldt(ts).minute

    /** 当月区间 [start, endExclusive) */
    fun monthRange(anyTs: Long): Pair<Long, Long> {
        val d = date(anyTs)
        val start = d.withDayOfMonth(1)
        val end = start.plusMonths(1)
        return toMillis(start) to toMillis(end)
    }

    fun todayRange(): Pair<Long, Long> {
        val start = LocalDate.now()
        return toMillis(start) to toMillis(start.plusDays(1))
    }

    fun addMonths(ts: Long, delta: Long): Long {
        val d = date(ts).withDayOfMonth(1).plusMonths(delta)
        return toMillis(d)
    }

    fun relativeDays(ts: Long): Long {
        val a = date(ts)
        val b = LocalDate.now()
        return java.time.temporal.ChronoUnit.DAYS.between(b, a)
    }
}
