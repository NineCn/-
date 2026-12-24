package com.kimi.code.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Xml
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.io.BufferedReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.zip.ZipFile
import kotlin.math.roundToInt

object LocalFileServer {
    private val pdfLock = Any()
    private val executor = Executors.newCachedThreadPool { r ->
        Thread(r, "kimi-local-file-http").apply { isDaemon = true }
    }
    private val token: String by lazy { UUID.randomUUID().toString().replace("-", "") }

    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile var port: Int = 0
        private set

    @Synchronized
    fun ensureStarted(): Int {
        val existing = serverSocket
        if (existing != null && !existing.isClosed) return port
        val ss = ServerSocket(0, 64, InetAddress.getByName("127.0.0.1"))
        serverSocket = ss
        port = ss.localPort
        val t = Thread({
            while (!ss.isClosed) {
                try {
                    val s = ss.accept()
                    executor.execute { handleClient(s) }
                } catch (_: Throwable) {
                    break
                }
            }
        }, "kimi-local-file-accept")
        t.isDaemon = true
        t.start()
        return port
    }

    fun mimeForExt(extRaw: String): String {
        return when (extRaw.lowercase(Locale.ROOT).removePrefix(".")) {
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "3gp" -> "video/3gpp"
            "mkv" -> "video/x-matroska"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "m4a" -> "audio/mp4"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "bmp" -> "image/bmp"
            "ico" -> "image/x-icon"
            "svg" -> "image/svg+xml"
            "avif" -> "image/avif"
            "pdf" -> "application/pdf"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "doc" -> "application/msword"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "zip" -> "application/zip"
            "apk" -> "application/vnd.android.package-archive"
            "txt", "md", "log", "json", "xml", "html", "htm", "css", "js", "ts", "py", "kt", "java", "c", "cpp", "h" -> "text/plain"
            else -> "application/octet-stream"
        }
    }

    private fun mimeForPath(name: String): String {
        val ext = name.substringAfterLast('.', "")
        return mimeForExt(ext)
    }

    private fun encPath(p: String): String = URLEncoder.encode(p, "UTF-8").replace("+", "%20")

    fun mediaUrl(absPath: String): String {
        val p = ensureStarted()
        return "http://127.0.0.1:$p/media?token=$token&path=${encPath(absPath)}"
    }

    fun docxUrl(absPath: String): String {
        val p = ensureStarted()
        return "http://127.0.0.1:$p/docx-html?token=$token&path=${encPath(absPath)}"
    }

    fun pdfPageBaseUrl(absPath: String): String {
        val p = ensureStarted()
        return "http://127.0.0.1:$p/pdf-page?token=$token&path=${encPath(absPath)}&"
    }

    fun pdfPageCount(f: File): Int {
        return try {
            val pfd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
            try {
                val r = PdfRenderer(pfd)
                try { r.pageCount } finally { r.close() }
            } finally {
                pfd.close()
            }
        } catch (_: Throwable) {
            0
        }
    }

