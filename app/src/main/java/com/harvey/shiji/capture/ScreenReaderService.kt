package com.harvey.shiji.capture

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.Display
import com.harvey.shiji.data.Settings
import com.harvey.shiji.data.Source
import com.harvey.shiji.data.CaptureLog
import com.harvey.shiji.parse.ScreenGate
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions

/**
 * 识屏通道：在支付类 App 的「支付成功 / 转账成功 / 账单详情」页面读取屏幕文案，
 * 补足「没有通知」的场景（微信零钱转账、App 内余额支付、部分银行的站内转账）。
 *
 * 设计约束：
 * 1. 只对白名单包名读取窗口内容，其余应用一律不读；
 * 2. 锁屏 / 息屏时不读取；
 * 3. 真正的「是不是一笔交易」判断交给 [com.harvey.shiji.parse.ScreenGate] 与
 *    [CapturePipeline]，识屏只负责「把文字递进来」。
 *
 * 为什么要多次抓取：
 * 支付成功页（尤其微信小程序 / 支付宝的 WebView）在
 * `TYPE_WINDOW_STATE_CHANGED` 抛出时通常还没渲染完，此时 `rootInActiveWindow`
 * 要么是上一页、要么只有骨架文案。早期实现只抓一次，于是大量真实支付被"读到了空页面"。
 * 现在对同一页面在 0 / 400 / 900ms 各抓一次，用文案指纹去重保证只提交一次。
 */
