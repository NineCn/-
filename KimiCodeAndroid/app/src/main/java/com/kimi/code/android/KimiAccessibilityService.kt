package com.kimi.code.android

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

class KimiAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile var instance: KimiAccessibilityService? = null

        fun isEnabled(context: Context): Boolean {
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
            val services = am.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            return services.any { it.resolveInfo.serviceInfo.packageName == context.packageName }
        }
    }

    private val gestureLock = Object()
    private val mainHandler = Handler(Looper.getMainLooper())

    private val nodeIoLock = Object()
    private fun runNodesIo(block: () -> Unit) {
        synchronized(nodeIoLock) {
            if (instance !== this) return
            block()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        PhoneControlOverlay.onAccessibilityConnected(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // 主线程只做本地浅拷贝/标记投递：窗口查询与控件 bounds 读取都在后台线程完成，主线程零 Binder IPC。
        if (event == null || instance !== this) return
        try {
            when (event.eventType) {
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> PhoneControlOverlay.requestImmediateKbSample()
                AccessibilityEvent.TYPE_VIEW_CLICKED -> PhoneControlOverlay.requestClickGazeFromEvent(event)
            }
        } catch (_: Throwable) {
        }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) instance = null
        PhoneControlOverlay.onServiceStopped(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        PhoneControlOverlay.onServiceStopped(this)
        super.onDestroy()
    }

    fun takeScreenshotJpegBase64(maxWidth: Int = 540): Pair<String, String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            throw IllegalStateException("当前系统版本低于 Android 11，不支持无障碍截屏")
        }
        val outB64 = AtomicReference<String>("")
        val outInfo = AtomicReference<String>("")
        val errorMsg = AtomicReference<String?>(null)
        val latch = CountDownLatch(1)
        val mainExecutor = java.util.concurrent.Executor { r: Runnable -> mainHandler.post(r) }
        takeScreenshot(
            android.view.Display.DEFAULT_DISPLAY,
            mainExecutor,
            object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    try {
                        val hwBmp = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                        result.hardwareBuffer.close()
                        if (hwBmp == null) {
                            errorMsg.set("截屏位图为空")
                        } else {
                            val soft = hwBmp.copy(Bitmap.Config.ARGB_8888, false) ?: hwBmp
                            val fullW = soft.width
                            val fullH = soft.height
                            val targetW = maxWidth.coerceIn(240, fullW)
                            val targetH = (fullH.toFloat() * targetW / fullW).roundToInt().coerceAtLeast(1)
                            val scaled = if (targetW == fullW) soft else Bitmap.createScaledBitmap(soft, targetW, targetH, true)
                            val baos = ByteArrayOutputStream(65536)
                            scaled.compress(Bitmap.CompressFormat.JPEG, 70, baos)
                            outB64.set(Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP))
                            val sx = trimNum(fullW.toFloat() / scaled.width)
                            val sy = trimNum(fullH.toFloat() / scaled.height)
                            outInfo.set("图像尺寸 ${scaled.width}x${scaled.height}（原屏 ${fullW}x${fullH}；若按图中像素估点，屏幕坐标 = 图中坐标 × $sx（y 向 × $sy），更推荐直接用返回的控件中心坐标）")
                            if (scaled !== soft) scaled.recycle()
                            if (soft !== hwBmp) soft.recycle()
                            hwBmp.recycle()
                        }
                    } catch (e: Throwable) {
                        errorMsg.set(e.message ?: e.toString())
                    } finally {
                        latch.countDown()
                    }
                }

                override fun onFailure(errorCode: Int) {
                    errorMsg.set("截屏失败（错误码 $errorCode），部分隐私页面系统禁止截屏")
                    latch.countDown()
                }
            },
        )
        val completed = try {
            latch.await(4, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            false
        }
        if (!completed) throw IllegalStateException("截屏超时")
        errorMsg.get()?.let { throw IllegalStateException(it) }
        val b64 = outB64.get()
        if (b64.isBlank()) throw IllegalStateException("未获取到截屏图像")
        return Pair(b64, outInfo.get())
    }

    private fun trimNum(v: Float): String {
        val s = String.format(java.util.Locale.US, "%.3f", v)
        return s.trimEnd('0').trimEnd('.')
    }

    private fun runGestureBlocking(path: Path, strokeMs: Long, settleMs: Long): Boolean {
        if (instance !== this) return false
        synchronized(gestureLock) {
            if (instance !== this) return false
            val latch = CountDownLatch(1)
            val okFlag = AtomicBoolean(false)
            val cb = object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    okFlag.set(true)
                    latch.countDown()
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    okFlag.set(false)
                    latch.countDown()
                }
            }
            val dur = strokeMs.coerceIn(40L, 6000L)
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, dur))
                .build()
            val dispatched = try {
                dispatchGesture(gesture, cb, mainHandler)
            } catch (_: Throwable) {
                false
            }
            if (!dispatched) return false
            val done = try {
                latch.await(dur + 1800L, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                false
            }
            if (settleMs > 0) {
                try { Thread.sleep(settleMs) } catch (_: InterruptedException) {}
            }
            return done && okFlag.get()
        }
    }

    fun tapAt(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        return runGestureBlocking(path, 70L, 110L)
    }

    fun longPressAt(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        return runGestureBlocking(path, 600L, 130L)
    }

    fun swipeFromTo(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long): Boolean {
        val path = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        return runGestureBlocking(path, durationMs.coerceIn(120L, 5000L), 150L)
    }

    private fun findEditableTarget(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        val focused = try { findFocus(AccessibilityNodeInfo.FOCUS_INPUT) } catch (_: Throwable) { null }
        if (focused != null) {
            if (focused.isEditable) return focused
            try { focused.recycle() } catch (_: Throwable) {}
        }
        return findFirstEditable(root)
    }

    fun inputText(text: String): Pair<String, Boolean> {
        var message = "未找到可输入框"
        var ok = false
        runNodesIo {
            val root = try { rootInActiveWindow } catch (_: Throwable) { null }
            val target = try { findEditableTarget(root) } finally { root?.let { safeRecycle(it) } }
            if (target == null) {
                message = "当前屏幕未找到可编辑输入框，请先点击输入框获得焦点"
            } else {
                try {
                    target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                    val args = Bundle()
                    args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
                    ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                    if (ok) {
                        message = "已输入文本（${text.length} 字符）"
                    } else {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Kimi", text))
                        ok = target.performAction(AccessibilityNodeInfo.ACTION_PASTE, null)
                        message = if (ok) "已通过剪贴板粘贴文本" else "目标控件不支持写入文本"
                    }
                } finally {
                    safeRecycle(target)
                }
            }
        }
        if (ok) try { Thread.sleep(80) } catch (_: InterruptedException) {}
        return Pair(message, ok)
    }

    fun clearText(): Pair<String, Boolean> {
        var msg = "未找到聚焦输入框"
        var ok = false
        runNodesIo {
            val root = try { rootInActiveWindow } catch (_: Throwable) { null }
            val target = try { findEditableTarget(root) } finally { root?.let { safeRecycle(it) } }
            if (target != null) {
                try {
                    target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                    val args = Bundle()
                    args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
                    ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                    msg = if (ok) "已清空输入框文本" else "清空输入框失败"
                } finally {
                    safeRecycle(target)
                }
            }
        }
        return Pair(msg, ok)
    }

    fun pasteText(): Pair<String, Boolean> {
        var msg = "未找到聚焦输入框"
        var ok = false
        runNodesIo {
            val root = try { rootInActiveWindow } catch (_: Throwable) { null }
            val target = try { findEditableTarget(root) } finally { root?.let { safeRecycle(it) } }
            if (target != null) {
                try {
                    target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                    ok = target.performAction(AccessibilityNodeInfo.ACTION_PASTE, null)
                    msg = if (ok) "已粘贴剪贴板内容" else "粘贴失败（剪贴板可能为空）"
                } finally {
                    safeRecycle(target)
                }
            }
        }
        return Pair(msg, ok)
    }

    private fun safeRecycle(node: AccessibilityNodeInfo?) {
        try { node?.recycle() } catch (_: Throwable) {}
    }

    private fun screenRect(): Rect {
        val dm = resources.displayMetrics
        return Rect(0, 0, dm.widthPixels, dm.heightPixels)
    }

    private fun onScreen(rect: Rect, sr: Rect): Boolean {
        return rect.width() > 0 && rect.height() > 0 && Rect.intersects(rect, sr)
    }

    fun tapText(query: String, exact: Boolean, index: Int): Pair<String, Boolean> {
        var message = "未找到匹配控件"
        var ok = false
        var fallbackX = -1f
        var fallbackY = -1f
        runNodesIo {
            val root = try { rootInActiveWindow } catch (_: Throwable) { null }
            if (root == null) {
                message = "无法读取当前界面控件树（可能处于无窗口状态）"
                return@runNodesIo
            }
            val matches = ArrayList<AccessibilityNodeInfo>()
            val candidates = ArrayList<String>()
            val visited = IntArray(1)
            try {
                collectTapCandidates(root, query, exact, matches, candidates, visited, screenRect())
                val pick = index.coerceAtLeast(0)
                val node = if (pick < matches.size) matches[pick] else null
                if (node != null) {
                    val rect = Rect()
                    node.getBoundsInScreen(rect)
                    fallbackX = rect.centerX().toFloat()
                    fallbackY = rect.centerY().toFloat()
                    val label = (node.text?.toString() ?: node.contentDescription?.toString() ?: "").trim().take(40)
                    var clickNode: AccessibilityNodeInfo? = node
                    var performed = false
                    var depth = 0
                    while (clickNode != null && depth < 6) {
                        if (clickNode.isClickable) {
                            performed = clickNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            break
                        }
                        val parent = try { clickNode.parent } catch (_: Throwable) { null }
                        if (clickNode !== node) safeRecycle(clickNode)
                        clickNode = parent
                        depth++
                    }
                    if (clickNode != null && clickNode !== node) safeRecycle(clickNode)
                    ok = performed
                    message = if (performed) "已点击控件「$label」（中心坐标 ${rect.centerX()}, ${rect.centerY()}）" else "控件「$label」点击动作未生效，改用坐标点击"
                } else {
                    val hint = candidates.distinct().take(6).joinToString("、")
                    message = "未找到第 ${index + 1} 个匹配「$query」的控件（匹配 ${matches.size} 个）。当前可点项参考：$hint"
                }
            } finally {
                for (m in matches) safeRecycle(m)
                safeRecycle(root)
            }
        }
        if (!ok && fallbackX >= 0f) {
            val gestureOk = tapAt(fallbackX, fallbackY)
            if (gestureOk) return Pair("$message，已按坐标 (${fallbackX.toInt()}, ${fallbackY.toInt()}) 点击", true)
        }
        if (ok) try { Thread.sleep(60) } catch (_: InterruptedException) {}
        return Pair(message, ok)
    }

    private fun collectTapCandidates(
        node: AccessibilityNodeInfo?,
        query: String,
        exact: Boolean,
        out: ArrayList<AccessibilityNodeInfo>,
        labels: ArrayList<String>,
        visited: IntArray,
        sr: Rect,
    ) {
        if (node == null || out.size >= 40 || visited[0] >= 1200) return
        try {
            if (!node.isVisibleToUser) return
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (!onScreen(rect, sr)) return
            visited[0]++
            val t = node.text?.toString()?.trim() ?: ""
            val d = node.contentDescription?.toString()?.trim() ?: ""
            val label = if (t.isNotBlank()) t else d
            val labelHit = t.isNotBlank() && if (exact) t.equals(query, ignoreCase = true) else t.contains(query, ignoreCase = true)
            val descHit = d.isNotBlank() && if (exact) d.equals(query, ignoreCase = true) else d.contains(query, ignoreCase = true)
            if (labelHit || descHit) {
                out.add(AccessibilityNodeInfo.obtain(node))
            }
            if (node.isClickable && label.isNotBlank() && labels.size < 24) labels.add(label.take(20))
            val count = node.childCount
            for (i in 0 until count) {
                if (out.size >= 40 || visited[0] >= 1200) break
                val child = try { node.getChild(i) } catch (_: Throwable) { null }
                if (child != null) {
                    try { collectTapCandidates(child, query, exact, out, labels, visited, sr) } finally { safeRecycle(child) }
                }
            }
        } catch (_: Throwable) {
        }
    }

    fun waitMs(durationMs: Long): String {
        val ms = durationMs.coerceIn(50, 20_000)
        Thread.sleep(ms)
        return "已等待 ${ms} 毫秒"
    }

    fun pressGlobal(actionName: String): String {
        if (instance !== this) return "无障碍服务未开启"
        if (actionName == "clear_text") {
            return clearText().first
        }
        if (actionName == "paste") {
            return pasteText().first
        }
        val action = when (actionName) {
            "back" -> GLOBAL_ACTION_BACK
            "home" -> GLOBAL_ACTION_HOME
            "recents" -> GLOBAL_ACTION_RECENTS
            "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS
            "lock_screen" -> GLOBAL_ACTION_LOCK_SCREEN
            else -> throw IllegalArgumentException("未知按键动作: $actionName（支持 back/home/recents/notifications/quick_settings/clear_text/paste/lock_screen）")
        }
        val ok = performGlobalAction(action)
        if (ok) try { Thread.sleep(120) } catch (_: InterruptedException) {}
        return if (ok) "已执行 $actionName" else "执行 $actionName 失败"
    }

    fun launchApp(packageName: String): String {
        val pm = packageManager
        val intent = pm.getLaunchIntentForPackage(packageName)
            ?: pm.getInstalledApplications(0).firstOrNull {
                val label = pm.getApplicationLabel(it).toString()
                label.equals(packageName, ignoreCase = true)
            }?.let { pm.getLaunchIntentForPackage(it.packageName) }
        if (intent == null) return "未找到应用：$packageName（可传应用包名或中文名称）"
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
        return "已启动应用：$packageName"
    }

    fun dumpUiTreeCompact(maxNodes: Int = 80, query: String? = null, maxLabelLen: Int = 48): String {
        val sb = StringBuilder(4096)
        val dm = resources.displayMetrics
        runNodesIo {
            val sr = screenRect()
            val root = try { rootInActiveWindow } catch (_: Throwable) { null }
            if (root != null) {
                collectCompactLines(root, sb, 0, maxNodes.coerceIn(10, 200), query?.trim().orEmpty(), maxLabelLen.coerceIn(12, 100), sr, IntArray(1), HashSet(), HashSet())
                safeRecycle(root)
            }
            if (sb.isEmpty()) {
                val wins = try { windows } catch (_: Throwable) { null }
                if (wins != null) {
                    for (win in wins) {
                        if (sb.isNotEmpty() || !win.isActive) continue
                        val wr = try { win.root } catch (_: Throwable) { null }
                        if (wr != null) {
                            collectCompactLines(wr, sb, 0, maxNodes.coerceIn(10, 200), query?.trim().orEmpty(), maxLabelLen.coerceIn(12, 100), sr, IntArray(1), HashSet(), HashSet())
                            safeRecycle(wr)
                        }
                    }
                }
            }
        }
        val header = "屏幕 ${dm.widthPixels}x${dm.heightPixels}，坐标均为屏幕像素可直接用于 android_tap。格式: 序号|文字|x,y|标记(e=输入框,c=可点,l=文字,*=选中)"
        return if (sb.isEmpty()) "$header\n(未读取到可见控件文本，可尝试 android_screenshot)" else "$header\n$sb"
    }

    private fun collectCompactLines(
        node: AccessibilityNodeInfo?,
        sb: StringBuilder,
        depth: Int,
        maxNodes: Int,
        query: String,
        maxLabelLen: Int,
        sr: Rect,
        countBox: IntArray,
        seenNodes: HashSet<Int>,
        seenLines: HashSet<Int>,
    ) {
        if (node == null || countBox[0] >= maxNodes || depth > 30 || seenNodes.size > 2000) return
        try {
            val id = try { node.hashCode() } catch (_: Throwable) { System.identityHashCode(node) }
            if (!seenNodes.add(id)) return
            if (!node.isVisibleToUser) return
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (!onScreen(rect, sr)) return

            val text = node.text?.toString()?.trim() ?: ""
            val desc = node.contentDescription?.toString()?.trim() ?: ""
            val rawLabel = if (text.isNotBlank()) text else desc
            val cleanLabel = rawLabel.replace('\n', ' ').replace('|', '/').take(maxLabelLen)
            val queryHit = query.isEmpty() || rawLabel.contains(query, ignoreCase = true)
            val include = (cleanLabel.isNotEmpty() || node.isClickable || node.isEditable) && queryHit
            if (include && countBox[0] < maxNodes) {
                val cx = rect.centerX()
                val cy = rect.centerY()
                val dupKey = "${cleanLabel}|$cx|$cy".hashCode()
                if (seenLines.add(dupKey)) {
                    val tag = when {
                        node.isEditable -> "e"
                        node.isClickable -> "c"
                        else -> "l"
                    } + if (node.isChecked || node.isSelected) "*" else ""
                    sb.append(countBox[0]).append('|').append(cleanLabel).append('|').append(cx).append(',').append(cy).append('|').append(tag).append('\n')
                    countBox[0]++
                }
            }
            val childCount = node.childCount
            for (i in 0 until childCount) {
                if (countBox[0] >= maxNodes || seenNodes.size > 2000) break
                val child = try { node.getChild(i) } catch (_: Throwable) { null }
                if (child != null) {
                    try {
                        collectCompactLines(child, sb, depth + 1, maxNodes, query, maxLabelLen, sr, countBox, seenNodes, seenLines)
                    } finally {
                        safeRecycle(child)
                    }
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun findFirstEditable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable) return AccessibilityNodeInfo.obtain(node)
        for (i in 0 until node.childCount) {
            val child = try { node.getChild(i) } catch (_: Throwable) { null } ?: continue
            try {
                if (!child.isVisibleToUser) continue
                val found = findFirstEditable(child)
                if (found != null) return found
            } finally {
                safeRecycle(child)
            }
        }
        return null
    }
}

object ExternalStorageAccess {
    fun isAllFilesGranted(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            android.os.Environment.isExternalStorageManager()
        } else {
            true
        }
    }
}
