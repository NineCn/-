package com.kimi.code.android

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

class AndroidMcpServer(private val context: android.content.Context) {
    @Volatile private var running = false
    @Volatile var port: Int = 0
        private set
    private var serverSocket: ServerSocket? = null
    private var thread: Thread? = null
    private val pool = Executors.newCachedThreadPool()

    companion object {
        private const val TAG = "KimiAndroidMcp"
        const val SERVER_NAME = "android-device"
    }

    fun start(): Int {
        if (running) return port
        running = true
        val t = Thread({
            try {
                val ss = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
                serverSocket = ss
                port = ss.localPort
                Log.i(TAG, "Android MCP server listening on 127.0.0.1:$port")
                while (running) {
                    try {
                        val socket = ss.accept()
                        socket.soTimeout = 600_000
                        pool.execute { handleClient(socket) }
                    } catch (e: Throwable) {
                        if (running) Log.w(TAG, "accept error", e) else break
                    }
                }
            } catch (e: Throwable) {
                Log.e(TAG, "MCP server fatal error", e)
            }
        }, "kimi-android-mcp")
        t.isDaemon = true
        thread = t
        t.start()
        // wait until port assigned
        var waited = 0
        while (port == 0 && waited < 3000) {
            Thread.sleep(30)
            waited += 30
        }
        return port
    }

