package com.harvey.shiji.ui.screens

import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.harvey.shiji.BuildConfig
import com.harvey.shiji.MainActivity
import com.harvey.shiji.capture.KeepAliveService
import com.harvey.shiji.capture.AiClassifier
import com.harvey.shiji.capture.Permissions
import com.harvey.shiji.capture.ScreenAccess
import com.harvey.shiji.capture.ShellGrant
import com.harvey.shiji.data.AiVendors
import com.harvey.shiji.data.Backup
import com.harvey.shiji.data.Fmt
import com.harvey.shiji.data.Repo
import com.harvey.shiji.data.Settings
import com.harvey.shiji.data.Store
import com.harvey.shiji.ui.FilterPill
import com.harvey.shiji.ui.Glyph
import com.harvey.shiji.ui.LedgerField
import com.harvey.shiji.ui.MiniProgressRing
import com.harvey.shiji.ui.Muted
import com.harvey.shiji.ui.NavGlyph
import com.harvey.shiji.ui.SectionTitle
import com.harvey.shiji.ui.SettingRow
import com.harvey.shiji.ui.Shiji
import com.harvey.shiji.ui.SoftCard
import com.harvey.shiji.ui.StatusDot
import com.harvey.shiji.ui.SwitchRow
import com.harvey.shiji.ui.Tag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenDiagnostics: () -> Unit = {},
    onOpenHistory: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val rev = Store.revision
    val lifecycleOwner = LocalLifecycleOwner.current
    var health by remember { mutableStateOf(Permissions.health(ctx)) }
    val smsGranted = health.sms
    val smsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { health = Permissions.health(ctx) }

    // 仅在设置页处于前台时回读，区分系统授权、服务连接和应用内的开关。
    LaunchedEffect(lifecycleOwner, Settings.autoCapture, Settings.screenCapture, Settings.keepAlive, Settings.lastGrantAt) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                health = Permissions.health(ctx)
                delay(3_000L)
            }
        }
    }
    val notificationOn = Settings.autoCapture && health.notificationAccess && health.notificationConnected
    val screenOn = Settings.autoCapture && Settings.screenCapture && health.screenAccess && health.screenConnected
    var showBudget by remember { mutableStateOf(false) }
    var showAi by remember { mutableStateOf(false) }
    var showClear by remember { mutableStateOf(false) }
    var showAdb by remember { mutableStateOf(false) }
    var grantBusy by remember { mutableStateOf(false) }
    var grantMsg by remember { mutableStateOf("") }
    var pendingJson by remember { mutableStateOf<String?>(null) }
    var pendingSummary by remember { mutableStateOf<Backup.Summary?>(null) }
    val scope = rememberCoroutineScope()

    // 备份：交给系统文件选择器，落到用户选定的位置
    val createBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    Backup.exportJson().also { json ->
                        requireNotNull(ctx.contentResolver.openOutputStream(uri)).use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        }
                    }
                }.isSuccess
            }
            Toast.makeText(ctx, if (ok) "备份已保存" else "备份失败", Toast.LENGTH_SHORT).show()
        }
    }

    // 恢复：先读文件 + 预览，再让用户选「覆盖」还是「合并」
    val openBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }
            val summary = withContext(Dispatchers.IO) { text?.let { Backup.peek(it) } }
            if (text == null || summary == null) {
                Toast.makeText(ctx, "无法读取该备份文件", Toast.LENGTH_SHORT).show()
            } else {
                pendingJson = text
                pendingSummary = summary
            }
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().background(Shiji.colors.bg).statusBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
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
                Column {
                    Text("设置", style = MaterialTheme.typography.headlineMedium, color = Shiji.colors.ink)
                    Text(
                        "权限、识别策略与数据",
                        style = MaterialTheme.typography.bodySmall,
                        color = Shiji.colors.ink3
                    )
                }
            }
        }

        // 健康度
        item {
            SoftCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MiniProgressRing(
                        ratio = health.score / 100f,
                        color = if (health.score >= 70) Shiji.colors.brand else Shiji.colors.gold,
                        size = 58.dp,
                        stroke = 6.dp
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            when {
                                !Settings.autoCapture -> "自动记账已暂停"
                                notificationOn && screenOn -> "通知与识屏已连接"
                                health.score >= 85 -> "自动记账状态良好"
                                health.score >= 55 -> "还能更稳一点"
                                else -> "权限不完整，可能漏记"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = Shiji.colors.ink
                        )
                        Spacer(Modifier.height(3.dp))
                        Muted(
                            when {
                                !Settings.autoCapture -> "可继续手动记账，或分享交易文字到拾记"
                                notificationOn && screenOn -> "已连接两个识别服务，可在识别诊断查看最近结果"
                                notificationOn -> "已连接通知服务，可开启识屏补记无通知的交易"
                                screenOn -> "已连接支付识屏，通知服务尚未连接"
                                health.notificationAccess || health.screenAccess -> "权限已授予，检查下方通道开关和连接状态"
                                else -> "可开启通知使用权或支付识屏来识别交易"
                            },
                            maxLines = 2
                        )
                    }
                    Text(
                        "${health.score}",
                        style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                        color = if (health.score >= 70) Shiji.colors.brand else Shiji.colors.gold
                    )
                }
            }
        }

        item {
            SoftCard(padding = 0.dp) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    SectionTitle("权限与保活")
                }
                SettingRow(
                    "通知使用权",
                    when {
                        !health.notificationAccess -> "读取微信、支付宝和银行的交易通知"
                        !Settings.autoCapture -> "已授权，自动记账已暂停"
                        !notificationOn -> "已授权，系统尚未连接通知服务"
                        else -> "监听服务已连接，可接收交易通知"
                    },
                    glyph = "通",
                    trailing = { StatusDot(notificationOn, if (notificationOn) "已连接" else if (health.notificationAccess) "已授权" else "去开启") },
                    onClick = { Permissions.openNotificationAccess(ctx) }
                )
                SettingRow(
                    "支付识屏（无障碍）",
                    when {
                        !health.screenAccess -> "补记没有通知的支付和转账"
                        !Settings.autoCapture || !Settings.screenCapture -> "已授权，当前已暂停识屏"
                        !screenOn -> "已授权，系统尚未连接识屏服务"
                        else -> "识屏服务已连接，可检查支付结果"
                    },
                    glyph = "屏",
                    trailing = { StatusDot(screenOn, if (screenOn) "已连接" else if (health.screenAccess) "已授权" else "去开启") },
                    onClick = { ScreenAccess.openSettings(ctx) }
                )
                SwitchRow(
                    "支付完成自动识屏",
                    "解锁时检查支持的应用，匹配结果后保留交易文字",
                    glyph = "识",
                    checked = Settings.screenCapture,
                    onCheckedChange = { on ->
                        Settings.updateScreenCapture(on)
                        if (on && !health.screenAccess) ScreenAccess.openSettings(ctx)
                    }
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    SwitchRow(
                        "本机截图识字",
                        "识屏文字不足时临时截图，可能含非支付内容。图片不保存、不上传",
                        glyph = "图",
                        checked = Settings.localOcr,
                        onCheckedChange = Settings::updateLocalOcr
                    )
                }
                SettingRow(
                    "短信读取",
                    "可选。银行 App 关闭通知时用短信兜底",
                    glyph = "短",
                    trailing = { StatusDot(smsGranted, if (smsGranted) "已授权" else "去授权") },
                    onClick = {
                        if (smsGranted) Permissions.openSmsSettings(ctx)
                        else smsLauncher.launch(android.Manifest.permission.RECEIVE_SMS)
                    }
                )
                SettingRow(
                    "电池优化白名单",
                    if (health.batteryFree) "已加入，仍受系统和厂商的后台限制" else "建议加入，减少后台被冻结导致的漏记",
                    glyph = "电",
                    trailing = { StatusDot(health.batteryFree, if (health.batteryFree) "已加入" else "去设置") },
                    onClick = { Permissions.requestIgnoreBattery(ctx) }
                )
                SettingRow(
                    "后台运行状态",
                    "${health.background} · 待机分组 ${health.standby}",
                    glyph = "态",
                    trailing = { Text("详情", style = MaterialTheme.typography.labelLarge, color = Shiji.colors.brand) },
                    onClick = { Permissions.openAppDetails(ctx) }
                )
                SettingRow(
                    "自启动管理",
                    "部分厂商需手动允许自启动，重启后才会自动恢复",
                    glyph = "启",
                    trailing = { StatusDot(true, "去设置") },
                    onClick = { Permissions.openAutoStart(ctx) }
                )
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(Shiji.colors.line))
                SwitchRow(
                    "常驻通知",
                    when {
                        !Settings.keepAlive -> "开启前台服务，减少被系统回收的机会"
                        !Settings.autoCapture -> "自动记账已暂停"
                        !health.keepAliveOn -> "已打开开关，前台服务尚未运行"
                        !health.postNotifications -> "服务运行中，通知显示权限未开启"
                        else -> "前台服务运行中，系统仍可能限制后台"
                    },
                    glyph = "驻",
                    checked = Settings.keepAlive,
                    onCheckedChange = { on ->
                        Settings.updateKeepAlive(on)
                        if (on && Settings.autoCapture) {
                            KeepAliveService.start(ctx)
                        } else {
                            KeepAliveService.stop(ctx)
                        }
                    }
                )
                SwitchRow(
                    "在最近任务中隐藏",
                    "开启后仍可从桌面图标打开；不影响自动记账服务",
                    glyph = "隐",
                    checked = Settings.hideRecentTask,
                    onCheckedChange = { hidden ->
                        if ((ctx as? MainActivity)?.updateRecentTaskVisibility(hidden) == true) {
                            Settings.updateHideRecentTask(hidden)
                        } else {
                            Toast.makeText(ctx, "切换失败，请重新打开拾记后重试", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
                SwitchRow(
                    "自动记账总开关",
                    "关闭后仍可手动记账、接收分享文本",
                    glyph = "记",
                    checked = Settings.autoCapture,
                    onCheckedChange = { on ->
                        Settings.updateAutoCapture(on)
                        if (on) KeepAliveService.start(ctx) else KeepAliveService.stop(ctx)
                    }
                )
            }
        }

        item {
            val shizukuInstalled = ShellGrant.isShizukuInstalled(ctx)
            val shizukuRunning = ShellGrant.isShizukuRunning()
            val shizukuGranted = ShellGrant.hasPermission()
            val runGrant: () -> Unit = {
                grantBusy = true
                scope.launch {
                    val r = withContext(Dispatchers.IO) { ShellGrant.applyAll(ctx) }
                    grantBusy = false
                    health = Permissions.health(ctx)
                    grantMsg = r.fold({ "已执行配置，请查看上方连接和后台状态" }, { "失败：${it.message}" })
                    Toast.makeText(ctx, grantMsg, Toast.LENGTH_LONG).show()
                }
            }
            SoftCard(padding = 0.dp) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    SectionTitle("免电脑授权", action = if (grantBusy) "执行中…" else null)
                }
                SettingRow(
                    "用 Shizuku 一键授权",
                    when {
                        !shizukuInstalled -> "未检测到 Shizuku；下面也提供 ADB 命令"
                        !shizukuRunning -> "Shizuku 未运行，请先在 Shizuku 内启动服务"
                        !shizukuGranted -> "已连接，点此授权后自动开启识屏与通知使用权"
                        else -> "已授权；权限被 ROM 重置后可再点一次"
                    },
                    glyph = "S",
                    glyphColor = Shiji.colors.gold,
                    trailing = { StatusDot(shizukuGranted, if (shizukuGranted) "已就绪" else "去授权") },
                    onClick = {
                        when {
                            grantBusy -> Unit
                            !shizukuInstalled ->
                                Toast.makeText(ctx, "未检测到 Shizuku", Toast.LENGTH_SHORT).show()
                            !shizukuRunning ->
                                Toast.makeText(ctx, "Shizuku 未运行", Toast.LENGTH_SHORT).show()
                            !shizukuGranted -> ShellGrant.requestPermission { ok ->
                                if (ok) runGrant()
                                else Toast.makeText(ctx, "Shizuku 授权被拒绝", Toast.LENGTH_SHORT).show()
                            }
                            else -> runGrant()
                        }
                    }
                )
                SettingRow(
                    "查看 ADB 命令",
                    "可在电脑上手动配置，执行后返回此页核对状态",
                    glyph = "命",
                    trailing = { Text("查看", style = MaterialTheme.typography.labelLarge, color = Shiji.colors.brand) },
                    onClick = { showAdb = true }
                )
                SwitchRow(
                    "重启后自动恢复授权",
                    "Shizuku 在线时自动重开识屏，避免 ROM 重置",
                    glyph = "复",
                    checked = Settings.autoGrant,
                    onCheckedChange = { on ->
                        Settings.updateAutoGrant(on)
                        if (on) ShellGrant.applyQuietly(ctx)
                    }
                )
                if (grantMsg.isNotBlank() || Settings.lastGrantAt > 0) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        Text(
                            grantMsg.ifBlank {
                                "${Fmt.fullDate(Settings.lastGrantAt)} · ${Settings.lastGrantMsg}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (grantMsg.startsWith("失败") ||
                                (grantMsg.isBlank() && !Settings.lastGrantOk)
                            ) Shiji.colors.income else Shiji.colors.ink3
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        item {
            SoftCard(padding = 0.dp) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    SectionTitle("识别策略")
                }
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "自动入账置信度阈值",
                                style = MaterialTheme.typography.bodyLarge,
                                color = Shiji.colors.ink,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(Modifier.height(2.dp))
                            Muted("低于 ${(Settings.aiThreshold * 100).roundToInt()}% 时进入待确认")
                        }
                        Text(
                            "${(Settings.aiThreshold * 100).roundToInt()}%",
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            color = Shiji.colors.brand
                        )
                    }
                    Slider(
                        value = Settings.aiThreshold,
                        onValueChange = { Settings.updateAiThreshold(it) },
                        valueRange = 0.5f..0.95f,
                        colors = SliderDefaults.colors(
                            thumbColor = Shiji.colors.brand,
                            activeTrackColor = Shiji.colors.brand,
                            inactiveTrackColor = Shiji.colors.line
                        )
                    )
                    Muted("阈值越高越谨慎：不确定的记录会先出现在「待确认」而不是直接入账。", maxLines = 3)
                    Spacer(Modifier.height(8.dp))
                }
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(Shiji.colors.line))
                SwitchRow(
                    "云端 AI 语义补全",
                    if (Settings.aiReady) "已配置 · ${Settings.aiModel}" else "未配置。仅在规则无法判定时调用",
                    glyph = "AI",
                    glyphColor = Shiji.colors.gold,
                    checked = Settings.aiEnabled,
                    onCheckedChange = {
                        Settings.updateAiEnabled(it)
                        if (it && !Settings.aiReady) showAi = true
                    }
                )
                SettingRow(
                    "API 配置",
                    Settings.aiBaseUrl,
                    glyph = "接",
                    glyphColor = Shiji.colors.gold,
                    trailing = {
                        Text(
                            "编辑",
                            style = MaterialTheme.typography.labelLarge,
                            color = Shiji.colors.brand
                        )
                    },
                    onClick = { showAi = true }
                )
                SwitchRow(
                    "发送前脱敏",
                    "自动隐藏卡号、长数字，只上传文本片段",
                    glyph = "隐",
                    glyphColor = Shiji.colors.gold,
                    checked = Settings.maskSensitive,
                    onCheckedChange = { Settings.updateMaskSensitive(it) }
                )
            }
        }

        item {
            SoftCard(color = Shiji.colors.surfaceAlt) {
                Text(
                    "触发边界",
                    style = MaterialTheme.typography.labelLarge,
                    color = Shiji.colors.ink2
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "命中金额 + 交易动词 + 商户词库 → 本地直接入账；金额明确但缺少分类或商户，或置信度低于阈值 → " +
                        "先写入待确认。开启云端补全后，仅将相关交易文字发往已配置的服务。金额存疑时需要手动核对。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Shiji.colors.ink3
                )
            }
        }

        item {
            SoftCard(padding = 0.dp) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    SectionTitle("数据")
                }
                SettingRow(
                    "月度预算",
                    if (Settings.monthlyBudgetOn) "每月 ${Fmt.money(Settings.budgetCents)}，在首页查看使用进度"
                    else "未开启，可设置每月支出预算",
                    glyph = "预",
                    trailing = { Text("设置", style = MaterialTheme.typography.labelLarge, color = Shiji.colors.brand) },
                    onClick = { showBudget = true }
                )
                SettingRow(
                    "识别诊断",
                    "看看每条通知和识屏读到了什么、卡在哪一步",
                    glyph = "诊",
                    trailing = {
                        Text(
                            "查看",
                            style = MaterialTheme.typography.labelLarge,
                            color = Shiji.colors.brand
                        )
                    },
                    onClick = onOpenDiagnostics
                )
                SettingRow(
                    "备份为文件（JSON）",
                    "备份账户、流水、留痕、订阅与预算，可跨设备恢复",
                    glyph = "备",
                    trailing = { Text("备份", style = MaterialTheme.typography.labelLarge, color = Shiji.colors.brand) },
                    onClick = {
                        createBackup.launch("shiji-backup-${Fmt.monthKey(System.currentTimeMillis())}.json")
                    }
                )
                SettingRow(
                    "从备份恢复",
                    "读取之前导出的 JSON 备份，可选覆盖或合并",
                    glyph = "复",
                    trailing = { Text("恢复", style = MaterialTheme.typography.labelLarge, color = Shiji.colors.ink2) },
                    onClick = { openBackup.launch(arrayOf("application/json", "text/plain", "*/*")) }
                )
                SettingRow(
                    "导出 CSV",
                    "包含已入账和待确认记录，按状态区分",
                    glyph = "出",
                    trailing = { Text("导出", style = MaterialTheme.typography.labelLarge, color = Shiji.colors.brand) },
                    onClick = {
                        runCatching {
                            val f = Repo.exportCsv()
                            val uri = FileProvider.getUriForFile(
                                ctx, "${ctx.packageName}.fileprovider", f
                            )
                            val i = Intent(Intent.ACTION_SEND).apply {
                                type = "text/csv"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            ctx.startActivity(Intent.createChooser(i, "导出账单"))
                        }
                    }
                )
                SettingRow(
                    "记录留痕",
                    "查看已删除或已忽略的账单和操作历史",
                    glyph = "痕",
                    glyphColor = Shiji.colors.brand,
                    trailing = { Text("查看", style = MaterialTheme.typography.labelLarge, color = Shiji.colors.brand) },
                    onClick = onOpenHistory
                )
                SettingRow(
                    "清空全部记录",
                    "永久删除账单、留痕和诊断，保留账户与订阅",
                    glyph = "清",
                    glyphColor = Shiji.colors.income,
                    trailing = { Text("清空", style = MaterialTheme.typography.labelLarge, color = Shiji.colors.income) },
                    onClick = { showClear = true }
                )
            }
        }

        item {
            SoftCard(padding = 0.dp) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    SectionTitle("支持的识别场景")
                }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    CoverageRow("支付渠道", listOf("微信支付", "支付宝", "云闪付", "银行卡", "京东", "美团", "淘宝", "拼多多", "滴滴", "抖音", "Apple"))
                    Spacer(Modifier.height(10.dp))
                    CoverageRow("交易类型", listOf("消费", "收入", "转账", "红包收发", "退款", "信用卡还款", "订阅扣款", "AA 收款", "报销"))
                    Spacer(Modifier.height(10.dp))
                    CoverageRow("识别来源", listOf("通知栏", "支付识屏", "银行短信", "系统分享", "手动记账"))
                }
                Spacer(Modifier.height(10.dp))
            }
        }

        item {
            Column(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("拾记 ShiJi  v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelMedium, color = Shiji.colors.ink2)
                Spacer(Modifier.height(3.dp))
                Text(
                    "本地优先 · 账本存储在本机 SQLite",
                    style = MaterialTheme.typography.labelSmall,
                    color = Shiji.colors.ink3
                )
            }
        }
    }

    if (showAdb) {
        val clipboard = LocalClipboardManager.current
        val cmds = remember { ShellGrant.adbCommands(ctx) }
        AlertDialog(
            onDismissRequest = { showAdb = false },
            containerColor = Shiji.colors.surface,
            title = { Text("ADB 授权命令", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "在电脑上执行（需装好 adb 并开启 USB 调试）：",
                        style = MaterialTheme.typography.bodySmall,
                        color = Shiji.colors.ink2
                    )
                    Spacer(Modifier.height(8.dp))
                    SelectionContainer {
                        Text(
                            cmds,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                lineHeight = 15.sp
                            ),
                            color = Shiji.colors.ink2
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "命令用于配置通知使用权、支付识屏、电池白名单及后台运行。仅在你希望启用这些权限时执行，执行后请核对上方状态。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Shiji.colors.ink3
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(cmds))
                    Toast.makeText(ctx, "已复制", Toast.LENGTH_SHORT).show()
                }) { Text("复制", color = Shiji.colors.brand) }
            },
            dismissButton = {
                TextButton(onClick = { showAdb = false }) { Text("关闭", color = Shiji.colors.ink3) }
            }
        )
    }

    if (showBudget) BudgetDialog { showBudget = false }
    if (showAi) AiConfigDialog(onDismiss = { showAi = false })

    val summary = pendingSummary
    val json = pendingJson
    if (summary != null && json != null) {
        AlertDialog(
            onDismissRequest = { pendingJson = null; pendingSummary = null },
            containerColor = Shiji.colors.surface,
            title = { Text("恢复备份", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column {
                    Text(
                        "备份时间：${Fmt.fullDate(summary.exportedAt)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Shiji.colors.ink2
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "包含 ${summary.accounts} 个账户 · ${summary.txns} 条流水 · ${summary.subs} 个订阅",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Shiji.colors.ink2
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "「覆盖恢复」会替换当前账户、流水及留痕；「合并导入」会跳过重复记录，保留现有数据。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Shiji.colors.ink3
                    )
                }
            },
            confirmButton = {
                Row {
                    TextButton(onClick = {
                        pendingJson = null; pendingSummary = null
                        scope.launch {
                            val r = withContext(Dispatchers.IO) {
                                runCatching { Backup.restore(json, replace = true) }
                            }
                            Toast.makeText(
                                ctx,
                                r.fold(
                                    { "已覆盖恢复 ${it.accounts} 账户 / ${it.txns} 条流水" },
                                    { "恢复失败：${it.message}" }
                                ),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }) { Text("覆盖恢复", color = Shiji.colors.income) }
                    TextButton(onClick = {
                        pendingJson = null; pendingSummary = null
                        scope.launch {
                            val r = withContext(Dispatchers.IO) {
                                runCatching { Backup.restore(json, replace = false) }
                            }
                            Toast.makeText(
                                ctx,
                                r.fold(
                                    { "已合并 ${it.txns} 条流水，跳过 ${it.skipped} 条重复" },
                                    { "导入失败：${it.message}" }
                                ),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }) { Text("合并导入", color = Shiji.colors.brand) }
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingJson = null; pendingSummary = null }) {
                    Text("取消", color = Shiji.colors.ink3)
                }
            }
        )
    }

    if (showClear) ConfirmDialog(
        title = "清空全部记录？",
        body = "将永久删除所有流水、待确认记录、留痕和识别诊断。账户余额按初始余额重新计算。该操作不可撤销。",
        confirm = "清空",
        onConfirm = { Repo.clearAll(); showClear = false },
        onDismiss = { showClear = false }
    )

}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun CoverageRow(title: String, items: List<String>) {
    Column {
        Text(title, style = MaterialTheme.typography.labelSmall, color = Shiji.colors.ink3)
        Spacer(Modifier.height(5.dp))
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items.forEach { Tag(it, Shiji.colors.ink2) }
        }
    }
}

@Composable
private fun BudgetDialog(onDismiss: () -> Unit) {
    var value by remember {
        mutableStateOf(Settings.budgetCents.takeIf { it > 0 }?.let {
            java.math.BigDecimal.valueOf(it, 2).stripTrailingZeros().toPlainString()
        }.orEmpty())
    }
    val cents = value.toBigDecimalOrNull()?.movePointRight(2)?.toLong() ?: 0L
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Shiji.colors.surface,
        title = { Text("月度预算", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("按自然月统计已入账支出，转账和还款不计入预算。",
                    style = MaterialTheme.typography.bodyMedium, color = Shiji.colors.ink2)
                LedgerField(
                    value,
                    { next ->
                        if (next.matches(Regex("""[0-9]{0,9}(?:\.[0-9]{0,2})?"""))) value = next
                    },
                    "预算金额（元）",
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal
                )
                if (Settings.monthlyBudgetOn) {
                    TextButton(onClick = {
                        Settings.updateBudget(Settings.budgetCents, false)
                        onDismiss()
                    }) { Text("关闭预算", color = Shiji.colors.ink2) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = cents > 0L, onClick = {
                Settings.updateBudget(cents)
                onDismiss()
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AiConfigDialog(onDismiss: () -> Unit) {
    var provider by remember { mutableStateOf(Settings.aiProvider) }
    var base by remember { mutableStateOf(Settings.aiBaseUrl) }
    var model by remember { mutableStateOf(Settings.aiModel) }
    var key by remember { mutableStateOf(Settings.aiKey) }
    var testing by remember { mutableStateOf(false) }
    var testMsg by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    val scope = rememberCoroutineScope()
    val vendor = AiVendors.of(provider)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Shiji.colors.surface,
        title = { Text("云端 AI 配置", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Muted("选厂商即自动填好调用地址与默认模型，只需补一个 API Key。", maxLines = 2)
                Spacer(Modifier.height(10.dp))
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AiVendors.list.forEach { v ->
                        FilterPill(v.name, provider == v.key) {
                            provider = v.key
                            if (v.key != "custom") {
                                base = v.baseUrl
                                model = v.model
                                testMsg = null
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Muted(vendor.note, maxLines = 2)
                Spacer(Modifier.height(10.dp))
                LedgerField(
                    base,
                    {
                        base = it
                        testMsg = null
                        if (provider != "custom") provider = AiVendors.match(it, model).key
                    },
                    "调用地址，如 https://api.deepseek.com/v1"
                )
                Spacer(Modifier.height(8.dp))
                LedgerField(
                    model,
                    {
                        model = it
                        testMsg = null
                        if (provider != "custom") provider = AiVendors.match(base, it).key
                    },
                    "模型名，如 deepseek-chat"
                )
                Spacer(Modifier.height(8.dp))
                LedgerField(key, { key = it; testMsg = null }, "API Key（仅保存在本机）")
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        testing = true
                        testMsg = null
                        scope.launch {
                            val r = AiClassifier.testConnection(base, model, key)
                            testMsg = r.ok to r.message
                            testing = false
                        }
                    }, enabled = !testing) {
                        Text(
                            if (testing) "测试中…" else "测试连接",
                            color = if (testing) Shiji.colors.ink3 else Shiji.colors.brand
                        )
                    }
                    if (testing) {
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            color = Shiji.colors.brand,
                            strokeWidth = 2.dp
                        )
                    }
                }
                testMsg?.let { (ok, msg) ->
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ok) Shiji.colors.brand else Shiji.colors.income
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "已开启且缺少商户、分类或置信度偏低时，" +
                        "会将相关交易文字发送给该端点。可在设置中开启敏感信息遮盖。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Shiji.colors.ink3
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                Settings.updateAiProvider(provider)
                Settings.updateAiBaseUrl(base.trim())
                Settings.updateAiModel(model.trim())
                Settings.updateAiKey(key.trim())
                onDismiss()
            }) { Text("保存", color = Shiji.colors.brand) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = Shiji.colors.ink3) }
        }
    )
}

@Composable
private fun ConfirmDialog(
    title: String,
    body: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Shiji.colors.surface,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = { Text(body, style = MaterialTheme.typography.bodyMedium, color = Shiji.colors.ink2) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(confirm, color = Shiji.colors.income) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = Shiji.colors.ink3) } }
    )
}
