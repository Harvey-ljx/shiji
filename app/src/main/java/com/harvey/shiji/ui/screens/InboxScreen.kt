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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.harvey.shiji.data.Channel
import com.harvey.shiji.data.Cats
import com.harvey.shiji.data.Fmt
import com.harvey.shiji.data.Repo
import com.harvey.shiji.data.Settings
import com.harvey.shiji.data.Source
import com.harvey.shiji.data.Store
import com.harvey.shiji.data.Txn
import com.harvey.shiji.ui.CatBadge
import com.harvey.shiji.ui.ChannelChip
import com.harvey.shiji.ui.EmptyBox
import com.harvey.shiji.ui.Glyph
import com.harvey.shiji.ui.Muted
import com.harvey.shiji.ui.NavGlyph
import com.harvey.shiji.ui.Shiji
import com.harvey.shiji.ui.SoftCard
import com.harvey.shiji.ui.SourceTag
import com.harvey.shiji.ui.Tag

@Composable
fun InboxScreen(onBack: () -> Unit, onEdit: (Long) -> Unit) {
    val rev = Store.revision
    val pending = remember(rev) { Repo.pending() }

    LazyColumn(
        Modifier.fillMaxSize().background(Shiji.colors.bg).statusBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Shiji.colors.surface)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    NavGlyph(Glyph.BACK, Shiji.colors.ink, size = 16.dp, stroke = 1.8.dp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "识别收件箱",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Shiji.colors.ink
                    )
                    Text(
                        "自动识别完成，等待你确认",
                        style = MaterialTheme.typography.bodySmall,
                        color = Shiji.colors.ink3
                    )
                }
                if (pending.isNotEmpty() && pending.none { it.missingTransferAccount }) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Shiji.colors.brand)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                pending.forEach { Repo.setStatus(it.id, Txn.STATUS_BOOKED) }
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            "全部入账",
                            style = MaterialTheme.typography.labelLarge,
                            color = androidx.compose.ui.graphics.Color.White
                        )
                    }
                }
            }
        }

        if (pending.isEmpty()) {
            item {
                EmptyBox(
                    "没有待确认的记录",
                    "当通知里的金额或商户不完整时，记录会先停在这里，避免污染账本"
                )
            }
        } else {
            item {
                SoftCard(color = Shiji.colors.goldSoft, bordered = false) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${pending.size} 笔待确认",
                                style = MaterialTheme.typography.titleMedium,
                                color = Shiji.colors.ink
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                if (Settings.aiReady) "已启用云端补全，未能确定的字段仍保留原值"
                                else "未启用云端补全，可在设置中配置后自动补全",
                                style = MaterialTheme.typography.bodySmall,
                                color = Shiji.colors.ink2
                            )
                        }
                    }
                }
            }

            items(pending.size) { index ->
                val t = pending[index]
                PendingCard(t, onEdit = { onEdit(t.id) })
            }
        }
    }
}

@Composable
private fun PendingCard(txn: Txn, onEdit: () -> Unit) {
    val cat = Cats.byKey(txn.categoryKey)
    SoftCard(padding = 0.dp, onClick = onEdit) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CatBadge(cat, size = 40.dp, radius = 13.dp)
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        txn.merchant.ifBlank { "未识别商户" },
                        style = MaterialTheme.typography.titleMedium,
                        color = if (txn.merchant.isBlank()) Shiji.colors.ink3 else Shiji.colors.ink,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ChannelChip(Channel.of(txn.channel))
                        Spacer(Modifier.width(6.dp))
                        SourceTag(Source.of(txn.source))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            Fmt.time(txn.ts),
                            style = MaterialTheme.typography.labelSmall,
                            color = Shiji.colors.ink3
                        )
                    }
                }
                Text(
                    Fmt.money(txn.amountCents),
                    style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                    color = Shiji.colors.ink
                )
            }

            Spacer(Modifier.height(11.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Shiji.colors.surfaceAlt)
                    .padding(horizontal = 11.dp, vertical = 9.dp)
            ) {
                Text(
                    txn.rawText.ifBlank { "（无原始文本）" },
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, lineHeight = 17.sp),
                    color = Shiji.colors.ink2,
                    maxLines = 3
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tag("置信度 ${(txn.confidence * 100).toInt()}%", Shiji.colors.gold)
                Spacer(Modifier.width(6.dp))
                Tag(cat.name, Shiji.colors.ink2)
                if (txn.aiFilled) {
                    Spacer(Modifier.width(6.dp))
                    Tag("AI 补全", Shiji.colors.brand)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "忽略",
                    style = MaterialTheme.typography.labelLarge,
                    color = Shiji.colors.ink3,
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { Repo.setStatus(txn.id, Txn.STATUS_IGNORED) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
                Spacer(Modifier.width(4.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Shiji.colors.brandSoft)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (txn.missingTransferAccount) onEdit()
                            else Repo.setStatus(txn.id, Txn.STATUS_BOOKED)
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        if (txn.missingTransferAccount) "选账户" else "确认入账",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = Shiji.colors.brand
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                if (txn.missingTransferAccount) "请先选择转出和转入账户" else "点按卡片可修改金额、分类与商户",
                style = MaterialTheme.typography.labelSmall,
                color = Shiji.colors.ink3
            )
        }
    }
}
