package com.harvey.shiji.ui.screens

import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.harvey.shiji.capture.Permissions
import com.harvey.shiji.capture.ScreenAccess
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.harvey.shiji.data.Cats
import com.harvey.shiji.data.Fmt
import com.harvey.shiji.data.Repo
import com.harvey.shiji.data.Settings
import com.harvey.shiji.data.Store
import com.harvey.shiji.data.TxType
import com.harvey.shiji.ui.AmountText
import com.harvey.shiji.ui.CatBadge
import com.harvey.shiji.ui.CircleIconButton
import com.harvey.shiji.ui.DividerLine
import com.harvey.shiji.ui.FilterPill
import com.harvey.shiji.ui.Muted
import com.harvey.shiji.ui.ProgressBar
import com.harvey.shiji.ui.SectionTitle
import com.harvey.shiji.ui.Shiji
import com.harvey.shiji.ui.SoftCard
import com.harvey.shiji.ui.Tag
import com.harvey.shiji.ui.TxnRow
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun HomeScreen(
    onOpenRecords: () -> Unit,
    onOpenInbox: () -> Unit,
    onOpenSettings: () -> Unit,
    onAddWithCat: (String?) -> Unit,
    onEdit: (Long) -> Unit
) {
    val ctx = LocalContext.current
    var hasAccess by remember { mutableStateOf(true) }
    var today by remember { mutableStateOf(LocalDate.now()) }
    LifecycleResumeEffect(ctx, Settings.autoCapture, Settings.screenCapture) {
        today = LocalDate.now()
        hasAccess = Permissions.hasNotificationAccess(ctx) || Permissions.hasSms(ctx) ||
            (Settings.screenCapture && ScreenAccess.isEnabled(ctx))
        onPauseOrDispose { }
    }
    val rev = Store.revision
    val balances = remember(rev) { Repo.balances() }
    val net = balances.sumOf { if (it.isCredit) -it.owedCents else it.balanceCents }
    val month = remember(today) { Fmt.monthRange(System.currentTimeMillis()) }
    val expense = remember(rev, month) { Repo.expenseCents(month.first, month.second) }
    val income = remember(rev, month) { Repo.incomeCents(month.first, month.second) }
    val recent = remember(rev) { Repo.recent(6) }
    val pending = remember(rev) { Repo.pending() }
    val accounts = remember(rev) { Repo.accounts().associateBy { it.id } }
    val todayExpense = remember(rev, today) {
        val r = Fmt.todayRange()
        Repo.expenseCents(r.first, r.second)
    }

    val hour = LocalTime.now().hour
    val greeting = when (hour) {
        in 5..8 -> "早上好"
        in 9..11 -> "上午好"
        in 12..13 -> "中午好"
        in 14..17 -> "下午好"
        in 18..22 -> "晚上好"
        else -> "夜深了"
    }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${today.monthValue} 月 ${today.dayOfMonth} 日 · ${Fmt.weekday(System.currentTimeMillis())}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Shiji.colors.ink3
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        greeting,
                        style = MaterialTheme.typography.headlineLarge,
                        color = Shiji.colors.ink
                    )
                }
                if (pending.isNotEmpty()) {
                    Box {
                        CircleIconButton(Icons.Filled.Notifications, onOpenInbox)
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .size(16.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Shiji.colors.income),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                pending.size.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = Color.White
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                }
                CircleIconButton(Icons.Filled.Settings, onOpenSettings)
            }
        }

        item { HeroCard(net, expense, income, todayExpense) }

        if (Settings.autoCapture && !hasAccess) {
            item {
                SoftCard(color = Shiji.colors.brandSoft, bordered = false, onClick = onOpenSettings, padding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("设置自动记账", style = MaterialTheme.typography.titleMedium, color = Shiji.colors.ink)
                            Spacer(Modifier.height(3.dp))
                            Text("开启通知读取或支付页识别，也可以直接手动记账。",
                                style = MaterialTheme.typography.bodySmall, color = Shiji.colors.ink2)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text("去设置", style = MaterialTheme.typography.labelLarge, color = Shiji.colors.brand)
                    }
                }
            }
        }

        if (pending.isNotEmpty()) {
            item {
                SoftCard(color = Shiji.colors.goldSoft, bordered = false, onClick = onOpenInbox, padding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(Shiji.colors.gold.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("待", style = MaterialTheme.typography.titleMedium, color = Shiji.colors.gold)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${pending.size} 笔记录等待确认",
                                style = MaterialTheme.typography.titleMedium,
                                color = Shiji.colors.ink
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "已识别金额，分类或商户不确定，点按补全",
                                style = MaterialTheme.typography.bodySmall,
                                color = Shiji.colors.ink2
                            )
                        }
                        Text("去确认", style = MaterialTheme.typography.labelLarge, color = Shiji.colors.gold)
                    }
                }
            }
        }

        item {
            Column {
                SectionTitle("快速记一笔", action = "全部类型") { onAddWithCat(null) }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf("food", "transport", "shopping", "drink", "entertain").forEach { key ->
                        val c = Cats.byKey(key)
                        Column(
                            Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { onAddWithCat(key) }
                                .padding(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CatBadge(c, size = 46.dp, radius = 15.dp)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                c.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = Shiji.colors.ink2
                            )
                        }
                    }
                }
            }
        }

        item {
            SoftCard(padding = 0.dp) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    SectionTitle("最近记录", action = "查看全部") { onOpenRecords() }
                }
                if (recent.isEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Muted("还没有记录，点按下方 + 记第一笔")
                    }
                } else {
                    recent.forEachIndexed { i, t ->
                        TxnRow(
                            txn = t,
                            accountLabel = t.accountLabel(accounts),
                            onClick = { onEdit(t.id) }
                        )
                        if (i != recent.lastIndex) DividerLine(inset = 68.dp)
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }

        item { InsightCard(expense, income, month) }

        item {
            Row(
                Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    "拾记 · 在本地完成识别与统计",
                    style = MaterialTheme.typography.labelSmall,
                    color = Shiji.colors.ink3
                )
            }
        }
    }
}

