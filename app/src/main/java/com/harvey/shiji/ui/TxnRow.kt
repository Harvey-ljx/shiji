package com.harvey.shiji.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.harvey.shiji.data.Cats
import com.harvey.shiji.data.Channel
import com.harvey.shiji.data.Fmt
import com.harvey.shiji.data.Txn
import com.harvey.shiji.data.TxType

@Composable
fun TxnRow(
    txn: Txn,
    accountLabel: String,
    onClick: () -> Unit,
    showTime: Boolean = true
) {
    val movement = txn.movementLabel
    val isTransfer = movement != null
    val category = Cats.byKey(txn.categoryKey)
    val cat = if (isTransfer) category.copy(
        glyph = if (txn.type == TxType.REPAYMENT) "还" else "转",
        color = 0xFF437A83
    ) else category
    val title = movement ?: txn.merchant.ifBlank { cat.name }
    val sub = buildString {
        if (isTransfer) {
            append(txn.merchant.ifBlank { txn.note.ifBlank { "不计收支" } })
            if (showTime) append(" · ").append(Fmt.time(txn.ts))
        } else {
            append(cat.name)
            append(" · ").append(Channel.of(txn.channel).label)
            if (showTime) append(" · ").append(Fmt.time(txn.ts))
        }
        if (txn.aiFilled) append(" · AI 补全")
    }
    val amountColor = when {
        txn.status != Txn.STATUS_BOOKED -> Shiji.colors.ink3
        txn.type.isIncomeSide -> Shiji.colors.income
        isTransfer -> Shiji.colors.ink2
        else -> Shiji.colors.ink
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() }
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CatBadge(cat, size = 40.dp, radius = 13.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Shiji.colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (txn.status == Txn.STATUS_PENDING) {
                    Spacer(Modifier.width(6.dp))
                    Tag("待确认", Shiji.colors.gold)
                }
                if (txn.type == TxType.REFUND) {
                    Spacer(Modifier.width(6.dp))
                    Tag("已退", Color(0xFF4C9CB0))
                }
            }
            Spacer(Modifier.size(3.dp))
            Text(
                sub,
                style = MaterialTheme.typography.bodySmall,
                color = Shiji.colors.ink3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = if (isTransfer) Fmt.money(txn.amountCents)
                else Fmt.signed(txn.type, txn.amountCents),
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                color = amountColor,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            if (accountLabel.isNotBlank() && showTime) {
                Spacer(Modifier.size(3.dp))
                Text(
                    accountLabel,
                    modifier = Modifier.widthIn(max = 150.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = Shiji.colors.ink3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun TypeLabel(type: TxType) {
    val c = when (type) {
        TxType.EXPENSE, TxType.RED_PACKET_OUT -> Shiji.colors.ink2
        TxType.INCOME, TxType.RED_PACKET_IN -> Shiji.colors.income
        TxType.REFUND -> Color(0xFF4C9CB0)
        TxType.TRANSFER, TxType.REPAYMENT -> Shiji.colors.gold
        else -> Shiji.colors.ink3
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(c.copy(alpha = 0.1f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            type.label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
            color = c
        )
    }
}

@Composable
fun AmountRow(label: String, cents: Long, color: Color = Shiji.colors.ink, bold: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Shiji.colors.ink2)
        Text(
            Fmt.money(cents),
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFeatureSettings = "tnum",
                fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = color
        )
    }
}
