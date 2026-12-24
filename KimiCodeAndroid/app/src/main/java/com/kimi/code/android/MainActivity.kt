package com.kimi.code.android

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.ViewGroup
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

private val KimiLightColors = lightColorScheme(
    primary = Color(0xFF1A88FF),
    background = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFF2F3F5),
    onBackground = Color(0xDE000000),
    onSurface = Color(0xDE000000),
    onPrimary = Color.White,
)

private val systemBarsDarkState = mutableStateOf(false)
private val systemBarsBgIntState = mutableStateOf(android.graphics.Color.WHITE)

class MainActivity : ComponentActivity() {
    companion object {
        var dispatchJsToWeb: ((String) -> Unit)? = null
        @Volatile var isInForeground: Boolean = false
        private const val TAG_WS = "MainActivityWeb"
        private const val PROBE_JS = "(function(){try{var app=document.getElementById('app');var k=app?app.childElementCount:0;var u=location.href||'';var t=(document.body&&document.body.innerText||'').length;return 'OK:'+k+':'+t+':'+(u.indexOf('127.0.0.1')>=0?'1':'0')+':'+document.visibilityState;}catch(e){return 'ERR:'+e.message;}})()"
    }

    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var webViewRef: WebView? = null
    private val webViewGeneration = mutableStateOf(0)
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    @Volatile private var lastLoadedPort: Int = 0
    @Volatile private var lastLoadStartAt: Long = 0L
    @Volatile private var mainFrameLoadFailed: Boolean = false
    @Volatile private var lastPageFinishedAt: Long = 0L
    @Volatile private var lastRecreateAt: Long = 0L
    private var reloadRetryCount = 0
    private var lastAutoServerRestartAt = 0L
    private var lastWebKickAt = 0L
    private var currentBarsDark: Boolean = false

    private val healthCheckRunnable = Runnable { runWebHealthCheck() }

