package com.kimi.code.android

import android.content.ContentResolver
import android.content.Context
import android.content.res.AssetManager
import android.system.Os
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.TimeUnit

enum class ServerStatus {
    IDLE, EXTRACTING, STARTING, RUNNING, ERROR
}

data class ServerUiState(
    val status: ServerStatus = ServerStatus.IDLE,
    val detail: String = "",
    val port: Int = 0,
    val logs: List<String> = emptyList(),
    val error: String? = null,
)

object KimiServerManager {
    private const val TAG = "KimiCodeRuntime"
    private val _state = MutableStateFlow(ServerUiState())
    val state: StateFlow<ServerUiState> = _state

    private val logBuffer = ConcurrentLinkedDeque<String>()
    @Volatile private var process: Process? = null
    @Volatile private var androidMcp: AndroidMcpServer? = null
    @Volatile private var workerThread: Thread? = null
    @Volatile private var startingOrRunning = false
    @Volatile private var currentPort = 0
    @Volatile var lastPort: Int = 0
        private set

    fun start(context: Context) {
        synchronized(this) {
            if (startingOrRunning) return
            startingOrRunning = true
        }
        val appContext = context.applicationContext
        val t = Thread {
            try {
                startInternal(appContext)
            } catch (e: Throwable) {
                Log.e(TAG, "Server start failed", e)
                appendLog("FATAL: ${e.stackTraceToString()}")
                startingOrRunning = false
                _state.value = _state.value.copy(
                    status = ServerStatus.ERROR,
                    detail = e.message ?: e.toString(),
                    error = e.stackTraceToString(),
                    logs = logBuffer.toList().takeLast(40),
                )
            }
        }
        t.name = "kimi-server-launcher"
        workerThread = t
        t.start()
    }

    fun restart(context: Context) {
        stop()
        Thread {
            Thread.sleep(800)
            start(context)
        }.start()
    }

    fun stop() {
        startingOrRunning = false
        try {
            process?.destroy()
        } catch (_: Throwable) {
        }
        try {
            androidMcp?.stop()
            androidMcp = null
        } catch (_: Throwable) {
        }
        process = null
        synchronized(this) {
            workerThread?.interrupt()
            workerThread = null
        }
        _state.value = ServerUiState(status = ServerStatus.IDLE, detail = "已停止")
    }

    fun workspacePath(context: Context): String = File(context.filesDir, "workspace").absolutePath
    fun kimiHomePath(context: Context): String = File(context.filesDir, "kimi-home").absolutePath

    private fun appendLog(line: String) {
        logBuffer.addLast(line)
        while (logBuffer.size > 250) logBuffer.pollFirst()
    }

    private fun pushLogState() {
        val logs = logBuffer.toList().takeLast(30)
        _state.value = _state.value.copy(logs = logs)
    }

    private fun copyAssetTree(am: AssetManager, assetPath: String, target: File) {
        val children = try {
            am.list(assetPath)
        } catch (_: IOException) {
            null
        }
        if (!children.isNullOrEmpty()) {
            target.mkdirs()
            for (child in children) {
                val sub = if (assetPath.isEmpty()) child else "$assetPath/$child"
                copyAssetTree(am, sub, File(target, child))
            }
        } else {
            target.parentFile?.mkdirs()
            try {
                am.open(assetPath).use { input ->
                    target.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
                }
            } catch (e: IOException) {
                // Empty directory asset folder; safe to skip
            }
        }
    }

