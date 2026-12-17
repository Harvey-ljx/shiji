package com.harvey.shiji.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.harvey.shiji.data.Account
import com.harvey.shiji.data.Cat
import com.harvey.shiji.data.CatKind
import com.harvey.shiji.data.Cats
import com.harvey.shiji.data.Channel
import com.harvey.shiji.data.Fmt
import com.harvey.shiji.data.Repo
import com.harvey.shiji.data.Source
import com.harvey.shiji.data.Store
import com.harvey.shiji.data.Txn
import com.harvey.shiji.data.TxType
import com.harvey.shiji.ui.CatBadge
import com.harvey.shiji.ui.FilterPill
import com.harvey.shiji.ui.Glyph
import com.harvey.shiji.ui.LedgerField
import com.harvey.shiji.ui.Muted
import com.harvey.shiji.ui.NavGlyph
import com.harvey.shiji.ui.Shiji
import java.time.LocalDate


private val typeOrder = listOf(
    TxType.EXPENSE, TxType.INCOME, TxType.TRANSFER, TxType.REPAYMENT, TxType.REFUND, TxType.RED_PACKET_OUT, TxType.RED_PACKET_IN
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditScreen(
    txnId: Long?,
    initialCat: String?,
    initialType: TxType,
    onClose: () -> Unit
) {
    val rev = Store.revision
    val existing = remember(txnId) { txnId?.let { Repo.txn(it) } }
    val accounts = remember(rev) { Repo.accounts() }
    var type by remember { mutableStateOf(existing?.type ?: initialType) }
    var input by remember { mutableStateOf(existing?.let { centsToInput(it.amountCents) } ?: "") }
    var catKey by remember { mutableStateOf(existing?.categoryKey ?: initialCat ?: "food") }
    var accountId by remember { mutableLongStateOf(existing?.accountId ?: accounts.firstOrNull()?.id ?: 0L) }
    var toAccountId by remember { mutableLongStateOf(existing?.toAccountId ?: if (existing != null) 0L else accounts.firstOrNull { it.id != accountId }?.id ?: 0L) }
    var merchant by remember { mutableStateOf(existing?.merchant ?: "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var ts by remember { mutableLongStateOf(existing?.ts ?: System.currentTimeMillis()) }
    var showDate by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    if (showHistory && existing != null) TxnHistoryDialog(existing.id) { showHistory = false }

    val isTransferType = type == TxType.TRANSFER || type == TxType.REPAYMENT
    val catKind = if (type.isIncomeSide || type == TxType.REFUND) CatKind.INCOME else CatKind.EXPENSE
    val cats = Cats.forKind(catKind)
    val cents = parseInput(input)
    val sourceAccounts = if (isTransferType) accounts.filter { !it.type.isCredit } else accounts
    val targetAccounts = accounts.filter { it.id != accountId && (type != TxType.REPAYMENT || it.type.isCredit) }
    val accountHint = when {
        sourceAccounts.isEmpty() -> "请先在资产页添加可转出的账户"
        sourceAccounts.none { it.id == accountId } -> "请选择账户"
        !isTransferType -> null
        targetAccounts.isEmpty() && type == TxType.REPAYMENT -> "请先在资产页添加信用账户"
        targetAccounts.isEmpty() -> "请先在资产页添加另一个账户"
        targetAccounts.none { it.id == toAccountId } -> "请选择转入账户"
        else -> null
    }
    val canSave = cents > 0 && accountHint == null
    val activeCat = if (!isTransferType && Cats.byKey(catKey).kind != catKind) cats.first().key else catKey

    Column(
        Modifier
            .fillMaxSize()
            .background(Shiji.colors.bg)
            .systemBarsPadding()
            .imePadding()
    ) {
        // 顶部
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Shiji.colors.surface)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onClose() },
                contentAlignment = Alignment.Center
            ) {
                NavGlyph(Glyph.CLOSE, Shiji.colors.ink, size = 15.dp, stroke = 1.8.dp)
            }
            Spacer(Modifier.weight(1f))
            Text(
                if (existing == null) "记一笔" else "编辑记录",
                style = MaterialTheme.typography.titleLarge,
                color = Shiji.colors.ink
            )
            Spacer(Modifier.weight(1f))
            if (existing != null) {
                TextButton(onClick = { showHistory = true }) { Text("记录留痕") }
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Shiji.colors.surface)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            Repo.delete(existing.id)
                            onClose()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    androidx.compose.material3.Icon(
                        Icons.Filled.Delete, "删除",
                        tint = Shiji.colors.ink2,
                        modifier = Modifier.size(17.dp)
                    )
                }
            } else {
                Spacer(Modifier.width(36.dp))
            }
        }

        // 类型
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            typeOrder.forEach { t ->
                FilterPill(t.label, type == t) {
                    type = t
                    when (t) {
                        TxType.RED_PACKET_OUT -> catKey = "social"
                        TxType.RED_PACKET_IN -> catKey = "redpacket"
                        TxType.REFUND -> catKey = "refund"
                        TxType.INCOME -> if (Cats.byKey(catKey).kind != CatKind.INCOME) catKey = "salary"
                        TxType.EXPENSE -> if (Cats.byKey(catKey).kind != CatKind.EXPENSE) catKey = "food"
                        else -> Unit
                    }
                    if (t == TxType.TRANSFER || t == TxType.REPAYMENT) {
                        accountId = accounts.firstOrNull { !it.type.isCredit }?.id ?: accountId
                        toAccountId = accounts.firstOrNull {
                            it.id != accountId && (t != TxType.REPAYMENT || it.type.isCredit)
                        }?.id ?: 0L
                    }
                }
            }
        }

        // 金额
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.End
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    "¥",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Shiji.colors.ink3,
                    modifier = Modifier.padding(bottom = 5.dp, end = 4.dp)
                )
                Text(
                    Fmt.money(cents, symbol = false),
                    style = TextStyle(
                        fontSize = 40.sp,
                        lineHeight = 46.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-1).sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = if (cents > 0) Shiji.colors.ink else Shiji.colors.ink3
                )
            }
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Shiji.colors.line))
            Spacer(Modifier.height(6.dp))
            Text(
                when (type) {
                    TxType.TRANSFER -> "账户互转 · 不计入收支"
                    TxType.REPAYMENT -> "信用卡还款 · 不计入收支"
                    TxType.REFUND -> "退款 · 计入收入"
                    TxType.RED_PACKET_IN -> "收到的红包 · 计入收入"
                    TxType.RED_PACKET_OUT -> "发出的红包 · 计入支出"
                    else -> if (type.isIncomeSide) "计入本月收入" else "计入本月支出"
                },
                style = MaterialTheme.typography.labelSmall,
                color = Shiji.colors.ink3
            )
        }

        // 中部可滚动
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
        ) {
            if (!isTransferType) {
                CategoryGrid(cats, activeCat) { catKey = it }
                Spacer(Modifier.height(14.dp))
            }

            Text(
                when {
                    isTransferType -> "转出账户"
                    type.isIncomeSide -> "收款账户"
                    else -> "支付账户"
                },
                style = MaterialTheme.typography.labelMedium,
                color = Shiji.colors.ink3
            )
            Spacer(Modifier.height(7.dp))
            AccountChips(
                accounts = sourceAccounts,
                selected = accountId
            ) {
                accountId = it
                if (isTransferType && it == toAccountId) toAccountId = 0L
            }

            if (isTransferType) {
                Spacer(Modifier.height(12.dp))
                Text("转入账户", style = MaterialTheme.typography.labelMedium, color = Shiji.colors.ink3)
                Spacer(Modifier.height(7.dp))
                AccountChips(
                    accounts = targetAccounts,
                    selected = toAccountId
                ) { toAccountId = it }
            }
            if (accountHint != null) {
                Spacer(Modifier.height(8.dp))
                Text(accountHint, style = MaterialTheme.typography.bodySmall, color = Shiji.colors.gold)
            }

            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) {
                    LedgerField(merchant, { merchant = it }, "商户 / 对方")
                }
                Box(Modifier.weight(1f)) {
                    LedgerField(note, { note = it }, "备注")
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Shiji.colors.surfaceAlt)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { showDate = true }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        "${Fmt.date(ts).monthValue} 月 ${Fmt.date(ts).dayOfMonth} 日 ${Fmt.weekday(ts)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = Shiji.colors.ink2
                    )
                }
                Spacer(Modifier.width(8.dp))
                TimeChip(Fmt.time(ts)) { delta ->
                    ts += delta
                }
                Spacer(Modifier.weight(1f))
                if (existing != null) {
                    Text(
                        "${Source.of(existing.source).label}录入 · 置信度 ${(existing.confidence * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = Shiji.colors.ink3
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        // 键盘
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Column(Modifier.weight(1f)) {
                listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf(".", "0", "00"))
                    .forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { k ->
                                KeyButton(k) { input = applyKey(input, k) }
                            }
                        }
                    }
            }
            Spacer(Modifier.width(6.dp))
            Column(Modifier.width(84.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Shiji.colors.surfaceAlt)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { input = input.dropLast(1) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "⌫",
                        style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Medium),
                        color = Shiji.colors.ink2
                    )
                }
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(164.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            Brush.linearGradient(listOf(Shiji.colors.brand2, Shiji.colors.brand))
                        )
                        .clickable(
                            enabled = canSave,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (!canSave) return@clickable
                            val target = if (isTransferType) toAccountId else accountId
                            val t = Txn(
                                id = existing?.id ?: 0,
                                type = type,
                                amountCents = cents,
                                categoryKey = if (isTransferType) "other" else activeCat,
                                accountId = accountId,
                                toAccountId = if (isTransferType) target else null,
                                merchant = merchant.trim(),
                                note = note.trim(),
                                ts = ts,
                                channel = existing?.channel ?: Channel.OTHER.name,
                                source = existing?.source ?: Source.MANUAL.name,
                                rawText = existing?.rawText.orEmpty(),
                                confidence = existing?.confidence ?: 1f,
                                status = Txn.STATUS_BOOKED,
                                aiFilled = existing?.aiFilled ?: false
                            )
                            if (existing == null) Repo.insert(t) else Repo.update(t)
                            onClose()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        when (existing?.status) {
                            null -> "保存"
                            Txn.STATUS_PENDING -> "确认入账"
                            else -> "更新"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White.copy(alpha = if (canSave) 1f else 0.5f)
                    )
                }
            }
        }
    }

    if (showDate) {
        val dpState = androidx.compose.material3.rememberDatePickerState(
            initialSelectedDateMillis = Fmt.date(ts).toEpochDay() * 86_400_000L
        )
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            colors = androidx.compose.material3.DatePickerDefaults.colors(
                containerColor = Shiji.colors.surface
            ),
            confirmButton = {
                TextButton(onClick = {
                    dpState.selectedDateMillis?.let { millis ->
                        val d = LocalDate.ofEpochDay(Math.floorDiv(millis, 86_400_000L))
                        val old = Fmt.ldt(ts)
                        ts = d.atTime(old.hour, old.minute)
                            .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                    }
                    showDate = false
                }) { Text("确定", color = Shiji.colors.brand) }
            },
            dismissButton = {
                TextButton(onClick = { showDate = false }) { Text("取消", color = Shiji.colors.ink3) }
            }
        ) {
            DatePicker(state = dpState, showModeToggle = false)
        }
    }
}

