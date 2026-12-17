package com.harvey.shiji.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.harvey.shiji.data.Cats
import com.harvey.shiji.data.Channel
import com.harvey.shiji.data.Fmt
import com.harvey.shiji.data.Repo
import com.harvey.shiji.data.Source
import com.harvey.shiji.data.Store
import com.harvey.shiji.data.Txn
import com.harvey.shiji.data.TxnAction
import com.harvey.shiji.data.TxType
import com.harvey.shiji.ui.Shiji
import org.json.JSONObject
import java.time.format.DateTimeFormatter

@Composable
fun TxnHistoryDialog(txnId: Long, onClose: () -> Unit) {
    val revision = Store.revision
    val txn = remember(txnId, revision) { Repo.txn(txnId) }
    val history = remember(txnId, revision) { Repo.history(txnId) }
    val timeline = remember(history) {
        history.mapIndexed { i, entry -> entry to history.getOrNull(i - 1)?.snapshot }.asReversed()
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("记录留痕") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                item {
                    val source = Source.of(txn?.source)
                    Text("录入来源：${source.label}")
                    if (txn != null && txn.rawText.isNotBlank()) {
                        Text(if (source.isScreen) "识别依据（结果区）" else "识别原文", style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(top = 6.dp))
                        Text(txn.rawText)
                    }
                }
                items(timeline, key = { it.first.key }) { (entry, previous) ->
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        val time = if (entry.at > 0) formatHistoryTime(entry.at) else "时间未记录"
                        Text("${entry.action.label} · $time", style = MaterialTheme.typography.titleSmall)
                        if (entry.action == TxnAction.LEGACY) {
                            Text("升级时已有的内容；时间为数据库原保存时间，之前的修改无法还原。")
                        }
                        val before = previous?.let(::details).orEmpty()
                        details(entry.snapshot).forEach { (label, value) ->
                            val old = before[label] ?: ""
                            if (previous == null && value.isNotBlank()) Text("$label：$value")
                            else if (previous != null && old != value) {
                                Text("$label：${old.ifBlank { "空" }} → ${value.ifBlank { "空" }}")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("关闭") } }
    )
}

@Composable
fun ArchivedTxnHistoryScreen(onBack: () -> Unit) {
    var selected by remember { mutableStateOf<Long?>(null) }
    var limit by remember { mutableIntStateOf(51) }
    val revision = Store.revision
    val rows = remember(revision, limit) { Repo.archivedTxns(limit) }
    Column(Modifier.fillMaxSize().background(Shiji.colors.bg).systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("返回") }
            Text("记录留痕", style = MaterialTheme.typography.titleLarge)
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("这里保留已删除或已忽略的记录。其他账单可在编辑页面打开「记录留痕」。",
                    color = Shiji.colors.ink2)
            }
            if (rows.isEmpty()) item { Text("暂无已删除或已忽略的记录") }
            items(rows.take(limit - 1), key = { it.id }) { txn ->
                Column(Modifier.fillMaxWidth().background(Shiji.colors.surface)
                    .clickable { selected = txn.id }.padding(14.dp)) {
                    val name = txn.merchant.ifBlank { Cats.byKey(txn.categoryKey).name }
                    Text("$name · ${Fmt.money(txn.amountCents)}", style = MaterialTheme.typography.titleMedium)
                    Text("${statusLabel(txn.status)} · ${Fmt.fullDate(txn.ts)} · ${Source.of(txn.source).label}",
                        color = Shiji.colors.ink2)
                }
            }
            if (rows.size == limit) item { TextButton(onClick = { limit += 50 }) { Text("显示更多") } }
        }
    }
    selected?.let { TxnHistoryDialog(it) { selected = null } }
}

private fun details(s: JSONObject) = linkedMapOf(
    "状态" to statusLabel(s.optString("status")), "类型" to TxType.of(s.optString("type")).label,
    "金额" to Fmt.money(s.optLong("amount")), "分类" to Cats.byKey(s.optString("category")).name,
    "账户" to s.optString("account"), "转入账户" to s.optString("toAccount"),
    "商户" to s.optString("merchant"), "备注" to s.optString("note"),
    "交易时间" to formatHistoryTime(s.optLong("ts")), "渠道" to Channel.of(s.optString("channel")).label,
    "置信度" to "${(s.optDouble("confidence", 1.0) * 100).toInt()}%"
)

private fun statusLabel(status: String) = when (status) {
    Txn.STATUS_BOOKED -> "已入账"
    Txn.STATUS_PENDING -> "待确认"
    Txn.STATUS_IGNORED -> "已忽略"
    Txn.STATUS_DELETED -> "已删除"
    else -> status
}

private val historyTime = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss")
private fun formatHistoryTime(at: Long) = Fmt.ldt(at).format(historyTime)