    private fun prepareAssets(context: Context) {
        val serverDir = File(context.filesDir, "kimi-server")
        val webDistDir = File(context.filesDir, "web-dist")
        val stampFile = File(context.filesDir, ".asset-stamp")
        val serverAssetLen = context.assets.open("kimi-server/server.mjs").use { it.available() }
        val indexHtmlHash = context.assets.open("web-dist/index.html").use { input ->
            input.readBytes().contentHashCode()
        }
        val expectedStamp = "${BuildConfig.VERSION_CODE}:$serverAssetLen:$indexHtmlHash"
        val ready = stampFile.exists() &&
            stampFile.readText() == expectedStamp &&
            File(serverDir, "server.mjs").length() > 0L &&
            File(webDistDir, "index.html").isFile

        if (ready) return

        _state.value = _state.value.copy(status = ServerStatus.EXTRACTING, detail = "首次启动：正在释放官方 Kimi Code 引擎与界面资源…")
        if (serverDir.exists()) serverDir.deleteRecursively()
        if (webDistDir.exists()) webDistDir.deleteRecursively()
        serverDir.mkdirs()
        copyAssetTree(context.assets, "kimi-server", serverDir)
        _state.value = _state.value.copy(detail = "正在释放官方移动端 Web 界面组件…")
        copyAssetTree(context.assets, "web-dist", webDistDir)
        stampFile.writeText(expectedStamp)
    }

    private fun makeLink(targetPath: String, linkFile: File) {
        try {
            if (linkFile.exists() || android.system.Os.lstat(linkFile.absolutePath) != null) {
                linkFile.delete()
            }
        } catch (_: Throwable) {
            linkFile.delete()
        }
        linkFile.parentFile?.mkdirs()
        try {
            Os.symlink(targetPath, linkFile.absolutePath)
        } catch (e: Throwable) {
            try {
                Os.link(targetPath, linkFile.absolutePath)
            } catch (e2: Throwable) {
                appendLog("symlink failed for ${linkFile.name}: ${e.message}")
            }
        }
    }

    private fun prepareDirsAndLinks(context: Context) {
        val nativeLib = context.applicationInfo.nativeLibraryDir
        val usrDir = File(context.filesDir, "usr")
        val binDir = File(usrDir, "bin")
        val gitCore = File(usrDir, "libexec/git-core")
        listOf(
            File(context.filesDir, "home"),
            File(context.filesDir, "tmp"),
            File(context.filesDir, "kimi-home"),
            File(context.filesDir, "workspace"),
            binDir,
            gitCore,
        ).forEach { it.mkdirs() }

        makeLink("$nativeLib/libnode_bin.so", File(binDir, "node"))
        makeLink("$nativeLib/libbash_bin.so", File(binDir, "bash"))
        makeLink("$nativeLib/libbash_bin.so", File(binDir, "sh"))
        makeLink("$nativeLib/librg_bin.so", File(binDir, "rg"))
        makeLink("$nativeLib/libfd_bin.so", File(binDir, "fd"))
        makeLink("$nativeLib/libgit_bin.so", File(binDir, "git"))
        makeLink("$nativeLib/libgit_remote_http.so", File(gitCore, "git-remote-http"))
        makeLink("$nativeLib/libgit_remote_http.so", File(gitCore, "git-remote-https"))
        makeLink("$nativeLib/libgit_bin.so", File(gitCore, "git"))

        makeLink(File(context.filesDir, "workspace").absolutePath, File(context.filesDir, "home/workspace"))
        makeLink("/storage/emulated/0", File(context.filesDir, "home/sdcard"))
        makeLink("/storage/emulated/0", File(context.filesDir, "workspace/sdcard"))
        makeLink("/storage/emulated/0/Documents", File(context.filesDir, "home/Documents"))
        makeLink("/storage/emulated/0/Download", File(context.filesDir, "home/Download"))
        makeLink("/storage/emulated/0/DCIM", File(context.filesDir, "home/DCIM"))

        val readme = File(context.filesDir, "workspace/README.md")
        if (!readme.exists()) {
            readme.writeText(
                "# Kimi Code 工作区\n\n" +
                    "这是安卓本地 Agent 的默认工作目录。你可以在此新建/编辑代码文件，让 Kimi Code 使用 Bash、Grep、Glob 等工具直接操作。\n"
            )
        }
    }