    fun openAllFilesAccessSettings() {
        try {
            val intent = Intent(
                android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                android.net.Uri.parse("package:$packageName"),
            )
            startActivity(intent)
        } catch (_: Exception) {
            try {
                startActivity(Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            } catch (_: Exception) {
            }
        }
    }

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val cb = filePathCallback
        filePathCallback = null
        if (cb == null) return@registerForActivityResult
        val data = result.data
        if (result.resultCode != RESULT_OK || data == null) {
            cb.onReceiveValue(null)
            return@registerForActivityResult
        }
        val results = mutableListOf<Uri>()
        data.data?.let { results.add(it) }
        data.clipData?.let { cd ->
            for (i in 0 until cd.itemCount) results.add(cd.getItemAt(i).uri)
        }
        cb.onReceiveValue(if (results.isNotEmpty()) results.toTypedArray() else null)
    }

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        var composeFirstFrameDrawn = false
        splash.setKeepOnScreenCondition { !composeFirstFrameDrawn }
        super.onCreate(savedInstanceState)
        splash.setOnExitAnimationListener { splashProvider ->
            val splashView = splashProvider.view
            val anim = android.animation.ObjectAnimator.ofFloat(splashView, "alpha", 1f, 0f)
            anim.duration = 180L
            anim.addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    splashProvider.remove()
                }
            })
            anim.start()
        }
        mainHandler.postDelayed({ composeFirstFrameDrawn = true }, 4000L)

        applySystemBarsDark(false)
        runCatching {
            val probe = android.view.View(this)
            val lp = android.widget.FrameLayout.LayoutParams(1, 1, android.view.Gravity.BOTTOM or android.view.Gravity.START)
            probe.layoutParams = lp
            probe.alpha = 0f
            probe.elevation = 0f
            probe.isFocusable = false
            probe.isClickable = false
            probe.isFocusableInTouchMode = false
            probe.importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            probe.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            ViewCompat.setOnApplyWindowInsetsListener(probe) { _, insets ->
                val vis = runCatching { insets.isVisible(WindowInsetsCompat.Type.ime()) }.getOrDefault(false)
                val bottom = runCatching { insets.getInsets(WindowInsetsCompat.Type.ime()).bottom }.getOrDefault(0)
                PhoneControlOverlay.onActivityImeInsets(vis, bottom)
                insets
            }
            (window.decorView as? ViewGroup)?.addView(probe, lp)
            imeProbeView = probe
        }
        DeliveryNotifier.ensureChannel(applicationContext)
        mainHandler.postDelayed({
            try {
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    notifPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
            } catch (_: Throwable) {}
        }, 3500L)
        handleDeliveryIntent(intent)
        setContent {
            val barsDark by systemBarsDarkState
            val barsBgInt by systemBarsBgIntState
            MaterialTheme(colorScheme = if (barsDark) darkColorScheme(primary = Color(0xFF1A88FF), background = Color(barsBgInt), surface = Color(barsBgInt)) else KimiLightColors) {
                val uiState by KimiServerManager.state.collectAsState()
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(barsBgInt))
                ) {
                    when (uiState.status) {
                        ServerStatus.RUNNING -> {
                            val wvGen by webViewGeneration
                            val wv = remember(wvGen) { createWebView() }
                            LaunchedEffect(Unit) { composeFirstFrameDrawn = true }
                            BackHandler(enabled = true) {
                                val w = webViewRef
                                if (w == null) {
                                    moveTaskToBack(true)
                                } else {
                                    val script = """
                                        (function(){
                                          try {
                                            if (typeof window.__kimiHandleAndroidBack === 'function' && window.__kimiHandleAndroidBack()) return 'true';
                                            var dlg = document.querySelector('.settings-dialog');
                                            if (dlg) { document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true })); return 'true'; }
                                            var mqm = document.querySelector('.mqm.model-dropdown, .perm-dropdown, .add-menu');
                                            if (mqm) { document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true })); document.body.click(); return 'true'; }
                                          } catch (e) {}
                                          return 'false';
                                        })()
                                    """.trimIndent()
                                    w.evaluateJavascript(script) { res ->
                                        if (res == "\"true\"") {
                                        } else if (w.canGoBack()) {
                                            w.goBack()
                                        } else {
                                            moveTaskToBack(true)
                                        }
                                    }
                                }
                            }
                            key(wvGen) {
                                WebViewContainer(
                                    webView = wv,
                                    port = uiState.port,
                                    modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
                                )
                            }
                        }
                        else -> {
                            SplashScreen(
                                state = uiState,
                                onRetry = { KimiServerManager.restart(applicationContext) },
                                onReady = { composeFirstFrameDrawn = true },
                            )
                        }
                    }
                }
            }
        }

        PhoneControlOverlay.restorePetIfEnabled(applicationContext)

        val serviceIntent = Intent(this, KimiServerService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }
    }

    private val themePollRunnable = object : Runnable {
        override fun run() {
            syncBarsWithWebTheme()
            mainHandler.postDelayed(this, 750L)
        }
    }

    private fun applySystemBarsDark(dark: Boolean, r: Int = -1, g: Int = -1, b: Int = -1) {
        currentBarsDark = dark
        systemBarsDarkState.value = dark
        val barColor = if (r >= 0 && g >= 0 && b >= 0) {
            android.graphics.Color.rgb(r, g, b)
        } else {
            if (dark) android.graphics.Color.rgb(18, 18, 18) else android.graphics.Color.WHITE
        }
        systemBarsBgIntState.value = barColor
        window.statusBarColor = barColor
        window.navigationBarColor = barColor
        if (Build.VERSION.SDK_INT >= 29) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        try {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        } catch (_: Throwable) {}
        try {
            webViewRef?.setBackgroundColor(barColor)
        } catch (_: Throwable) {}
    }

    private fun syncBarsWithWebTheme() {
        val wv = webViewRef ?: return
        try {
            wv.evaluateJavascript(
                "(function(){try{var els=[document.body,document.querySelector('.app'),document.documentElement];for(var i=0;i<els.length;i++){var el=els[i];if(!el)continue;var bg=getComputedStyle(el).backgroundColor||'';var m=bg.match(/[0-9.]+/g);if(m&&m.length>=3){if(m.length>=4&&parseFloat(m[3])<0.05)continue;var lum=parseFloat(m[0])*0.299+parseFloat(m[1])*0.587+parseFloat(m[2])*0.114;return (lum<128?'dark':'light')+':'+Math.round(parseFloat(m[0]))+','+Math.round(parseFloat(m[1]))+','+Math.round(parseFloat(m[2]));}}var d=(document.documentElement.getAttribute('data-color-scheme')||'').toLowerCase();if(d.indexOf('phantom')>=0)return 'dark:5,5,8';if(d.indexOf('dark')>=0)return 'dark:18,18,18';if(d.indexOf('light')>=0)return 'light:255,255,255';}catch(e){}return 'unknown';})()"
            ) { res ->
                val s = res?.removePrefix("\"")?.removeSuffix("\"") ?: return@evaluateJavascript
                val parts = s.split(":")
                val mode = parts.getOrNull(0) ?: ""
                val rgb = parts.getOrNull(1)?.split(",")
                val r = rgb?.getOrNull(0)?.toIntOrNull() ?: -1
                val g = rgb?.getOrNull(1)?.toIntOrNull() ?: -1
                val b = rgb?.getOrNull(2)?.toIntOrNull() ?: -1
                val targetColor = if (r >= 0 && g >= 0 && b >= 0) {
                    android.graphics.Color.rgb(r, g, b)
                } else {
                    if (mode == "dark") android.graphics.Color.rgb(18, 18, 18) else android.graphics.Color.WHITE
                }
                if (mode == "dark" || mode == "light") {
                    val isDark = mode == "dark"
                    if (currentBarsDark != isDark || systemBarsBgIntState.value != targetColor) {
                        applySystemBarsDark(isDark, r, g, b)
                    }
                }
            }
        } catch (_: Throwable) {}
    }

    private fun kickWebViewRedraw() {
        val now = SystemClock.uptimeMillis()
        if (now - lastWebKickAt < 150L) return
        lastWebKickAt = now
        val wv = webViewRef ?: return
        wv.post {
            try {
                wv.onResume()
                wv.resumeTimers()
                if (wv.visibility != android.view.View.VISIBLE) wv.visibility = android.view.View.VISIBLE
                wv.alpha = 1f
                wv.invalidate()
                wv.postInvalidateOnAnimation()
                wv.evaluateJavascript("(function(){try{window.dispatchEvent(new Event('resize'));window.dispatchEvent(new Event('focus'));}catch(e){}})()", null)
                syncBarsWithWebTheme()
            } catch (_: Throwable) {}
        }
    }

    private fun handleDeliveryIntent(i: Intent?) {
        val p = i?.getStringExtra(DeliveryNotifier.EXTRA_DELIVER_PATH)?.takeIf { it.isNotBlank() } ?: return
        i.removeExtra(DeliveryNotifier.EXTRA_DELIVER_PATH)
        val qp = org.json.JSONObject.quote(p)
        val js = "(function(){try{window.__kimiPendingOpenDeliverable=$qp;window.dispatchEvent(new CustomEvent('kimi-open-deliverable',{detail:{path:$qp}}));}catch(e){}})()"
        mainHandler.postDelayed({ dispatchJsToWeb?.invoke(js) }, 700L)
        mainHandler.postDelayed({ dispatchJsToWeb?.invoke(js) }, 2000L)
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent?): Boolean {
        if (ev != null && ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
            try {
                PhoneControlOverlay.notifyAppUserInteraction()
            } catch (_: Throwable) {}
        }
        return super.dispatchTouchEvent(ev)
    }

    private var imeProbeView: android.view.View? = null

    override fun onResume() {
        super.onResume()
        isInForeground = true
        PhoneControlOverlay.setMainActivityForeground(true)
        PhoneControlOverlay.restorePetIfEnabled(applicationContext)
        applySystemBarsDark(currentBarsDark)
        kickWebViewRedraw()
        mainHandler.removeCallbacks(themePollRunnable)
        mainHandler.postDelayed(themePollRunnable, 400L)
        mainHandler.postDelayed({ syncBarsWithWebTheme() }, 900L)

        if (KimiServerManager.state.value.status == ServerStatus.ERROR) {
            triggerServerAutoRestart("resume-status-error")
        }
        scheduleHealthCheck(900L)
    }

    override fun onPause() {
        isInForeground = false
        PhoneControlOverlay.setMainActivityForeground(false)
        mainHandler.removeCallbacks(themePollRunnable)
        mainHandler.removeCallbacks(healthCheckRunnable)
        try {
            webViewRef?.onPause()
        } catch (_: Throwable) {}
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            kickWebViewRedraw()
            syncBarsWithWebTheme()
            mainHandler.postDelayed({ syncBarsWithWebTheme() }, 400L)
            if (isInForeground) scheduleHealthCheck(1400L)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        kickWebViewRedraw()
        syncBarsWithWebTheme()
        handleDeliveryIntent(intent)
        if (isInForeground) scheduleHealthCheck(1000L)
    }

    override fun onDestroy() {
        PhoneControlOverlay.setMainActivityForeground(false)
        runCatching {
            imeProbeView?.let { pv ->
                ViewCompat.setOnApplyWindowInsetsListener(pv, null)
                (pv.parent as? ViewGroup)?.removeView(pv)
            }
            imeProbeView = null
        }
        mainHandler.removeCallbacks(healthCheckRunnable)
        mainHandler.removeCallbacks(themePollRunnable)
        super.onDestroy()
    }

    private fun scheduleHealthCheck(delayMs: Long) {
        mainHandler.removeCallbacks(healthCheckRunnable)
        mainHandler.postDelayed(healthCheckRunnable, delayMs)
    }

    private fun triggerServerAutoRestart(reason: String) {
        val now = SystemClock.uptimeMillis()
        if (now - lastAutoServerRestartAt < 20_000L) return
        lastAutoServerRestartAt = now
        Log.w(TAG_WS, "Triggering local server auto restart: $reason")
        Thread {
            try { KimiServerManager.restart(applicationContext) } catch (_: Throwable) {}
        }.start()
    }

    private fun isServerHttpAlive(port: Int): Boolean {
        if (port <= 0) return false
        return try {
            val conn = URL("http://127.0.0.1:$port/api/v1/config").openConnection() as HttpURLConnection
            conn.connectTimeout = 1200
            conn.readTimeout = 1200
            val code = conn.responseCode
            conn.disconnect()
            code in 200..399
        } catch (_: Throwable) {
            false
        }
    }

    private fun runWebHealthCheck() {
        if (!isInForeground) return
        val st = KimiServerManager.state.value
        if (st.status == ServerStatus.ERROR) {
            triggerServerAutoRestart("health-status-error")
            return
        }
        if (st.status != ServerStatus.RUNNING || st.port <= 0) return

        val port = st.port
        Thread {
            val alive = isServerHttpAlive(port)
            mainHandler.post {
                if (!isInForeground) return@post
                if (!alive) {
                    triggerServerAutoRestart("http-dead-while-running")
                    scheduleHealthCheck(6000L)
                    return@post
                }
                probeWebViewDom(port)
            }
        }.start()
    }

    private fun probeWebViewDom(port: Int) {
        if (!isInForeground) return
        val wv = webViewRef ?: return
        val done = AtomicBoolean(false)
        val timeoutRunnable = Runnable {
            if (done.compareAndSet(false, true) && isInForeground) {
                Log.w(TAG_WS, "WebView JS health probe timeout -> recreate WebView")
                recreateWebViewInstance("probe-timeout", true)
            }
        }
        mainHandler.postDelayed(timeoutRunnable, 1600L)
        try {
            wv.evaluateJavascript(PROBE_JS) { res ->
                if (!done.compareAndSet(false, true)) return@evaluateJavascript
                mainHandler.post {
                    mainHandler.removeCallbacks(timeoutRunnable)
                    if (!isInForeground) return@post
                    handleProbeResult(res ?: "", port, wv)
                }
            }
        } catch (_: Throwable) {
            if (done.compareAndSet(false, true)) {
                mainHandler.removeCallbacks(timeoutRunnable)
                recreateWebViewInstance("probe-exception", true)
            }
        }
    }

    private fun handleProbeResult(res: String, port: Int, wv: WebView) {
        val clean = res.trim().removeSurrounding("\"")
        val parts = clean.split(":")
        val kids = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val txtLen = parts.getOrNull(2)?.toIntOrNull() ?: 0
        val urlOk = parts.getOrNull(3) == "1"
        val healthy = clean.startsWith("OK:") && kids > 0 && txtLen > 0 && urlOk && !mainFrameLoadFailed
        if (healthy) {
            val curPortOk = (wv.url ?: "").startsWith("http://127.0.0.1:$port/")
            if (!curPortOk && lastLoadedPort != port) {
                ensureWebLoaded(port, true)
                return
            }
            reloadRetryCount = 0
            kickWebViewRedraw()
            return
        }
        Log.w(TAG_WS, "WebView unhealthy DOM ($clean, mainFrameFailed=$mainFrameLoadFailed), retry=$reloadRetryCount")
        if (reloadRetryCount < 2) {
            reloadRetryCount++
            ensureWebLoaded(port, true)
            scheduleHealthCheck(2400L)
        } else {
            reloadRetryCount = 0
            recreateWebViewInstance("dom-unhealthy-after-reload", true)
        }
    }

    private fun recreateWebViewInstance(reason: String, force: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (!force && now - lastRecreateAt < 4000L) return
        if (now - lastRecreateAt < 1200L) return
        lastRecreateAt = now
        Log.i(TAG_WS, "Recreating WebView instance, reason=$reason")

        val old = webViewRef
        webViewRef = null
        dispatchJsToWeb = null
        if (old != null) {
            try {
                old.stopLoading()
                (old.parent as? ViewGroup)?.removeView(old)
                old.removeJavascriptInterface("KimiAndroid")
            } catch (_: Throwable) {}
            mainHandler.postDelayed({
                try { old.destroy() } catch (_: Throwable) {}
            }, 700L)
        }
        lastLoadedPort = 0
        mainFrameLoadFailed = false
        lastLoadStartAt = 0L
        reloadRetryCount = 0
        webViewGeneration.value += 1
        scheduleHealthCheck(3800L)
    }

    private fun ensureWebLoaded(port: Int, force: Boolean = false) {
        if (port <= 0) return
        val wv = webViewRef ?: return
        val now = SystemClock.uptimeMillis()
        val curUrl = try { wv.url ?: "" } catch (_: Throwable) { "" }
        val urlMatches = curUrl.startsWith("http://127.0.0.1:$port/")
        if (!force && urlMatches && lastLoadedPort == port && !mainFrameLoadFailed) return
        if (!force && lastLoadStartAt > 0 && now - lastLoadStartAt < 5000L && !mainFrameLoadFailed) return

        lastLoadStartAt = now
        mainFrameLoadFailed = false
        Thread {
            val target = buildTargetUrl(port)
            mainHandler.post {
                if (webViewRef !== wv) return@post
                try {
                    wv.stopLoading()
                    wv.loadUrl(target)
                    lastLoadedPort = port
                    lastLoadStartAt = SystemClock.uptimeMillis()
                    Log.i(TAG_WS, "loadUrl issued for port=$port force=$force")
                } catch (_: Throwable) {}
            }
        }.start()
    }

    private fun buildTargetUrl(port: Int): String {
        val hasDefaultModel = checkDefaultModel(port)
        val lang = java.util.Locale.getDefault().language.let { if (it.startsWith("zh")) "zh" else "en" }
        return if (hasDefaultModel) {
            "http://127.0.0.1:$port/?kimi_onboarded=1&desktopUi=1&lang=$lang"
        } else {
            "http://127.0.0.1:$port/?kimi_onboarded=1&desktopUi=1&openApi=1&lang=$lang"
        }
    }

    private fun createWebView(): WebView {
        webViewRef?.let { return it }
        val wv = WebView(this)
        wv.clearCache(true)
        WebView.setWebContentsDebuggingEnabled(true)
        val ws = wv.settings
        ws.javaScriptEnabled = true
        ws.domStorageEnabled = true
        ws.databaseEnabled = true
        ws.allowFileAccess = true
        ws.allowContentAccess = true
        ws.useWideViewPort = true
        ws.loadWithOverviewMode = true
        ws.mediaPlaybackRequiresUserGesture = false
        ws.setSupportZoom(false)
        ws.builtInZoomControls = false
        ws.displayZoomControls = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            ws.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        }
        val ua = ws.userAgentString ?: ""
        ws.userAgentString = if (ua.contains("Mobile")) "$ua KimiCodeAndroid/1.0" else "$ua Mobile KimiCodeAndroid/1.0"

        wv.setBackgroundColor(systemBarsBgIntState.value)
        wv.overScrollMode = android.view.View.OVER_SCROLL_NEVER

        wv.addJavascriptInterface(AndroidBridge(this) {
            wv.post {
                wv.evaluateJavascript("(function(){window.dispatchEvent(new CustomEvent('kimi-open-phone-settings'));})()", null)
            }
        }, "KimiAndroid")

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url ?: return false
                val host = url.host
                return if (host == "127.0.0.1" || host == "localhost") {
                    false
                } else {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, url))
                    } catch (_: Exception) {
                    }
                    true
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                mainFrameLoadFailed = false
                lastLoadStartAt = SystemClock.uptimeMillis()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                lastPageFinishedAt = SystemClock.uptimeMillis()
                if (url != null && (url.startsWith("http://127.0.0.1:") || url.startsWith("http://localhost:"))) {
                    mainFrameLoadFailed = false
                    lastLoadedPort = try { java.net.URI(url).port } catch (_: Throwable) { lastLoadedPort }
                }
                syncBarsWithWebTheme()
                mainHandler.postDelayed({ syncBarsWithWebTheme() }, 400L)
                if (isInForeground) scheduleHealthCheck(2000L)
            }

            @Deprecated("Deprecated in Java")
            override fun onReceivedError(view: WebView?, errorCode: Int, description: String?, failingUrl: String?) {
                super.onReceivedError(view, errorCode, description, failingUrl)
                if (failingUrl == null || failingUrl.startsWith("http://127.0.0.1:") || failingUrl.startsWith("http://localhost:")) {
                    mainFrameLoadFailed = true
                    lastLoadStartAt = 0L
                    Log.w(TAG_WS, "Main frame load error (legacy): $errorCode $description url=$failingUrl")
                    if (isInForeground) scheduleHealthCheck(1300L)
                }
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame != false) {
                    mainFrameLoadFailed = true
                    lastLoadStartAt = 0L
                    Log.w(TAG_WS, "Main frame load error: ${error?.errorCode} ${error?.description} url=${request?.url}")
                    if (isInForeground) scheduleHealthCheck(1300L)
                }
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                Log.w(TAG_WS, "WebView render process gone (didCrash=${detail?.didCrash()}); recovering WebView instance")
                mainHandler.post { recreateWebViewInstance("render-process-gone", true) }
                return true
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?,
            ): Boolean {
                this@MainActivity.filePathCallback?.onReceiveValue(null)
                this@MainActivity.filePathCallback = filePathCallback
                return try {
                    val accept = fileChooserParams?.acceptTypes?.firstOrNull { it.isNotBlank() } ?: "*/*"
                    val intent = fileChooserParams?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                        type = accept
                        addCategory(Intent.CATEGORY_OPENABLE)
                    }
                    val wrap = Intent.createChooser(intent, "选择文件")
                    fileChooserLauncher.launch(wrap)
                    true
                } catch (_: Exception) {
                    this@MainActivity.filePathCallback = null
                    false
                }
            }

            override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                return false
            }
        }

        webViewRef = wv
        dispatchJsToWeb = { code -> wv.post { try { wv.evaluateJavascript(code, null) } catch (_: Throwable) {} } }
        return wv
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Composable
    private fun WebViewContainer(webView: WebView, port: Int, modifier: Modifier = Modifier) {
        LaunchedEffect(port, webView) {
            ensureWebLoaded(port, false)
        }
        AndroidView(
            factory = {
                val w = webView
                (w.parent as? ViewGroup)?.let { p -> try { p.removeView(w) } catch (_: Throwable) {} }
                w
            },
            modifier = modifier.alpha(1f),
            update = { _ -> ensureWebLoaded(port, false) },
        )
    }

    private fun checkDefaultModel(port: Int): Boolean {
        return try {
            val conn = URL("http://127.0.0.1:$port/api/v1/config").openConnection() as HttpURLConnection
            conn.connectTimeout = 1500
            conn.readTimeout = 2500
            val text = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            val data = org.json.JSONObject(text).optJSONObject("data")
            val dm = data?.optString("default_model", "") ?: ""
            dm.isNotBlank()
        } catch (_: Exception) {
            false
        }
    }

    @Composable
    private fun SplashScreen(state: ServerUiState, onRetry: () -> Unit, onReady: () -> Unit) {
        var showLogs by remember { mutableStateOf(false) }
        var contentShown by remember { mutableStateOf(false) }
        var iconShown by remember { mutableStateOf(false) }
        val iconAlpha by animateFloatAsState(
            targetValue = if (iconShown) 1f else 0f,
            animationSpec = tween(360),
            label = "splashIconAlpha",
        )
        LaunchedEffect(Unit) {
            iconShown = true
        }
        val contentAlpha by animateFloatAsState(
            targetValue = if (contentShown) 1f else 0f,
            animationSpec = tween(480),
            label = "splashContentAlpha",
        )
        LaunchedEffect(Unit) {
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            onReady()
            kotlinx.coroutines.delay(120)
            contentShown = true
        }

        Box(modifier = Modifier.fillMaxSize()) {
            Image(
                painter = painterResource(id = R.drawable.splash_icon),
                contentDescription = "KimiCoder",
                modifier = Modifier
                    .size(88.dp)
                    .align(Alignment.Center)
                    .offset(y = (-96).dp)
                    .alpha(iconAlpha),
            )

            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = (-3).dp)
                    .alpha(contentAlpha),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("KimiCoder", color = Color(0xFF141414), fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(24.dp))

                if (state.status == ServerStatus.ERROR) {
                    Text("启动遇到问题，请重试", color = Color(0xFFE5484D), fontSize = 14.sp)
                    Spacer(modifier = Modifier.height(16.dp))
                    Row {
                        Button(
                            onClick = onRetry,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1A88FF)),
                        ) {
                            Text("重试")
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        OutlinedButton(onClick = { showLogs = !showLogs }, shape = RoundedCornerShape(10.dp)) {
                            Text(if (showLogs) "收起日志" else "查看日志", color = Color(0xD9000000))
                        }
                    }
                    if (showLogs) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 180.dp)
                                .background(Color(0xFF1B1B1B), RoundedCornerShape(10.dp))
                                .padding(10.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            state.logs.takeLast(30).forEach { line ->
                                Text(line, color = Color(0x99FFFFFF), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .width(120.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = Color(0xFF1A88FF),
                        trackColor = Color(0x1F000000),
                    )
                }
            }
        }
    }

}
