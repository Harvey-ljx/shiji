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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.harvey.shiji.data.AccBalance
import com.harvey.shiji.data.AccType
import com.harvey.shiji.data.Account
import com.harvey.shiji.data.Fmt
import com.harvey.shiji.data.Repo
import com.harvey.shiji.data.Store
import com.harvey.shiji.data.Subscription
import com.harvey.shiji.ui.AmountText
import com.harvey.shiji.ui.FilterPill
import com.harvey.shiji.ui.LedgerField
import com.harvey.shiji.ui.Muted
import com.harvey.shiji.ui.ProgressBar
import com.harvey.shiji.ui.SectionTitle
import com.harvey.shiji.ui.Shiji
import com.harvey.shiji.ui.SoftCard
import com.harvey.shiji.ui.SwitchRow
import com.harvey.shiji.ui.Tag
import kotlin.math.roundToLong

@Composable
fun AssetsScreen(onTransfer: () -> Unit) {
    val rev = Store.revision
    val balances = remember(rev) { Repo.balances() }
    val subs = remember(rev) { Repo.subs() }
    var showAdd by remember { mutableStateOf(false) }

    val assets = balances.filter { !it.isCredit }.sumOf { it.balanceCents }
    val debts = balances.filter { it.isCredit }.sumOf { it.owedCents }
    val net = assets - debts
    val funds = balances.filter { !it.isCredit }
    val credits = balances.filter { it.isCredit }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text("资产", style = MaterialTheme.typography.headlineLarge, color = Shiji.colors.ink)
                Spacer(Modifier.height(2.dp))
                Text(
                    "账户余额、信用额度与自动续费",
                    style = MaterialTheme.typography.bodySmall,
                    color = Shiji.colors.ink3
                )
            }
        }

        item {
            SoftCard(padding = 0.dp, bordered = false) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Shiji.colors.brand, Shiji.colors.brand2.copy(alpha = 0.92f))
                            )
                        )
                        .padding(20.dp)
                ) {
                    Column {
                        Text(
                            "净资产",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                        Spacer(Modifier.height(5.dp))
                        Text(
                            Fmt.money(net),
                            style = MaterialTheme.typography.displayMedium.copy(fontFeatureSettings = "tnum"),
                            color = Color.White
                        )
                        Spacer(Modifier.height(14.dp))
                        Row {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "总资产",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.6f)
                                )
                                Text(
                                    Fmt.money(assets),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFeatureSettings = "tnum", fontSize = 14.sp
                                    ),
                                    color = Color.White
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "总负债",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.6f)
                                )
                                Text(
                                    Fmt.money(debts),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFeatureSettings = "tnum", fontSize = 14.sp
                                    ),
                                    color = Color(0xFFFFD9CF)
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "账户数",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.6f)
                                )
                                Text(
                                    "${balances.size} 个",
                                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionChip("账户互转", Modifier.weight(1f)) { onTransfer() }
                ActionChip("新增账户", Modifier.weight(1f)) { showAdd = true }
            }
        }

        item {
            SoftCard(padding = 0.dp) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    SectionTitle("资金账户", action = "${funds.size} 个")
                }
                funds.forEachIndexed { i, b ->
                    AccountRow(b)
                    if (i != funds.lastIndex) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 58.dp)
                                .height(1.dp)
                                .background(Shiji.colors.line)
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }

        if (credits.isNotEmpty()) {
            item {
                SoftCard(padding = 0.dp) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        SectionTitle("信用账户", action = "待还 ${Fmt.money(debts)}")
                    }
                    credits.forEachIndexed { i, b ->
                        CreditRow(b)
                        if (i != credits.lastIndex) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(start = 58.dp)
                                    .height(1.dp)
                                    .background(Shiji.colors.line)
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }

        item {
            SoftCard(padding = 0.dp) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    SectionTitle("订阅与自动扣款", action = "${subs.count { it.active }} 项生效中")
                }
                if (subs.isEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        Muted("识别到「连续包月 / 自动续费」后会自动出现在这里", maxLines = 2)
                    }
                } else {
                    subs.forEachIndexed { i, s ->
                        SubRow(s)
                        if (i != subs.lastIndex) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp)
                                    .height(1.dp)
                                    .background(Shiji.colors.line)
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }

        item {
            SoftCard(color = Shiji.colors.surfaceAlt) {
                Row(verticalAlignment = Alignment.Top) {
                    Text("说明", style = MaterialTheme.typography.labelLarge, color = Shiji.colors.ink2)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "余额由「期初 + 收支流水」实时推导，修改任意一笔记录都会同步刷新；" +
                            "信用卡与花呗按「已用额度」计入负债。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Shiji.colors.ink3
                    )
                }
            }
        }
    }

    if (showAdd) {
        AddAccountDialog(onDismiss = { showAdd = false })
    }
}