    private fun ensureKimiConfigDefaults(kimiHome: File) {
        try {
            kimiHome.mkdirs()
            val cfg = File(kimiHome, "config.toml")
            val existing = if (cfg.isFile) cfg.readText(Charsets.UTF_8) else ""
            val prefix = StringBuilder()
            if (!Regex("""(?m)^\s*telemetry\s*=""").containsMatchIn(existing)) {
                prefix.appendLine("telemetry = false")
            }
            if (!Regex("""(?m)^\s*default_permission_mode\s*=""").containsMatchIn(existing)) {
                prefix.appendLine("default_permission_mode = \"auto\"")
            }
            if (prefix.isNotEmpty()) {
                cfg.writeText(prefix.toString() + existing, Charsets.UTF_8)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "ensureKimiConfigDefaults failed: ${e.message}")
        }
        writeMobileAgentInstructions(kimiHome)
    }

    private fun writeMobileAgentInstructions(kimiHome: File) {
        try {
            kimiHome.mkdirs()
            val f = File(kimiHome, "AGENTS.md")
            val startM = "<!-- KIMICODER_MOBILE_RULES_START -->"
            val endM = "<!-- KIMICODER_MOBILE_RULES_END -->"
            val rules = """
## 手机端文件主动交付与完工纪律（KimiCoder 手机版强制规则）

1. 【干完活必须主动交付文件】任何任务只要产出了交付给用户的文件（例如 APK 安装包、MP4/视频、PDF、Word/PPT/Excel 文档、图片、音频、ZIP 压缩包、报告、HTML 页面等），在确认文件真实存在且大小非空后、结束回合之前，必须立即调用 `deliver_file` 工具（工具列表中名为 `deliver_file`，MCP 全名形如 `mcp__android-device__deliver_file`）交付每一个交付文件（多个文件传 `paths` 数组或分别调用），然后再给出简洁的最终汇报。严禁只在最终回复里写「文件路径：/storage/...」或反引号纯文本路径就结束回合、让用户自己找文件或主动追问。
2. 【汇报附可点击链接】调用 `deliver_file` 后，最终回复中提到文件位置时请同时写 Markdown 链接 `[文件名](file:///绝对路径)`（例如 `[成片.mp4](file:///storage/emulated/0/KimiCoder工作区/成片.mp4)`），不要只写不可点击的反引号纯文本路径。若 `deliver_file` 工具不可用或调用报错，更必须在回复正文中为每个交付文件给出 `[文件名](file:///绝对路径)` 链接（客户端也会自动识别交付文件路径并补发交付卡片与通知）。
3. 【后台任务未跑完不准收工】构建、视频渲染、导出、评审等后台 Bash 任务或后台 Agent 任务若影响最终交付物，必须跟踪并等待它们真正完成、核验最终产物（路径存在、文件大小非 0、格式符合要求）后再结束并调用 `deliver_file` 交付。禁止在后台任务仍在运行时只说一句“正在处理/已安排”就停工让用户干等。若不得不先结束当前回合等待后台完成事件唤醒，必须在回复里明确写出“后台任务尚未完成、暂未交付”，并在收到后台完成通知后第一时间核验产物、调用 `deliver_file` 交付并汇报。
""".trimIndent()
            val block = startM + "\n" + rules + "\n" + endM
            val old = if (f.isFile) f.readText(Charsets.UTF_8) else ""
            val next = when {
                old.contains(startM) && old.contains(endM) -> {
                    val a = old.indexOf(startM)
                    val b = old.indexOf(endM, a) + endM.length
                    val head = old.substring(0, a).trimEnd()
                    val tail = old.substring(b).trimStart()
                    (if (head.isEmpty()) "" else "$head\n\n") + block + (if (tail.isEmpty()) "\n" else "\n\n$tail\n")
                }
                old.isBlank() -> block + "\n"
                else -> old.trimEnd() + "\n\n" + block + "\n"
            }
            if (next != old) f.writeText(next, Charsets.UTF_8)
        } catch (e: Throwable) {
            Log.w(TAG, "writeMobileAgentInstructions failed: ${e.message}")
        }
    }

    private fun findFreePort(): Int {
        return ServerSocket(0).use { it.localPort }
    }

