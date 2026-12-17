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
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.harvey.shiji.data.CaptureLog
import com.harvey.shiji.data.Settings
import com.harvey.shiji.data.Source
import com.harvey.shiji.parse.ScreenGate
import com.harvey.shiji.parse.ScreenGate.ImageLine

/** 只处理支持的前台窗口。窗口、开关或锁屏状态变化时丢弃旧的异步结果。 */
class ScreenReaderService : AccessibilityService() {
    private class Page(val pkg: String, val id: Int) {
        var lastSchedule = -10_000L
        var lastOcr = -10_000L
        var submitted: Pair<ScreenGate.Scene, Long>? = null
        var candidate: ScreenGate.Match? = null
        var conflict = false
    }

    private val handler = Handler(Looper.getMainLooper())
    private var current: Page? = null
    private var reading: Page? = null
    private var excluded: Pair<String, Int>? = null
    private val ocrDelegate = lazy { TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build()) }
    private val ocr by ocrDelegate

    override fun onServiceConnected() {
        super.onServiceConnected()
        connected = true
    }

    private fun invalidatePage() {
        current = null
        handler.removeCallbacksAndMessages(null)
    }

    override fun onInterrupt() = invalidatePage()

    override fun onUnbind(intent: Intent?): Boolean {
        connected = false
        invalidatePage()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        connected = false
        invalidatePage()
        if (ocrDelegate.isInitialized()) runCatching { ocr.close() }
        super.onDestroy()
    }

    private fun allowed() = connected && Settings.autoCapture && Settings.screenCapture &&
        getSystemService(PowerManager::class.java)?.isInteractive == true &&
        getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false

    private fun activeRoot(page: Page): AccessibilityNodeInfo? {
        if (current !== page || !allowed()) return null
        return runCatching { rootInActiveWindow }.getOrNull()?.takeIf {
            it.windowId == page.id && it.packageName?.toString() == page.pkg
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        val pkg = e.packageName?.toString() ?: return
        val windowChange = e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (!ScreenGate.supports(pkg) || !allowed()) {
            if (windowChange && current != null) invalidatePage()
            return
        }
        val window = pkg to e.windowId
        if (windowChange) {
            excluded = if (excludedWindow.containsMatchIn(e.className?.toString().orEmpty())) window else null
        }
        if (excluded == window) {
            invalidatePage()
            return
        }
        val page = current?.takeIf { it.pkg == pkg && it.id == e.windowId } ?: run {
            invalidatePage()
            Page(pkg, e.windowId).also { current = it }
        }
        val now = SystemClock.elapsedRealtime()
        if (now - page.lastSchedule < 350L) return
        page.lastSchedule = now

        // 事件源有时比根节点多出一块已渲染的文字。只在同一活动窗口内补充。
        val root = activeRoot(page)
        if (root != null) {
            val eventNode = runCatching { e.source }.getOrNull()?.takeIf {
                it.windowId == page.id && it.packageName?.toString() == pkg
            }
            inspect(page, root, eventNode, false, initial = true)
        }
        // 首帧可能只有应用启动画面。先等文字，最后一次再做截图判断。
        handler.postDelayed({ capture(page, false) }, 360L)
        handler.postDelayed({ capture(page, true) }, 850L)
    }

    private fun capture(page: Page, allowOcr: Boolean) {
        val root = activeRoot(page) ?: return
        inspect(page, root, null, allowOcr)
    }

    private fun rejectConflict(page: Page) {
        page.candidate = null
        if (!page.conflict) diagnose(page, "同一结果页出现不同金额或收支方向，已跳过，请手动核对")
        page.conflict = true
    }

    private fun inspect(
        page: Page, root: AccessibilityNodeInfo, extra: AccessibilityNodeInfo?, allowOcr: Boolean,
        initial: Boolean = false
    ) {
        val lines = runCatching { collectLines(root, extra, page.pkg) }.getOrNull() ?: return
        val text = lines.joinToString("\n") { it.text }
        val display = resources.displayMetrics
        val assessment = ScreenGate.inspectResult(text, page.pkg, lines, display.widthPixels, display.heightPixels)
        if (assessment.conflict) return rejectConflict(page)
        if (page.conflict) {
            // 同一窗口可能重复派发事件，必须先离开冲突结果页再接受下一笔。
            if (!initial && text.isNotBlank() && !ScreenGate.mayNeedOcr(text, page.pkg)) invalidatePage()
            return
        }
        val hit = assessment.hit
        // 前两次只收集候选，最后一次仍在同一结果页才提交，避免漏掉稍后出现的第二个金额或失败提示。
        val earlier = page.candidate
        if (earlier != null && hit != null &&
            (earlier.amountCents != hit.amountCents || earlier.scene != hit.scene)) {
            return rejectConflict(page)
        }
        if (initial || !allowOcr) {
            page.candidate = hit
            return
        }
        page.candidate = null
        if (hit != null) {
            submit(page, hit, false)
            return
        }
        if (!ScreenGate.mayNeedOcr(text, page.pkg)) {
            // 同一 WebView 可从支付结果返回到收银台，下一笔同额交易要重新判定。
            page.submitted = null
            return
        }
        if (page.submitted != null && text.isBlank()) return
        when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.R ->
                diagnose(page, "文字不足，本机截图识字需要 Android 11 或更高版本")
            !Settings.localOcr -> diagnose(page, "文字不足，已关闭本机截图识字")
            else -> captureWithOcr(page, retry = false)
        }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.R)
    private fun captureWithOcr(page: Page, retry: Boolean) {
        if (page.conflict || !Settings.localOcr || activeRoot(page) == null) return
        if (reading != null) {
            if (!retry && reading !== page) scheduleRetry(page)
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (!retry && now - page.lastOcr < 5_000L) return
        page.lastOcr = now
        reading = page
        val callback = object : TakeScreenshotCallback {
            override fun onSuccess(result: ScreenshotResult) {
                val buffer = result.hardwareBuffer
                val bitmap = try {
                    if (!Settings.localOcr || activeRoot(page) == null) null else runCatching {
                        Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                    }.getOrNull()
                } finally {
                    buffer.close()
                }
                if (bitmap == null) {
                    reading = null
                    return
                }
                try {
                    ocr.process(InputImage.fromBitmap(bitmap, 0)).addOnCompleteListener(mainExecutor) { task ->
                        try {
                            reading = null
                            if (!Settings.localOcr || activeRoot(page) == null) return@addOnCompleteListener
                            if (!task.isSuccessful) {
                                diagnose(page, "本机识图失败，请稍后重试")
                                return@addOnCompleteListener
                            }
                            val lines = imageLines(task.result)
                            val text = lines.joinToString("\n") { it.text }.take(MAX_CHARS)
                            if (page.conflict) return@addOnCompleteListener
                            val assessment = ScreenGate.inspectResult(text, page.pkg, lines, bitmap.width, bitmap.height)
                            if (assessment.conflict) {
                                rejectConflict(page)
                                return@addOnCompleteListener
                            }
                            val hit = assessment.hit
                            if (hit != null) {
                                if (bitmap.width >= 900) verifyUnit(page, bitmap, hit)
                                else submit(page, hit, true)
                            } else {
                                // 截到过渡帧时，识字结果可能仅包含时间和信号图标。
                                val body = lines.filter { it.centerY in (bitmap.height / 12)..(bitmap.height * 9 / 10) }
                                    .joinToString(" ") { it.text }
                                if (!retry && ScreenGate.mayNeedOcr(body, page.pkg)) scheduleRetry(page)
                                else diagnose(page, if (body.isBlank()) "本机识图未读到页面正文"
                                    else "本机识图未匹配明确的成功状态和唯一实付金额")
                            }
                        } finally {
                            bitmap.recycle()
                        }
                    }
                } catch (_: Exception) {
                    bitmap.recycle()
                    reading = null
                    diagnose(page, "本机识图组件暂不可用")
                }
            }

            override fun onFailure(errorCode: Int) {
                reading = null
                if (!Settings.localOcr || activeRoot(page) == null) return
                when {
                    errorCode == ERROR_TAKE_SCREENSHOT_SECURE_WINDOW ->
                        diagnose(page, "该窗口禁止系统截图，无法识图")
                    !retry && errorCode == ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT -> scheduleRetry(page)
                    else -> diagnose(page, "系统截图失败（代码 $errorCode）")
                }
            }
        }
        try {
            if (Build.VERSION.SDK_INT >= 34) takeScreenshotOfWindow(page.id, mainExecutor, callback)
            else takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, callback)
        } catch (_: Exception) {
            reading = null
            diagnose(page, "系统未允许本次截图")
        }
    }

    private fun imageLines(result: Text): List<ImageLine> =
        result.textBlocks.asSequence().flatMap { it.lines.asSequence() }
            .mapNotNull { line ->
                line.boundingBox?.let { ImageLine(line.text.take(120), it.centerX(), it.centerY()) }
            }.take(MAX_NODES).toList()

    /** 缩放同一帧核对金额、方向和单位，不再向系统申请截图。 */
    private fun verifyUnit(page: Page, bitmap: Bitmap, first: ScreenGate.Match) {
        val scaled = runCatching {
            Bitmap.createScaledBitmap(bitmap, 720, (bitmap.height * 720 / bitmap.width).coerceAtLeast(1), true)
        }.getOrNull()
        if (scaled == null) {
            submit(page, first, true)
            return
        }
        reading = page
        try {
            ocr.process(InputImage.fromBitmap(scaled, 0)).addOnCompleteListener(mainExecutor) { task ->
                reading = null
                try {
                    if (!Settings.localOcr || activeRoot(page) == null) return@addOnCompleteListener
                    if (page.conflict) return@addOnCompleteListener
                    val check = if (task.isSuccessful) ScreenGate.inspectResult(
                        task.result.text.take(MAX_CHARS), page.pkg, imageLines(task.result), scaled.width, scaled.height
                    ) else null
                    val verified = ScreenGate.verifyUnit(first, check?.hit)
                    if (check?.conflict == true || verified == null) rejectConflict(page)
                    else submit(page, verified, true)
                } finally {
                    scaled.recycle()
                }
            }
        } catch (_: Exception) {
            reading = null
            scaled.recycle()
            submit(page, first, true)
        }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.R)
    private fun scheduleRetry(page: Page) {
        handler.postDelayed({
            if (page.conflict || page.submitted != null || !Settings.localOcr) return@postDelayed
            val root = activeRoot(page) ?: return@postDelayed
            val nodes = runCatching { collectLines(root, null, page.pkg) }.getOrNull() ?: return@postDelayed
            val text = nodes.joinToString("\n") { it.text }
            if (!ScreenGate.mayNeedOcr(text, page.pkg)) return@postDelayed
            val display = resources.displayMetrics
            val result = ScreenGate.inspectResult(text, page.pkg, nodes, display.widthPixels, display.heightPixels)
            when {
                result.conflict -> rejectConflict(page)
                result.hit != null -> submit(page, result.hit, false)
                else -> captureWithOcr(page, retry = true)
            }
        }, 850L)
    }

    private fun submit(page: Page, hit: ScreenGate.Match, fromOcr: Boolean) {
        val key = hit.scene to hit.amountCents
        if (page.conflict || page.submitted == key) return
        val root = activeRoot(page) ?: return
        if (fromOcr) {
            if (!Settings.localOcr) return
            // 截图识字期间页面节点可能已补全，冲突、聊天或已经离开的页面不能再提交。
            val lines = runCatching { collectLines(root, null, page.pkg) }.getOrNull() ?: return
            val text = lines.joinToString("\n") { it.text }
            if (!ScreenGate.mayNeedOcr(text, page.pkg)) return
            val display = resources.displayMetrics
            val result = ScreenGate.inspectResult(text, page.pkg, lines, display.widthPixels, display.heightPixels)
            val fresh = result.hit
            if (result.conflict || fresh != null && (fresh.scene != hit.scene || fresh.amountCents != hit.amountCents)) {
                return rejectConflict(page)
            }
        }
        page.submitted = key
        CapturePipeline.submitScreen(page.pkg, hit, fromOcr)
    }

    private fun diagnose(page: Page, reason: String) {
        if (current !== page || !allowed()) return
        CaptureLog.record(CaptureLog.Entry(
            at = System.currentTimeMillis(), source = Source.SCREEN.label, pkg = page.pkg,
            text = "", status = CaptureLog.STATUS_SKIPPED, reason = reason
        ))
    }

    /** 一次有界遍历，同时保留坐标和文字。密码、编辑框、外部节点和不可见内容不作证据。 */
    private fun collectLines(
        root: AccessibilityNodeInfo, extra: AccessibilityNodeInfo?, pkg: String
    ): List<ImageLine>? {
        val result = linkedSetOf<ImageLine>()
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(root to 0)
        if (extra != null && extra != root) queue.add(extra to 0)
        var visited = 0
        var chars = 0
        while (queue.isNotEmpty() && visited++ < MAX_NODES && chars < MAX_CHARS) {
            val (node, depth) = queue.removeFirst()
            if (node.packageName?.toString()?.let { it != pkg } == true) continue
            if (node.isVisibleToUser) {
                if (node.isPassword || node.isEditable) return null
                val bounds = Rect()
                node.getBoundsInScreen(bounds)
                if (!bounds.isEmpty) {
                    for (cs in listOfNotNull(node.text, node.contentDescription)) {
                        val value = cs.toString().trim()
                        if (value.length in 1..120 &&
                            result.add(ImageLine(value, bounds.centerX(), bounds.centerY()))) chars += value.length
                    }
                }
            }
            if (depth < 26) {
                for (i in 0 until minOf(node.childCount, MAX_NODES - queue.size)) {
                    node.getChild(i)?.let { queue.add(it to depth + 1) }
                }
            }
        }
        return result.toList()
    }

    companion object {
        private const val MAX_NODES = 240
        private const val MAX_CHARS = 2000
        private val excludedWindow = Regex("""ChattingUI|ChattingActivity|ImageGallery|ImagePreview|PhotoViewer|GalleryUI|AlbumPreview""", RegexOption.IGNORE_CASE)
        @Volatile var connected: Boolean = false
            private set
    }
}