class ScreenReaderService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private val lastScheduleAt = HashMap<String, Long>()
    private val lastSubmitted = HashMap<String, Pair<Int, Long>>()
    private val lastEventDiagnostic = HashMap<String, Long>()
    private val lastOcrAt = HashMap<String, Long>()
    private val ocrDelegate = lazy { TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build()) }
    private val ocr by ocrDelegate
    private var ocrBusy = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        connected = true
        Log.d(TAG, "screen reader connected")
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        connected = false
        handler.removeCallbacksAndMessages(null)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        connected = false
        handler.removeCallbacksAndMessages(null)
        if (ocrDelegate.isInitialized()) runCatching { ocr.close() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        if (!Settings.screenCapture) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName) return
        if (!isWatched(pkg)) return
        if (!screenInteractive()) return

        val now = SystemClock.elapsedRealtime()
        if (now - (lastEventDiagnostic[pkg] ?: -60_000L) >= 60_000L) {
            lastEventDiagnostic[pkg] = now
            diagnose(pkg, "收到支付应用窗口事件，正在读取页面")
        }
        // 某些自绘页面的活动窗口根节点几乎为空，但事件节点仍暴露当前区域的文字。
        e.source?.takeIf { it.packageName?.toString() == pkg }?.let { sourceNode ->
            val eventText = runCatching { collectText(sourceNode) }.getOrDefault("")
            if (eventText.length >= 8 && matchesNodeLayout(sourceNode, eventText, pkg)) {
                submitText(pkg, eventText)
            }
        }
        val last = lastScheduleAt[pkg] ?: 0L
        if (now - last < SCHEDULE_GAP_MS) return
        lastScheduleAt[pkg] = now
        if (lastScheduleAt.size > 32) {
            lastScheduleAt.entries.removeAll { now - it.value > 10_000L }
        }

        for (delay in CAPTURE_DELAYS) {
            handler.postDelayed({ capture(pkg, delay == CAPTURE_DELAYS.last()) }, delay)
        }
    }

    /** 抓一次当前窗口；页面已经跳走或内容没变则跳过。 */
    private fun capture(expectedPkg: String, allowOcr: Boolean) {
        if (!Settings.screenCapture) return
        if (!screenInteractive()) return
        val root = rootInActiveWindow ?: run {
            diagnose(expectedPkg, "识屏事件已触发，但系统未提供当前窗口内容")
            return
        }
        val pkg = root.packageName?.toString() ?: run {
            diagnose(expectedPkg, "识屏事件已触发，但当前窗口没有应用标识")
            return
        }
        if (pkg != expectedPkg) {
            diagnose(expectedPkg, "识屏事件已触发，但当前窗口已切换")
            return
        }

        val text = runCatching { collectText(root) }.getOrDefault("")
        if (text.length < 8) {
            diagnose(pkg, "识屏事件已触发，但页面仅可读取 ${text.length} 字（根节点子项 ${root.childCount} 个）")
            if (allowOcr) captureWithOcr(pkg)
            return
        }

        if (matchesNodeLayout(root, text, pkg)) submitText(pkg, text)
        else if (allowOcr && ScreenGate.looksLikePayment(text, pkg)) captureWithOcr(pkg)
    }

    private fun captureWithOcr(pkg: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || ocrBusy) return
        val now = SystemClock.elapsedRealtime()
        if (now - (lastOcrAt[pkg] ?: -5_000L) < 5_000L) return
        lastOcrAt[pkg] = now
        ocrBusy = true
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(result: ScreenshotResult) {
                val buffer = result.hardwareBuffer
                val bitmap = try {
                    runCatching {
                        Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                            ?.copy(Bitmap.Config.ARGB_8888, false)
                    }.getOrNull()
                } finally {
                    buffer.close()
                }
                if (bitmap == null || rootInActiveWindow?.packageName?.toString() != pkg) {
                    bitmap?.recycle()
                    ocrBusy = false
                    return
                }
                ocr.process(InputImage.fromBitmap(bitmap, 0))
                    .addOnSuccessListener { resultText ->
                        if (rootInActiveWindow?.packageName?.toString() == pkg) {
                            val text = resultText.text.take(MAX_CHARS)
                            val lines = resultText.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                                line.boundingBox?.let { box ->
                                    ScreenGate.ImageLine(line.text, box.centerX(), box.centerY())
                                }
                            }
                            if (ScreenGate.looksLikeResultImage(text, pkg, lines, bitmap.width, bitmap.height)) {
                                submitText(pkg, text)
                            } else {
                                diagnose(pkg, "本机识图完成，但未匹配已知交易结果页（${text.length} 字）")
                            }
                        }
                    }
                    .addOnFailureListener { diagnose(pkg, "本机识图失败：${it.javaClass.simpleName}") }
                    .addOnCompleteListener { bitmap.recycle(); ocrBusy = false }
            }

            override fun onFailure(errorCode: Int) {
                ocrBusy = false
                diagnose(pkg, if (errorCode == ERROR_TAKE_SCREENSHOT_SECURE_WINDOW)
                    "支付应用禁止系统截图，无法识图" else "系统截图失败（代码 $errorCode）")
            }
        })
    }

    private fun submitText(pkg: String, text: String) {
        val fingerprint = normalise(text).hashCode()
        val now = SystemClock.elapsedRealtime()
        val prev = lastSubmitted[pkg]
        if (prev != null && prev.first == fingerprint && now - prev.second < SAME_TEXT_TTL_MS) return
        lastSubmitted[pkg] = fingerprint to now
        if (lastSubmitted.size > 32) {
            lastSubmitted.entries.removeAll { now - it.value.second > SAME_TEXT_TTL_MS }
        }

        Log.d(TAG, "screen text pkg=$pkg len=${text.length} text=${text.take(160)}")
        CapturePipeline.submit(text, pkg, Source.SCREEN, System.currentTimeMillis())
    }

    private fun diagnose(pkg: String, reason: String) {
        CaptureLog.record(
            CaptureLog.Entry(
                at = System.currentTimeMillis(), source = Source.SCREEN.label,
                pkg = pkg, text = reason, status = CaptureLog.STATUS_SKIPPED, reason = reason
            )
        )
    }

    /** 广度优先抓取可见文本，限制节点数与总长度，避免大列表页面卡顿。 */
    private fun collectText(root: AccessibilityNodeInfo): String {
        val sb = StringBuilder()
        val seen = HashSet<String>()
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(root to 0)
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_NODES) {
            val (node, depth) = queue.removeFirst()
            visited++
            append(sb, seen, node.text?.toString())
            append(sb, seen, node.contentDescription?.toString())
            if (depth < MAX_DEPTH) {
                for (i in 0 until node.childCount) {
                    val child = node.getChild(i) ?: continue
                    queue.add(child to depth + 1)
                }
            }
            if (sb.length > MAX_CHARS) break
        }
        return sb.toString()
    }

    private fun matchesNodeLayout(root: AccessibilityNodeInfo, text: String, pkg: String): Boolean {
        if (!ScreenGate.looksLikePayment(text, pkg)) return false
        val lines = mutableListOf<ScreenGate.ImageLine>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited++ < MAX_NODES) {
            val node = queue.removeFirst()
            val value = node.text?.toString()?.trim().orEmpty().ifEmpty {
                node.contentDescription?.toString()?.trim().orEmpty()
            }
            if (value.isNotEmpty() && value.length <= 80) {
                val bounds = Rect()
                node.getBoundsInScreen(bounds)
                if (!bounds.isEmpty) lines.add(ScreenGate.ImageLine(value, bounds.centerX(), bounds.centerY()))
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
        }
        val display = resources.displayMetrics
        return ScreenGate.looksLikeResultImage(text, pkg, lines, display.widthPixels, display.heightPixels)
    }

    /**
     * 单条文本上限放到 120 字：商户名带分店后缀（如「星巴克咖啡（国贸店）三层」）时，
     * 原来的 48 字上限会把它整条丢掉，导致「缺商户 → 进待确认」。
     */
    private fun append(sb: StringBuilder, seen: MutableSet<String>, raw: String?) {
        val s = raw?.trim()?.replace(Regex("\\s+"), " ") ?: return
        if (s.isEmpty() || s.length > 120) return
        if (!seen.add(s)) return
        if (sb.isNotEmpty()) sb.append(' ')
        sb.append(s)
    }

    private fun normalise(text: String): String =
        text.replace(Regex("\\s+"), "").replace(Regex("\\d{1,2}:\\d{2}"), "")

    private fun screenInteractive(): Boolean {
        val pm = getSystemService(PowerManager::class.java) ?: return true
        if (!pm.isInteractive) return false
        val km = getSystemService(KeyguardManager::class.java) ?: return true
        return !km.isKeyguardLocked
    }

    companion object {
        private const val TAG = "ShijiScreen"

        /** 同一包名 300ms 内只安排一轮抓取，避免 CONTENT_CHANGED 事件风暴。 */
        private const val SCHEDULE_GAP_MS = 300L

        /** 页面渲染通常滞后于窗口事件，分三次抓以提高拿到完整文案的概率。 */
        private val CAPTURE_DELAYS = longArrayOf(0L, 400L, 900L)

        /**
         * 同一份文案在该时长内只提交一次。
         * 原值 90 秒过长：连买两杯同样价格的咖啡会被当成重复而漏记。
         * 支付页停留通常 2–5 秒，15 秒足够挡住重复提交。
         */
        private const val SAME_TEXT_TTL_MS = 15_000L

        private const val MAX_NODES = 240
        private const val MAX_DEPTH = 26
        private const val MAX_CHARS = 1600

        @Volatile
        var connected: Boolean = false
            private set

        /** 只在这些包名里读取屏幕，其余应用完全不读。 */
        private val WATCHED = setOf(
            "com.tencent.mm",                       // 微信
            "com.eg.android.AlipayGphone",          // 支付宝
            "com.unionpay",                         // 云闪付
            "com.jingdong.app.mall",                // 京东
            "com.taobao.taobao", "com.tmall.wireless",
            "com.sankuai.meituan", "com.sankuai.meituan.takeoutnew",
            "com.xunmeng.pinduoduo",
            "com.sdu.didi.psnger",
            "com.ss.android.ugc.aweme",
            "com.icbc", "com.icbc.iphoneclient",
            "cmb.pb",                               // 招商银行
            "com.chinamworld.main",                 // 建设银行
            "com.android.bankabc",                  // 农业银行
            "com.bankcomm.Bankcomm",                // 交通银行
            "com.spdb.mobilebank.per",              // 浦发
            "com.cib.cibmb",                        // 兴业
            "com.cmbc.cc.mbank", "cn.com.cmbc.newmbank",
            "com.pingan.paces.ccms",                // 平安
            "com.ecitic.bank.mobile",               // 中信
            "com.cebbank.mobile.cemb",              // 光大
            "com.psbc.mobilebank",                  // 邮储
            "com.hxb.mobile.client",                // 华夏
            "com.cgbchina.xpt",                     // 广发
            "com.bank.ecitic", "com.boc.bocsoft.mobile.bocmobile"
        )

        fun isWatched(pkg: String): Boolean {
            if (pkg in WATCHED) return true
            val p = pkg.lowercase()
            return p.contains("bank") || p.contains("alipay") || p.contains("wallet") ||
                p.contains("unionpay")
        }

    }
}