    private fun httpGetOk(urlStr: String, timeoutMs: Int): Boolean {
        return try {
            val conn = URL(urlStr).openConnection() as HttpURLConnection
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.useCaches = false
            val code = conn.responseCode
            conn.disconnect()
            code == 200
        } catch (_: Throwable) {
            false
        }
    }

    private fun postJson(urlStr: String, body: String): Pair<Int, String> {
        return try {
            val conn = URL(urlStr).openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 3000
            conn.readTimeout = 5000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            Pair(code, text)
        } catch (_: Throwable) {
            Pair(-1, "")
        }
    }

    private fun prepareSystemCaBundle(context: Context): File {
        val out = File(context.filesDir, "sys-cacerts.pem")
        try {
            val dirs = listOf("/system/etc/security/cacerts", "/data/misc/user/0/cacerts-added")
            val bytesOut = java.io.ByteArrayOutputStream()
            var count = 0
            for (d in dirs) {
                val files = File(d).listFiles() ?: continue
                for (f in files) {
                    if (!f.isFile || !f.canRead()) continue
                    try {
                        val text = f.readText(Charsets.UTF_8)
                        if (text.contains("BEGIN CERTIFICATE")) {
                            bytesOut.write(text.toByteArray(Charsets.UTF_8))
                            if (!text.endsWith("\n")) bytesOut.write('\n'.code)
                            count++
                        }
                    } catch (_: Throwable) {
                    }
                }
            }
            if (count > 10) {
                out.writeBytes(bytesOut.toByteArray())
            }
        } catch (e: Throwable) {
            Log.w(TAG, "CA bundle prepare failed", e)
        }
        return out
    }

    private fun writeAndroidMcpJson(kimiHome: File, mcpPort: Int) {
        try {
            val file = File(kimiHome, "mcp.json")
            val root = if (file.isFile) {
                try { org.json.JSONObject(file.readText()) } catch (_: Throwable) { org.json.JSONObject() }
            } else {
                org.json.JSONObject()
            }
            val servers = root.optJSONObject("mcpServers") ?: org.json.JSONObject()
            val entry = org.json.JSONObject()
                .put("transport", "http")
                .put("url", "http://127.0.0.1:$mcpPort/mcp")
                .put("enabled", true)
                .put("deferred", false)
                .put("toolTimeoutMs", 600000)
            servers.put(AndroidMcpServer.SERVER_NAME, entry)
            root.put("mcpServers", servers)
            file.writeText(root.toString(2))
        } catch (e: Throwable) {
            Log.w(TAG, "write mcp.json failed", e)
        }
    }

