package com.harvey.shiji.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.harvey.shiji.data.CatAgg
import com.harvey.shiji.data.CatKind
import com.harvey.shiji.data.Cats
import com.harvey.shiji.data.Channel
import com.harvey.shiji.data.ChannelAgg
import com.harvey.shiji.data.DayAgg
import com.harvey.shiji.data.Fmt
import com.harvey.shiji.data.Repo
import com.harvey.shiji.data.Source
import com.harvey.shiji.data.Store
import com.harvey.shiji.ui.AmountText
import com.harvey.shiji.ui.CatBadge
import com.harvey.shiji.ui.ChannelChip
import com.harvey.shiji.ui.DailyBarChart
import com.harvey.shiji.ui.DonutChart
import com.harvey.shiji.ui.EmptyBox
import com.harvey.shiji.ui.Muted
import com.harvey.shiji.ui.RatioBar
import com.harvey.shiji.ui.SectionTitle
import com.harvey.shiji.ui.Segmented
import com.harvey.shiji.ui.Shiji
import com.harvey.shiji.ui.SoftCard
import com.harvey.shiji.ui.Tag
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun StatsScreen() {
    val rev = Store.revision
    var monthTs by remember { mutableLongStateOf(Fmt.monthRange(System.currentTimeMillis()).first) }
    var kindIndex by remember { mutableIntStateOf(0) }
    val kind = if (kindIndex == 0) CatKind.EXPENSE else CatKind.INCOME

    val range = remember(monthTs) { Fmt.monthRange(monthTs) }
    val txns = remember(rev, monthTs) { Repo.txns(range.first, range.second) }
    val scoped = remember(txns, kind) { txns.filter { it.countsToward(kind) } }
    val total = scoped.sumOf { it.amountCents }
    val cats = remember(scoped) {
        scoped.groupBy { it.categoryKey }
            .map { (k, list) -> CatAgg(Cats.byKey(k), list.sumOf { it.amountCents }, list.size) }
            .sortedByDescending { it.cents }
    }
    val dayCount = remember(monthTs) { YearMonth.from(Fmt.date(monthTs)).lengthOfMonth() }
    val days = remember(scoped, monthTs, dayCount) {
        val start = Fmt.date(monthTs)
        val map = scoped.groupBy { Fmt.date(it.ts).dayOfMonth }
        (1..dayCount).map { d ->
            DayAgg(Fmt.toMillis(start.plusDays(d - 1L)), map[d]?.sumOf { it.amountCents } ?: 0L)
        }
    }
    val channels = remember(scoped) {
        scoped.groupBy { Channel.of(it.channel) }
            .map { (channel, list) -> ChannelAgg(channel, list.sumOf { it.amountCents }, list.size) }
            .sortedByDescending { it.cents }
    }
    val lastRange = remember(monthTs) {
        val prev = Fmt.addMonths(monthTs, -1)
        Fmt.monthRange(prev)
    }
    val lastTotal = remember(rev, monthTs, kind) {
        if (kind == CatKind.EXPENSE) Repo.expenseCents(lastRange.first, lastRange.second)
        else Repo.incomeCents(lastRange.first, lastRange.second)
    }
    val aiCount = scoped.count { it.aiFilled }
    val autoCount = scoped.count { Source.of(it.source) != Source.MANUAL }
    val isCurrentMonth = LocalDate.now().withDayOfMonth(1) == Fmt.date(monthTs)
    val peak = days.maxByOrNull { it.cents }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("统计", style = MaterialTheme.typography.headlineLarge, color = Shiji.colors.ink)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "分类构成、趋势与渠道分布",
                        style = MaterialTheme.typography.bodySmall,
                        color = Shiji.colors.ink3
                    )
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MonthChevron(Icons.Filled.KeyboardArrowLeft) { monthTs = Fmt.addMonths(monthTs, -1) }
                Text(
                    Fmt.monthLabel(monthTs),
                    style = MaterialTheme.typography.titleLarge,
                    color = Shiji.colors.ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                MonthChevron(Icons.Filled.KeyboardArrowRight, enabled = !isCurrentMonth) {
                    if (!isCurrentMonth) monthTs = Fmt.addMonths(monthTs, 1)
                }
            }
        }

        item {
            Segmented(
                options = listOf("支出", "收入"),
                selectedIndex = kindIndex,
                onSelect = { kindIndex = it }
            )
        }

        item {
            SoftCard(padding = 18.dp) {
                if (cats.isEmpty()) {
                    EmptyBox("本月没有${if (kindIndex == 0) "支出" else "收入"}", "先记一笔，统计会自动生成")
                } else {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        DonutChart(
                            slices = cats.map { Color(it.cat.color) to it.cents.toFloat() },
                            strokeWidth = 20.dp
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Muted("总${if (kindIndex == 0) "支出" else "收入"}")
                                Spacer(Modifier.height(3.dp))
                                AmountText(
                                    total,
                                    style = MaterialTheme.typography.headlineLarge.copy(fontSize = 27.sp),
                                    color = Shiji.colors.ink
                                )
                                Spacer(Modifier.height(2.dp))
                                Muted("${scoped.size} 笔")
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    cats.take(4).forEach { agg ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.size(8.dp).clip(RoundedCornerShape(4.dp))
                                    .background(Color(agg.cat.color))
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                agg.cat.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Shiji.colors.ink2,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                Fmt.sharePercent(agg.cents, total),
                                style = MaterialTheme.typography.labelSmall,
                                color = Shiji.colors.ink3
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                Fmt.money(agg.cents),
                                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                color = Shiji.colors.ink
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Tag("自动识别 $autoCount 笔", Shiji.colors.brand)
                        if (aiCount > 0) Tag("AI 补全 $aiCount 笔", Shiji.colors.gold)
                    }
                }
            }
        }

        item {
            SoftCard {
                SectionTitle("每日趋势")
                Spacer(Modifier.height(12.dp))
                DailyBarChart(
                    days = days,
                    monthStart = range.first,
                    dayCount = dayCount,
                    highlightDay = if (isCurrentMonth) LocalDate.now().dayOfMonth else -1
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf(1, 8, 15, 22, 29).filter { it <= dayCount }.forEach {
                        Text(
                            "$it",
                            style = MaterialTheme.typography.labelSmall,
                            color = Shiji.colors.ink3
                        )
                    }
                }
                if (peak != null && peak.cents > 0) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "最高单日 ${Fmt.date(peak.dayStart).dayOfMonth} 日",
                            style = MaterialTheme.typography.bodySmall,
                            color = Shiji.colors.ink2
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            Fmt.money(peak.cents),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = Shiji.colors.ink
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "日均 ${Fmt.money(total / dayCount.coerceAtLeast(1))}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Shiji.colors.ink3
                        )
                    }
                }
            }
        }

        item {
            SoftCard {
                SectionTitle("分类排行")
                Spacer(Modifier.height(12.dp))
                if (cats.isEmpty()) {
                    Muted("暂无数据")
                } else {
                    cats.forEach { agg ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CatBadge(agg.cat, size = 34.dp, radius = 11.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        agg.cat.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Shiji.colors.ink
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "${agg.count} 笔",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Shiji.colors.ink3
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        Fmt.money(agg.cents),
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontFeatureSettings = "tnum",
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = Shiji.colors.ink
                                    )
                                }
                                Spacer(Modifier.height(5.dp))
                                RatioBar(
                                    ratio = agg.cents.toFloat() / total.coerceAtLeast(1),
                                    color = Color(agg.cat.color)
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            SoftCard {
                SectionTitle("渠道分布")
                Spacer(Modifier.height(4.dp))
                Muted(if (kind == CatKind.EXPENSE) "按渠道统计本月支出" else "按渠道统计本月收入")
                Spacer(Modifier.height(12.dp))
                if (channels.isEmpty()) {
                    Muted("暂无数据")
                } else {
                    val sum = channels.sumOf { it.cents }.coerceAtLeast(1)
                    channels.forEach { c ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ChannelChip(c.channel)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                RatioBar(
                                    ratio = c.cents.toFloat() / sum,
                                    color = Color(c.channel.color)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                Fmt.money(c.cents),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFeatureSettings = "tnum",
                                    fontWeight = FontWeight.Medium
                                ),
                                color = Shiji.colors.ink,
                                modifier = Modifier.width(76.dp),
                                textAlign = TextAlign.End
                            )
                        }
                    }
                }
            }
        }

        item {
            val diff = total - lastTotal
            val pct = if (lastTotal > 0) (diff * 100.0 / lastTotal) else 0.0
            SoftCard(color = Shiji.colors.surfaceAlt) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "较上月",
                            style = MaterialTheme.typography.labelLarge,
                            color = Shiji.colors.ink2
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (lastTotal == 0L) "上月无记录"
                            else (if (diff >= 0) "增加 " else "减少 ") + Fmt.money(kotlin.math.abs(diff)) +
                                " · " + String.format("%.1f", kotlin.math.abs(pct)) + "%",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (diff == 0L) Shiji.colors.ink else if (diff > 0) Shiji.colors.income else Shiji.colors.brand
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Muted("上月${if (kindIndex == 0) "支出" else "收入"}")
                        Spacer(Modifier.height(3.dp))
                        Text(
                            Fmt.money(lastTotal),
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            color = Shiji.colors.ink2
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthChevron(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon, null,
            tint = if (enabled) Shiji.colors.ink2 else Shiji.colors.line,
            modifier = Modifier.size(22.dp)
        )
    }
}
