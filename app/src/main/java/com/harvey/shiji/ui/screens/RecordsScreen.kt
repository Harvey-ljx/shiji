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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.harvey.shiji.data.CatKind
import com.harvey.shiji.data.Fmt
import com.harvey.shiji.data.Repo
import com.harvey.shiji.data.Store
import com.harvey.shiji.data.Txn
import com.harvey.shiji.data.TxType
import com.harvey.shiji.ui.CircleIconButton
import com.harvey.shiji.ui.DividerLine
import com.harvey.shiji.ui.EmptyBox
import com.harvey.shiji.ui.FilterPill
import com.harvey.shiji.ui.Muted
import com.harvey.shiji.ui.SoftCard
import com.harvey.shiji.ui.Shiji
import com.harvey.shiji.ui.TxnRow
import java.time.LocalDate

@Composable
fun RecordsScreen(
    onEdit: (Long) -> Unit,
    onOpenSettings: () -> Unit
) {
    val rev = Store.revision
    var monthTs by remember { mutableLongStateOf(Fmt.monthRange(System.currentTimeMillis()).first) }
    var filter by remember { mutableIntStateOf(0) }
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    val range = remember(monthTs) { Fmt.monthRange(monthTs) }
    val typeFilter = when (filter) {
        1 -> TxType.EXPENSE
        2 -> TxType.INCOME
        3 -> TxType.TRANSFER
        else -> null
    }
    val list = remember(rev, monthTs, filter, query) {
        Repo.txns(range.first, range.second, typeFilter, query, includePending = filter == 0)
    }
    val expense = remember(rev, monthTs) { Repo.expenseCents(range.first, range.second) }
    val income = remember(rev, monthTs) { Repo.incomeCents(range.first, range.second) }
    val accounts = remember(rev) { Repo.accounts().associateBy { it.id } }
    val grouped = remember(list) {
        list.groupBy { Fmt.date(it.ts) }.toList().sortedByDescending { it.first }
    }
    val isCurrentMonth = LocalDate.now().withDayOfMonth(1) == Fmt.date(monthTs)

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 12.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "明细",
                style = MaterialTheme.typography.headlineLarge,
                color = Shiji.colors.ink,
                modifier = Modifier.weight(1f)
            )
            CircleIconButton(
                if (searchOpen) Icons.Filled.Close else Icons.Filled.Search,
                onClick = {
                    searchOpen = !searchOpen
                    if (!searchOpen) query = ""
                }
            )
            Spacer(Modifier.width(8.dp))
            CircleIconButton(Icons.Filled.Settings, onOpenSettings)
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ChevronButton(Icons.Filled.KeyboardArrowLeft) {
                monthTs = Fmt.addMonths(monthTs, -1)
            }
            Text(
                Fmt.monthLabel(monthTs),
                style = MaterialTheme.typography.titleLarge,
                color = Shiji.colors.ink,
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            ChevronButton(Icons.Filled.KeyboardArrowRight, enabled = !isCurrentMonth) {
                if (!isCurrentMonth) monthTs = Fmt.addMonths(monthTs, 1)
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MonthStat("支出", Fmt.money(expense), Shiji.colors.ink, Modifier.weight(1f))
            MonthStat("收入", Fmt.money(income), Shiji.colors.income, Modifier.weight(1f))
            MonthStat("结余", Fmt.money(income - expense), Shiji.colors.brand, Modifier.weight(1f))
        }

        if (searchOpen) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Shiji.colors.surfaceAlt)
                    .padding(horizontal = 14.dp, vertical = 11.dp)
            ) {
                if (query.isEmpty()) {
                    Text(
                        "搜索商户、备注或原始账单文本",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Shiji.colors.ink3
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = Shiji.colors.ink),
                    cursorBrush = SolidColor(Shiji.colors.brand),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("全部", "支出", "收入", "转账").forEachIndexed { i, s ->
                FilterPill(s, filter == i) { filter = i }
            }
        }

        if (grouped.isEmpty()) {
            EmptyBox(
                if (query.isNotBlank()) "没有匹配的记录" else "这个月还没有记录",
                if (query.isNotBlank()) "换个关键词，或清空搜索" else "可以点下方的加号记一笔，或切换月份查看其他记录"
            )
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 110.dp)
            ) {
                grouped.forEach { (date, rows) ->
                    item(key = "h-${date}") {
                        DayHeader(date, rows)
                    }
                    items(rows, key = { it.id }) { t ->
                        TxnRow(
                            txn = t,
                            accountLabel = t.accountLabel(accounts),
                            onClick = { onEdit(t.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DayHeader(date: LocalDate, rows: List<Txn>) {
    val expense = rows.filter { it.countsToward(CatKind.EXPENSE) }.sumOf { it.amountCents }
    val income = rows.filter { it.countsToward(CatKind.INCOME) }.sumOf { it.amountCents }
    val ts = Fmt.toMillis(date)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            Fmt.dayTitle(ts),
            style = MaterialTheme.typography.labelLarge,
            color = Shiji.colors.ink2,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.width(6.dp))
        Text(
            Fmt.weekday(ts),
            style = MaterialTheme.typography.labelSmall,
            color = Shiji.colors.ink3
        )
        Spacer(Modifier.weight(1f))
        if (expense != 0L) {
            Text(
                "支出 ${Fmt.money(expense)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = Shiji.colors.ink3
            )
        }
        if (expense != 0L && income != 0L) Spacer(Modifier.width(8.dp))
        if (income != 0L) {
            Text(
                "收入 ${Fmt.money(income)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = Shiji.colors.income
            )
        }
    }
}

@Composable
private fun MonthStat(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Shiji.colors.ink3)
        Spacer(Modifier.height(3.dp))
        Text(
            value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFeatureSettings = "tnum",
                fontSize = 14.sp
            ),
            color = color,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ChevronButton(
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