@Composable
private fun HeroCard(net: Long, expense: Long, income: Long, todayExpense: Long) {
    val shape = RoundedCornerShape(26.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(Shiji.colors.brand2, Shiji.colors.brand)))
    ) {
        Canvas(Modifier.fillMaxWidth().height(196.dp)) {
            drawCircle(
                Color.White.copy(alpha = 0.06f),
                radius = size.width * 0.36f,
                center = Offset(size.width * 0.92f, -size.height * 0.12f)
            )
            drawCircle(
                Color.White.copy(alpha = 0.04f),
                radius = size.width * 0.24f,
                center = Offset(size.width * 0.76f, size.height * 0.92f)
            )
        }
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "净资产",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.72f)
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        "${Fmt.monthShort(System.currentTimeMillis())}结余 ${Fmt.money(income - expense)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                Fmt.money(net),
                style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"),
                color = Color.White
            )
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                HeroStat("本月支出", Fmt.money(expense), Modifier.weight(1f))
                Box(Modifier.width(1.dp).height(30.dp).background(Color.White.copy(alpha = 0.18f)))
                Spacer(Modifier.width(16.dp))
                HeroStat("本月收入", Fmt.money(income), Modifier.weight(1f))
                Box(Modifier.width(1.dp).height(30.dp).background(Color.White.copy(alpha = 0.18f)))
                Spacer(Modifier.width(16.dp))
                HeroStat("今日支出", Fmt.money(todayExpense), Modifier.weight(1f))
            }
            if (Settings.monthlyBudgetOn && Settings.budgetCents > 0) {
                Spacer(Modifier.height(16.dp))
                val ratio = expense.toFloat() / Settings.budgetCents
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "预算 ${Fmt.money(Settings.budgetCents)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.7f)
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (expense > Settings.budgetCents) "超出 ${Fmt.money(expense - Settings.budgetCents)}"
                            else "已用 ${(ratio * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (ratio > 0.9f) Color(0xFFFFD9D2) else Color.White.copy(alpha = 0.85f)
                    )
                }
                Spacer(Modifier.height(6.dp))
                ProgressBar(
                    ratio = ratio.coerceIn(0f, 1f),
                    color = if (ratio > 0.9f) Color(0xFFFFB4A4) else Shiji.colors.gold,
                    track = Color.White.copy(alpha = 0.18f),
                    height = 5.dp
                )
            }
        }
    }
}

@Composable
private fun HeroStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.65f)
        )
        Spacer(Modifier.height(3.dp))
        Text(
            value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFeatureSettings = "tnum",
                fontSize = 15.sp
            ),
            color = Color.White
        )
    }
}

@Composable
private fun InsightCard(expense: Long, income: Long, month: Pair<Long, Long>) {
    val rev = Store.revision
    val byCat = remember(rev, month) {
        Repo.byCategory(month.first, month.second, com.harvey.shiji.data.CatKind.EXPENSE)
    }
    val monthCount = remember(rev, month) {
        Repo.countFor(month.first, month.second)
    }
    if (byCat.isEmpty()) return
    val total = byCat.sumOf { it.cents }.coerceAtLeast(1)
    SoftCard {
        SectionTitle("本月花在哪")
        Spacer(Modifier.height(10.dp))
        byCat.take(3).forEach { agg ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(RoundedCornerShape(4.dp))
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
                    Fmt.money(agg.cents),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    color = Shiji.colors.ink
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    Fmt.sharePercent(agg.cents, total),
                    style = MaterialTheme.typography.labelSmall,
                    color = Shiji.colors.ink3
                )
            }
            Spacer(Modifier.height(6.dp))
        }
        Spacer(Modifier.height(2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Tag("共 $monthCount 笔", Shiji.colors.ink2)
            Tag("收入 ${Fmt.moneyShort(income)}", Shiji.colors.brand)
            Tag("支出 ${Fmt.moneyShort(expense)}", Shiji.colors.ink2)
        }
    }
}