    private fun startInternal(context: Context) {
        prepareAssets(context)
        prepareDirsAndLinks(context)

        ensureKimiConfigDefaults(File(context.filesDir, "kimi-home"))

        val mcp = AndroidMcpServer(context)
        androidMcp = mcp
        val mcpPort = mcp.start()
        writeAndroidMcpJson(File(context.filesDir, "kimi-home"), mcpPort)

        val nativeLib = context.applicationInfo.nativeLibraryDir
        val serverMjs = File(context.filesDir, "kimi-server/server.mjs")
        val webDistDir = File(context.filesDir, "web-dist")
        val workspaceDir = File(context.filesDir, "workspace")
        val usrDir = File(context.filesDir, "usr")
        val binDir = File(usrDir, "bin")
        val gitCore = File(usrDir, "libexec/git-core")
        val homeDir = File(context.filesDir, "home")
        val tmpDir = File(context.filesDir, "tmp")
        val kimiHome = File(context.filesDir, "kimi-home")

        val port = findFreePort()
        currentPort = port
        lastPort = port

        _state.value = _state.value.copy(status = ServerStatus.STARTING, detail = "正在启动本地 Node.js Agent 服务 (端口 $port)…", port = port)

        val pb = ProcessBuilder(listOf("$nativeLib/libnode_bin.so", serverMjs.absolutePath))
        pb.directory(workspaceDir)
        pb.redirectErrorStream(true)
        val env = pb.environment()
        env["HOME"] = homeDir.absolutePath
        env["TMPDIR"] = tmpDir.absolutePath
        env["PREFIX"] = usrDir.absolutePath
        env["PATH"] = "${binDir.absolutePath}:$nativeLib:/system/bin:/system/xbin"
        env["LD_LIBRARY_PATH"] = "$nativeLib:/system/lib64"
        env["KIMI_CODE_HOME"] = kimiHome.absolutePath
        env["KIMI_WEB_ASSETS_DIR"] = webDistDir.absolutePath
        env["KIMI_PORT"] = port.toString()
        env["KIMI_SHELL_PATH"] = File(binDir, "bash").absolutePath
        env["SHELL"] = File(binDir, "bash").absolutePath
        env["GIT_EXEC_PATH"] = gitCore.absolutePath
        val caBundle = prepareSystemCaBundle(context)
        if (caBundle.isFile && caBundle.length() > 10000L) {
            env["SSL_CERT_FILE"] = caBundle.absolutePath
            env["NODE_EXTRA_CA_CERTS"] = caBundle.absolutePath
        }
        env["SSL_CERT_DIR"] = "/system/etc/security/cacerts"
        env["LANG"] = "en_US.UTF-8"
        env["LC_ALL"] = "en_US.UTF-8"
        env["USER"] = "kimi"
        env["LOGNAME"] = "kimi"

        val proc = pb.start()
        process = proc
        Log.i(TAG, "Started node process pid via $nativeLib/libnode_bin.so on port $port")

        val readerThread = Thread {
            try {
                proc.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        appendLog(line)
                        Log.d(TAG, line.take(300))
                        if (logBuffer.size % 5 == 0) pushLogState()
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "log reader stopped", e)
            }
        }
        readerThread.name = "kimi-server-log-reader"
        readerThread.isDaemon = true
        readerThread.start()

        val deadline = System.currentTimeMillis() + 90_000L
        var healthy = false
        while (System.currentTimeMillis() < deadline && startingOrRunning) {
            if (proc.exitValueSafe() != null) {
                val code = proc.exitValue()
                pushLogState()
                throw RuntimeException("本地引擎启动后退出 (exit code $code)。请查看下方日志。")
            }
            if (httpGetOk("http://127.0.0.1:$port/api/v1/config", 500)) {
                healthy = true
                break
            }
            Thread.sleep(350)
        }

        if (!healthy || !startingOrRunning) {
            pushLogState()
            if (startingOrRunning) {
                throw RuntimeException("等待本地 Agent 服务就绪超时。请查看下方日志。")
            }
            return
        }

        _state.value = _state.value.copy(
            status = ServerStatus.RUNNING,
            detail = "本地引擎运行中",
            port = port,
            logs = logBuffer.toList().takeLast(30),
            error = null,
        )
        Log.i(TAG, "Kimi Code server READY on http://127.0.0.1:$port")

        val (regCode, regBody) = postJson(
            "http://127.0.0.1:$port/api/v1/workspaces",
            "{\"root\":\"${workspaceDir.absolutePath}\",\"name\":\"默认工作区\",\"idempotency_key\":\"kimi-android-default-workspace\"}"
        )
        Log.i(TAG, "Register default workspace status: $regCode")
        try {
            val wsId = org.json.JSONObject(regBody).optJSONObject("data")?.optString("id") ?: ""
            if (wsId.isNotBlank()) {
                postJson("http://127.0.0.1:$port/api/v1/workspaces/$wsId/trust", "{}")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Trust default workspace failed", e)
        }

        val exitCode = proc.waitFor()
        if (startingOrRunning) {
            pushLogState()
            startingOrRunning = false
            _state.value = _state.value.copy(
                status = ServerStatus.ERROR,
                detail = "本地引擎进程已退出 (exit code $exitCode)",
                error = logBuffer.toList().takeLast(20).joinToString("\n"),
            )
        }
    }

    private fun Process.exitValueSafe(): Int? = try {
        exitValue()
    } catch (_: IllegalThreadStateException) {
        null
    }

    fun isWorkspaceConfigSet(context: Context): Boolean = currentPort != 0
}