@Composable
private fun CategoryGrid(cats: List<Cat>, selected: String, onSelect: (String) -> Unit) {
    val rows = cats.chunked(4)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { c ->
                    val sel = c.key == selected
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .then(
                                if (sel) Modifier.background(Shiji.colors.brandSoft).border(
                                    1.dp, Shiji.colors.brand.copy(alpha = 0.35f), RoundedCornerShape(14.dp)
                                ) else Modifier
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onSelect(c.key) }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CatBadge(c, size = 38.dp, radius = 12.dp)
                        Spacer(Modifier.height(5.dp))
                        Text(
                            c.name,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = if (sel) Shiji.colors.ink else Shiji.colors.ink2,
                            maxLines = 1
                        )
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun AccountChips(accounts: List<Account>, selected: Long, onSelect: (Long) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        accounts.forEach { a ->
            FilterPill(a.name, a.id == selected) { onSelect(a.id) }
        }
    }
}

@Composable
private fun RowScope.KeyButton(key: String, onPress: () -> Unit) {
    Box(
        Modifier
            .weight(1f)
            .height(54.dp)
            .padding(3.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onPress() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            key,
            style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Medium),
            color = Shiji.colors.ink
        )
    }
}

@Composable
private fun TimeChip(text: String, onDelta: (Long) -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Shiji.colors.surfaceAlt)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StepButton("−") { onDelta(-30L * 60_000L) }
        Text(
            text,
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            color = Shiji.colors.ink2,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        StepButton("+") { onDelta(30L * 60_000L) }
    }
}

@Composable
private fun StepButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(20.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Shiji.colors.surface)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold), color = Shiji.colors.ink2)
    }
}

private fun centsToInput(cents: Long): String {
    if (cents <= 0) return ""
    val yuan = cents / 100
    val fen = cents % 100
    return if (fen == 0L) "$yuan" else "$yuan.${fen.toString().padStart(2, '0')}"
}

private fun parseInput(s: String): Long {
    if (s.isBlank() || s == ".") return 0
    return runCatching { s.toBigDecimal().movePointRight(2).longValueExact() }.getOrDefault(0L)
}

private fun applyKey(input: String, key: String): String = when (key) {
    "." -> if (input.contains(".") || input.length > 8) input else if (input.isEmpty()) "0." else "$input."
    "00" -> if (input.isEmpty() || input.contains(".") || input.replace(".", "").length > 7) input else input + "00"
    else -> {
        if (input.contains(".") && input.substringAfter(".").length >= 2) input
        else if (input.replace(".", "").length >= 9) input
        else if (input == "0") key else input + key
    }
}
