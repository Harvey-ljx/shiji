package com.harvey.shiji.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.harvey.shiji.data.CaptureLog
import com.harvey.shiji.data.Fmt
import com.harvey.shiji.ui.Muted
import com.harvey.shiji.ui.ScreenHeader
import com.harvey.shiji.ui.Shiji
import com.harvey.shiji.ui.SoftCard
import com.harvey.shiji.ui.Tag

/**
 * 识别诊断：把「为什么没记上账」摊开给用户看。
 *
 * 自动记账出问题时，可能的断点有四种，修法完全不同：
 *   1. 根本没收到通知        → 权限掉了 / 应用被冻结
 *   2. 收到了但不是交易文本  → 该条通知本身不含金额（微信支付通知就是这样）
 *   3. 解析出了但置信度低    → 已经进了「待确认」，不是丢了
 *   4. 被去重挡掉            → 同金额的记录已存在
 * 这一页就是为了让用户（和排查问题的人）能直接区分这四种情况。
 */
@Composable
fun DiagnosticsScreen(onBack: () -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    val entries = remember(tick) { CaptureLog.all() }

    val booked = entries.count { it.status == CaptureLog.STATUS_BOOKED }
    val pending = entries.count { it.status == CaptureLog.STATUS_PENDING }
    val skipped = entries.count { it.status == CaptureLog.STATUS_SKIPPED }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .background(Shiji.colors.bg)
            .statusBarsPadding(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 28.dp)
    ) {
        item {
            ScreenHeader(
                title = "识别诊断",
                subtitle = "最近 ${entries.size} 次捕获尝试",
                onBack = onBack,
                actions = {
                    TextButton(onClick = { tick++ }) {
                        Text("刷新", color = Shiji.colors.brand)
                    }
                }
            )
        }

        item {
            SoftCard(padding = 0.dp) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Text(
                        "这里是自动记账的真实流水：收到了什么文字、判成了什么、为什么没入账。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Shiji.colors.ink2
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "如果某笔支付没记上，先在这里找有没有对应时间的记录 —— " +
                            "找不到说明通知/识屏根本没触发（查权限）；" +
                            "找到了看下面写的原因。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Shiji.colors.ink3
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Tag("已记账 $booked", Shiji.colors.brand)
                        Tag("待确认 $pending", Shiji.colors.gold)
                        Tag("跳过 $skipped", Shiji.colors.ink3)
                    }
                }
            }
        }

        if (entries.isEmpty()) {
            item {
                SoftCard(padding = 0.dp) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "还没有任何捕获记录",
                            style = MaterialTheme.typography.titleMedium,
                            color = Shiji.colors.ink2
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "做一笔支付，或等一条账单通知，再回来看",
                            style = MaterialTheme.typography.bodySmall,
                            color = Shiji.colors.ink3
                        )
                    }
                }
            }
        }

        items(entries) { e ->
            SoftCard(padding = 0.dp) {
                EntryBody(e)
            }
        }

        if (entries.isNotEmpty()) {
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    TextButton(onClick = {
                        CaptureLog.clear()
                        tick++
                    }) {
                        Text("清空诊断记录", color = Shiji.colors.ink3)
                    }
                }
            }
            item {
                Muted(
                    "清空只影响这一页的排查记录，不动你的账本。",
                    modifier = Modifier.padding(horizontal = 20.dp),
                    maxLines = 2
                )
            }
        }
    }
}

@Composable
private fun EntryBody(e: CaptureLog.Entry) {
    val (label, color) = when (e.status) {
        CaptureLog.STATUS_BOOKED -> "已记账" to Shiji.colors.brand
        CaptureLog.STATUS_PENDING -> "待确认" to Shiji.colors.gold
        else -> "跳过" to Shiji.colors.ink3
    }

    Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Tag(e.source, if (e.isSuccess) color else Shiji.colors.ink3)
            Spacer(Modifier.width(6.dp))
            Text(
                appName(e.pkg),
                style = MaterialTheme.typography.labelMedium,
                color = Shiji.colors.ink2
            )
            Spacer(Modifier.weight(1f))
            Text(
                Fmt.time(e.at),
                style = MaterialTheme.typography.labelSmall,
                color = Shiji.colors.ink3
            )
        }

        Spacer(Modifier.height(7.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                color = color
            )
            if (e.amountCents > 0) {
                Spacer(Modifier.width(8.dp))
                Text(
                    Fmt.money(e.amountCents),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFeatureSettings = "tnum",
                        fontSize = 15.sp
                    ),
                    color = Shiji.colors.ink
                )
            }
            if (e.merchant.isNotBlank()) {
                Spacer(Modifier.width(6.dp))
                Text(
                    e.merchant,
                    style = MaterialTheme.typography.bodySmall,
                    color = Shiji.colors.ink2,
                    maxLines = 1
                )
            }
        }

        Spacer(Modifier.height(4.dp))
        Text(
            e.reason,
            style = MaterialTheme.typography.bodySmall,
            color = Shiji.colors.ink2
        )

        if (e.text.isNotBlank() && e.text != e.reason) {
            Spacer(Modifier.height(8.dp))
            SelectionContainer {
                Text(
                    e.text,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        lineHeight = 15.sp
                    ),
                    color = Shiji.colors.ink3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Shiji.colors.bg)
                        .padding(8.dp)
                )
            }
        }
    }
}

private fun appName(pkg: String): String = when {
    pkg == "com.tencent.mm" -> "微信"
    pkg == "com.eg.android.AlipayGphone" -> "支付宝"
    pkg == "com.android.shell" -> "adb 测试"
    pkg == "sms" -> "短信"
    pkg.isBlank() -> "系统分享"
    pkg.contains("unionpay") -> "云闪付"
    pkg.contains("bank", true) -> pkg
    else -> pkg
}
