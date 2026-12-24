package com.kimi.code.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import org.json.JSONObject

class AndroidBridge(
    private val activity: MainActivity,
    private val onOpenNativeSettings: () -> Unit,
) {
    private val context: Context get() = activity.applicationContext

    @android.webkit.JavascriptInterface
    fun getAppInfo(): String {
        return JSONObject()
            .put("appVersion", BuildConfig.VERSION_NAME)
            .put("versionName", BuildConfig.VERSION_NAME)
            .put("versionCode", BuildConfig.VERSION_CODE)
            .put("nativeLibDir", context.applicationInfo.nativeLibraryDir)
            .put("workspace", KimiServerManager.workspacePath(context))
            .put("kimiHome", KimiServerManager.kimiHomePath(context))
            .put("port", KimiServerManager.lastPort)
            .put("isAndroidNative", true)
            .toString()
    }

    @android.webkit.JavascriptInterface
    fun probeLocalServers(): String {
        val ports = listOf(8080, 8081, 8000, 8001, 11434, 1234, 8888, 9000)
        val results = java.util.concurrent.ConcurrentLinkedQueue<org.json.JSONObject>()
        val threads = ports.map { p ->
            Thread {
                var conn: java.net.HttpURLConnection? = null
                try {
                    conn = java.net.URL("http://127.0.0.1:$p/v1/models").openConnection() as java.net.HttpURLConnection
                    conn.connectTimeout = 1100
                    conn.readTimeout = 1400
                    conn.requestMethod = "GET"
                    conn.setRequestProperty("Accept", "application/json")
                    conn.setRequestProperty("Authorization", "Bearer local")
                    val code = conn.responseCode
                    val obj = org.json.JSONObject()
                        .put("port", p)
                        .put("baseUrl", "http://127.0.0.1:$p/v1")
                        .put("status", code)
                        .put("authRequired", code == 401 || code == 403)
                    if (code == 200) {
                        val txt = conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
                        val json = org.json.JSONObject(txt)
                        val data = json.optJSONArray("data") ?: json.optJSONArray("models")
                        val arr = org.json.JSONArray()
                        if (data != null) {
                            for (i in 0 until data.length()) {
                                val item = data.optJSONObject(i)
                                val id = item?.optString("id")?.takeIf { it.isNotBlank() } ?: item?.optString("name") ?: ""
                                if (id.isNotBlank()) {
                                    arr.put(org.json.JSONObject().put("id", id).put("displayName", id))
                                }
                            }
                        }
                        obj.put("models", arr)
                    } else {
                        obj.put("models", org.json.JSONArray())
                        try { conn.errorStream?.close() } catch (_: Throwable) {}
                    }
                    results.add(obj)
                } catch (_: Throwable) {
                } finally {
                    try { conn?.disconnect() } catch (_: Throwable) {}
                }
            }.apply { isDaemon = true; start() }
        }
        for (t in threads) {
            try { t.join(2400) } catch (_: InterruptedException) {}
        }
        val arr = org.json.JSONArray()
        results.sortedBy { it.optInt("port") }.forEach { arr.put(it) }
        return org.json.JSONObject().put("ok", true).put("servers", arr).toString()
    }

    @android.webkit.JavascriptInterface
    fun getPetEnabled(): Boolean {
        return PhoneControlOverlay.isPetEnabled(context)
    }

    @android.webkit.JavascriptInterface
    fun setPetEnabled(enabled: Boolean): String {
        return PhoneControlOverlay.setPetEnabled(context, enabled)
    }

    @android.webkit.JavascriptInterface
    fun petTaskDone() {
        activity.runOnUiThread { PhoneControlOverlay.notifyTaskComplete(context) }
    }

    @android.webkit.JavascriptInterface
    fun getPetFeature(key: String): Boolean {
        return PhoneControlOverlay.getPetFeatureEnabled(context, key)
    }

    @android.webkit.JavascriptInterface
    fun setPetFeature(key: String, enabled: Boolean) {
        PhoneControlOverlay.setPetFeatureEnabled(context, key, enabled)
    }

    @android.webkit.JavascriptInterface
    fun getPetSizeLevel(): String {
        return PhoneControlOverlay.getPetSizeLevel(context)
    }

    @android.webkit.JavascriptInterface
    fun setPetSizeLevel(level: String) {
        PhoneControlOverlay.setPetSizeLevel(context, level)
    }

    @android.webkit.JavascriptInterface
    fun petSimulateIdleSeconds(sec: Int) {
        PhoneControlOverlay.simulateIdleSeconds(sec)
    }

    @android.webkit.JavascriptInterface
    fun petEntranceDemo() {
        PhoneControlOverlay.demoPetEntrance()
    }

    @android.webkit.JavascriptInterface
    fun petLogRects() {
        PhoneControlOverlay.requestLogRects()
    }

    @android.webkit.JavascriptInterface
    fun petMood(stage: String) {
        PhoneControlOverlay.petMood(stage)
    }

    @android.webkit.JavascriptInterface
    fun petAlert(json: String) {
        try {
            val o = org.json.JSONObject(json)
            PhoneControlOverlay.petAlert(o.optString("type", "none"), o.optString("sessionId", ""), o.optString("text", ""))
        } catch (_: Throwable) {
        }
    }

    @android.webkit.JavascriptInterface
    fun openNativeSettings() {
        activity.runOnUiThread { onOpenNativeSettings() }
    }

    @android.webkit.JavascriptInterface
    fun openPhoneSettings() {
        activity.runOnUiThread { onOpenNativeSettings() }
    }

    private fun isMediaPermissionGranted(): Boolean {
        return try {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                context.checkSelfPermission(android.Manifest.permission.READ_MEDIA_IMAGES) == android.content.pm.PackageManager.PERMISSION_GRANTED &&
                    context.checkSelfPermission(android.Manifest.permission.READ_MEDIA_VIDEO) == android.content.pm.PackageManager.PERMISSION_GRANTED
            } else {
                context.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED
            }
        } catch (_: Throwable) {
            false
        }
    }

    @android.webkit.JavascriptInterface
    fun getPhoneEngineStatus(): String {
        val state = KimiServerManager.state.value
        val port = if (state.port > 0) state.port else KimiServerManager.lastPort
        val overlayOk = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.M || android.provider.Settings.canDrawOverlays(context)
        return JSONObject()
            .put("appVersion", BuildConfig.VERSION_NAME)
            .put("versionCode", BuildConfig.VERSION_CODE)
            .put("engineStatus", state.status.name)
            .put("enginePort", port)
            .put("serverUrl", if (port > 0) "http://127.0.0.1:$port" else "")
            .put("workspace", KimiServerManager.workspacePath(context))
            .put("kimiHome", KimiServerManager.kimiHomePath(context))
            .put("allFilesAccess", ExternalStorageAccess.isAllFilesGranted())
            .put("accessibilityEnabled", KimiAccessibilityService.isEnabled(context) && KimiAccessibilityService.instance != null)
            .put("overlayGranted", overlayOk)
            .put("mediaGranted", isMediaPermissionGranted())
            .put("petEnabled", PhoneControlOverlay.isPetEnabled(context))
            .toString()
    }

    @android.webkit.JavascriptInterface
    fun openOverlaySettings() {
        activity.runOnUiThread {
            try {
                val intent = Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + context.packageName))
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                activity.startActivity(intent)
            } catch (_: Throwable) {
                try {
                    val intent = Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    activity.startActivity(intent)
                } catch (_: Throwable) {}
            }
        }
    }

    @android.webkit.JavascriptInterface
    fun openAppDetailsSettings() {
        activity.runOnUiThread {
            try {
                val intent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + context.packageName))
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                activity.startActivity(intent)
            } catch (_: Throwable) {}
        }
    }

    @android.webkit.JavascriptInterface
    fun requestMediaPermissions() {
        activity.runOnUiThread {
            try {
                val perms = if (android.os.Build.VERSION.SDK_INT >= 33) {
                    arrayOf(android.Manifest.permission.READ_MEDIA_IMAGES, android.Manifest.permission.READ_MEDIA_VIDEO)
                } else {
                    arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                }
                activity.requestPermissions(perms, 4411)
            } catch (_: Throwable) {}
        }
    }

    @android.webkit.JavascriptInterface
    fun restartEngine() {
        KimiServerManager.restart(context)
    }

    @android.webkit.JavascriptInterface
    fun setActiveSessionId(id: String) {
        PhoneControlOverlay.activeSessionId = if (id.isBlank()) null else id
    }

    @android.webkit.JavascriptInterface
    fun fetchModelsNative(baseUrl: String, apiKey: String): String {
        val trimmed = baseUrl.trim().trimEnd('/')
        if (trimmed.isEmpty()) return org.json.JSONObject().put("ok", false).put("detail", "API 地址为空").toString()
        val candidates = mutableListOf("$trimmed/models")
        if (!trimmed.endsWith("/models")) {
            // Anthropic-style base URLs (e.g. .../anthropic or .../coding) often expose /v1/models
            val uri = android.net.Uri.parse(trimmed)
            if (uri.scheme != null && uri.host != null && !uri.path.orEmpty().endsWith("/v1")) {
                candidates.add("${uri.scheme}://${uri.authority}/v1/models")
            }
        }
        var lastError = "请求失败"
        var lastStatus = -1
        for (url in candidates.distinct()) {
            var conn: java.net.HttpURLConnection? = null
            try {
                conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 12000
                conn.readTimeout = 15000
                conn.requestMethod = "GET"
                conn.instanceFollowRedirects = true
                if (apiKey.isNotBlank()) {
                    conn.setRequestProperty("Authorization", "Bearer $apiKey")
                    conn.setRequestProperty("x-api-key", apiKey)
                }
                conn.setRequestProperty("Accept", "application/json")
                val code = conn.responseCode
                val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
                lastStatus = code
                if (code in 200..299) {
                    val obj = org.json.JSONObject(text)
                    val arr = obj.optJSONArray("data") ?: obj.optJSONArray("models")
                    val out = org.json.JSONArray()
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i)
                            if (o != null) {
                                val id = o.optString("id").ifBlank { o.optString("name") }
                                if (id.isNotBlank()) {
                                    out.put(org.json.JSONObject().put("id", id).put("displayName", o.optString("display_name").ifBlank { o.optString("name") }))
                                }
                            }
                        }
                    }
                    if (out.length() > 0) {
                        return org.json.JSONObject().put("ok", true).put("models", out).toString()
                    }
                    lastError = "接口返回为空"
                } else {
                    lastError = text.take(200).ifBlank { "HTTP $code" }
                }
            } catch (e: Throwable) {
                lastError = e.message ?: e.toString()
            } finally {
                conn?.disconnect()
            }
        }
        return org.json.JSONObject().put("ok", false).put("status", lastStatus).put("detail", lastError).toString()
    }

    @android.webkit.JavascriptInterface
    fun getCapabilitiesStatus(): String {
        return JSONObject()
            .put("allFilesAccess", ExternalStorageAccess.isAllFilesGranted())
            .put("accessibilityEnabled", KimiAccessibilityService.isEnabled(context) && KimiAccessibilityService.instance != null)
            .toString()
    }

    @android.webkit.JavascriptInterface
    fun openAllFilesSettings() {
        activity.runOnUiThread {
            activity.openAllFilesAccessSettings()
        }
    }

    @android.webkit.JavascriptInterface
    fun openAccessibilitySettings() {
        activity.runOnUiThread {
            activity.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    @android.webkit.JavascriptInterface
    fun copyText(text: String) {
        activity.runOnUiThread {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Kimi Code", text))
            Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
        }
    }

    @android.webkit.JavascriptInterface
    fun shareText(text: String) {
        activity.runOnUiThread {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            context.startActivity(Intent.createChooser(send, "分享").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    @android.webkit.JavascriptInterface
    fun openExternalUrl(url: String) {
        activity.runOnUiThread {
            try {
                val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
                activity.startActivity(intent)
            } catch (_: Exception) {
                Toast.makeText(context, "无法打开链接", Toast.LENGTH_SHORT).show()
            }
        }
    }

    @android.webkit.JavascriptInterface
    fun notifyDeliveredFiles(json: String): String {
        return try {
            val arr = org.json.JSONArray(json)
            val paths = ArrayList<String>()
            for (i in 0 until arr.length()) {
                when (val item = arr.opt(i)) {
                    is String -> if (item.isNotBlank() && java.io.File(item).isFile) paths.add(item)
                    is org.json.JSONObject -> {
                        val p = item.optString("path", "")
                        if (p.isNotBlank() && java.io.File(p).isFile) paths.add(p)
                    }
                    else -> {}
                }
            }
            DeliveryNotifier.notifyDelivered(context, paths, null)
            JSONObject().put("ok", true).put("count", paths.size).toString()
        } catch (t: Throwable) {
            JSONObject().put("ok", false).put("error", t.message ?: "notifyFailed").toString()
        }
    }

    @android.webkit.JavascriptInterface
    fun previewFileInfo(path: String): String {
        return try {
            val clean = if (path.startsWith("file://")) (android.net.Uri.parse(path).path ?: path) else path
            val f = java.io.File(clean)
            if (!f.exists() || !f.isFile) {
                return JSONObject().put("ok", false).put("error", "notFound").put("path", clean).toString()
            }
            val ext = f.extension.lowercase(java.util.Locale.ROOT)
            val mime = LocalFileServer.mimeForExt(ext)
            LocalFileServer.ensureStarted()
            var kind = "other"
            var handled = false
            var pageCount = 0
            var mediaUrl: String? = null
            var docxUrl: String? = null
            var pdfPageBase: String? = null
            when (ext) {
                "pdf" -> {
                    kind = "pdf"
                    handled = true
                    pageCount = LocalFileServer.pdfPageCount(f)
                    mediaUrl = LocalFileServer.mediaUrl(f.absolutePath)
                    pdfPageBase = LocalFileServer.pdfPageBaseUrl(f.absolutePath)
                }
                "docx" -> {
                    kind = "docx"
                    handled = true
                    docxUrl = LocalFileServer.docxUrl(f.absolutePath)
                    mediaUrl = docxUrl
                }
                "doc" -> {
                    kind = "other"
                    handled = true
                }
                "mp4", "m4v", "webm", "mov", "3gp", "mkv" -> {
                    kind = "video"
                    handled = true
                    mediaUrl = LocalFileServer.mediaUrl(f.absolutePath)
                }
                "png", "jpg", "jpeg", "gif", "webp", "bmp", "ico", "svg", "avif" -> {
                    kind = "image"
                    handled = true
                    mediaUrl = LocalFileServer.mediaUrl(f.absolutePath)
                }
            }
            JSONObject()
                .put("ok", true)
                .put("handled", handled)
                .put("exists", true)
                .put("size", f.length())
                .put("kind", kind)
                .put("mime", mime)
                .put("path", f.absolutePath)
                .put("pageCount", pageCount)
                .put("mediaUrl", mediaUrl ?: JSONObject.NULL)
                .put("docxUrl", docxUrl ?: JSONObject.NULL)
                .put("pdfPageBase", pdfPageBase ?: JSONObject.NULL)
                .toString()
        } catch (t: Throwable) {
            JSONObject().put("ok", false).put("error", t.message ?: "previewInfoError").toString()
        }
    }

    @android.webkit.JavascriptInterface
    fun openExternalFile(path: String): String {
        return try {
            val clean = if (path.startsWith("file://")) (android.net.Uri.parse(path).path ?: path) else path
            val f = java.io.File(clean)
            if (!f.exists() || !f.isFile) {
                return JSONObject().put("ok", false).put("error", "notFound").toString()
            }
            val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".fileprovider", f)
            val mime = LocalFileServer.mimeForExt(f.extension)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                clipData = ClipData.newRawUri("file", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.runOnUiThread {
                try {
                    context.startActivity(intent)
                } catch (_: Throwable) {
                    try {
                        val anyType = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, "*/*")
                            clipData = ClipData.newRawUri("file", uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(Intent.createChooser(anyType, "打开文件").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (t2: Throwable) {
                        Toast.makeText(context, "未找到可打开此文件的应用", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            JSONObject().put("ok", true).toString()
        } catch (t: Throwable) {
            JSONObject().put("ok", false).put("error", t.message ?: "openFailed").toString()
        }
    }
}