    private fun parseQuery(q: String?): Map<String, String> {
        if (q.isNullOrEmpty()) return emptyMap()
        val map = HashMap<String, String>()
        for (part in q.split('&')) {
            val idx = part.indexOf('=')
            if (idx < 0) {
                map[URLDecoder.decode(part, "UTF-8")] = ""
            } else {
                val k = URLDecoder.decode(part.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(part.substring(idx + 1), "UTF-8")
                map[k] = v
            }
        }
        return map
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = 20000
            socket.tcpNoDelay = true
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.ISO_8859_1))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) return
            val method = parts[0].uppercase(Locale.ROOT)
            val headOnly = method == "HEAD"
            val target = parts[1]
            val headers = HashMap<String, String>()
            var line: String? = reader.readLine()
            var count = 0
            while (!line.isNullOrEmpty() && count < 100) {
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase(Locale.ROOT)] = line.substring(colon + 1).trim()
                }
                line = reader.readLine()
                count++
            }
            val qIdx = target.indexOf('?')
            val rawPath = if (qIdx >= 0) target.substring(0, qIdx) else target
            val query = if (qIdx >= 0) target.substring(qIdx + 1) else ""
            val params = parseQuery(query)
            val out = socket.getOutputStream()

            if (params["token"] != token) {
                writeBytes(out, 403, "Forbidden", "text/plain; charset=utf-8", "forbidden".toByteArray(), headOnly)
                return
            }

            when (rawPath) {
                "/media" -> {
                    val f = File(params["path"] ?: "")
                    if (!f.isFile) {
                        writeBytes(out, 404, "Not Found", "text/plain; charset=utf-8", "not found".toByteArray(), headOnly)
                        return
                    }
                    streamMedia(out, f, headers["range"], headOnly)
                }
                "/pdf-info" -> {
                    val f = File(params["path"] ?: "")
                    val pc = if (f.isFile) pdfPageCount(f) else 0
                    val body = JSONObject().put("ok", pc > 0).put("pageCount", pc).toString().toByteArray(Charsets.UTF_8)
                    writeBytes(out, 200, "OK", "application/json; charset=utf-8", body, headOnly)
                }
                "/pdf-page" -> {
                    val f = File(params["path"] ?: "")
                    val pageNum = (params["page"]?.toIntOrNull() ?: 1)
                    val widthPx = (params["w"]?.toIntOrNull() ?: 960).coerceIn(600, 1600)
                    val jpeg = if (f.isFile) renderPdfPageJpeg(f, pageNum, widthPx) else null
                    if (jpeg != null) {
                        writeBytes(out, 200, "OK", "image/jpeg", jpeg, headOnly, mapOf("Cache-Control" to "private, max-age=120"))
                    } else {
                        writeBytes(out, 500, "Render Error", "text/plain; charset=utf-8", "pdf render failed".toByteArray(), headOnly)
                    }
                }
                "/docx-html" -> {
                    val f = File(params["path"] ?: "")
                    val html = if (f.isFile) {
                        try {
                            convertDocxToHtml(f)
                        } catch (t: Throwable) {
                            errorHtml("无法解析该 Word 文档（可能是旧版 .doc 二进制格式或文件已损坏）。请使用下方“用其他应用打开”。")
                        }
                    } else {
                        errorHtml("找不到该文件。")
                    }
                    writeBytes(out, 200, "OK", "text/html; charset=utf-8", html.toByteArray(Charsets.UTF_8), headOnly)
                }
                else -> writeBytes(out, 404, "Not Found", "text/plain; charset=utf-8", "unknown route".toByteArray(), headOnly)
            }
        } catch (_: Throwable) {
        } finally {
            try { socket.close() } catch (_: Throwable) {}
        }
    }

    private fun writeHead(
        out: OutputStream,
        code: Int,
        reason: String,
        contentType: String,
        contentLength: Long,
        extra: Map<String, String> = emptyMap(),
    ) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
        sb.append("Content-Type: ").append(contentType).append("\r\n")
        sb.append("Content-Length: ").append(contentLength).append("\r\n")
        sb.append("Connection: close\r\n")
        sb.append("Access-Control-Allow-Origin: *\r\n")
        sb.append("Accept-Ranges: bytes\r\n")
        sb.append("Cache-Control: no-store\r\n")
        for ((k, v) in extra) {
            sb.append(k).append(": ").append(v).append("\r\n")
        }
        sb.append("\r\n")
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
        out.flush()
    }

    private fun writeBytes(
        out: OutputStream,
        code: Int,
        reason: String,
        contentType: String,
        data: ByteArray,
        headOnly: Boolean,
        extra: Map<String, String> = emptyMap(),
    ) {
        writeHead(out, code, reason, contentType, data.size.toLong(), extra)
        if (!headOnly) {
            out.write(data)
            out.flush()
        }
    }

    private fun streamMedia(out: OutputStream, f: File, rangeHeader: String?, headOnly: Boolean) {
        val total = f.length()
        var start = 0L
        var end = if (total > 0) total - 1 else -1L
        var code = 200
        var reason = "OK"

        if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=") && total > 0) {
            val spec = rangeHeader.removePrefix("bytes=").substringBefore(',').trim()
            val dash = spec.indexOf('-')
            if (dash >= 0) {
                val sPart = spec.substring(0, dash).trim()
                val ePart = spec.substring(dash + 1).trim()
                try {
                    if (sPart.isEmpty() && ePart.isNotEmpty()) {
                        val suffix = ePart.toLong()
                        if (suffix > 0) {
                            start = maxOf(0L, total - suffix)
                            end = total - 1
                            code = 206
                            reason = "Partial Content"
                        }
                    } else if (sPart.isNotEmpty()) {
                        val s = sPart.toLong()
                        if (s in 0 until total) {
                            start = s
                            end = if (ePart.isNotEmpty()) ePart.toLong().coerceAtMost(total - 1) else total - 1
                            if (end >= start) {
                                code = 206
                                reason = "Partial Content"
                            }
                        } else {
                            writeHead(out, 416, "Requested Range Not Satisfiable", "text/plain", 0, mapOf("Content-Range" to "bytes */$total"))
                            return
                        }
                    }
                } catch (_: NumberFormatException) {
                    start = 0
                    end = total - 1
                    code = 200
                    reason = "OK"
                }
            }
        }

        val count = if (end >= start) end - start + 1 else 0L
        val extra = HashMap<String, String>()
        if (code == 206) extra["Content-Range"] = "bytes $start-$end/$total"
        writeHead(out, code, reason, mimeForPath(f.name), count, extra)
        if (headOnly || count <= 0L) return

        FileInputStream(f).use { fis ->
            var skipped = 0L
            while (skipped < start) {
                val s = fis.skip(start - skipped)
                if (s <= 0L) {
                    if (fis.read() == -1) break
                    skipped++
                } else {
                    skipped += s
                }
            }
            val buf = ByteArray(65536)
            var remaining = count
            while (remaining > 0L) {
                val r = fis.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                if (r <= 0) break
                out.write(buf, 0, r)
                remaining -= r
            }
            out.flush()
        }
    }

    private fun renderPdfPageJpeg(f: File, pageNum1Based: Int, widthPx: Int): ByteArray? {
        synchronized(pdfLock) {
            var bmp: Bitmap? = null
            return try {
                val pfd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
                try {
                    val renderer = PdfRenderer(pfd)
                    try {
                        if (renderer.pageCount <= 0) return null
                        val idx = pageNum1Based.coerceIn(1, renderer.pageCount) - 1
                        val page = renderer.openPage(idx)
                        try {
                            val w = widthPx
                            val h = (w.toFloat() * page.height.toFloat() / page.width.toFloat()).roundToInt().coerceIn(1, 4000)
                            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            bmp = b
                            val canvas = Canvas(b)
                            canvas.drawColor(Color.WHITE)
                            page.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val baos = ByteArrayOutputStream(w * h / 3)
                            b.compress(Bitmap.CompressFormat.JPEG, 88, baos)
                            baos.toByteArray()
                        } finally {
                            page.close()
                        }
                    } finally {
                        renderer.close()
                    }
                } finally {
                    pfd.close()
                }
            } catch (_: Throwable) {
                null
            } finally {
                try { bmp?.recycle() } catch (_: Throwable) {}
            }
        }
    }

    private fun errorHtml(msg: String): String {
        return "<!doctype html><html><head><meta charset=\"utf-8\"></head><body style=\"margin:0;padding:32px 20px;font-family:sans-serif;background:#fff;color:#444;line-height:1.7;font-size:15px;\"><div>$msg</div></body></html>"
    }

    private fun escapeHtml(s: String): String {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    }

    private fun convertDocxToHtml(f: File): String {
        val zip = ZipFile(f)
        try {
            val entry = zip.getEntry("word/document.xml") ?: return errorHtml("Word 文档内缺少正文内容。")
            val xmlBytes = zip.getInputStream(entry).use { it.readBytes() }
            val parser = Xml.newPullParser()
            parser.setInput(xmlBytes.inputStream(), "UTF-8")

            val bodyOut = StringBuilder()
            val pTexts = ArrayList<StringBuilder>()
            val tdBufs = ArrayList<StringBuilder>()
            val trBufs = ArrayList<StringBuilder>()
            val tblBufs = ArrayList<StringBuilder>()
            var runBold = false
            var runItalic = false
            var curPTag = "p"

            fun attrVal(name: String): String? {
                for (i in 0 until parser.attributeCount) {
                    if (parser.getAttributeName(i).substringAfter(':') == name) return parser.getAttributeValue(i)
                }
                return null
            }

            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        when (val tag = parser.name.substringAfter(':')) {
                            "p" -> {
                                pTexts.add(StringBuilder())
                                curPTag = "p"
                            }
                            "pStyle" -> {
                                val v = attrVal("val") ?: ""
                                curPTag = when {
                                    v == "Heading1" || v == "1" || v.equals("Title", true) -> "h2"
                                    v == "Heading2" || v == "2" -> "h3"
                                    v == "Heading3" || v == "3" -> "h4"
                                    else -> "p"
                                }
                            }
                            "r" -> {
                                runBold = false
                                runItalic = false
                            }
                            "b" -> runBold = true
                            "i" -> runItalic = true
                            "t" -> {
                                val txt = parser.nextText()
                                if (!txt.isNullOrEmpty() && pTexts.isNotEmpty()) {
                                    var seg = escapeHtml(txt)
                                    if (runBold) seg = "<strong>$seg</strong>"
                                    if (runItalic) seg = "<em>$seg</em>"
                                    pTexts.last().append(seg)
                                }
                            }
                            "tab" -> pTexts.lastOrNull()?.append(" ")
                            "br", "cr" -> pTexts.lastOrNull()?.append("<br>")
                            "tbl" -> tblBufs.add(StringBuilder())
                            "tr" -> trBufs.add(StringBuilder())
                            "tc" -> tdBufs.add(StringBuilder())
                            else -> {}
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        when (val tag = parser.name.substringAfter(':')) {
                            "p" -> {
                                if (pTexts.isNotEmpty()) {
                                    val content = pTexts.removeAt(pTexts.lastIndex).toString()
                                    val pTag = curPTag
                                    curPTag = "p"
                                    val html = if (content.isBlank()) "" else "<$pTag>$content</$pTag>"
                                    if (tdBufs.isNotEmpty()) tdBufs.last().append(html) else bodyOut.append(html)
                                }
                            }
                            "tc" -> {
                                if (tdBufs.isNotEmpty()) {
                                    val inner = tdBufs.removeAt(tdBufs.lastIndex).toString().ifBlank { "&nbsp;" }
                                    if (trBufs.isNotEmpty()) trBufs.last().append("<td>$inner</td>")
                                    else if (tdBufs.isNotEmpty()) tdBufs.last().append("<table border=\"1\"><tr><td>$inner</td></tr></table>")
                                }
                            }
                            "tr" -> {
                                if (trBufs.isNotEmpty()) {
                                    val inner = trBufs.removeAt(trBufs.lastIndex).toString()
                                    if (tblBufs.isNotEmpty()) tblBufs.last().append("<tr>$inner</tr>")
                                    else bodyOut.append("<table><tr>$inner</tr></table>")
                                }
                            }
                            "tbl" -> {
                                if (tblBufs.isNotEmpty()) {
                                    val inner = tblBufs.removeAt(tblBufs.lastIndex).toString()
                                    val wrapped = "<table>$inner</table>"
                                    when {
                                        tdBufs.isNotEmpty() -> tdBufs.last().append(wrapped)
                                        tblBufs.isNotEmpty() -> tblBufs.last().append(wrapped)
                                        else -> bodyOut.append(wrapped)
                                    }
                                }
                            }
                        }
                    }
                }
                event = parser.next()
            }

            val css = "body{font-family:-apple-system,'Noto Sans CJK SC','Source Han Sans SC','Microsoft YaHei',sans-serif;color:#1f2328;background:#ffffff;padding:14px 16px;margin:0;line-height:1.65;font-size:15px;word-wrap:break-word;overflow-wrap:anywhere;}h2,h3,h4{color:#111;margin:14px 0 8px;line-height:1.4;}p{margin:7px 0;}table{border-collapse:collapse;width:100%;margin:12px 0;font-size:13px;}td,th{border:1px solid #d0d7de;padding:6px 8px;vertical-align:top;text-align:left;}strong{font-weight:600;}"
            return "<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><style>$css</style></head><body>$bodyOut</body></html>"
        } finally {
            zip.close()
        }
    }
}