    fun stop() {
        running = false
        try { serverSocket?.close() } catch (_: Throwable) {}
        thread?.interrupt()
        port = 0
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            try {
                val input = BufferedInputStream(s.getInputStream())
                val reqLine = readAsciiLine(input) ?: return
                if (reqLine.isBlank()) return
                val parts = reqLine.split(" ")
                val method = parts.getOrElse(0) { "POST" }
                var contentLength = 0
                while (true) {
                    val line = readAsciiLine(input) ?: break
                    if (line.isEmpty()) break
                    val idx = line.indexOf(':')
                    if (idx > 0 && line.substring(0, idx).equals("Content-Length", ignoreCase = true)) {
                        contentLength = line.substring(idx + 1).trim().toIntOrNull() ?: 0
                    }
                }
                val bodyBytes = ByteArray(contentLength)
                var off = 0
                while (off < contentLength) {
                    val n = input.read(bodyBytes, off, contentLength - off)
                    if (n < 0) break
                    off += n
                }

                when {
                    method.equals("POST", ignoreCase = true) -> {
                        val raw = String(bodyBytes, 0, off, Charsets.UTF_8)
                        if (raw.trim().isEmpty()) {
                            writeHttp(s.getOutputStream(), 202, "application/json", "{}")
                            return
                        }
                        val responseStr = handleJsonRpcText(raw)
                        if (responseStr == null) {
                            writeHttp(s.getOutputStream(), 202, "application/json", "{}")
                        } else {
                            writeHttp(s.getOutputStream(), 200, "application/json", responseStr)
                        }
                    }
                    method.equals("GET", ignoreCase = true) -> {
                        writeHttp(s.getOutputStream(), 405, "application/json", "{}")
                    }
                    method.equals("DELETE", ignoreCase = true) -> {
                        writeHttp(s.getOutputStream(), 200, "application/json", "{}")
                    }
                    else -> writeHttp(s.getOutputStream(), 405, "application/json", "{}")
                }
            } catch (e: Throwable) {
                Log.w(TAG, "client error: ${e.message}")
            }
        }
    }

    private fun handleJsonRpcText(raw: String): String? {
        return try {
            if (raw.trim().startsWith("[")) {
                val arrIn = JSONArray(raw)
                val arrOut = JSONArray()
                for (i in 0 until arrIn.length()) {
                    val obj = arrIn.optJSONObject(i) ?: continue
                    val r = handleSingleRpc(obj)
                    if (r != null) arrOut.put(r)
                }
                if (arrOut.length() == 0) null else arrOut.toString()
            } else {
                handleSingleRpc(JSONObject(raw))?.toString()
            }
        } catch (e: Throwable) {
            JSONObject().put("jsonrpc", "2.0").put("error", JSONObject().put("code", -32700).put("message", e.message ?: "parse error")).toString()
        }
    }

    private fun handleSingleRpc(req: JSONObject): JSONObject? {
        val method = req.optString("method", "")
        val hasId = req.has("id") && !req.isNull("id")
        if (!hasId) return null

        val id = req.get("id")
        val resp = JSONObject().put("jsonrpc", "2.0").put("id", id)
        try {
            when (method) {
                "initialize" -> {
                    val params = req.optJSONObject("params")
                    val pv = params?.optString("protocolVersion")?.takeIf { it.isNotBlank() } ?: "2025-03-26"
                    val result = JSONObject()
                        .put("protocolVersion", pv)
                        .put("capabilities", JSONObject().put("tools", JSONObject().put("listChanged", false)))
                        .put("serverInfo", JSONObject().put("name", "kimi-android-device").put("version", "2.0.0"))
                        .put("instructions", PHONE_GUIDE)
                    return resp.put("result", result)
                }
                "ping" -> return resp.put("result", JSONObject())
                "tools/list" -> return resp.put("result", JSONObject().put("tools", buildToolList()))
                "tools/call" -> {
                    val params = req.optJSONObject("params") ?: JSONObject()
                    val name = params.optString("name", "")
                    val args = params.optJSONObject("arguments") ?: JSONObject()
                    val result = executeTool(name, args)
                    return resp.put("result", result)
                }
                else -> return resp.put("error", JSONObject().put("code", -32601).put("message", "Method not found: $method"))
            }
        } catch (e: Throwable) {
            val errResult = JSONObject()
                .put("content", JSONArray().put(JSONObject().put("type", "text").put("text", "执行出错：${e.message ?: e}")))
                .put("isError", true)
            return resp.put("result", errResult)
        }
    }

    private fun textResult(text: String, isError: Boolean = false): JSONObject {
        return JSONObject()
            .put("content", JSONArray().put(JSONObject().put("type", "text").put("text", text)))
            .put("isError", isError)
    }

    private val PHONE_GUIDE = (
        "手机操控高效守则：\n" +
            "1) 所有点击/滑动/输入/按键/等待等动作工具默认已在结果中附带【操作后精简可见控件列表】，不要每步都再单独调用 android_ui_tree 或 android_screenshot 重复确认，直接根据返回的列表执行下一步。\n" +
            "2) 连续多个确定动作（如点输入框→输入文字→点发送、连续翻页查找）优先用 android_batch 一次提交执行，最后只观察一次结果，可省掉大量中间模型轮次。\n" +
            "3) 控件定位优先用 android_tap_text 或列表返回的中心坐标 x,y（均为屏幕像素）；android_screenshot 返回的是缩小图（宽 540），其说明里标注了精确换算倍数，仅当文本列表不足以判断图标/布局时再截图。\n" +
            "4) 动作内部已等待手势完成并做了短稳定等待，无需习惯性插入长 android_wait；仅在页面明确需要加载网络/动画时用 300~800ms 短等待，且 android_wait 同样默认附带操作后控件列表。"
    ).trimIndent()

    private fun withObservation(
        msg: String,
        ok: Boolean,
        args: JSONObject,
        service: KimiAccessibilityService?,
        defaultObserve: Boolean = true,
        defaultNodes: Int = 55,
    ): JSONObject {
        val observe = if (args.has("observe")) args.optBoolean("observe", defaultObserve) else defaultObserve
        val wantShot = args.optBoolean("screenshot", false)
        val maxNodes = args.optInt("max_nodes", defaultNodes).coerceIn(15, 140)
        val content = JSONArray()
        val sb = StringBuilder(msg)
        if (observe && service != null && KimiAccessibilityService.instance === service) {
            val tree = service.dumpUiTreeCompact(maxNodes, null, 36)
            sb.append("\n\n操作后可见控件：\n").append(tree)
            sb.append("\n（控件坐标可直接传给 android_tap；据此能继续下一步请直接调用动作或 android_batch，不必重复调 ui_tree/screenshot）")
        }
        content.put(JSONObject().put("type", "text").put("text", sb.toString()))
        if (wantShot && service != null) {
            try {
                val (b64, info) = service.takeScreenshotJpegBase64(540)
                content.put(JSONObject().put("type", "text").put("text", info))
                content.put(JSONObject().put("type", "image").put("data", b64).put("mimeType", "image/jpeg"))
            } catch (e: Throwable) {
                content.put(JSONObject().put("type", "text").put("text", "附加截图失败：" + (e.message ?: "")))
            }
        }
        return JSONObject().put("content", content).put("isError", !ok)
    }

    private fun launchPackageDirect(packageName: String): String {
        val pm = context.packageManager
        val intent = pm.getLaunchIntentForPackage(packageName)
            ?: pm.getInstalledApplications(0).firstOrNull {
                pm.getApplicationLabel(it).toString().equals(packageName, ignoreCase = true)
            }?.let { pm.getLaunchIntentForPackage(it.packageName) }
        if (intent == null) return "未找到应用：$packageName"
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return "已启动应用：$packageName"
    }

    private fun runSingleStep(service: KimiAccessibilityService?, type: String, p: JSONObject): Pair<String, Boolean> {
        return when (type) {
            "tap" -> {
                if (service == null || KimiAccessibilityService.instance !== service) Pair("无障碍服务已断开，已停止点击", false)
                else {
                    val x = p.getDouble("x").toFloat()
                    val y = p.getDouble("y").toFloat()
                    PhoneControlOverlay.onToolTouchPoint(x, y, "点一下")
                    val ok = service.tapAt(x, y)
                    Pair(if (ok) "已点击坐标 (${x.toInt()}, ${y.toInt()})" else "点击手势未完成或被取消", ok)
                }
            }
            "tap_text" -> {
                if (service == null || KimiAccessibilityService.instance !== service) Pair("无障碍服务已断开", false)
                else service.tapText(p.getString("text"), p.optBoolean("exact", false), p.optInt("index", 0))
            }
            "long_press" -> {
                if (service == null || KimiAccessibilityService.instance !== service) Pair("无障碍服务已断开", false)
                else {
                    val x = p.getDouble("x").toFloat()
                    val y = p.getDouble("y").toFloat()
                    PhoneControlOverlay.onToolTouchPoint(x, y, "长按")
                    val ok = service.longPressAt(x, y)
                    Pair(if (ok) "已长按坐标 (${x.toInt()}, ${y.toInt()})" else "长按手势未完成", ok)
                }
            }
            "swipe" -> {
                if (service == null || KimiAccessibilityService.instance !== service) Pair("无障碍服务已断开", false)
                else {
                    val x1 = p.getDouble("x1").toFloat()
                    val y1 = p.getDouble("y1").toFloat()
                    val x2 = p.getDouble("x2").toFloat()
                    val y2 = p.getDouble("y2").toFloat()
                    val dur = p.optLong("duration_ms", 320L)
                    PhoneControlOverlay.onToolTouchPoint((x1 + x2) / 2f, (y1 + y2) / 2f, "滑动")
                    val ok = service.swipeFromTo(x1, y1, x2, y2, dur)
                    Pair(if (ok) "已滑动 (${x1.toInt()},${y1.toInt()}) -> (${x2.toInt()},${y2.toInt()})" else "滑动手势未完成", ok)
                }
            }
            "input_text" -> {
                if (service == null || KimiAccessibilityService.instance !== service) Pair("无障碍服务已断开", false)
                else {
                    PhoneControlOverlay.onToolActionHint("输入文字")
                    service.inputText(p.getString("text"))
                }
            }
            "key" -> {
                if (service == null || KimiAccessibilityService.instance !== service) Pair("无障碍服务已断开", false)
                else {
                    val act = p.optString("action", "back")
                    val msg = service.pressGlobal(act)
                    Pair(msg, msg.startsWith("已执行") || msg.startsWith("已清空") || msg.startsWith("已粘贴"))
                }
            }
            "wait" -> {
                val dur = p.optLong("duration_ms", 500L)
                val msg = if (service != null) service.waitMs(dur) else {
                    val ms = dur.coerceIn(50, 20_000)
                    Thread.sleep(ms)
                    "已等待 $ms 毫秒"
                }
                Pair(msg, true)
            }
            "launch_app" -> {
                val pkg = p.getString("package_name")
                val msg = if (service != null) service.launchApp(pkg) else launchPackageDirect(pkg)
                Thread.sleep(650)
                Pair(msg, msg.startsWith("已启动"))
            }
            else -> Pair("不支持的动作类型：$type", false)
        }
    }

    private fun stepLabel(type: String, p: JSONObject): String {
        return when (type) {
            "tap" -> "tap(${p.optDouble("x").toInt()},${p.optDouble("y").toInt()})"
            "tap_text" -> "tap_text(${p.optString("text").take(12)})"
            "long_press" -> "long_press(${p.optDouble("x").toInt()},${p.optDouble("y").toInt()})"
            "swipe" -> "swipe"
            "input_text" -> "input_text(${p.optString("text").take(12)})"
            "key" -> "key(${p.optString("action", "back")})"
            "wait" -> "wait(${p.optLong("duration_ms", 500)})"
            "launch_app" -> "launch_app(${p.optString("package_name").take(16)})"
            else -> type
        }
    }

    private fun executeBatch(service: KimiAccessibilityService?, args: JSONObject): JSONObject {
        val steps = args.optJSONArray("steps") ?: return textResult("缺少 steps 数组参数", true)
        val stopOnError = args.optBoolean("stop_on_error", true)
        val t0 = System.currentTimeMillis()
        val logSb = StringBuilder("批量执行 ")
        logSb.append(steps.length()).append(" 步：\n")
        var okCount = 0
        var runCount = 0
        val limit = minOf(steps.length(), 24)
        for (i in 0 until limit) {
            val blockMsg = PhoneControlOverlay.beforeToolCall(context)
            if (blockMsg != null) {
                logSb.append(i + 1).append(". 中止：").append(blockMsg).append('\n')
                break
            }
            val step = steps.optJSONObject(i)
            if (step == null) {
                logSb.append(i + 1).append(". 跳过无效步骤\n")
                if (stopOnError) break
                continue
            }
            val type = step.optString("type", "")
            if (type != "launch_app" && type != "wait" && KimiAccessibilityService.instance == null) {
                logSb.append(i + 1).append(". 中止：无障碍服务已断开，批量操作已立即停止\n")
                break
            }
            val lbl = stepLabel(type, step)
            try {
                val (msg, ok) = runSingleStep(service, type, step)
                runCount++
                if (ok) okCount++
                logSb.append(i + 1).append(". ").append(lbl).append(" -> ").append(if (ok) "OK" else "FAIL").append(" | ").append(msg.take(70)).append('\n')
                if (!ok && stopOnError) {
                    logSb.append("（因第 ").append(i + 1).append(" 步失败且 stop_on_error=true 已提前停止，请根据下方当前界面状态继续）")
                    break
                }
            } catch (e: Throwable) {
                runCount++
                logSb.append(i + 1).append(". ").append(lbl).append(" -> 异常 ").append((e.message ?: "").take(60)).append('\n')
                if (stopOnError) break
            }
        }
        Log.i(TAG, "Batch done: ok=$okCount/$runCount in ${System.currentTimeMillis() - t0}ms")
        return withObservation(logSb.toString().trimEnd(), okCount > 0, args, KimiAccessibilityService.instance, true, 70)
    }

    private fun executeTool(name: String, args: JSONObject): JSONObject {
        if (name == "deliver_file") return deliverFiles(args)
        PhoneControlOverlay.markToolStart()
        try {
            val pausedOrAbortedMsg = PhoneControlOverlay.beforeToolCall(context)
            if (pausedOrAbortedMsg != null) {
                return textResult(pausedOrAbortedMsg, true)
            }
            val service = KimiAccessibilityService.instance
            if (name != "android_launch_app" && name != "android_batch" && service == null) {
                return textResult("手机无障碍服务未开启：请前往「设置 → 手机与引擎」开启「屏幕操作与截屏（无障碍）」，开启后即可截屏与控制手机。", true)
            }
            return when (name) {
                "android_screenshot" -> {
                    val liveSvc = KimiAccessibilityService.instance ?: return textResult("无障碍服务已断开", true)
                    val (b64, dimsInfo) = liveSvc.takeScreenshotJpegBase64(540)
                    val content = JSONArray()
                    val txt = StringBuilder("手机当前屏幕截图。$dimsInfo。仅在控件文本列表无法判断图标或图形内容时需要本工具。")
                    if (args.optBoolean("include_tree", false)) {
                        txt.append("\n\n当前可见控件：\n").append(liveSvc.dumpUiTreeCompact(args.optInt("max_nodes", 80), null, 40))
                    }
                    content.put(JSONObject().put("type", "text").put("text", txt.toString()))
                    content.put(JSONObject().put("type", "image").put("data", b64).put("mimeType", "image/jpeg"))
                    JSONObject().put("content", content).put("isError", false)
                }
                "android_ui_tree" -> {
                    val q = args.optString("query", "").takeIf { it.isNotBlank() }
                    val maxN = args.optInt("max_nodes", 90).coerceIn(20, 180)
                    textResult(service!!.dumpUiTreeCompact(maxN, q, 48))
                }
                "android_batch" -> executeBatch(service, args)
                "android_tap" -> {
                    val (msg, ok) = runSingleStep(service, "tap", args)
                    withObservation(msg, ok, args, service)
                }
                "android_tap_text" -> {
                    val (msg, ok) = runSingleStep(service, "tap_text", args)
                    withObservation(msg, ok, args, service)
                }
                "android_long_press" -> {
                    val (msg, ok) = runSingleStep(service, "long_press", args)
                    withObservation(msg, ok, args, service)
                }
                "android_swipe" -> {
                    val (msg, ok) = runSingleStep(service, "swipe", args)
                    withObservation(msg, ok, args, service)
                }
                "android_input_text" -> {
                    val (msg, ok) = runSingleStep(service, "input_text", args)
                    withObservation(msg, ok, args, service)
                }
                "android_wait" -> {
                    val (msg, ok) = runSingleStep(service, "wait", args)
                    withObservation(msg, ok, args, service, true, 70)
                }
                "android_key" -> {
                    val (msg, ok) = runSingleStep(service, "key", args)
                    withObservation(msg, ok, args, service)
                }
                "android_launch_app" -> {
                    val (msg, ok) = runSingleStep(service, "launch_app", args)
                    withObservation(msg, ok, args, service, true, 70)
                }
                else -> textResult("未知工具：$name", true)
            }
        } catch (e: Throwable) {
            return textResult("执行出错：${e.message ?: e}", true)
        } finally {
            PhoneControlOverlay.markToolEnd()
        }
    }

    private fun deliverFiles(args: JSONObject): JSONObject {
        val rawPaths = LinkedHashSet<String>()
        val single = args.optString("path", "").trim()
        if (single.isNotEmpty()) rawPaths.add(single)
        val arr = args.optJSONArray("paths")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val p = arr.optString(i, "").trim()
                if (p.isNotEmpty()) rawPaths.add(p)
            }
        }
        if (rawPaths.isEmpty()) return textResult("缺少要交付的文件 path 或 paths 参数", true)

        val destDir = File("/storage/emulated/0/Download/KimiCoder交付")
        try { destDir.mkdirs() } catch (_: Throwable) {}
        val results = JSONArray()
        val deliveredPaths = ArrayList<String>()
        val maxCount = minOf(rawPaths.size, 10)
        for (rawItem in rawPaths.take(maxCount)) {
            var p = rawItem
            try {
                if (p.startsWith("file://", true)) {
                    p = android.net.Uri.parse(p).path ?: p
                }
                if (p.contains("%20")) p = java.net.URLDecoder.decode(p, "UTF-8")
                val src = File(p)
                if (!src.isFile || !src.canRead()) {
                    results.put(JSONObject().put("path", p).put("ok", false).put("error", "文件不存在或不可读"))
                    continue
                }
                var finalPath = src.absolutePath
                try {
                    val srcCanon = src.canonicalPath
                    val destCanonDir = destDir.canonicalPath
                    if (destDir.isDirectory && !srcCanon.startsWith(destCanonDir + File.separator)) {
                        val safeName = src.name.ifBlank { "deliver_${System.currentTimeMillis()}" }
                        val target = File(destDir, safeName)
                        val tmp = File(destDir, ".tmp_${System.currentTimeMillis()}_${safeName}")
                        src.inputStream().use { inp -> tmp.outputStream().use { out -> inp.copyTo(out, 65536) } }
                        if (target.exists()) target.delete()
                        val renamed = tmp.renameTo(target)
                        if (!renamed || !target.isFile || target.length() != src.length()) {
                            src.copyTo(target, overwrite = true)
                            try { tmp.delete() } catch (_: Throwable) {}
                        }
                        if (target.isFile && target.length() == src.length()) {
                            finalPath = target.absolutePath
                        }
                    }
                } catch (ce: Throwable) {
                    Log.w(TAG, "deliver copy failed, using original path: ${ce.message}")
                }
                val fObj = File(finalPath)
                results.put(
                    JSONObject()
                        .put("path", finalPath)
                        .put("originalPath", src.absolutePath)
                        .put("name", fObj.name)
                        .put("size", fObj.length())
                        .put("ok", true)
                )
                deliveredPaths.add(finalPath)
            } catch (e: Throwable) {
                results.put(JSONObject().put("path", p).put("ok", false).put("error", e.message ?: "交付异常"))
            }
        }

        if (deliveredPaths.isNotEmpty()) {
            val titleHint = args.optString("title", "").trim().let { if (it.isEmpty()) null else it }
            DeliveryNotifier.notifyDelivered(context, deliveredPaths, titleHint)
            try {
                val jsArr = JSONArray(deliveredPaths).toString()
                MainActivity.dispatchJsToWeb?.invoke("window.dispatchEvent(new CustomEvent('kimi-deliver-file',{detail:{paths:$jsArr}}));")
            } catch (_: Throwable) {}
        }

        val summary = JSONObject()
            .put("ok", deliveredPaths.isNotEmpty())
            .put("deliveredCount", deliveredPaths.size)
            .put("delivered", results)
            .put("message", "已生成可点击的文件交付卡片展示给用户，并已发送系统通知。请在最终回复中简要说明文件已交付，不要只写纯文本路径。")
            .toString()
        return textResult(summary, deliveredPaths.isEmpty())
    }

    private fun buildToolList(): JSONArray {
        val tools = JSONArray()

        fun schema(props: JSONObject, required: JSONArray? = null): JSONObject {
            val s = JSONObject().put("type", "object").put("properties", props)
            if (required != null && required.length() > 0) s.put("required", required)
            return s
        }
        fun num(desc: String) = JSONObject().put("type", "number").put("description", desc)
        fun int(desc: String) = JSONObject().put("type", "integer").put("description", desc)
        fun bool(desc: String) = JSONObject().put("type", "boolean").put("description", desc)
        fun obsProps() = JSONObject()
            .put("observe", bool("是否附带操作后的精简可见控件列表，默认 true；连续盲操作链可设 false"))
            .put("screenshot", bool("是否在结果里附带屏幕截图（默认 false，省视觉 token 提速）"))
            .put("max_nodes", int("附带控件列表最大条数，默认 50~70"))

        tools.put(
            JSONObject()
                .put("name", "android_screenshot")
                .put("description", "截取手机屏幕并返回图片（自动缩至宽 540 以节省视觉 token 并标注精确坐标换算倍数）。仅在文本控件列表无法判断图标/图形内容时使用；动作工具已默认返回操作后控件列表，通常无需单独截图。")
                .put("inputSchema", schema(JSONObject().put("include_tree", bool("是否同时在文本里附带精简控件列表，默认 false")).put("max_nodes", int("include_tree 为 true 时最多控件条数")))),
        )
        tools.put(
            JSONObject()
                .put("name", "android_ui_tree")
                .put("description", "读取当前屏幕内可见控件的精简列表（格式 序号|文字|中心x,y|标记，坐标均为屏幕像素可直接用于 android_tap）。动作工具已默认附带该列表，不必每次动作后再重复调用；需要关键词过滤或更多条目时再用。")
                .put("inputSchema", schema(JSONObject().put("query", JSONObject().put("type", "string").put("description", "可选关键词：只返回文字/描述包含该词的控件，快速定位按钮")).put("max_nodes", int("最大返回条数，默认 90，上限 180")))),
        )

        val stepProps = JSONObject()
            .put("type", JSONObject().put("type", "string").put("enum", JSONArray().put("tap").put("tap_text").put("long_press").put("swipe").put("input_text").put("key").put("wait").put("launch_app")).put("description", "动作类型"))
            .put("x", num("tap/long_press 横坐标"))
            .put("y", num("tap/long_press 纵坐标"))
            .put("x1", num("swipe 起点 x"))
            .put("y1", num("swipe 起点 y"))
            .put("x2", num("swipe 终点 x"))
            .put("y2", num("swipe 终点 y"))
            .put("duration_ms", int("swipe 时长（默认 320ms）或 wait 等待毫秒数（batch 内建议 200~3000）"))
            .put("text", JSONObject().put("type", "string").put("description", "tap_text 目标文字 或 input_text 输入内容"))
            .put("exact", bool("tap_text 是否精确匹配文字，默认 false"))
            .put("index", int("tap_text 第几个匹配项（从 0 开始）"))
            .put("action", JSONObject().put("type", "string").put("description", "key 类型的按键：back/home/recents/notifications/clear_text/paste"))
            .put("package_name", JSONObject().put("type", "string").put("description", "launch_app 的包名或中文应用名"))
        val stepsSchema = JSONObject().put("type", "array").put("minItems", 1).put("maxItems", 24).put("items", schema(stepProps, JSONArray().put("type")))
        val batchProps = obsProps()
            .put("steps", stepsSchema)
            .put("stop_on_error", bool("某一步失败是否立即停止后续步骤，默认 true（避免在错误界面盲操作）"))
        tools.put(
            JSONObject()
                .put("name", "android_batch")
                .put("description", "【高效首选】一次 MCP 调用按顺序执行多个手机动作，最后统一返回一次精简操作后控件列表（也可加 screenshot=true 附图）。例如搜索：tap 输入框 → input_text 关键词 → key/点击 搜索；或连续多次点击/翻页。能显著减少中间大模型往返轮次、大幅加快手机任务。支持类型：tap(x,y)、tap_text(text,exact,index)、long_press(x,y)、swipe(x1,y1,x2,y2,duration_ms)、input_text(text)、key(action)、wait(duration_ms)、launch_app(package_name)。")
                .put("inputSchema", schema(batchProps, JSONArray().put("steps"))),
        )

        tools.put(
            JSONObject()
                .put("name", "android_tap_text")
                .put("description", "按界面文字或无障碍描述查找可见控件并点击（自动点击可点击父节点，失败回退中心坐标点击；已等待手势完成）。结果默认附带操作后精简控件列表，通常无需再调 ui_tree。已知按钮文字时优先用它，准确且无需估算坐标。")
                .put(
                    "inputSchema",
                    schema(
                        JSONObject()
                            .put("text", JSONObject().put("type", "string").put("description", "要点击控件上的文字或描述关键词"))
                            .put("exact", bool("是否精确匹配文字，默认 false"))
                            .put("index", int("多个同名控件时点击第几个（从 0 开始）"))
                            .put("observe", bool("是否附带操作后精简控件列表，默认 true"))
                            .put("screenshot", bool("是否附带截图，默认 false")),
                        JSONArray().put("text"),
                    ),
                ),
        )
        tools.put(
            JSONObject()
                .put("name", "android_tap")
                .put("description", "点击手机屏幕像素坐标 (x,y)（坐标与屏幕像素 1:1）。会等待手势真正完成并做短稳定等待，结果默认附带操作后可见控件列表；连续确定点击请改用 android_batch 或设 observe=false。")
                .put("inputSchema", schema(JSONObject().put("x", num("横坐标 x（屏幕像素）")).put("y", num("纵坐标 y（屏幕像素）")).put("observe", bool("是否附带操作后控件列表，默认 true")).put("screenshot", bool("是否附带截图，默认 false")), JSONArray().put("x").put("y"))),
        )
        tools.put(
            JSONObject()
                .put("name", "android_long_press")
                .put("description", "长按手机屏幕指定像素坐标位置并等待手势完成，默认附带操作后控件列表。")
                .put("inputSchema", schema(JSONObject().put("x", num("横坐标 x")).put("y", num("纵坐标 y")).put("observe", bool("是否附带操作后控件列表，默认 true")).put("screenshot", bool("是否附带截图，默认 false")), JSONArray().put("x").put("y"))),
        )
        tools.put(
            JSONObject()
                .put("name", "android_swipe")
                .put("description", "在手机屏幕上从起点滑向终点并等待滑动完成（默认 320ms 快滑利于列表滚动）。结果默认附带操作后控件列表，可直接判断滚动结果无需再调截图。")
                .put(
                    "inputSchema",
                    schema(
                        JSONObject()
                            .put("x1", num("起点 x")).put("y1", num("起点 y"))
                            .put("x2", num("终点 x")).put("y2", num("终点 y"))
                            .put("duration_ms", int("滑动耗时毫秒，默认 320"))
                            .put("observe", bool("是否附带操作后控件列表，默认 true"))
                            .put("screenshot", bool("是否附带截图，默认 false")),
                        JSONArray().put("x1").put("y1").put("x2").put("y2"),
                    ),
                ),
        )
        tools.put(
            JSONObject()
                .put("name", "android_input_text")
                .put("description", "向当前屏幕聚焦或可编辑的输入框直接写入文本（支持中文，无需输入法逐字敲击）。结果默认附带操作后控件列表。")
                .put("inputSchema", schema(JSONObject().put("text", JSONObject().put("type", "string").put("description", "要输入的文本内容")).put("observe", bool("是否附带操作后控件列表，默认 true")), JSONArray().put("text"))),
        )
        tools.put(
            JSONObject()
                .put("name", "android_wait")
                .put("description", "等待页面加载/动画完成（建议 300~800ms，避免无谓长等），并默认直接返回等待后的精简控件列表（一次调用即完成等待+观察）。")
                .put("inputSchema", schema(JSONObject().put("duration_ms", int("等待毫秒数，默认 500，范围 100~20000")).put("observe", bool("是否附带等待后控件列表，默认 true")).put("screenshot", bool("是否附带截图，默认 false")))),
        )
        tools.put(
            JSONObject()
                .put("name", "android_key")
                .put("description", "执行系统按键：back 返回、home 桌面、recents 最近任务、notifications 通知栏、clear_text 清空输入框、paste 粘贴。结果默认附带操作后控件列表。")
                .put(
                    "inputSchema",
                    schema(
                        JSONObject().put("action", JSONObject().put("type", "string").put("enum", JSONArray().put("back").put("home").put("recents").put("notifications").put("quick_settings").put("clear_text").put("paste").put("lock_screen"))).put("observe", bool("是否附带操作后控件列表，默认 true")),
                        JSONArray().put("action"),
                    ),
                ),
        )
        val deliverProps = JSONObject()
            .put("path", JSONObject().put("type", "string").put("description", "要交付文件的绝对路径（如 /sdcard/... 或 /storage/... 或工作区绝对路径）"))
            .put("paths", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string")).put("description", "多个文件一次性交付时传绝对路径数组（与 path 二选一或同传）"))
            .put("title", JSONObject().put("type", "string").put("description", "可选交付说明标题"))
        tools.put(
            JSONObject()
                .put("name", "deliver_file")
                .put("description", "主动交付文件给用户（任何任务产出文件后结束前必须调用）：在聊天流中生成带「打开预览 / 其他应用打开」按钮的交付卡片，复制一份到公共目录 Download/KimiCoder交付，并给用户手机发送系统通知。不要只在文字里写路径让用户自己找文件。")
                .put("inputSchema", schema(deliverProps)),
        )
        tools.put(
            JSONObject()
                .put("name", "android_launch_app")
                .put("description", "打开已安装 App（包名如 com.android.settings 或中文应用名），自动等待约 650ms 并附带启动后的可见控件列表，无需再单独调 wait+ui_tree。")
                .put("inputSchema", schema(JSONObject().put("package_name", JSONObject().put("type", "string").put("description", "应用包名或名称")).put("observe", bool("是否附带启动后控件列表，默认 true")), JSONArray().put("package_name"))),
        )
        return tools
    }

    private fun readAsciiLine(input: BufferedInputStream): String? {
        val buf = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) return if (buf.isEmpty()) null else buf.toString()
            if (b == '\n'.code) {
                return if (buf.isNotEmpty() && buf[buf.length - 1] == '\r') buf.substring(0, buf.length - 1) else buf.toString()
            }
            buf.append(b.toChar())
            if (buf.length > 16384) return buf.toString()
        }
    }

    private fun writeHttp(out: OutputStream, status: Int, contentType: String, body: String) {
        val statusText = when (status) {
            200 -> "OK"
            202 -> "Accepted"
            405 -> "Method Not Allowed"
            else -> "OK"
        }
        val bytes = body.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $status $statusText\r\n")
            append("Content-Type: $contentType; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n")
            append("\r\n")
        }
        out.write(header.toByteArray(Charsets.US_ASCII))
        out.write(bytes)
        out.flush()
    }
}