@Composable
private fun ActionChip(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Shiji.colors.surface)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() }
            .padding(vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = Shiji.colors.ink)
    }
}

@Composable
private fun AccountRow(b: AccBalance) {
    val acc = b.account
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(Color(acc.color).copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                acc.type.glyph,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                color = Color(acc.color)
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(
                acc.name,
                style = MaterialTheme.typography.bodyLarge,
                color = Shiji.colors.ink,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(1.dp))
            Text(
                if (acc.name == acc.type.label) "余额账户" else acc.type.label,
                style = MaterialTheme.typography.labelSmall,
                color = Shiji.colors.ink3
            )
        }
        Text(
            Fmt.money(b.balanceCents),
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            color = Shiji.colors.ink
        )
    }
}

@Composable
private fun CreditRow(b: AccBalance) {
    val acc = b.account
    val usage = if (acc.limitCents > 0) (b.owedCents.toFloat() / acc.limitCents).coerceIn(0f, 1f) else 0f
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(Color(acc.color).copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    acc.type.glyph,
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                    color = Color(acc.color)
                )
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    acc.name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Shiji.colors.ink,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    "额度 ${Fmt.moneyShort(acc.limitCents)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Shiji.colors.ink3
                )
            }
            Text(
                Fmt.money(b.owedCents),
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                color = Shiji.colors.income
            )
        }
        Spacer(Modifier.height(8.dp))
        ProgressBar(
            ratio = usage,
            color = if (usage > 0.8f) Shiji.colors.income else Shiji.colors.brand,
            track = Shiji.colors.surfaceAlt,
            height = 4.dp
        )
    }
}

@Composable
private fun SubRow(s: Subscription) {
    val days = Fmt.relativeDays(s.nextTs)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(Color(0xFF8E6BC0).copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "订",
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                color = Color(0xFF8E6BC0)
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(
                s.name,
                style = MaterialTheme.typography.bodyLarge,
                color = if (s.active) Shiji.colors.ink else Shiji.colors.ink3,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        !s.active -> "已暂停"
                        days == 0L -> "今天扣款"
                        days > 0 -> "$days 天后扣款"
                        else -> "已过期"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = Shiji.colors.ink3
                )
                if (s.active && days in 0..3) {
                    Spacer(Modifier.width(6.dp))
                    Tag("即将扣款", Shiji.colors.gold)
                }
            }
        }
        Text(
            Fmt.money(s.amountCents),
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            color = Shiji.colors.ink
        )
    }
}

@Composable
private fun AddAccountDialog(onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var typeIndex by remember { mutableStateOf(0) }
    val types = listOf(AccType.DEBIT, AccType.WECHAT, AccType.ALIPAY, AccType.CREDIT, AccType.CASH, AccType.INVEST)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Shiji.colors.surface,
        title = { Text("新增账户", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                LedgerField(name, { name = it }, "账户名称，如「交通银行储蓄卡」")
                Spacer(Modifier.height(10.dp))
                LedgerField(
                    amount, { amount = it.filter { c -> c.isDigit() || c == '.' } },
                    if (types[typeIndex].isCredit) "当前欠款（元）" else "期初余额（元）",
                    keyboardType = KeyboardType.Decimal
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    types.take(3).forEachIndexed { i, t ->
                        FilterPill(t.label, typeIndex == i) { typeIndex = i }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    types.drop(3).forEachIndexed { i, t ->
                        FilterPill(t.label, typeIndex == i + 3) { typeIndex = i + 3 }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isNotBlank()) {
                    val yuan = amount.toDoubleOrNull() ?: 0.0
                    val cents = (yuan * 100).roundToLong()
                    Repo.insertAccount(
                        Account(
                            name = name.trim(),
                            type = types[typeIndex],
                            openingCents = if (types[typeIndex].isCredit) -kotlin.math.abs(cents) else cents,
                            limitCents = if (types[typeIndex].isCredit) 30_000_00L else 0L,
                            color = 0xFF0F5C4C,
                            sort = 90
                        )
                    )
                }
                onDismiss()
            }) { Text("保存", color = Shiji.colors.brand) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = Shiji.colors.ink3) }
        }
    )
}
