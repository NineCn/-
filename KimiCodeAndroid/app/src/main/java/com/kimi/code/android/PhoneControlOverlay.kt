package com.kimi.code.android

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityWindowInfo
import android.view.accessibility.AccessibilityEvent
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.atan2
import kotlin.math.sin
import kotlin.math.exp
import kotlin.math.cos
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object PhoneControlOverlay {
    private const val TAG = "PhoneControlOverlay"
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Object()

    @Volatile var paused: Boolean = false
        private set
    @Volatile private var terminateStamp: Long = 0L
    @Volatile private var lastActivityAt: Long = 0L
    @Volatile var activeSessionId: String? = null

    private const val PET_PREFS = "kimi_pet_prefs"
    private const val KEY_PET_ENABLED = "pet_enabled"
    private const val KEY_PET_SIZE_LEVEL = "pet_size_level"
    private const val KEY_FEAT_APPROVAL = "pet_approval_alert"
    private const val KEY_FEAT_AVOID = "pet_smart_avoid"
    private const val KEY_FEAT_MOOD = "pet_mood_face"
    private const val KEY_FEAT_BUBBLE = "pet_status_bubble"
    @Volatile var featApprovalAlert: Boolean = true
        private set
    @Volatile var featSmartAvoid: Boolean = true
        private set
    @Volatile var featMoodFace: Boolean = true
        private set
    @Volatile var featStatusBubble: Boolean = true
        private set
    @Volatile private var petSizeScale: Float = 1.0f
    @Volatile private var alertType: Int = 0
    @Volatile private var alertSessionId: String = ""
    @Volatile private var alertText: String = ""
    private var nextAlertNagAtMs: Long = 0L
    @Volatile private var webStage: String = "idle"
    @Volatile private var errorMoodStartMs: Long = 0L
    @Volatile private var errorMoodUntilMs: Long = 0L
    @Volatile private var toolHintText: String = ""
    @Volatile private var toolHintUntilMs: Long = 0L
    @Volatile private var lastUserActivityMs: Long = System.currentTimeMillis()

    private var bubbleView: TextView? = null
    private var mascotColumnView: LinearLayout? = null
    private var bubbleVisible: Boolean = false
    private var bubbleSticky: Boolean = false
    private var bubbleAutoHideAt: Long = 0L
    private var transientBubbleText: String = ""

    @Volatile private var peekMode: Boolean = false
    private var peekSideRight: Boolean = true
    private var peekSavedBallCx: Float = 0f
    private var posAnimator: ValueAnimator? = null
    private var savedKeyboardBallCy: Float? = null
    @Volatile private var keyboardTopY: Int = 0
    @Volatile private var petManagerRunning: Boolean = false
    @Volatile private var petReviveThrottleMs: Long = 0L
    @Volatile private var overlayConsecutiveFails: Int = 0
    @Volatile private var nextOverlayAllowShowMs: Long = 0L
    private val petManagerRunnable = object : Runnable {
        override fun run() {
            if (!petManagerRunning) return
            try {
                petManagerTickOnMain()
            } catch (e: Throwable) {
                Log.w(TAG, "petManagerTick error: ${e.message}")
            } finally {
                if (petManagerRunning) mainHandler.postDelayed(this, 1200L)
            }
        }
    }
    @Volatile private var petEnabledFlag: Boolean = false
    @Volatile private var phoneActiveUntil: Long = 0L
    @Volatile private var activeToolCount: Int = 0
    @Volatile private var lastToolStartAt: Long = 0L
    @Volatile private var lastExtMoveAt: Long = 0L

    private var viewAdded: Boolean = false
    @Volatile private var overlayServiceGen: Long = 0L
    private var overlayBoundService: KimiAccessibilityService? = null
    private var overlayCreatedAtMs: Long = 0L
    private var wm: WindowManager? = null
    private var rootView: View? = null
    private var lp: WindowManager.LayoutParams? = null
    private var mascotView: MascotView? = null
    private var toggleIcon: ActionIconView? = null
    private var panelView: LinearLayout? = null
    private var mascotContainerView: FrameLayout? = null
    private var headerTouchView: View? = null
    private var panelOnLeft = true
    private var currentAppContext: Context? = null

    private val idleHideRunnable = Runnable {
        if (!paused && System.currentTimeMillis() - lastActivityAt >= 15_000L) {
            if (petEnabledFlag) {
                setPanelVisibleOnMain(false)
            } else {
                hideOverlayOnMain()
            }
        }
    }

    private class OverlayRootLayout(context: Context, private val onOutside: (Float, Float) -> Unit) : LinearLayout(context) {
        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                onOutside(ev.rawX, ev.rawY)
                return false
            }
            return super.dispatchTouchEvent(ev)
        }

        override fun onGenericMotionEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_HOVER_MOVE) {
                val loc = IntArray(2)
                getLocationOnScreen(loc)
                onOutside(loc[0] + event.x, loc[1] + event.y)
            }
            return super.onGenericMotionEvent(event)
        }
    }

    private class MascotView(context: Context) : View(context) {
        private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val bodyRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.argb(34, 128, 210, 255)
        }
        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val haloOuterRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.argb(40, 168, 158, 150)
        }
        private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 253, 245)
            style = Paint.Style.FILL
        }
        private val happyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 253, 245)
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        private val dotBluePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(12, 106, 255)
            style = Paint.Style.FILL
        }
        private val dotRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }

        private val bodyPath = Path()
        private val ringPath = Path()
        private val outerLinePath = Path()
        private val eyePath = Path()
        private val happyPath = Path()
        private val rectF = RectF()
        private val haloMatrix = android.graphics.Matrix()

        private val outerXs = FloatArray(80)
        private val outerYs = FloatArray(80)
        private val innerXs = FloatArray(80)
        private val innerYs = FloatArray(80)
        private val bodyXs = FloatArray(64)
        private val bodyYs = FloatArray(64)

        private var r = 0f
        private var density = 1f
        private var haloGradient: SweepGradient? = null
        private var glowShader: RadialGradient? = null
        private val enterLayerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var sphereShader: LinearGradient? = null
        private var pausedSphereShader: LinearGradient? = null
        private var sheenShader: RadialGradient? = null
        private var bottomShader: RadialGradient? = null
        private var ambientShader: RadialGradient? = null
        private var shadersReady = false

        private var ticker: ValueAnimator? = null
        private var lastFrameNs = 0L
        private var lastDrawNs = 0L
        private var tSec = 0f
        private var haloAngle = 0f
        private var enterTime = -1f
        private var enterKind = 0
        private var lastEnterKind = -1
        private var enterAlpha = 1f
        private var enterScaleX = 1f
        private var enterScaleY = 1f
        private var enterOffX = 0f
        private var enterOffY = 0f
        private var enterTilt = 0f

        private var gx = 0f
        private var gy = 0f
        private var vx = 0f
        private var vy = 0f
        private var targetGx = 0f
        private var targetGy = 0f
        private var bodyGx = 0f
        private var bodyGy = 0f

        private var blinkScale = 1f
        private var blinkTimer = 0f
        private var nextBlinkIn = 2.1f
        private var blinkPendingDouble = false
        private var pausedBlinkMix = 0f

        private var bobPhase = 0f
        private var bobAmpPx = 0f

        private var clickTime = -1f
        private var miniStretchTime = -1f
        private var angryUntilMs: Long = 0L
        private var furiousUntilMs: Long = 0L
        private var angryMix = 0f
        private var redFront = 0f
        private var wasFuriousActive = false
        private var redRecoverLogged = false
        private var lastFuriousLogged: Boolean? = null
        private var redOverlayShader: LinearGradient? = null
        private val stagePalettes = arrayOf(
            intArrayOf(48, 150, 254, 44, 145, 253, 68, 160, 253),
            intArrayOf(126, 92, 240, 116, 86, 238, 154, 126, 248),
            intArrayOf(198, 70, 164, 188, 64, 156, 222, 102, 190),
            intArrayOf(212, 52, 48, 226, 60, 54, 242, 94, 82),
        )
        private val bandColors = IntArray(13)
        private val bandPositions = FloatArray(13)
        private var colorPhase = 0f
        private var colorPhaseFrom = 0f
        private var colorPhaseTo = 0f
        private var colorPhaseStartMs = 0L
        private var colorPhaseDurMs = 1200L
        private var lastColorFurious: Boolean? = null
        private var moodStageNow = "idle"
        private var moodAlertHopTime = -1f
        private var angryShakeTime = -1f
        private val recentTaps = ArrayList<Long>()
        private var lastDotLogged: Boolean? = null
        private var clickVariant = 0
        private var lastClickVariant = -1
        private var clickBlinkPending = false
        private var clickTiltSign = 1f
        private var idleRoutineTime = -1f
        private var idleRoutineKind = 0
        private var lastIdleRoutineKind = -1
        private var idleRoutineDir = 1f
        private var idleRoutineTimer = 5.5f
        private var doneTime = -1f
        private var happyMix = 0f
        private var haloBoostMix = 0f
        private var extraTiltDeg = 0f
        private var drowsyMix = 0f
        private var perkMix = 0f
        private var extraStretchY = 0f
        private var extraOffX = 0f
        private var extraOffY = 0f
        private var extraSquashY = 0f
        private var pressMix = 0f

        private var dragStretch = 0f
        private var dragStretchVel = 0f
        private var dragDirX = 1f
        private var dragDirY = 0f
        private var dragLagX = 0f
        private var dragLagY = 0f
        private var dragLagVx = 0f
        private var dragLagVy = 0f
        private var dragVelSmoothX = 0f
        private var dragVelSmoothY = 0f
        private var peakDragStretch = 0f
        private var peakDragSpeedDp = 0f
        private var lastDragRawX = 0f
        private var lastDragRawY = 0f
        private var lastDragEventMs = 0L
        private var lastDragMoveNs = 0L

        private var idleLookTimer = 0f
        private var nextIdleLookIn = 2.8f
        private var nextSpecialIdleIn = 11f

        @Volatile var beingDragged: Boolean = false
        @Volatile var pressedDown: Boolean = false
        @Volatile var lastInteractAt: Long = 0L
        @Volatile private var lastExplicitLookAt = 0L
        @Volatile private var lastExternalTouchLookAt = 0L

        private var pausedNow = false
        private var peekNow = false
        private var peekRight = true

        private fun dp(v: Float): Float = v * density

        private fun randRange(lo: Float, hi: Float): Float = lo + Math.random().toFloat() * (hi - lo)

        private fun ensureShaders() {
            if (shadersReady) return
            density = resources.displayMetrics.density
            r = min(width.toFloat(), height.toFloat()).takeIf { it > 0f }?.times(0.23625f) ?: dp(23.1525f)
            bodyRimPaint.strokeWidth = dp(0.85f)
            haloOuterRimPaint.strokeWidth = dp(0.8f)
            glowShader = RadialGradient(
                0f, 0f, r * 1.24f,
                intArrayOf(Color.argb(34, 110, 202, 255), Color.argb(62, 150, 216, 255), Color.argb(0, 186, 236, 255)),
                floatArrayOf(0.74f, 0.83f, 1f),
                Shader.TileMode.CLAMP,
            )
            glowPaint.shader = glowShader

            sphereShader = LinearGradient(
                0f, -r, 0f, r,
                intArrayOf(Color.rgb(48, 150, 254), Color.rgb(44, 145, 253), Color.rgb(68, 160, 253)),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
            pausedSphereShader = LinearGradient(
                0f, -r, 0f, r,
                intArrayOf(Color.rgb(74, 142, 238), Color.rgb(68, 136, 234), Color.rgb(92, 160, 240)),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
            sheenShader = RadialGradient(
                -r * 0.24f, -r * 0.32f, r * 1.25f,
                Color.argb(12, 205, 240, 255), Color.argb(0, 205, 240, 255), Shader.TileMode.CLAMP,
            )
            bottomShader = RadialGradient(
                0f, r * 1.04f, r * 1.05f,
                intArrayOf(Color.argb(44, 118, 208, 255), Color.argb(0, 118, 208, 255)),
                floatArrayOf(0.55f, 1f), Shader.TileMode.CLAMP,
            )
            ambientShader = RadialGradient(
                0f, 0f, r * 1.18f,
                intArrayOf(Color.argb(26, 96, 188, 255), Color.argb(10, 130, 210, 255), Color.argb(0, 160, 225, 255)),
                floatArrayOf(0.8f, 0.92f, 1f), Shader.TileMode.CLAMP,
            )
            haloGradient = SweepGradient(
                0f, 0f,
                intArrayOf(
                    Color.rgb(38, 148, 255),
                    Color.rgb(42, 214, 130),
                    Color.rgb(255, 214, 56),
                    Color.rgb(38, 148, 255),
                ),
                floatArrayOf(0f, 0.33f, 0.66f, 1f),
            )
            shadersReady = true
        }

        private fun appendSmoothClosed(target: Path, xs: FloatArray, ys: FloatArray) {
            val n = xs.size
            target.moveTo((xs[n - 1] + xs[0]) * 0.5f, (ys[n - 1] + ys[0]) * 0.5f)
            for (i in 0 until n) {
                val nx = xs[(i + 1) % n]
                val ny = ys[(i + 1) % n]
                target.quadTo(xs[i], ys[i], (xs[i] + nx) * 0.5f, (ys[i] + ny) * 0.5f)
            }
            target.close()
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            startAnims()
        }

        fun startAnims() {
            if (ticker != null) return
            lastFrameNs = 0L
            ticker = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 3600000L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener { tick() }
                start()
            }
        }

        fun stopAnims() {
            ticker?.cancel()
            ticker = null
            lastFrameNs = 0L
        }

        private fun sCurve(uRaw: Float): Float {
            val u = uRaw.coerceIn(0f, 1f)
            val k = 8.5f
            val s0 = 1f / (1f + exp(-k * (0f - 0.5f)))
            val s1 = 1f / (1f + exp(-k * (1f - 0.5f)))
            val su = 1f / (1f + exp(-k * (u - 0.5f)))
            return ((su - s0) / (s1 - s0)).coerceIn(0f, 1f)
        }

        private fun lerpInt(a: Int, b: Int, t: Float): Int = (a + (b - a) * t).roundToInt()

        private fun stageColorAt(pRaw: Float, y01: Float): Int {
            val p = pRaw.coerceIn(0f, 1f)
            val segF = (p * 3f).coerceIn(0f, 2.99999f)
            val seg = segF.toInt().coerceIn(0, 2)
            val frac = (segF - seg).coerceIn(0f, 1f)
            val sA = stagePalettes[seg]
            val sB = stagePalettes[seg + 1]
            val topR = lerpInt(sA[0], sB[0], frac)
            val topG = lerpInt(sA[1], sB[1], frac)
            val topB = lerpInt(sA[2], sB[2], frac)
            val midR = lerpInt(sA[3], sB[3], frac)
            val midG = lerpInt(sA[4], sB[4], frac)
            val midB = lerpInt(sA[5], sB[5], frac)
            val botR = lerpInt(sA[6], sB[6], frac)
            val botG = lerpInt(sA[7], sB[7], frac)
            val botB = lerpInt(sA[8], sB[8], frac)
            val yy = y01.coerceIn(0f, 1f)
            val cR: Int
            val cG: Int
            val cB: Int
            if (yy < 0.45f) {
                val u = yy / 0.45f
                cR = lerpInt(topR, midR, u); cG = lerpInt(topG, midG, u); cB = lerpInt(topB, midB, u)
            } else {
                val u = (yy - 0.45f) / 0.55f
                cR = lerpInt(midR, botR, u); cG = lerpInt(midG, botG, u); cB = lerpInt(midB, botB, u)
            }
            return Color.rgb(cR, cG, cB)
        }

        private fun updateColorPhase(nowMs: Long) {
            val u = ((nowMs - colorPhaseStartMs).toFloat() / colorPhaseDurMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
            colorPhase = colorPhaseFrom + (colorPhaseTo - colorPhaseFrom) * u
        }

        private fun startColorPhaseTransition(toPhase: Float, durMs: Long) {
            val now = System.currentTimeMillis()
            updateColorPhase(now)
            colorPhaseFrom = colorPhase
            colorPhaseTo = toPhase
            colorPhaseStartMs = now
            colorPhaseDurMs = durMs.coerceAtLeast(1L)
        }

        fun triggerAlertHop() {
            moodAlertHopTime = 0f
        }

        private fun bell(x: Float): Float = sin(3.14159265f * x.coerceIn(0f, 1f))

        private fun sstep(e0: Float, e1: Float, x: Float): Float {
            val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        private fun tick() {
            if (width <= 0 || height <= 0) return
            val nowNs = System.nanoTime()
            val dt = if (lastFrameNs == 0L) 0.016f else ((nowNs - lastFrameNs) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.25f)
            lastFrameNs = nowNs
            tSec += dt
            haloAngle = (haloAngle + dt * (if (pausedNow) 22f else 56f)) % 360f

            val stiffness = 215f
            val damping = 23f
            val steps = (dt / 0.012f).toInt().coerceIn(1, 24)
            val h = dt / steps
            repeat(steps) {
                vx += ((targetGx - gx) * stiffness - vx * damping) * h
                vy += ((targetGy - gy) * stiffness - vy * damping) * h
                gx += vx * h
                gy += vy * h
            }
            gx = gx.coerceIn(-1.22f, 1.22f)
            gy = gy.coerceIn(-1.22f, 1.22f)

            val followLerp = 1f - exp(-dt * 8f)
            bodyGx += (gx * 0.55f - bodyGx) * followLerp
            bodyGy += (gy * 0.55f - bodyGy) * followLerp

            nextBlinkIn -= dt
            if (nextBlinkIn <= 0f && clickTime < 0f && angryMix < 0.2f && doneTime < 0f) {
                blinkTimer = 0.0001f
                nextBlinkIn = randRange(2.5f, 5.4f)
                blinkPendingDouble = Math.random() < 0.14
                Log.i(TAG, "PET_BLINK")
            }
            if (blinkTimer > 0f) {
                blinkTimer += dt
                val u = blinkTimer / 0.20f
                blinkScale = when {
                    u < 0.36f -> {
                        val k = u / 0.36f
                        1f - 0.92f * k * k
                    }
                    u < 0.48f -> 0.08f
                    u < 1f -> {
                        val k = (u - 0.48f) / 0.52f
                        val s = k * k * (3f - 2f * k)
                        0.08f + 0.92f * s
                    }
                    else -> 1f
                }
                if (u >= 1f) {
                    blinkTimer = 0f
                    blinkScale = 1f
                    if (blinkPendingDouble && clickTime < 0f && angryMix < 0.2f) {
                        blinkPendingDouble = false
                        blinkTimer = 0.0001f
                    }
                }
            }
            pausedBlinkMix += ((if (pausedNow && blinkTimer <= 0f) 1f else 0f) - pausedBlinkMix) * (1f - exp(-dt * 11f))

            val nowMs = System.currentTimeMillis()
            val targetAmp = if (!pausedNow && !beingDragged && !pressedDown && nowMs - lastInteractAt > 2600L) dp(2.04f) else 0f
            bobAmpPx += (targetAmp - bobAmpPx) * (1f - exp(-dt * 3.2f))
            bobPhase = (bobPhase + dt * (6.2831855f / 3.4f)) % 6.2831855f

            pressMix += ((if (pressedDown && !beingDragged) 1f else 0f) - pressMix) * (1f - exp(-dt * 24f))

            val nowNsTick = System.nanoTime()
            if (!beingDragged || nowNsTick - lastDragMoveNs > 22_000_000L) {
                val decay = exp(-dt * (if (beingDragged) 14f else 9f))
                dragVelSmoothX *= decay
                dragVelSmoothY *= decay
            }
            val spdPxSec = hypot(dragVelSmoothX, dragVelSmoothY)
            val dragSpeedDp = spdPxSec / density
            if (spdPxSec > dp(40f)) {
                val dirK = 1f - exp(-dt * 18f)
                dragDirX += (dragVelSmoothX / spdPxSec - dragDirX) * dirK
                dragDirY += (dragVelSmoothY / spdPxSec - dragDirY) * dirK
                val dl = hypot(dragDirX, dragDirY)
                if (dl > 0.001f) {
                    dragDirX /= dl
                    dragDirY /= dl
                }
            }
            val speedNorm = 1f - exp(-dragSpeedDp / 520f)
            val pullNow = speedNorm
            val targetStretchVal = if (beingDragged) (0.26f * speedNorm).coerceIn(0f, 0.28f) else 0f
            val targetLagX = if (beingDragged) (dragVelSmoothX * 0.02f).coerceIn(-dp(14f), dp(14f)) else 0f
            val targetLagY = if (beingDragged) (dragVelSmoothY * 0.02f).coerceIn(-dp(14f), dp(14f)) else 0f
            val dStretchK = 420f
            val dStretchC = 24f
            val lagK = 260f
            val lagC = 18f
            val dSteps = (dt / 0.008f).toInt().coerceIn(1, 32)
            val dH = dt / dSteps
            repeat(dSteps) {
                dragStretchVel += ((targetStretchVal - dragStretch) * dStretchK - dragStretchVel * dStretchC) * dH
                dragStretch += dragStretchVel * dH
                dragLagVx += ((targetLagX - dragLagX) * lagK - dragLagVx * lagC) * dH
                dragLagX += dragLagVx * dH
                dragLagVy += ((targetLagY - dragLagY) * lagK - dragLagVy * lagC) * dH
                dragLagY += dragLagVy * dH
            }
            dragStretch = dragStretch.coerceIn(-0.14f, 0.30f)
            dragLagX = dragLagX.coerceIn(-dp(16f), dp(16f))
            dragLagY = dragLagY.coerceIn(-dp(16f), dp(16f))
            if (beingDragged) {
                if (dragStretch > peakDragStretch) peakDragStretch = dragStretch
                if (dragSpeedDp > peakDragSpeedDp) peakDragSpeedDp = dragSpeedDp
            }

            if (beingDragged && clickTime < 0f && dragSpeedDp > 45f) {
                val gLook = 0.35f + 0.35f * pullNow
                targetGx = dragDirX * gLook
                targetGy = dragDirY * gLook
            }

            if (pausedNow && clickTime < 0f && doneTime < 0f) {
                targetGx = 0f
                targetGy = 0.42f
            } else if (clickTime < 0f && idleRoutineTime < 0f && doneTime < 0f) {
                idleLookTimer += dt
                if (idleLookTimer >= nextIdleLookIn && nowMs - lastExplicitLookAt > 2300L) {
                    val pick = Math.random()
                    if (pick < 0.32) {
                        targetGx = randRange(-0.45f, 0.45f)
                        targetGy = randRange(0.62f, 1.0f)
                    } else if (pick < 0.50) {
                        targetGx = randRange(-0.5f, 0.5f)
                        targetGy = randRange(-1.0f, -0.65f)
                    } else if (pick < 0.80) {
                        val s = if (Math.random() < 0.5) -1f else 1f
                        targetGx = s * randRange(0.65f, 1.0f)
                        targetGy = randRange(-0.35f, 0.35f)
                    } else {
                        targetGx = randRange(-0.15f, 0.15f)
                        targetGy = randRange(-0.1f, 0.1f)
                    }
                    idleLookTimer = 0f
                    nextIdleLookIn = randRange(2.2f, 4.4f)
                }
                nextSpecialIdleIn -= dt
                if (nextSpecialIdleIn <= 0f) {
                    nextSpecialIdleIn = randRange(10f, 17f)
                    if (miniStretchTime < 0f) miniStretchTime = 0f
                }
            }

            if (miniStretchTime >= 0f) {
                miniStretchTime += dt
                if (miniStretchTime > 0.7f) miniStretchTime = -1f
            }

            val isFuriousNowTick = nowMs < furiousUntilMs
            val targetAngry = if (nowMs < angryUntilMs || isFuriousNowTick) 1f else 0f
            val angryRate = if (targetAngry > angryMix) 16f else (if (isFuriousNowTick || redFront > 0.05f) 4.2f else 8f)
            angryMix += (targetAngry - angryMix) * (1f - exp(-dt * angryRate))
            if (angryMix < 0.004f) angryMix = 0f
            if (angryMix > 0.995f) angryMix = 1f

            if (lastColorFurious != isFuriousNowTick) {
                lastColorFurious = isFuriousNowTick
                startColorPhaseTransition(if (isFuriousNowTick) 1f else 0f, if (isFuriousNowTick) 1200L else 1150L)
            }
            updateColorPhase(nowMs)
            redFront = sCurve(colorPhase)
            if (lastFuriousLogged != isFuriousNowTick) {
                lastFuriousLogged = isFuriousNowTick
                Log.i(TAG, "PET_RED active=$isFuriousNowTick")
            }
            if (isFuriousNowTick) {
                wasFuriousActive = true
                redRecoverLogged = false
            } else if (wasFuriousActive && !redRecoverLogged) {
                redRecoverLogged = true
                wasFuriousActive = false
                Log.i(TAG, "PET_RED recover start redFront=" + String.format(java.util.Locale.US, "%.2f", redFront))
            }

            val nowForMood = nowMs
            moodStageNow = when {
                doneTime >= 0f -> "done"
                isFuriousNowTick || nowForMood < angryUntilMs -> "angry"
                clickTime >= 0f -> "click"
                PhoneControlOverlay.featMoodFace && nowForMood < errorMoodUntilMs -> "error"
                PhoneControlOverlay.featApprovalAlert && PhoneControlOverlay.getAlertType() != 0 -> "alert"
                PhoneControlOverlay.featMoodFace && PhoneControlOverlay.isOperatingPhoneNow() -> "working"
                PhoneControlOverlay.featMoodFace && PhoneControlOverlay.webStage == "thinking" -> "thinking"
                else -> "idle"
            }

            var tTilt = 0f
            var tDrowsy = 0f
            var tPerk = 0f
            var tStretch = 0f
            var tOffX = 0f
            var tOffY = 0f
            var tExtraSquash = 0f
            var tHappy = 0f
            var tHaloBoost = 0f

            if (clickTime >= 0f) {
                val prevCt = clickTime
                clickTime += dt
                val ct = clickTime
                val maxDur = if (clickVariant == -1) 0.45f else 0.66f
                if (clickVariant != -1 && angryMix <= 0.35f) {
                    val env = bell(ct / maxDur)
                    when (clickVariant) {
                        1 -> {
                            tTilt = clickTiltSign * 6f * env
                            if (ct < 0.46f && nowMs - lastExternalTouchLookAt > 120L) {
                                targetGx = clickTiltSign * 0.34f
                                targetGy = 0.02f
                            }
                            if (!clickBlinkPending && prevCt < 0.26f && ct >= 0.26f) {
                                clickBlinkPending = true
                                blinkTimer = 0.0001f
                            }
                        }
                        2 -> {
                            val b = bell(ct / 0.56f)
                            tPerk = 0.13f * b
                            tStretch = 0.04f * b
                            tOffY = -dp(1.5f) * b
                            if (!clickBlinkPending && prevCt < 0.32f && ct >= 0.32f) {
                                clickBlinkPending = true
                                blinkTimer = 0.0001f
                            }
                        }
                        3 -> {
                            val u = (ct / 0.56f).coerceIn(0f, 1f)
                            tExtraSquash = -0.03f * sin(2f * 3.14159265f * u) * (1f - u * 0.5f)
                            tOffY = dp(1.2f) * sin(2f * 3.14159265f * u)
                            if (!clickBlinkPending && prevCt < 0.42f && ct >= 0.42f) {
                                clickBlinkPending = true
                                blinkTimer = 0.0001f
                            }
                        }
                        else -> Unit
                    }
                }
                if (ct >= maxDur) {
                    clickTime = -1f
                    clickVariant = 0
                }
            }

            val idleAllowed = !pausedNow && !beingDragged && !pressedDown && clickTime < 0f && doneTime < 0f && angryMix < 0.1f && nowMs >= angryUntilMs && moodStageNow == "idle" && !peekMode
            if (idleRoutineTime >= 0f) {
                if (!idleAllowed) {
                    idleRoutineTime = -1f
                    targetGx = 0f
                    targetGy = 0f
                    idleRoutineTimer = randRange(5f, 8.5f)
                } else {
                    val prevIt = idleRoutineTime
                    idleRoutineTime += dt
                    val it = idleRoutineTime
                    when (idleRoutineKind) {
                        0 -> {
                            val gxL = sstep(0f, 0.25f, it) * (1f - sstep(0.55f, 0.72f, it))
                            val gxR = sstep(0.72f, 0.97f, it) * (1f - sstep(1.32f, 1.6f, it))
                            val lookDir = gxR - gxL
                            targetGx = lookDir * 0.55f
                            targetGy = -0.06f * (gxL + gxR)
                            tTilt = lookDir * 2.8f
                            tOffX = lookDir * dp(1.1f)
                            if ((prevIt < 0.62f && it >= 0.62f) || (prevIt < 1.35f && it >= 1.35f)) {
                                blinkTimer = 0.0001f
                            }
                            if (it >= 1.85f) {
                                idleRoutineTime = -1f
                                idleRoutineTimer = randRange(6f, 10f)
                                targetGx = 0f
                                targetGy = 0f
                            }
                        }
                        1 -> {
                            val drop = sstep(0.05f, 0.95f, it) * (1f - sstep(1.85f, 2.3f, it))
                            tDrowsy = 0.5f * drop
                            tOffY = dp(1.6f) * sstep(0.25f, 1.1f, it) * (1f - sstep(1.9f, 2.35f, it))
                            tTilt = 1.5f * sin(it * 2.2f) * drop
                            if (prevIt < 1.95f && it >= 1.95f) {
                                blinkTimer = 0.0001f
                            }
                            if (it >= 1.9f && it < 2.4f) {
                                tPerk = 0.07f * bell((it - 1.9f) / 0.5f)
                            }
                            if (it >= 2.6f) {
                                idleRoutineTime = -1f
                                idleRoutineTimer = randRange(6f, 10f)
                            }
                        }
                        2 -> {
                            val sb = bell(it / 1.35f)
                            var stVal = 0.05f * sb
                            if (it > 1.2f) {
                                val u = it - 1.2f
                                stVal += -0.014f * exp(-6f * u) * sin(22f * u)
                            }
                            tStretch = stVal
                            tDrowsy = 0.3f * sb
                            targetGx = 0f
                            targetGy = -0.18f * sb
                            if (prevIt < 1.38f && it >= 1.38f) {
                                blinkTimer = 0.0001f
                            }
                            if (it >= 1.75f) {
                                idleRoutineTime = -1f
                                idleRoutineTimer = randRange(6f, 10f)
                                targetGx = 0f
                                targetGy = 0f
                            }
                        }
                        else -> {
                            val b = bell(it / 2.0f)
                            tTilt = idleRoutineDir * 5.2f * b
                            targetGx = idleRoutineDir * 0.3f * b
                            targetGy = -0.22f * b
                            if ((prevIt < 0.85f && it >= 0.85f) || (prevIt < 1.1f && it >= 1.1f)) {
                                blinkTimer = 0.0001f
                            }
                            if (it >= 2.0f) {
                                idleRoutineTime = -1f
                                idleRoutineTimer = randRange(6f, 10f)
                                targetGx = 0f
                                targetGy = 0f
                            }
                        }
                    }
                }
            } else if (idleAllowed && nowMs - lastInteractAt > 3400L) {
                idleRoutineTimer -= dt
                if (idleRoutineTimer <= 0f) {
                    var kind = (Math.random() * 4).toInt() % 4
                    if (kind == lastIdleRoutineKind) kind = (kind + 1) % 4
                    lastIdleRoutineKind = kind
                    idleRoutineKind = kind
                    idleRoutineDir = if (Math.random() < 0.5) -1f else 1f
                    idleRoutineTime = 0f
                    Log.i(TAG, "PET_IDLE_ACT kind=$kind")
                }
            } else {
                if (idleRoutineTimer < 1.5f) idleRoutineTimer = 1.5f
            }

            if (doneTime >= 0f) {
                doneTime += dt
                val dtDone = doneTime
                tHappy = sstep(0.1f, 0.28f, dtDone) * (1f - sstep(1.12f, 1.42f, dtDone))
                val hop1 = if (dtDone in 0.18f..0.52f) sin(3.14159265f * (dtDone - 0.18f) / 0.34f) else 0f
                val hop2 = if (dtDone in 0.6f..0.92f) sin(3.14159265f * (dtDone - 0.6f) / 0.32f) else 0f
                tOffY += -dp(2.0f) * (hop1 + hop2 * 0.85f)
                val lu1 = (dtDone - 0.52f) / 0.07f
                val lu2 = (dtDone - 0.92f) / 0.07f
                val land1 = exp(-lu1 * lu1)
                val land2 = exp(-lu2 * lu2)
                val anticipate = if (dtDone in 0.06f..0.26f) bell((dtDone - 0.06f) / 0.2f) else 0f
                tExtraSquash = -0.028f * (land1 + land2 * 0.8f) - 0.024f * anticipate
                tHaloBoost = bell(dtDone / 1.35f)
                if (dtDone < 1.3f) {
                    targetGx = 0f
                    targetGy = -0.16f * (1f - sstep(0.9f, 1.3f, dtDone))
                }
                if (dtDone >= 1.65f) {
                    doneTime = -1f
                    Log.i(TAG, "PET_DONE_REACT end")
                }
            }

            if (clickTime < 0f && idleRoutineTime < 0f && doneTime < 0f) {
                when (moodStageNow) {
                    "thinking" -> {
                        tTilt = sin(tSec * 1.15f) * 3.2f
                        tDrowsy = 0.15f
                        targetGx = sin(tSec * 0.85f) * 0.32f
                        targetGy = -0.24f
                    }
                    "working" -> {
                        tPerk = 0.07f
                        if (nowMs - lastExternalTouchLookAt > 600L) {
                            targetGx = 0f
                            targetGy = -0.08f
                        }
                        tTilt = sin(tSec * 2.2f) * 1.4f
                    }
                    "error" -> {
                        val eSec = ((nowMs - errorMoodStartMs).coerceAtLeast(0L) / 1000f)
                        tDrowsy = 0.30f
                        tOffY = dp(1.2f)
                        tOffX = dp(0.9f) * exp(-3f * eSec) * sin(34f * eSec)
                        targetGx = 0f
                        targetGy = 0.22f
                    }
                    "alert" -> {
                        tPerk = 0.05f
                        tTilt = sin(tSec * 2.3f) * 2.6f
                        targetGx = sin(tSec * 2.3f) * 0.22f
                        targetGy = -0.12f
                    }
                    else -> Unit
                }
            }
            if (peekNow && !beingDragged) {
                targetGx = if (peekRight) -0.32f else 0.32f
                targetGy = -0.04f
            }
            if (moodAlertHopTime >= 0f) {
                val prevAh = moodAlertHopTime
                moodAlertHopTime += dt
                val ah = moodAlertHopTime
                val h1 = if (ah in 0f..0.26f) sin(3.14159265f * ah / 0.26f) else 0f
                val h2 = if (ah in 0.30f..0.56f) sin(3.14159265f * (ah - 0.30f) / 0.26f) else 0f
                tOffY += -dp(1.7f) * (h1 + h2 * 0.85f)
                tExtraSquash += -0.02f * (exp(-((ah - 0.26f) / 0.06f).let { it * it }) + exp(-((ah - 0.56f) / 0.06f).let { it * it }) * 0.8f)
                if (ah >= 0.65f) moodAlertHopTime = -1f
            }

            val kPos = 1f - exp(-dt * 15f)
            extraTiltDeg += (tTilt - extraTiltDeg) * kPos
            drowsyMix += (tDrowsy - drowsyMix) * kPos
            perkMix += (tPerk - perkMix) * kPos
            extraStretchY += (tStretch - extraStretchY) * kPos
            extraOffX += (tOffX - extraOffX) * kPos
            extraOffY += (tOffY - extraOffY) * kPos
            extraSquashY += (tExtraSquash - extraSquashY) * kPos
            happyMix += (tHappy - happyMix) * (1f - exp(-dt * 22f))
            haloBoostMix += (tHaloBoost - haloBoostMix) * (1f - exp(-dt * 10f))
            if (angryShakeTime >= 0f) {
                angryShakeTime += dt
                if (angryShakeTime > 0.34f) angryShakeTime = -1f
            }
            val dotVisible = PhoneControlOverlay.isOperatingPhoneNow()
            if (lastDotLogged != dotVisible) {
                lastDotLogged = dotVisible
                Log.i(TAG, "PET_DOT visible=$dotVisible")
            }

            advanceEntrance(dt)
            val fastMotion = enterAlpha < 0.999f || beingDragged || pressedDown || clickTime >= 0f || doneTime >= 0f ||
                blinkTimer > 0f || miniStretchTime >= 0f || moodAlertHopTime >= 0f || angryShakeTime >= 0f ||
                angryMix > 0.005f || kotlin.math.abs(colorPhase - colorPhaseTo) > 0.001f ||
                (vx * vx + vy * vy > 0.0025f) || posAnimator?.isRunning == true
            if (fastMotion || nowNs - lastDrawNs >= 30_000_000L) {
                lastDrawNs = nowNs
                invalidate()
            }
        }

        fun startEntranceAnimation() {
            ensureShaders()
            var pick = (Math.random() * 3).toInt() % 3
            if (pick == lastEnterKind) pick = (pick + 1) % 3
            lastEnterKind = pick
            enterKind = pick
            enterTime = 0f
            advanceEntrance(0f)
            Log.i(TAG, "PET_ENTER_START kind=$enterKind")
            startAnims()
            invalidate()
        }

        private fun advanceEntrance(dt: Float) {
            enterAlpha = 1f
            enterScaleX = 1f
            enterScaleY = 1f
            enterOffX = 0f
            enterOffY = 0f
            enterTilt = 0f
            if (enterTime < 0f) return
            enterTime += dt
            val et = enterTime
            val dur = 0.74f
            val u = (et / dur).coerceIn(0f, 1f)
            when (enterKind) {
                0 -> {
                    val fade = sstep(0f, 0.5f, u)
                    val rem = 1f - u
                    enterOffY = dp(34f) * rem * rem * rem
                    enterScaleX = 0.86f + 0.14f * easeOutCubic(u) + 0.07f * sin(u * 10.2f) * (1f - u)
                    enterScaleY = 0.78f + 0.22f * easeOutCubic(u) - 0.08f * sin(u * 10.2f) * (1f - u)
                    enterAlpha = fade
                }
                1 -> {
                    val sp = (1f - exp(-6.2f * u) * cos(13.2f * u)).coerceIn(-0.2f, 1.35f)
                    val sc = (0.16f + 0.84f * sp).coerceIn(0.14f, 1.26f)
                    enterScaleX = sc
                    enterScaleY = sc
                    enterAlpha = sstep(0f, 0.26f, u)
                }
                else -> {
                    val k = easeOutCubic(u)
                    enterOffX = -dp(38f) * (1f - k)
                    enterOffY = -dp(20f) * (1f - k)
                    enterTilt = -26f * (1f - k)
                    enterScaleX = 0.88f + 0.12f * k
                    enterScaleY = 1.10f - 0.10f * k
                    enterAlpha = sstep(0f, 0.48f, u)
                }
            }
            if (et >= dur) {
                enterTime = -1f
                enterAlpha = 1f
                enterScaleX = 1f
                enterScaleY = 1f
                enterOffX = 0f
                enterOffY = 0f
                enterTilt = 0f
                Log.i(TAG, "PET_ENTER_END kind=$enterKind")
            }
        }

        fun getEnterAlpha(): Float = enterAlpha
        fun getEnterKind(): Int = enterKind

        fun setPeekStateOnMain(active: Boolean, rightSide: Boolean) {
            peekNow = active
            peekRight = rightSide
        }

        fun setPausedState(p: Boolean) {
            pausedNow = p
            if (p) {
                targetGx = 0f
                targetGy = 0.42f
            } else {
                targetGx = 0f
                targetGy = 0f
                triggerBlink()
            }
            invalidate()
        }

        fun lookAtScreenPoint(sx: Float, sy: Float) {
            ensureShaders()
            val loc = IntArray(2)
            getLocationOnScreen(loc)
            val cx = loc[0] + width / 2f
            val cy = loc[1] + height * 0.5f + bobOffsetForPoint()
            val dx = sx - cx
            val dy = sy - cy
            val dist = hypot(dx, dy)
            if (dist < 1f) return
            val strength = min(1f, dist / dp(85f))
            targetGx = (dx / dist) * strength
            targetGy = (dy / dist) * strength
            lastExplicitLookAt = System.currentTimeMillis()
            lastExternalTouchLookAt = lastExplicitLookAt
            lastInteractAt = lastExplicitLookAt
            idleLookTimer = 0f
            if (pausedNow && clickTime < 0f) {
                targetGx *= 0.4f
                targetGy = targetGy * 0.4f + 0.2f
            }
        }

        private fun bobOffsetForPoint(): Float = sin(bobPhase) * bobAmpPx

        fun beginDrag(x: Float, y: Float, eventTimeMs: Long) {
            ensureShaders()
            lastDragRawX = x
            lastDragRawY = y
            lastDragEventMs = eventTimeMs
            lastDragMoveNs = System.nanoTime()
            dragVelSmoothX = 0f
            dragVelSmoothY = 0f
            peakDragStretch = 0f
            peakDragSpeedDp = 0f
            if (clickTime < 0f) dragStretch = -0.08f
            lastInteractAt = System.currentTimeMillis()
            Log.i(TAG, "PET_DRAG start")
        }

        fun onDragMove(x: Float, y: Float, eventTimeMs: Long) {
            val nowMoveNs = System.nanoTime()
            val dtSec = if (lastDragMoveNs != 0L) ((nowMoveNs - lastDragMoveNs) / 1_000_000_000.0).toFloat().coerceIn(0.002f, 0.1f) else 0.016f
            val vxInst = (x - lastDragRawX) / dtSec
            val vyInst = (y - lastDragRawY) / dtSec
            lastDragRawX = x
            lastDragRawY = y
            lastDragEventMs = eventTimeMs
            lastDragMoveNs = nowMoveNs
            val alphaV = 1f - exp(-dtSec / 0.045f)
            dragVelSmoothX += (vxInst - dragVelSmoothX) * alphaV
            dragVelSmoothY += (vyInst - dragVelSmoothY) * alphaV
            val spd = hypot(dragVelSmoothX, dragVelSmoothY)
            if (spd > dp(25f)) {
                val ux = dragVelSmoothX / spd
                val uy = dragVelSmoothY / spd
                dragDirX += (ux - dragDirX) * 0.4f
                dragDirY += (uy - dragDirY) * 0.4f
                val dl = hypot(dragDirX, dragDirY)
                if (dl > 0.001f) {
                    dragDirX /= dl
                    dragDirY /= dl
                }
            }
            lastInteractAt = System.currentTimeMillis()
        }

        fun onDragEnd() {
            lastDragMoveNs = 0L
            dragVelSmoothX = 0f
            dragVelSmoothY = 0f
            lastInteractAt = System.currentTimeMillis()
            Log.i(TAG, "PET_DRAG end stretch=" + String.format(java.util.Locale.US, "%.2f", dragStretch) + " peakStretch=" + String.format(java.util.Locale.US, "%.3f", peakDragStretch) + " peakSpeedDp=" + String.format(java.util.Locale.US, "%.0f", peakDragSpeedDp))
        }

        fun triggerBlink() {
            if (clickTime >= 0f || angryMix > 0.25f) return
            blinkTimer = 0.0001f
        }

        fun resetAfterTerminate() {
            angryUntilMs = 0L
            furiousUntilMs = 0L
            redFront = 0f
            colorPhase = 0f
            colorPhaseFrom = 0f
            colorPhaseTo = 0f
            lastColorFurious = false
            angryMix = 0f
            recentTaps.clear()
            angryShakeTime = -1f
            clickTime = -1f
            miniStretchTime = -1f
            idleRoutineTime = -1f
            doneTime = -1f
            happyMix = 0f
            extraTiltDeg = 0f
            extraOffX = 0f
            extraOffY = 0f
            blinkTimer = 0f
            blinkScale = 1f
            invalidate()
        }

        fun isCelebratingNow(): Boolean = doneTime >= 0f

        fun triggerTaskCompleteReaction() {
            ensureShaders()
            doneTime = 0f
            clickTime = -1f
            clickVariant = 0
            idleRoutineTime = -1f
            angryUntilMs = 0L
            recentTaps.clear()
            angryShakeTime = -1f
            blinkTimer = 0f
            blinkScale = 1f
            lastInteractAt = System.currentTimeMillis()
            Log.i(TAG, "PET_DONE_REACT start")
            invalidate()
        }

        fun releaseExternalGazeHold() {
            lastExternalTouchLookAt = System.currentTimeMillis() - 250L
        }

        fun isAngryNow(): Boolean = System.currentTimeMillis() < angryUntilMs
        fun isFuriousNow(): Boolean = System.currentTimeMillis() < furiousUntilMs || redFront > 0.5f
        fun getRedFront(): Float = redFront
        fun getColorPhase(): Float = colorPhase

        fun triggerClickReaction() {
            ensureShaders()
            val nowMs = System.currentTimeMillis()
            recentTaps.removeAll { nowMs - it > 2000L }
            recentTaps.add(nowMs)
            val angry = nowMs < angryUntilMs || recentTaps.size >= 3
            val alreadyFurious = nowMs < furiousUntilMs
            val furious = angry && (recentTaps.size >= 6 || alreadyFurious)
            clickTime = 0f
            miniStretchTime = -1f
            idleRoutineTime = -1f
            doneTime = -1f
            clickBlinkPending = false
            if (angry) {
                clickVariant = -1
                angryUntilMs = nowMs + 3000L
                if (furious) furiousUntilMs = nowMs + 3000L
                angryShakeTime = 0f
                blinkTimer = 0f
                blinkScale = 1f
            } else {
                var v = (Math.random() * 4).toInt() % 4
                if (v == lastClickVariant) v = (v + 1) % 4
                lastClickVariant = v
                clickVariant = v
                clickTiltSign = if (v == 1) (if (Math.random() < 0.5f) -1f else 1f) else 1f
                if (v == 0 || v == 3) {
                    blinkTimer = 0.0001f
                    clickBlinkPending = v == 3
                    blinkScale = 1f
                } else {
                    blinkTimer = 0f
                    blinkScale = 1f
                }
            }
            nextBlinkIn = randRange(2.6f, 4.8f)
            lastInteractAt = nowMs
            lastExplicitLookAt = nowMs
            lastExternalTouchLookAt = nowMs - 1000L
            Log.i(TAG, "PET_CLICK taps=${recentTaps.size} angry=$angry furious=$furious variant=$clickVariant")
            invalidate()
        }

        override fun onDetachedFromWindow() {
            stopAnims()
            super.onDetachedFromWindow()
        }

        private fun easeOutCubic(x: Float): Float {
            val k = 1f - x
            return 1f - k * k * k
        }

        override fun onDraw(canvas: android.graphics.Canvas) {
            super.onDraw(canvas)
            ensureShaders()
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f || r <= 0f) return

            val cx = w * 0.5f
            val cy = h * 0.5f
            val outerSave = if (enterAlpha < 0.999f) {
                enterLayerPaint.alpha = (enterAlpha * 255f).toInt().coerceIn(0, 255)
                canvas.saveLayer(0f, 0f, w, h, enterLayerPaint)
            } else {
                canvas.save()
            }
            if (enterAlpha < 0.999f || enterOffX != 0f || enterOffY != 0f) {
                canvas.translate(enterOffX, enterOffY)
            }
            if (enterScaleX != 1f || enterScaleY != 1f) {
                canvas.scale(enterScaleX, enterScaleY, cx, cy)
            }
            if (enterTilt != 0f) {
                canvas.rotate(enterTilt, cx, cy)
            }

            var squashY = 0f
            var hopR = 0f
            var eyeScaleH = 1f + perkMix
            var eyeScaleW = 1f + perkMix * 0.8f
            var clickBlinkMul = 1f

            val bobOff = sin(bobPhase) * bobAmpPx

            if (clickTime >= 0f) {
                val ct = clickTime
                squashY = if (angryMix > 0.5f || clickVariant == -1) {
                    -0.06f * exp(-11f * ct) * cos(30f * ct)
                } else {
                    -0.045f * exp(-10f * ct) * cos(26f * ct)
                }
            }
            squashY += extraSquashY + extraStretchY

            if (miniStretchTime >= 0f) {
                val mt = miniStretchTime / 0.7f
                squashY += 0.045f * sin(3.14159265f * mt) * sin(12f * mt)
            }

            val idleSquashX = 0.011f * sin(tSec * 2.1f) + 0.006f * sin(tSec * 3.3f + 1.1f)
            val bobNorm = (bobAmpPx / dp(2.04f).coerceAtLeast(0.001f)).coerceIn(0f, 1.2f)
            val bobStretchY = -sin(bobPhase) * bobNorm * 0.008f
            var sx = (1f + idleSquashX) * (1f - squashY * 0.74f) * (1f + pressMix * 0.11f)
            var sy = (1f - idleSquashX * 0.92f) * (1f + squashY + bobStretchY) * (1f - pressMix * 0.14f)
            sx = sx.coerceIn(0.6f, 1.45f)
            sy = sy.coerceIn(0.6f, 1.45f)

            val bodyShiftX = bodyGx * r * 0.075f
            val bodyShiftY = bodyGy * r * 0.05f
            val jumpY = hopR * r
            val shakeX = if (angryShakeTime >= 0f) dp(1.25f) * exp(-11f * angryShakeTime) * sin(56f * angryShakeTime) else 0f

            canvas.save()
            canvas.translate(cx + bodyShiftX * 0.6f + dragLagX * 0.72f + shakeX + extraOffX * 0.6f, cy + bobOff + jumpY * 0.72f + bodyShiftY * 0.6f + dragLagY * 0.72f + extraOffY * 0.6f)


            canvas.save()

            for (i in 0 until outerXs.size) {
                val th = (i.toFloat() / outerXs.size) * 6.2831855f
                val ro = r * (1.0972f + 0.00792f * sin(2f * th + tSec * 1.35f) + 0.00504f * cos(3f * th - tSec * 1.9f) + 0.00288f * sin(5f * th + tSec * 2.6f))
                outerXs[i] = cos(th) * ro
                outerYs[i] = sin(th) * ro
                val ri = r * 0.55f
                innerXs[i] = cos(th) * ri
                innerYs[i] = sin(th) * ri
            }
            ringPath.reset()
            ringPath.fillType = Path.FillType.EVEN_ODD
            outerLinePath.reset()
            appendSmoothClosed(ringPath, outerXs, outerYs)
            appendSmoothClosed(ringPath, innerXs, innerYs)
            appendSmoothClosed(outerLinePath, outerXs, outerYs)

            haloMatrix.setRotate(haloAngle)
            haloGradient?.setLocalMatrix(haloMatrix)
            haloPaint.shader = haloGradient
            haloPaint.alpha = (38 + 3f * sin(tSec * 2.2f) + 10f * haloBoostMix).toInt().coerceIn(24, 62).let { if (pausedNow) (it * 0.8f).toInt() else it }
            canvas.drawPath(ringPath, haloPaint)
            haloPaint.shader = null
            canvas.restore()

            canvas.restore()

            val ux = dragDirX
            val uy = dragDirY
            val kA = (1f + dragStretch).coerceIn(0.65f, 1.38f)
            val kP = (1f / kotlin.math.sqrt(kA)).coerceIn(0.78f, 1.3f)
            val dm00 = ux * ux * kA + uy * uy * kP
            val dm01 = ux * uy * (kA - kP)
            val dm10 = dm01
            val dm11 = uy * uy * kA + ux * ux * kP

            canvas.save()
            canvas.translate(cx + bodyShiftX + dragLagX + shakeX + extraOffX, cy + bobOff + jumpY + bodyShiftY + dragLagY + extraOffY)
            canvas.rotate(extraTiltDeg)
            canvas.scale(sx, sy)

            for (i in 0 until bodyXs.size) {
                val th = (i.toFloat() / bodyXs.size) * 6.2831855f
                val br = r * (1f + 0.006f * sin(2f * th + tSec * 2.1f) + 0.004f * cos(3f * th - tSec * 2.9f) + 0.002f * sin(4f * th + tSec * 1.7f))
                val bx = cos(th) * br
                val by = sin(th) * br
                bodyXs[i] = bx * dm00 + by * dm01
                bodyYs[i] = bx * dm10 + by * dm11
            }
            bodyPath.reset()
            appendSmoothClosed(bodyPath, bodyXs, bodyYs)

            glowPaint.alpha = 255
            canvas.drawCircle(0f, 0f, r * 1.24f, glowPaint)
            bodyPaint.style = Paint.Style.FILL
            bodyPaint.alpha = 255
            if (colorPhase > 0.0005f || colorPhaseTo == 1f) {
                val nBand = 13
                for (i in 0 until nBand) {
                    val py = i.toFloat() / (nBand - 1).toFloat()
                    val speedScale = 1.22f - 0.22f * py
                    val pBand = sCurve(colorPhase * speedScale)
                    bandColors[i] = stageColorAt(pBand, py)
                    bandPositions[i] = py
                }
                redOverlayShader = LinearGradient(0f, -r, 0f, r, bandColors.copyOf(), bandPositions.copyOf(), Shader.TileMode.CLAMP)
                bodyPaint.shader = redOverlayShader
            } else {
                bodyPaint.shader = if (pausedNow) pausedSphereShader else sphereShader
            }
            canvas.drawPath(bodyPath, bodyPaint)
            bodyPaint.shader = null

            canvas.save()
            canvas.clipPath(bodyPath)
            bodyPaint.shader = sheenShader
            canvas.drawCircle(0f, 0f, r * 1.3f, bodyPaint)
            bodyPaint.shader = bottomShader
            canvas.drawCircle(0f, 0f, r * 1.3f, bodyPaint)
            bodyPaint.shader = null

            canvas.restore()

            bodyRimPaint.alpha = if (pausedNow) 24 else 34
            canvas.drawPath(bodyPath, bodyRimPaint)

            val blinkBase = (blinkScale * clickBlinkMul * (1f - pausedBlinkMix) + 0.48f * pausedBlinkMix)
            val blinkNow = (blinkBase * (1f - drowsyMix)).coerceIn(0.06f, 1.3f)
            val col1Norm = hypot(sx * dm00, sy * dm10) / sx.coerceAtLeast(0.2f)
            val col2Norm = hypot(sx * dm01, sy * dm11) / sy.coerceAtLeast(0.2f)
            val eyeW = (r * 0.2585f * eyeScaleW * (1f + (1f - blinkNow.coerceAtMost(1f)) * 0.05f) * col1Norm).coerceAtLeast(r * 0.088f)
            val eyeH = (r * 0.528f * blinkNow * eyeScaleH * col2Norm).coerceAtLeast(eyeW * 0.3f)
            val baseOffsetX = r * 0.31f * (1f - 0.13f * abs(gx))
            val shiftX = gx * 0.28f * r
            val centerY = (-0.13f + gy * 0.27f) * r
            val ehBase = r * 0.528f * col2Norm

            eyePaint.alpha = 255
            for (sign in intArrayOf(-1, 1)) {
                val ex0 = sign * baseOffsetX + shiftX
                val ex = ex0 * dm00 + centerY * dm01
                val cyE = ex0 * dm10 + centerY * dm11
                val hw = eyeW * (1f + 0.02f * angryMix) * 0.5f
                val ah = (eyeH * (1f - angryMix) + ehBase * 0.58f * angryMix).coerceAtLeast(hw * 0.5f)
                var topR = hw * (1f - angryMix) + eyeW * 0.13f * angryMix
                var botR = hw * (1f - angryMix) + eyeW * 0.45f * angryMix
                val sumR = topR + botR
                if (sumR > ah * 0.95f) {
                    val k = ah * 0.95f / sumR
                    topR *= k
                    botR *= k
                }
                val slant = ehBase * 0.06f * angryMix
                val lT = cyE - ah * 0.5f + sign * slant
                val rT = cyE - ah * 0.5f - sign * slant
                val bY = cyE + ah * 0.5f

                eyePath.reset()
                eyePath.moveTo(ex - hw + topR, lT)
                eyePath.lineTo(ex + hw - topR, rT)
                eyePath.quadTo(ex + hw, rT, ex + hw, rT + topR)
                eyePath.lineTo(ex + hw, bY - botR)
                eyePath.quadTo(ex + hw, bY, ex + hw - botR, bY)
                eyePath.lineTo(ex - hw + botR, bY)
                eyePath.quadTo(ex - hw, bY, ex - hw, bY - botR)
                eyePath.lineTo(ex - hw, lT + topR)
                eyePath.quadTo(ex - hw, lT, ex - hw + topR, lT)
                eyePath.close()
                eyePaint.alpha = ((1f - sstep(0.08f, 0.58f, happyMix)) * 255f).toInt()
                if (happyMix < 0.995f) canvas.drawPath(eyePath, eyePaint)
                if (happyMix > 0.005f) {
                    happyPaint.alpha = (sstep(0.42f, 0.92f, happyMix) * 255f).toInt()
                    happyPaint.strokeWidth = eyeW * 0.68f
                    happyPath.reset()
                    happyPath.moveTo(ex - eyeW * 0.85f, cyE + ehBase * 0.1f)
                    happyPath.quadTo(ex, cyE - ehBase * 0.36f, ex + eyeW * 0.85f, cyE + ehBase * 0.1f)
                    canvas.drawPath(happyPath, happyPaint)
                }
            }

            canvas.restore()

            if (PhoneControlOverlay.isOperatingPhoneNow()) {
                val dotCx = cx + bodyShiftX + dragLagX + shakeX + extraOffX + r * 0.80f
                val dotCy = cy + bobOff + jumpY + bodyShiftY + dragLagY + extraOffY - r * 0.80f
                canvas.drawCircle(dotCx, dotCy, r * 0.20f + dp(1.1f), dotRingPaint)
                canvas.drawCircle(dotCx, dotCy, r * 0.20f, dotBluePaint)
            }
            canvas.restoreToCount(outerSave)
        }
    }

    private class ActionIconView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        var isPlayMode: Boolean = false

        override fun onDraw(canvas: android.graphics.Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val cx = w / 2f
            val cy = h / 2f

            if (tag == "toggle") {
                if (isPlayMode) {
                    paint.color = Color.rgb(235, 244, 255)
                    canvas.drawCircle(cx, cy, w * 0.46f, paint)
                    paint.color = Color.rgb(26, 136, 255)
                    path.reset()
                    val s = w * 0.20f
                    path.moveTo(cx - s * 0.65f, cy - s)
                    path.lineTo(cx + s * 0.95f, cy)
                    path.lineTo(cx - s * 0.65f, cy + s)
                    path.close()
                    paint.style = Paint.Style.FILL
                    paint.strokeJoin = Paint.Join.ROUND
                    canvas.drawPath(path, paint)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = w * 0.055f
                    paint.strokeCap = Paint.Cap.ROUND
                    paint.strokeJoin = Paint.Join.ROUND
                    canvas.drawPath(path, paint)
                    paint.style = Paint.Style.FILL
                } else {
                    paint.color = Color.rgb(235, 244, 255)
                    canvas.drawCircle(cx, cy, w * 0.46f, paint)
                    paint.color = Color.rgb(26, 136, 255)
                    val bw = w * 0.13f
                    val bh = w * 0.40f
                    val gap = w * 0.14f
                    canvas.drawRoundRect(RectF(cx - gap / 2f - bw, cy - bh / 2f, cx - gap / 2f, cy + bh / 2f), bw * 0.42f, bw * 0.42f, paint)
                    canvas.drawRoundRect(RectF(cx + gap / 2f, cy - bh / 2f, cx + gap / 2f + bw, cy + bh / 2f), bw * 0.42f, bw * 0.42f, paint)
                }
            } else {
                paint.color = Color.rgb(241, 245, 249)
                canvas.drawCircle(cx, cy, w * 0.46f, paint)
                paint.color = Color.rgb(100, 116, 139)
                val s = w * 0.34f
                canvas.drawRoundRect(RectF(cx - s / 2f, cy - s / 2f, cx + s / 2f, cy + s / 2f), w * 0.07f, w * 0.07f, paint)
            }
        }
    }

    private fun dp(context: Context, v: Float): Int = (v * context.resources.displayMetrics.density).toInt()

    fun clearExternalLook() {
        mainHandler.post {
            mascotView?.releaseExternalGazeHold()
        }
    }

    // Kept for compatibility; touch observation is fed only by non-consuming overlay events & tool actions.
    fun onScreenMotionObserved(sx: Float, sy: Float, isDown: Boolean) {
        if (isDown) lastUserActivityMs = System.currentTimeMillis()
        if (!petEnabledFlag && !viewAdded) return
        val now = System.currentTimeMillis()
        if (!isDown) {
            if (now - lastExtMoveAt < 30L) return
            lastExtMoveAt = now
        }
        mainHandler.post {
            mascotView?.lookAtScreenPoint(sx, sy)
            if (isDown) {
                Log.i(TAG, "PET_EXT_TAP x=${sx.toInt()} y=${sy.toInt()} fg=${MainActivity.isInForeground}")
            }
        }
    }

    fun notifyTaskComplete(context: Context) {
        val app = context.applicationContext
        currentAppContext = app
        if (!isPetEnabled(app)) {
            Log.i(TAG, "PET_DONE_IGNORED petEnabled=false")
            return
        }
        lastActivityAt = System.currentTimeMillis()
        lastUserActivityMs = System.currentTimeMillis()
        mainHandler.removeCallbacks(idleHideRunnable)
        mainHandler.post {
            if (peekMode) exitPeekOnMain(true)
            if (!viewAdded) showOverlayOnMain(app)
            setPanelVisibleOnMain(false)
            applyUiStateOnMain()
            mascotView?.triggerTaskCompleteReaction()
            mainHandler.postDelayed({ refreshBubbleOnMain() }, 150)
            mainHandler.postDelayed({ refreshBubbleOnMain() }, 1800)
            mascotView?.startAnims()
            Log.i(TAG, "PET_TASK_DONE fg=${MainActivity.isInForeground} viewAdded=$viewAdded")
        }
    }

    fun simulateIdleSeconds(sec: Int) {
        mainHandler.post {
            ensurePetManagerLoop()
            lastUserActivityMs = System.currentTimeMillis() - sec * 1000L
            val ctx = currentAppContext
            val kb = ctx?.let { detectKeyboardTopY(it) } ?: 0
            Log.i(TAG, "PET_SIM_IDLE sec=$sec avoid=$featSmartAvoid kbTop=$kb phoneMode=${isPhoneModeNow()} paused=$paused alert=$alertType celeb=${mascotView?.isCelebratingNow()} animRun=${posAnimator?.isRunning} viewAdded=$viewAdded")
            try { petManagerTickOnMain() } catch (e: Throwable) { Log.w(TAG, "simIdle tick error: ${e.message}") }
        }
    }

    fun demoPetEntrance() {
        mainHandler.post {
            if (viewAdded) mascotView?.startEntranceAnimation()
        }
    }

    fun requestLogRects() {
        mainHandler.post { logButtonRects() }
    }

    fun isApprovalAlertActive(): Boolean = featApprovalAlert && alertType != 0
    fun getAlertType(): Int = alertType

    private fun loadFeatureFlags(context: Context) {
        loadPetSizeScale(context)
        val sp = context.applicationContext.getSharedPreferences(PET_PREFS, Context.MODE_PRIVATE)
        featApprovalAlert = sp.getBoolean(KEY_FEAT_APPROVAL, true)
        featSmartAvoid = sp.getBoolean(KEY_FEAT_AVOID, true)
        featMoodFace = sp.getBoolean(KEY_FEAT_MOOD, true)
        featStatusBubble = sp.getBoolean(KEY_FEAT_BUBBLE, true)
    }

    private fun normalizePetSizeLevel(level: String?): String {
        return when (level?.trim()?.lowercase()) {
            "large", "big", "大" -> "large"
            "small", "小" -> "small"
            else -> "standard"
        }
    }

    private fun petSizeScaleFor(level: String?): Float = when (normalizePetSizeLevel(level)) {
        "large" -> 1.4f
        "small" -> 0.7f
        else -> 1.0f
    }

    private fun mascotSizePx(context: Context): Int = (dp(context, 98f) * petSizeScale).roundToInt()

    private fun loadPetSizeScale(context: Context) {
        val sp = context.applicationContext.getSharedPreferences(PET_PREFS, Context.MODE_PRIVATE)
        petSizeScale = petSizeScaleFor(sp.getString(KEY_PET_SIZE_LEVEL, "standard"))
    }

    fun getPetSizeLevel(context: Context): String {
        val sp = context.applicationContext.getSharedPreferences(PET_PREFS, Context.MODE_PRIVATE)
        return normalizePetSizeLevel(sp.getString(KEY_PET_SIZE_LEVEL, "standard"))
    }

    fun setPetSizeLevel(context: Context, level: String): String {
        val app = context.applicationContext
        val norm = normalizePetSizeLevel(level)
        app.getSharedPreferences(PET_PREFS, Context.MODE_PRIVATE).edit().putString(KEY_PET_SIZE_LEVEL, norm).apply()
        petSizeScale = petSizeScaleFor(norm)
        mainHandler.post {
            loadPetSizeScale(app)
            applyPetSizeOnMain()
        }
        Log.i(TAG, "PET_SIZE_SET level=$norm")
        return ""
    }

    private fun applyPetSizeOnMain() {
        if (!viewAdded || rootView?.parent == null) {
            mascotView?.invalidate()
            return
        }
        val ctx = currentAppContext ?: rootView?.context ?: return
        val mascotPx = mascotSizePx(ctx)
        val containerW = (dp(ctx, 76f) * petSizeScale).roundToInt()
        val headerPx = (dp(ctx, 60f) * petSizeScale).roundToInt()
        val root = rootView
        withBallPosPreservedOnMain {
            mascotView?.let { mv ->
                val mlp = mv.layoutParams
                mlp.width = mascotPx
                mlp.height = mascotPx
                mv.layoutParams = mlp
                mv.requestLayout()
            }
            mascotContainerView?.let { mc ->
                val clp = mc.layoutParams
                clp.width = containerW
                clp.height = mascotPx
                mc.layoutParams = clp
                mc.requestLayout()
            }
            headerTouchView?.let { ht ->
                val hlp = ht.layoutParams
                hlp.width = headerPx
                hlp.height = headerPx
                ht.layoutParams = hlp
                ht.requestLayout()
            }
            mascotColumnView?.requestLayout()
            root?.requestLayout()
        }
        mascotView?.invalidate()
        refreshBubbleOnMain()
        mainHandler.post {
            rootView?.let { syncOverlayLayoutNow(it) }
            val mv = mascotView
            val centerStr = if (mv != null) {
                val loc = IntArray(2)
                mv.getLocationOnScreen(loc)
                String.format(java.util.Locale.US, "%.2f,%.2f", loc[0] + mv.width / 2f, loc[1] + mv.height / 2f)
            } else {
                "0.00,0.00"
            }
            Log.i(TAG, "PET_SIZE_APPLIED scale=" + String.format(java.util.Locale.US, "%.2f", petSizeScale) + " mvW=" + (mascotView?.width ?: 0) + " bodyR=" + String.format(java.util.Locale.US, "%.3f", ballRadiusPxOnMain()) + " center=" + centerStr)
            logButtonRects()
        }
    }

    fun getPetFeatureEnabled(context: Context, key: String): Boolean {
        val def = when (key) {
            KEY_FEAT_APPROVAL -> featApprovalAlert
            KEY_FEAT_AVOID -> featSmartAvoid
            KEY_FEAT_MOOD -> featMoodFace
            KEY_FEAT_BUBBLE -> featStatusBubble
            else -> true
        }
        return context.applicationContext.getSharedPreferences(PET_PREFS, Context.MODE_PRIVATE).getBoolean(key, def)
    }

    fun setPetFeatureEnabled(context: Context, key: String, enabled: Boolean): String {
        val app = context.applicationContext
        app.getSharedPreferences(PET_PREFS, Context.MODE_PRIVATE).edit().putBoolean(key, enabled).apply()
        loadFeatureFlags(app)
        mainHandler.post {
            when (key) {
                KEY_FEAT_APPROVAL -> {
                    if (!enabled) {
                        alertType = 0
                        alertSessionId = ""
                        alertText = ""
                    }
                    refreshBubbleOnMain()
                    Log.i(TAG, "PET_FEATURE $key=$enabled alertCleared=" + !enabled)
                }
                KEY_FEAT_BUBBLE -> {
                    refreshBubbleOnMain()
                    Log.i(TAG, "PET_FEATURE $key=$enabled")
                }
                KEY_FEAT_MOOD -> {
                    mascotView?.invalidate()
                    Log.i(TAG, "PET_FEATURE $key=$enabled")
                }
                KEY_FEAT_AVOID -> {
                    if (!enabled) {
                        exitPeekOnMain(false)
                        if (keyboardTopY > 0) restoreFromKeyboardOnMain()
                    }
                    Log.i(TAG, "PET_FEATURE $key=$enabled")
                }
            }
            mascotView?.invalidate()
            logButtonRects()
        }
        return ""
    }

    fun petMood(stage: String) {
        val prev = webStage
        webStage = stage
        val now = System.currentTimeMillis()
        lastUserActivityMs = now
        if (stage == "error") {
            errorMoodStartMs = now
            errorMoodUntilMs = now + 2400L
            showBubbleTransientOnMain("出点错啦", 3200L)
        } else if (stage == "thinking" && prev != "thinking") {
            showBubbleTransientOnMain("思考中…", 3000L)
        } else if (stage == "idle") {
            toolHintText = ""
            toolHintUntilMs = 0L
        }
        mainHandler.post {
            refreshBubbleOnMain()
            mascotView?.invalidate()
            Log.i(TAG, "PET_MOOD stage=$stage")
        }
    }

    fun petAlert(typeStr: String, sessionId: String, text: String) {
        val newType = when (typeStr) {
            "approval" -> 1
            "question" -> 2
            "stuck" -> 3
            else -> 0
        }
        val prevKey = "$alertType|$alertSessionId"
        val newKey = "$newType|$sessionId"
        val now = System.currentTimeMillis()
        alertType = if (featApprovalAlert) newType else 0
        alertSessionId = if (newType == 0) "" else sessionId
        alertText = text.take(8)
        if (newType != 0 && alertType != 0) {
            lastUserActivityMs = now
            if (prevKey != newKey) {
                nextAlertNagAtMs = now + 25_000L
                Log.i(TAG, "PET_ALERT active=true type=$typeStr session=$sessionId text=$alertText")
                mainHandler.post {
                    if (peekMode) exitPeekOnMain(true)
                    mascotView?.triggerAlertHop()
                    showBubbleStickyAlertOnMain()
                    logButtonRects()
                }
            }
        } else {
            if (prevKey != newKey || newType == 0) {
                Log.i(TAG, "PET_ALERT active=false prevType=$typeStr")
            }
            mainHandler.post {
                refreshBubbleOnMain()
                logButtonRects()
            }
        }
    }

    fun onToolTouchPoint(x: Float, y: Float, hint: String) {
        toolHintText = hint.take(6)
        toolHintUntilMs = System.currentTimeMillis() + 2000L
        mainHandler.post {
            mascotView?.lookAtScreenPoint(x, y)
            refreshBubbleOnMain()
        }
    }

    fun onToolActionHint(hint: String) {
        toolHintText = hint.take(6)
        toolHintUntilMs = System.currentTimeMillis() + 2000L
        mainHandler.post { refreshBubbleOnMain() }
    }

    fun notifyKeyboardMayHaveChanged() {
        mainHandler.removeCallbacks(keyboardCheckRunnable)
        mainHandler.postDelayed(keyboardCheckRunnable, 120L)
    }

    private val keyboardCheckRunnable = Runnable {
        if (featSmartAvoid) petManagerTickOnMain()
    }

    private fun ensurePetManagerLoop() {
        mainHandler.post {
            currentAppContext?.let { loadFeatureFlags(it) }
            petManagerRunning = true
            startKbWorkerOnMain()
            mainHandler.removeCallbacks(petManagerRunnable)
            mainHandler.post(petManagerRunnable)
        }
    }

    private fun stopPetManagerLoop() {
        mainHandler.post {
            petManagerRunning = false
            mainHandler.removeCallbacks(petManagerRunnable)
            mainHandler.removeCallbacks(keyboardCheckRunnable)
            stopKbWatcher()
        }
    }

    private fun refreshBubbleOnMain() {
        bubbleVisible = false
        bubbleSticky = false
        transientBubbleText = ""
        bubbleAutoHideAt = 0L
        currentBubbleTextField = ""
        bubbleView?.let {
            it.text = ""
            it.visibility = View.GONE
        }
    }

    private var currentBubbleTextField: String = ""

    private fun bubbleVisibleNowFlag(v: Boolean) {
        bubbleVisible = v
    }

    private fun currentBubbleTextSafe(): String = currentBubbleTextField

    private fun nowMsToolActive(now: Long): Boolean = now < toolHintUntilMs

    private fun showBubbleTransientOnMain(text: String, durMs: Long) {
        transientBubbleText = text
        bubbleAutoHideAt = System.currentTimeMillis() + durMs
        mainHandler.post { refreshBubbleOnMain() }
    }

    private fun showBubbleStickyAlertOnMain() {
        mainHandler.post { refreshBubbleOnMain() }
    }

    private fun onBubbleClickedOnMain() {
        lastUserActivityMs = System.currentTimeMillis()
        if (peekMode) {
            exitPeekOnMain(true)
            mascotView?.triggerBlink()
            return
        }
        if (featApprovalAlert && alertType != 0) {
            val ctx = bubbleView?.context ?: currentAppContext ?: return
            openAlertSessionFromOverlay(ctx)
        } else {
            mascotView?.triggerBlink()
        }
    }

    private fun openAlertSessionFromOverlay(context: Context) {
        val sid = alertSessionId
        val q = org.json.JSONObject.quote(sid)
        val js = "(function(){try{window.dispatchEvent(new CustomEvent('kimi-open-pet-session',{detail:{sessionId:$q}}));}catch(e){}})()"
        if (!MainActivity.isInForeground) {
            try {
                val intent = Intent(context, MainActivity::class.java)
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                context.startActivity(intent)
            } catch (e: Throwable) {
                Log.w(TAG, "bring MainActivity failed: ${e.message}")
            }
            mainHandler.postDelayed({ MainActivity.dispatchJsToWeb?.invoke(js) }, 700L)
            mainHandler.postDelayed({ MainActivity.dispatchJsToWeb?.invoke(js) }, 1800L)
        } else {
            MainActivity.dispatchJsToWeb?.invoke(js)
        }
    }

    private fun geometryOffsets(): Triple<Float, Float, Float> {
        val ctx = bubbleView?.context ?: currentAppContext ?: return Triple(dpFallback(99.5f), dpFallback(212.5f), dpFallback(170f))
        val root = rootView as? ViewGroup
        val slot = mascotColumnView
        val panel = panelView
        val gapPx = dp(ctx, 2f)
        val panelVis = panel != null && panel.visibility == View.VISIBLE
        var panelW = 0
        var panelH = 0
        if (panelVis && panel != null) {
            panel.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            panelW = panel.measuredWidth
            panelH = panel.measuredHeight
        }
        var slotW = (dp(ctx, 76f) * petSizeScale).roundToInt().toFloat()
        if (slot != null) {
            slot.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            if (slot.measuredWidth.toFloat() > slotW) slotW = slot.measuredWidth.toFloat()
        }
        val bv = bubbleView
        val bubbleLp = bv?.layoutParams as? ViewGroup.MarginLayoutParams
        val bubbleH = if (bv == null || bv.visibility != View.VISIBLE) {
            0
        } else if (bubbleLp != null && bubbleLp.height > 0) {
            bubbleLp.height + bubbleLp.bottomMargin
        } else {
            dp(ctx, 32f)
        }
        val mascotH = mascotContainerView?.layoutParams?.height?.takeIf { it > 0 } ?: mascotSizePx(ctx)
        val slotH = bubbleH + mascotH
        val contentH = max(slotH, if (panelVis) panelH else 0)
        val slotLeft = if (panelOnLeft && panelVis) panelW + gapPx else 0
        val ballRelX = slotLeft + slotW / 2f
        val colTop = (contentH - slotH) / 2f
        val ballRelY = colTop + bubbleH + mascotH / 2f
        val panelCenterRelY = contentH / 2f
        return Triple(ballRelX, ballRelY, panelCenterRelY)
    }

    private fun dpFallback(v: Float): Float = v * 2.625f

    private fun currentBallCenterOnMain(): Pair<Float, Float> {
        val p = lp
        if (p != null && rootView != null) {
            val (relX, relY, _) = geometryOffsets()
            return Pair(p.x + relX, p.y + relY)
        }
        val mv = mascotView ?: return Pair(0f, 0f)
        val loc = IntArray(2)
        mv.getLocationOnScreen(loc)
        return Pair(loc[0] + mv.width / 2f, loc[1] + mv.height / 2f)
    }

    private fun moveBallCenterToOnMain(targetCx: Float, targetCy: Float, durMs: Long, overshoot: Boolean, onDone: (() -> Unit)? = null) {
        if (mascotView == null) return
        val p = lp ?: return
        val (relX, relY, _) = geometryOffsets()
        val targetX = (targetCx - relX).roundToInt()
        val targetY = (targetCy - relY).roundToInt()
        posAnimator?.cancel()
        if (durMs <= 0L) {
            p.x = targetX
            p.y = targetY
            updateLayout()
            mainHandler.post { logButtonRects() }
            onDone?.invoke()
            return
        }
        val fromX = p.x
        val fromY = p.y
        posAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durMs
            interpolator = if (overshoot) android.view.animation.OvershootInterpolator(0.85f) else android.view.animation.AccelerateDecelerateInterpolator()
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                p.x = (fromX + (targetX - fromX) * f).roundToInt()
                p.y = (fromY + (targetY - fromY) * f).roundToInt()
                updateLayout()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    mainHandler.post { logButtonRects() }
                    onDone?.invoke()
                }
            })
            start()
        }
    }

    private fun ballRadiusPxOnMain(): Float {
        val mv = mascotView ?: return dp(bubbleView?.context ?: return 60f, 98f) * 0.23625f
        return (minOf(mv.width, mv.height).takeIf { it > 0 } ?: dp(bubbleView?.context ?: return 60f, 98f)) * 0.23625f
    }

    // Keyboard avoidance: visibility comes from WMS-pushed WindowInsets (no window cache lag);
    // keyboard height comes from background-only sampling of IME window rect height. Main thread never touches service.windows.
    @Volatile private var cachedImeHeightPx: Int = 0
    @Volatile private var cachedImeVisible: Boolean = false
    private var lastKbDiagStr: String = ""
    private var kbWorkerThread: android.os.HandlerThread? = null
    @Volatile private var kbWorkerHandler: Handler? = null
    private val kbJobInFlight = java.util.concurrent.atomic.AtomicBoolean(false)

    private val kbPeriodicRunnable = object : Runnable {
        override fun run() {
            if (!petEnabledFlag || !petManagerRunning) {
                cachedImeHeightPx = 0
                return
            }
            runKbSampleNow()
            if (petEnabledFlag && petManagerRunning) {
                kbWorkerHandler?.postDelayed(this, 1200L)
            }
        }
    }

    private fun ensureKbWorkerOnMain(): Handler {
        val h = kbWorkerHandler
        val t = kbWorkerThread
        if (h != null && t != null && t.isAlive) return h
        val nt = android.os.HandlerThread("pet-kb-sampler", android.os.Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
        kbWorkerThread = nt
        val nh = Handler(nt.looper)
        kbWorkerHandler = nh
        return nh
    }

    private fun runKbSampleNow() {
        val h = kbWorkerHandler ?: return
        if (!kbJobInFlight.compareAndSet(false, true)) return
        val posted = try {
            h.post {
                var foundH = 0
                val diag = StringBuilder()
                try {
                    if (petEnabledFlag && featSmartAvoid) {
                        val service = KimiAccessibilityService.instance
                        if (service != null) {
                            val sysDm = android.content.res.Resources.getSystem().displayMetrics
                            val scrH = sysDm.heightPixels
                            val density = sysDm.density
                            val minKbH = (140f * density).toInt()
                            val maxKbH = (scrH * 0.65).toInt()
                            val wins = try { service.windows } catch (_: Throwable) { null }
                            if (wins != null) {
                                for (w in wins) {
                                    if (w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                                        val r = Rect()
                                        var wh = 0
                                        try {
                                            w.getBoundsInScreen(r)
                                            wh = r.height()
                                        } catch (_: Throwable) {
                                        }
                                        val rootNode = try { w.root } catch (_: Throwable) { null }
                                        var visUser = false
                                        if (rootNode != null) {
                                            try { visUser = rootNode.isVisibleToUser } catch (_: Throwable) {}
                                            try { rootNode.recycle() } catch (_: Throwable) {}
                                        }
                                        diag.append("(root=").append(rootNode != null).append(",vis=").append(visUser).append(",h=").append(wh).append(")")
                                        if (rootNode != null && visUser && wh in minKbH..maxKbH && wh > foundH) foundH = wh
                                    }
                                }
                            }
                        }
                    }
                } catch (_: Throwable) {
                }
                kbJobInFlight.set(false)
                if (!petEnabledFlag || !featSmartAvoid) {
                    cachedImeVisible = false
                    cachedImeHeightPx = 0
                    return@post
                }
                val dStr = foundH.toString() + "|" + diag.toString()
                if (dStr != lastKbDiagStr) {
                    lastKbDiagStr = dStr
                    Log.i(TAG, "KB_LIVE foundH=" + foundH + " wins=" + diag.toString())
                }
                val oldVis = cachedImeVisible
                val oldH = cachedImeHeightPx
                val newVis = foundH > 0
                if (foundH > 0) cachedImeHeightPx = foundH
                cachedImeVisible = newVis
                if (newVis != oldVis || (newVis && cachedImeHeightPx != oldH)) {
                    mainHandler.post {
                        if (petEnabledFlag) petManagerTickOnMain()
                    }
                }
            }
        } catch (_: Throwable) {
            false
        }
        if (!posted) kbJobInFlight.set(false)
    }

    fun requestImmediateKbSample() {
        if (!petEnabledFlag || !featSmartAvoid) return
        try {
            runKbSampleNow()
        } catch (_: Throwable) {
        }
    }

    fun notifyAppUserInteraction() {
        lastUserActivityMs = System.currentTimeMillis()
    }

    // 后台眼神跟随「用户在别的界面点了哪里」：通过被动 TYPE_VIEW_CLICKED 无障碍事件获得被点控件位置，
    // 不拦截任何手指事件、不在悬浮窗收 ACTION_OUTSIDE、不在主线程做节点 Binder IPC。
    @Volatile private var gazeThread: android.os.HandlerThread? = null
    @Volatile private var gazeHandler: Handler? = null
    private val gazeJobInFlight = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun gazeWorker(): Handler? {
        val h = gazeHandler
        val t = gazeThread
        if (h != null && t != null && t.isAlive) return h
        synchronized(this) {
            val h2 = gazeHandler
            val t2 = gazeThread
            if (h2 != null && t2 != null && t2.isAlive) return h2
            return try {
                val nt = android.os.HandlerThread("pet-passive-gaze", android.os.Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
                val nh = Handler(nt.looper)
                gazeThread = nt
                gazeHandler = nh
                nh
            } catch (_: Throwable) {
                null
            }
        }
    }

    fun requestClickGazeFromEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_VIEW_CLICKED) return
        if (!petEnabledFlag) return
        // 投递前原子占位：任何时刻最多 1 个在途坐标读取，防止密集点击堆积任务。
        if (!gazeJobInFlight.compareAndSet(false, true)) return
        val copy = try {
            AccessibilityEvent.obtain(event)
        } catch (_: Throwable) {
            clickGazeReset()
            return
        }
        val h = gazeWorker()
        if (h == null) {
            try { copy.recycle() } catch (_: Throwable) {}
            clickGazeReset()
            return
        }
        val posted = try {
            h.post {
                try {
                    if (petEnabledFlag && KimiAccessibilityService.instance != null) {
                        val src = copy.source
                        if (src != null) {
                            try {
                                val r = Rect()
                                src.getBoundsInScreen(r)
                                if (r.width() > 4 && r.height() > 4 && r.top >= 0) {
                                    val cx = r.centerX().toFloat()
                                    val cy = r.centerY().toFloat()
                                    mainHandler.post {
                                        try {
                                            if (petEnabledFlag) {
                                                lastUserActivityMs = System.currentTimeMillis()
                                                mascotView?.lookAtScreenPoint(cx, cy)
                                            }
                                        } catch (_: Throwable) {
                                        }
                                    }
                                }
                            } finally {
                                try { src.recycle() } catch (_: Throwable) {}
                            }
                        }
                    }
                } catch (_: Throwable) {
                } finally {
                    try { copy.recycle() } catch (_: Throwable) {}
                    clickGazeReset()
                }
            }
        } catch (_: Throwable) {
            false
        }
        if (!posted) {
            try { copy.recycle() } catch (_: Throwable) {}
            clickGazeReset()
        }
    }

    private fun clickGazeReset() {
        gazeJobInFlight.set(false)
    }

    private fun startKbWorkerOnMain() {
        try {
            val h = ensureKbWorkerOnMain()
            // Always (re)schedule periodic sampling even when worker thread already exists: stopKbWatcher may have removed it.
            h.removeCallbacks(kbPeriodicRunnable)
            h.postDelayed(kbPeriodicRunnable, 250L)
            runKbSampleNow()
        } catch (_: Throwable) {
        }
    }

    private fun stopKbWatcher() {
        cachedImeHeightPx = 0
        cachedImeVisible = false
        kbWorkerHandler?.removeCallbacks(kbPeriodicRunnable)
    }

    @Volatile private var activityImeVisible: Boolean = false
    @Volatile private var activityImeBottomPx: Int = 0
    @Volatile private var mainActivityForeground: Boolean = false

    fun onActivityImeInsets(vis: Boolean, bottomPx: Int) {
        val changed = vis != activityImeVisible || bottomPx != activityImeBottomPx
        activityImeVisible = vis
        activityImeBottomPx = bottomPx
        if (changed) {
            Log.i(TAG, "ACT_IME vis=" + vis + " bottom=" + bottomPx)
            mainHandler.post { if (petEnabledFlag) petManagerTickOnMain() }
            mainHandler.postDelayed({ if (petEnabledFlag) petManagerTickOnMain() }, 120L)
        }
    }

    fun setMainActivityForeground(fg: Boolean) {
        val changed = fg != mainActivityForeground
        mainActivityForeground = fg
        if (changed) {
            mainHandler.post { if (petEnabledFlag) petManagerTickOnMain() }
            if (fg) requestImmediateKbSample()
        }
    }

    private fun detectKeyboardTopY(context: Context): Int {
        if (!petEnabledFlag || !featSmartAvoid) return 0
        val scrH = android.content.res.Resources.getSystem().displayMetrics.heightPixels
        if (mainActivityForeground) {
            // MainActivity foreground: WMS-pushed WindowInsets visibility + exact IME bottom inset (no window rect cache ambiguity).
            if (!activityImeVisible || activityImeBottomPx <= 0) return 0
            return (scrH - activityImeBottomPx).coerceAtLeast(0)
        }
        // Other app foreground: background-only accessibility window sampler cache (main thread still zero IPC).
        if (!cachedImeVisible || cachedImeHeightPx <= 0) return 0
        return (scrH - cachedImeHeightPx).coerceAtLeast(0)
    }

    private fun restoreFromKeyboardOnMain() {
        val saved = savedKeyboardBallCy ?: return
        savedKeyboardBallCy = null
        if (peekMode) return
        val (cx, cy) = currentBallCenterOnMain()
        val ctx = bubbleView?.context ?: currentAppContext ?: return
        val dm = contextDm(ctx)
        val safeCy = saved.coerceIn(dp(ctx, 120f).toFloat(), dm.heightPixels - dp(ctx, 100f).toFloat())
        if (kotlin.math.abs(cy - safeCy) > dp(ctx, 8f)) {
            moveBallCenterToOnMain(cx, safeCy, 300L, false)
        }
    }

    private fun enterPeekOnMain() {
        val ctx = bubbleView?.context ?: currentAppContext ?: return
        val dm = contextDm(ctx)
        val r = ballRadiusPxOnMain()
        val (cx, cy) = currentBallCenterOnMain()
        if (cx <= 0f) return
        peekSideRight = cx >= dm.widthPixels / 2f
        peekSavedBallCx = cx
        peekMode = true
        bubbleVisible = false
        bubbleSticky = false
        refreshBubbleOnMain()
        val targetCx = if (peekSideRight) dm.widthPixels + r * 0.04f else -r * 0.04f
        Log.i(TAG, "PET_PEEK enter side=" + (if (peekSideRight) "right" else "left"))
        moveBallCenterToOnMain(targetCx, cy, 650L, false)
        logButtonRects()
    }

    private fun exitPeekOnMain(animated: Boolean) {
        if (!peekMode) return
        val ctx = bubbleView?.context ?: currentAppContext ?: return
        val dm = contextDm(ctx)
        val r = ballRadiusPxOnMain()
        val (_, cy) = currentBallCenterOnMain()
        peekMode = false
        lastUserActivityMs = System.currentTimeMillis()
        val safeMin = dp(ctx, 48f).toFloat()
        val targetCx = peekSavedBallCx.coerceIn(r + safeMin * 0.4f, dm.widthPixels - r - safeMin * 0.4f)
        Log.i(TAG, "PET_PEEK exit")
        moveBallCenterToOnMain(targetCx, cy, if (animated) 380L else 0L, animated)
        mainHandler.post { refreshBubbleOnMain(); logButtonRects() }
    }

    private fun petManagerTickOnMain() {
        val appCtx = currentAppContext ?: bubbleView?.context?.applicationContext ?: return
        currentAppContext = appCtx
        if (!petEnabledFlag || !isPetEnabled(appCtx)) return
        val rootNow = rootView
        val nowMs = System.currentTimeMillis()
        val attachOk = rootNow != null && rootNow.parent != null &&
            (nowMs - overlayCreatedAtMs < 1500L || (rootNow.isAttachedToWindow && rootNow.windowToken != null))
        val serviceTokenOk = if (lp?.type == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY) {
            KimiAccessibilityService.instance != null && overlayBoundService === KimiAccessibilityService.instance
        } else true
        val windowHealthy = viewAdded && attachOk && serviceTokenOk && lp != null && wm != null
        if (!windowHealthy) {
            if (viewAdded || rootNow != null) {
                Log.i(TAG, "PET_REVIVE unhealthy overlay (viewAdded=$viewAdded attach=${rootNow?.isAttachedToWindow} tok=${rootNow?.windowToken != null} svcOk=$serviceTokenOk) -> recreate")
            }
            teardownOverlayViewOnMain()
            val canShowNow = KimiAccessibilityService.instance != null ||
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(appCtx))
            if (!canShowNow) return
            if (nowMs >= petReviveThrottleMs && nowMs >= nextOverlayAllowShowMs) {
                petReviveThrottleMs = nowMs + 2000L
                showOverlayOnMain(appCtx)
            }
            if (!viewAdded || rootView?.parent == null) return
        }
        val ctx = bubbleView?.context ?: appCtx
        val now = System.currentTimeMillis()
        val dm = contextDm(ctx)

        if (bubbleVisible && !bubbleSticky && bubbleAutoHideAt > 0L && now >= bubbleAutoHideAt) {
            transientBubbleText = ""
            refreshBubbleOnMain()
        } else {
            refreshBubbleOnMain()
        }

        if (featApprovalAlert && alertType != 0) {
            if (nextAlertNagAtMs == 0L) nextAlertNagAtMs = now + 25_000L
            if (now >= nextAlertNagAtMs) {
                mascotView?.triggerAlertHop()
                nextAlertNagAtMs = now + 25_000L
            }
        }

        val kbTop = if (featSmartAvoid) detectKeyboardTopY(ctx) else 0
        val kbChanged = kbTop != keyboardTopY
        keyboardTopY = kbTop
        val keyboardVisible = kbTop > 0

        if (keyboardVisible) {
            if (peekMode) exitPeekOnMain(false)
            val (cx, cy) = currentBallCenterOnMain()
            val r = ballRadiusPxOnMain()
            val safeCy = (kbTop - r - dp(ctx, 10f)).coerceAtLeast(dp(ctx, 90f).toFloat())
            if (cy > safeCy + dp(ctx, 6f) && posAnimator?.isRunning != true) {
                if (savedKeyboardBallCy == null) savedKeyboardBallCy = cy
                moveBallCenterToOnMain(cx, safeCy, 260L, false)
                Log.i(TAG, "PET_KB avoid keyboardTop=$kbTop toY=$safeCy fromY=$cy savedY=$savedKeyboardBallCy")
            }
        } else if (savedKeyboardBallCy != null) {
            restoreFromKeyboardOnMain()
            Log.i(TAG, "PET_KB restore")
        }

        if (peekMode && (isPhoneModeNow() || (featApprovalAlert && alertType != 0) || mascotView?.isCelebratingNow() == true)) {
            exitPeekOnMain(true)
        }
        val idleMs = now - lastUserActivityMs
        val canPeek = featSmartAvoid && idleMs >= 300_000L && !keyboardVisible && !peekMode && !isPhoneModeNow() && !paused &&
            !(featApprovalAlert && alertType != 0) && mascotView?.isCelebratingNow() != true && posAnimator?.isRunning != true
        if (canPeek) {
            enterPeekOnMain()
        }
        mascotView?.setPeekStateOnMain(peekMode, peekSideRight)
        if (!peekMode && savedKeyboardBallCy == null && posAnimator?.isRunning != true && mascotView?.beingDragged != true) {
            val (bcx, bcy) = currentBallCenterOnMain()
            val br = ballRadiusPxOnMain()
            val minX = br + dp(ctx, 8f)
            val maxX = dm.widthPixels - br - dp(ctx, 8f)
            val minY = dp(ctx, 96f).toFloat()
            val maxY = dm.heightPixels - dp(ctx, 112f).toFloat()
            if (maxX > minX && maxY > minY && (bcx < minX - dp(ctx, 4f) || bcx > maxX + dp(ctx, 4f) || bcy < minY - dp(ctx, 4f) || bcy > maxY + dp(ctx, 4f))) {
                val nx = bcx.coerceIn(minX, maxX)
                val ny = bcy.coerceIn(minY, maxY)
                Log.i(TAG, "PET_REVIVE clamp inbounds from=($bcx,$bcy)")
                moveBallCenterToOnMain(nx, ny, 260L, false)
            }
        }
    }

    fun isPetEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PET_PREFS, Context.MODE_PRIVATE).getBoolean(KEY_PET_ENABLED, false)
    }

    private fun isPhoneModeNow(): Boolean = paused || System.currentTimeMillis() < phoneActiveUntil

    private fun isOperatingPhoneNow(): Boolean = synchronized(lock) {
        if (paused) return@synchronized false
        val now = System.currentTimeMillis()
        if (now - terminateStamp < 2500L) return@synchronized false
        activeToolCount > 0 || now < phoneActiveUntil
    }

    fun setPetEnabled(context: Context, enabled: Boolean): String {
        val app = context.applicationContext
        currentAppContext = app
        app.getSharedPreferences(PET_PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_PET_ENABLED, enabled).commit()
        petEnabledFlag = enabled
        if (enabled) {
            overlayConsecutiveFails = 0
            nextOverlayAllowShowMs = 0L
            petReviveThrottleMs = 0L
        }
        loadFeatureFlags(app)
        if (enabled) ensurePetManagerLoop() else stopPetManagerLoop()
        if (!enabled) {
            mainHandler.post {
                if (!petEnabledFlag) {
                    setPanelVisibleOnMain(false)
                    hideOverlayOnMain()
                }
            }
            return ""
        }
        val hasA11y = KimiAccessibilityService.instance != null
        val hasOverlayPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Settings.canDrawOverlays(app) else true
        lastActivityAt = System.currentTimeMillis()
        mainHandler.post {
            showOverlayOnMain(app)
            setPanelVisibleOnMain(false)
            mainHandler.removeCallbacks(idleHideRunnable)
        }
        if (!hasA11y && !hasOverlayPerm) {
            mainHandler.post {
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + app.packageName))
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    app.startActivity(intent)
                } catch (_: Throwable) {}
            }
            return "已开启桌宠：请在新打开的页面允许「显示在其他应用上层」权限后返回应用；开启无障碍服务后还可在操控时暂停/停止。"
        }
        if (!hasA11y) {
            return "桌宠已常驻显示；若要支持手机操控时暂停/停止，建议同时开启无障碍服务。"
        }
        return ""
    }

    fun restorePetIfEnabled(context: Context) {
        val app = context.applicationContext
        val stored = isPetEnabled(app)
        petEnabledFlag = stored
        if (stored) {
            mainHandler.post {
                showOverlayOnMain(app)
                mainHandler.removeCallbacks(idleHideRunnable)
                loadFeatureFlags(app)
                ensurePetManagerLoop()
            }
        }
    }

    fun onAccessibilityConnected(service: android.accessibilityservice.AccessibilityService) {
        Log.i(TAG, "A11Y_SERVICE_CONNECT")
        currentAppContext = service.applicationContext
        petEnabledFlag = isPetEnabled(service)
        loadFeatureFlags(service)
        val gen = synchronized(this) { overlayServiceGen += 1L; overlayServiceGen }
        mainHandler.post {
            if (gen != overlayServiceGen || KimiAccessibilityService.instance !== service) return@post
            if (petEnabledFlag) {
                ensurePetManagerLoop()
                showOverlayOnMain(service)
                mainHandler.removeCallbacks(idleHideRunnable)
            } else if (!isPhoneModeNow() && viewAdded) {
                setPanelVisibleOnMain(false)
                applyUiStateOnMain()
            }
        }
    }

    private fun openKimiCoderFromOverlay(context: Context) {
        if (MainActivity.isInForeground) {
            Log.i(TAG, "PET_TAP_SKIP_RELAUNCH appForeground=true")
            return
        }
        Log.i(TAG, "PET_TAP_RELAUNCH appForeground=false")
        try {
            val intent = Intent(context, MainActivity::class.java)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            context.startActivity(intent)
        } catch (e: Throwable) {
            Log.w(TAG, "open KimiCoder failed: " + e.message)
        }
    }

    fun markToolStart() {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            activeToolCount++
            if (now - terminateStamp >= 3000L) {
                lastToolStartAt = now
                phoneActiveUntil = now + 15_000L
            }
        }
        lastActivityAt = now
        mainHandler.removeCallbacks(idleHideRunnable)
        mainHandler.post { mascotView?.invalidate(); logButtonRects() }
    }

    fun markToolEnd() {
        val now = System.currentTimeMillis()
        val keepInactive: Boolean
        synchronized(lock) {
            activeToolCount = (activeToolCount - 1).coerceAtLeast(0)
            keepInactive = lastToolStartAt <= terminateStamp
            if (!keepInactive) phoneActiveUntil = now + 15_000L
        }
        lastActivityAt = now
        mainHandler.removeCallbacks(idleHideRunnable)
        if (!paused && !keepInactive) mainHandler.postDelayed(idleHideRunnable, 15_000L)
        mainHandler.post { mascotView?.invalidate(); logButtonRects() }
    }

    fun beforeToolCall(context: Context): String? {
        val app = context.applicationContext
        currentAppContext = app
        lastActivityAt = System.currentTimeMillis()
        mainHandler.post { showOverlayOnMain(app) }

        val waitStart = System.currentTimeMillis()
        synchronized(lock) {
            while (paused) {
                try {
                    lock.wait(500)
                } catch (_: InterruptedException) {
                }
                if (System.currentTimeMillis() - waitStart > 9 * 60 * 1000L) {
                    paused = false
                    mainHandler.post { applyUiStateOnMain() }
                    markToolEnd()
                    return "用户长时间未点击继续，本次手机操控指令已跳过。请不要连续重试手机操作，先向用户汇报当前进度并询问是否继续。"
                }
            }
        }
        if (System.currentTimeMillis() - terminateStamp < 3000L) {
            return "用户已终止本次手机操控，该指令未执行。请停止继续操作手机，并向用户说明已停止。"
        }
        return null
    }

    fun onServiceStopped(stoppingService: KimiAccessibilityService? = null) {
        cachedImeHeightPx = 0
        Log.i(TAG, "A11Y_SERVICE_DISCONNECT overlay cleanup only")
        val gen = synchronized(this) { overlayServiceGen += 1L; overlayServiceGen }
        synchronized(lock) {
            paused = false
            activeToolCount = 0
            phoneActiveUntil = 0L
            lock.notifyAll()
        }
        mainHandler.post {
            if (gen != overlayServiceGen) return@post
            // Only TYPE_ACCESSIBILITY_OVERLAY windows lose their window token on service unbind.
            if (lp?.type != WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY) {
                if (petEnabledFlag) petManagerTickOnMain()
                return@post
            }
            val curBound = overlayBoundService
            if (curBound != null && stoppingService != null && curBound !== stoppingService) {
                // This 2032 window belongs to a different (newer) service instance; leave it intact.
                if (petEnabledFlag) petManagerTickOnMain()
                return@post
            }
            teardownOverlayViewOnMain()
            paused = false
            setPanelVisibleOnMain(false)
            logButtonRects()
            val ctx = currentAppContext
            if (petEnabledFlag && ctx != null && isPetEnabled(ctx)) {
                petReviveThrottleMs = 0L
                ensurePetManagerLoop()
                petManagerTickOnMain()
            }
        }
    }

    fun hideOverlay() {
        mainHandler.post { hideOverlayOnMain() }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildViewsOnMain(context: Context): View {
        val root = OverlayRootLayout(context) { sx, sy ->
            lastUserActivityMs = System.currentTimeMillis()
            if (sx >= 0f && sy >= 0f) mascotView?.lookAtScreenPoint(sx, sy)
        }.apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
        }

        val mascotContainer = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
        }
        val mascot = MascotView(context)
        val mascotPx = mascotSizePx(context)
        mascotContainer.addView(mascot, FrameLayout.LayoutParams(mascotPx, mascotPx, Gravity.CENTER))

        val headerTouch = View(context)
        headerTouchView = headerTouch
        val touchLp = FrameLayout.LayoutParams((dp(context, 60f) * petSizeScale).roundToInt(), (dp(context, 60f) * petSizeScale).roundToInt(), Gravity.CENTER)
        mascotContainer.addView(headerTouch, touchLp)

        // Minimal pill with ONLY 2 icon buttons (pause/resume + stop)
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.argb(246, 255, 255, 255))
                cornerRadius = dp(context, 24f).toFloat()
                setStroke(dp(context, 1f), Color.argb(45, 20, 40, 80))
            }
            elevation = dp(context, 12f).toFloat()
            setPadding(dp(context, 5f), dp(context, 5f), dp(context, 5f), dp(context, 5f))
            visibility = View.GONE
        }

        val toggle = ActionIconView(context)
        toggle.tag = "toggle"
        toggle.contentDescription = "暂停操控"
        toggle.background = GradientDrawable().apply {
            setColor(Color.TRANSPARENT)
            shape = GradientDrawable.OVAL
        }
        panel.addView(toggle, LinearLayout.LayoutParams(dp(context, 42f), dp(context, 42f)))

        val gap = View(context)
        panel.addView(gap, LinearLayout.LayoutParams(dp(context, 4f), 1))

        val stop = ActionIconView(context)
        stop.tag = "stop"
        stop.contentDescription = "终止操作"
        panel.addView(stop, LinearLayout.LayoutParams(dp(context, 42f), dp(context, 42f)))

        val mascotColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = false
            clipToPadding = false
        }
        val bubble = TextView(context).apply {
            visibility = View.GONE
            translationY = dp(context, 20f).toFloat()
            textSize = 11.5f
            setTextColor(Color.rgb(35, 60, 110))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            maxWidth = dp(context, 160f)
            setPadding(dp(context, 9f), dp(context, 4f), dp(context, 9f), dp(context, 4f))
            background = GradientDrawable().apply {
                setColor(Color.argb(244, 255, 255, 255))
                cornerRadius = dp(context, 13f).toFloat()
                setStroke(dp(context, 1f), Color.argb(70, 70, 130, 240))
            }
            elevation = dp(context, 8f).toFloat()
            isClickable = true
            setOnClickListener { onBubbleClickedOnMain() }
        }
        mascotColumn.addView(bubble, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(context, 28f)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(context, 4f) })
        mascotColumn.addView(mascotContainer, LinearLayout.LayoutParams((dp(context, 76f) * petSizeScale).roundToInt(), mascotPx).apply { gravity = Gravity.CENTER_HORIZONTAL })
        mascotColumnView = mascotColumn
        bubbleView = bubble
        addOverlayChildrenInOrder(root, panel, mascotColumn)

        toggle.setOnClickListener {
            if (paused) resumeControl() else pauseControl()
        }
        stop.setOnClickListener { terminateControl() }

        headerTouch.setOnTouchListener(object : View.OnTouchListener {
            private var downX = 0f
            private var downY = 0f
            private var startX = 0
            private var startY = 0
            private var moved = false

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                val params = lp ?: return false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        posAnimator?.cancel()
                        downX = event.rawX
                        downY = event.rawY
                        startX = params.x
                        startY = params.y
                        moved = false
                        mascotView?.beingDragged = false
                        mascotView?.pressedDown = true
                        mascotView?.lastInteractAt = System.currentTimeMillis()
                        lastUserActivityMs = System.currentTimeMillis()
                        mascotView?.lookAtScreenPoint(event.rawX, event.rawY)
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downX
                        val dy = event.rawY - downY
                        if (!moved && (abs(dx) > dp(context, 6f) || abs(dy) > dp(context, 6f))) {
                            moved = true
                            mascotView?.pressedDown = false
                            mascotView?.beginDrag(event.rawX, event.rawY, event.eventTime)
                        }
                        mascotView?.beingDragged = moved
                        if (moved) {
                            val dm = context.resources.displayMetrics
                            params.x = (startX + dx).toInt().coerceIn(0, max(0, dm.widthPixels - root.width))
                            params.y = (startY + dy).toInt().coerceIn(0, max(0, dm.heightPixels - root.height))
                            updateLayout()
                            mascotView?.onDragMove(event.rawX, event.rawY, event.eventTime)
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        val wasDrag = moved
                        mascotView?.beingDragged = false
                        mascotView?.pressedDown = false
                        mascotView?.lastInteractAt = System.currentTimeMillis()
                        if (wasDrag) {
                            mascotView?.onDragEnd()
                        } else if (peekMode) {
                            lastUserActivityMs = System.currentTimeMillis()
                            exitPeekOnMain(true)
                            mascotView?.triggerBlink()
                            Log.i(TAG, "PET_PEEK wake by pet tap")
                        } else if (featApprovalAlert && alertType != 0) {
                            lastUserActivityMs = System.currentTimeMillis()
                            mascotView?.triggerBlink()
                            Log.i(TAG, "PET_ALERT click jump session=$alertSessionId")
                            openAlertSessionFromOverlay(context)
                        } else {
                            lastUserActivityMs = System.currentTimeMillis()
                            mascotView?.triggerClickReaction()
                            if (!isPhoneModeNow()) {
                                if (MainActivity.isInForeground) {
                                    Log.i(TAG, "PET_TAP_FOREGROUND_ONLY appForeground=true")
                                } else {
                                    openKimiCoderFromOverlay(context)
                                }
                            } else {
                                setPanelVisibleOnMain(panel.visibility != View.VISIBLE)
                                root.post { logButtonRects() }
                            }
                        }
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        if (moved) mascotView?.onDragEnd()
                        mascotView?.beingDragged = false
                        mascotView?.pressedDown = false
                        return true
                    }
                }
                return false
            }
        })

        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                if (rootView === v) {
                    mainHandler.post {
                        if (rootView === v) {
                            viewAdded = false
                            if (petEnabledFlag) {
                                try { petManagerTickOnMain() } catch (_: Throwable) {}
                            }
                        }
                    }
                }
            }
        })
        mascotView = mascot
        toggleIcon = toggle
        panelView = panel
        mascotContainerView = mascotContainer

        root.viewTreeObserver.addOnGlobalLayoutListener { logButtonRects() }
        applyUiStateOnMain()
        return root
    }

    private fun logButtonRects() {
        val root = rootView ?: return
        val mascotContainer = mascotContainerView
        val loc = IntArray(2)
        fun centerOf(v: View): String {
            if (v.width <= 0 || v.height <= 0) return "-1,-1"
            v.getLocationOnScreen(loc)
            return "${loc[0] + v.width / 2},${loc[1] + v.height / 2}"
        }
        val pLp = lp
        val h = if (pLp != null && mascotContainer != null) {
            val (relX, relY, _) = geometryOffsets()
            "${(pLp.x + relX).roundToInt()},${(pLp.y + relY).roundToInt()}"
        } else "-1,-1"
        val panelVisible = panelView?.visibility == View.VISIBLE
        val t = if (panelVisible && toggleIcon != null) centerOf(toggleIcon!!) else "-1,-1"
        val s = if (panelVisible) {
            val stopView = ((panelView as ViewGroup).getChildAt(2))
            if (stopView != null) centerOf(stopView) else "-1,-1"
        } else "-1,-1"
        Log.i(TAG, "OVLY_RECTS header=$h toggle=$t stop=$s paused=$paused working=${isOperatingPhoneNow()} angry=${mascotView?.isAngryNow() == true} celebrating=${mascotView?.isCelebratingNow() == true} redFront=${String.format(java.util.Locale.US, "%.2f", mascotView?.getRedFront() ?: 0f)} colorPhase=${String.format(java.util.Locale.US, "%.2f", mascotView?.getColorPhase() ?: 0f)} alert=$alertType peek=$peekMode bubble=${if (bubbleView != null && bubbleView?.visibility == View.VISIBLE) 1 else 0} enterA=${String.format(java.util.Locale.US, "%.2f", mascotView?.getEnterAlpha() ?: 1f)} enterK=${mascotView?.getEnterKind() ?: -1}")
    }

    private fun applyUiStateOnMain() {
        val p = paused
        mascotView?.setPausedState(p)
        toggleIcon?.let {
            it.isPlayMode = p
            it.contentDescription = if (p) "继续操控" else "暂停操控"
            it.invalidate()
        }
        logButtonRects()
    }

    private fun updateLayout() {
        val w = wm ?: return
        val v = rootView ?: return
        val p = lp ?: return
        try {
            w.updateViewLayout(v, p)
        } catch (e: Throwable) {
            Log.w(TAG, "updateViewLayout failed: ${e.message}")
        }
    }

    private fun showOverlayOnMain(context: Context) {
        try {
            val appCtx = context.applicationContext
            currentAppContext = appCtx
            val service = KimiAccessibilityService.instance
            val canDrawOverlayPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(appCtx)
            val windowType: Int
            val windowMgr: WindowManager
            if (canDrawOverlayPerm) {
                // Prefer stable app overlay token when SYSTEM_ALERT_WINDOW is granted: WMS never removes it on
                // accessibility unbind/preempt/reconnect, so pet never vanishes and windows never churn on a11y events.
                windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                }
                windowMgr = appCtx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            } else if (service != null) {
                windowType = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
                windowMgr = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            } else {
                viewAdded = false
                return
            }

            val curRoot = rootView
            // After a 1.5s grace for first traversal, require real attachment + valid window token; never trust stale viewAdded.
            val nowGate0 = System.currentTimeMillis()
            val attachOk = curRoot != null && curRoot.parent != null &&
                (nowGate0 - overlayCreatedAtMs < 1500L || (curRoot.isAttachedToWindow && curRoot.windowToken != null))
            val svcTokenOk = if (windowType == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY) {
                overlayBoundService === service
            } else {
                overlayBoundService == null
            }
            val healthySameWindow = viewAdded && attachOk && svcTokenOk &&
                lp != null && lp?.type == windowType && wm != null
            if (healthySameWindow) {
                applyUiStateOnMain()
                mascotView?.startAnims()
                return
            }

            val nowGate = System.currentTimeMillis()
            if (nowGate < nextOverlayAllowShowMs) return
            teardownOverlayViewOnMain()
            loadPetSizeScale(appCtx)
            val view = buildViewsOnMain(appCtx)
            val dm = appCtx.resources.displayMetrics
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                windowType,
                // 严禁加 FLAG_WATCH_OUTSIDE_TOUCH：否则窗外（其它 App 或系统界面）的每次点击都会向本悬浮窗输入通道
                // 投递 ACTION_OUTSIDE 并挂上 InputDispatcher 5 秒 ANR 计时；一旦主线程因渲染/GPU 同步繁忙未及时处理，
                // 系统就会弹出全屏模态「KimiCoder 无响应」对话框挡住用户对整台手机的触摸。窗外触摸绝不进本窗口通道。
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
                x = max(0, dm.widthPixels - dp(appCtx, 76f) - dp(appCtx, 24f))
                y = dp(appCtx, 180f)
            }
            // Reposition from prior ball center if we know it
            val prevCenter: Pair<Float, Float>? = if (lp != null) currentBallCenterOnMain() else null
            if (prevCenter != null) {
                val (rx, ry, _) = geometryOffsets()
                params.x = (prevCenter.first - rx).roundToInt()
                params.y = (prevCenter.second - ry).roundToInt()
            }
            rootView = view
            lp = params
            wm = windowMgr
            overlayBoundService = if (windowType == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY) service else null
            try {
                wm?.addView(view, params)
                overlayCreatedAtMs = System.currentTimeMillis()
            } catch (addErr: Throwable) {
                viewAdded = false
                rootView = null
                mascotView = null
                lp = null
                wm = null
                overlayBoundService = null
                overlayConsecutiveFails++
                val backoffMs = minOf(60_000L, 2000L * (1L shl minOf(overlayConsecutiveFails, 5)))
                nextOverlayAllowShowMs = System.currentTimeMillis() + backoffMs
                Log.w(TAG, "OVERLAY_ADD_BLOCKED failCount=$overlayConsecutiveFails backoffMs=$backoffMs msg=${addErr.message}")
                return
            }
            viewAdded = view.parent != null
            overlayConsecutiveFails = 0
            nextOverlayAllowShowMs = 0L
            Log.i(TAG, "OVERLAY_WIN_CREATE type=$windowType attached=$viewAdded")
            if (viewAdded) {
                mascotView?.startEntranceAnimation()
                view.post {
                    applyUiStateOnMain()
                    mascotView?.startAnims()
                    logButtonRects()
                }
            }
        } catch (e: Throwable) {
            overlayConsecutiveFails++
            val backoffMs = minOf(60_000L, 2000L * (1L shl minOf(overlayConsecutiveFails, 5)))
            nextOverlayAllowShowMs = System.currentTimeMillis() + backoffMs
            Log.w(TAG, "showOverlay failed: ${e.message} backoffMs=$backoffMs")
            viewAdded = rootView?.parent != null
        }
    }

    private fun teardownOverlayViewOnMain() {
        try { setPanelVisibleOnMain(false) } catch (_: Throwable) {}
        val oldMascot = mascotView
        try { oldMascot?.stopAnims() } catch (_: Throwable) {}
        val oldRoot = rootView
        val oldWm = wm
        try {
            if (oldRoot != null && oldRoot.parent != null) oldWm?.removeView(oldRoot)
        } catch (_: Throwable) {
        }
        viewAdded = false
        rootView = null
        mascotView = null
        lp = null
        wm = null
        overlayBoundService = null
        toggleIcon = null
        panelView = null
        mascotContainerView = null
        headerTouchView = null
    }

    private fun hideOverlayOnMain() {
        mainHandler.removeCallbacks(idleHideRunnable)
        teardownOverlayViewOnMain()
    }

    private fun addOverlayChildrenInOrder(root: ViewGroup, panel: View, mascotSlot: View) {
        val first: View = if (panelOnLeft) panel else mascotSlot
        val second: View = if (panelOnLeft) mascotSlot else panel
        if (root.childCount == 2 && root.getChildAt(0) === first && root.getChildAt(1) === second) return
        root.removeAllViews()
        val pm = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        val mm = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        if (panelOnLeft) {
            pm.rightMargin = dp(root.context, 2f)
            pm.leftMargin = 0
            root.addView(panel, pm)
            root.addView(mascotSlot, mm)
        } else {
            pm.leftMargin = dp(root.context, 2f)
            pm.rightMargin = 0
            root.addView(mascotSlot, mm)
            root.addView(panel, pm)
        }
    }

    private fun syncOverlayLayoutNow(root: View) {
        val dm = contextDm(root.context)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
    }

    private fun withBallPosPreservedOnMain(action: () -> Unit) {
        posAnimator?.cancel()
        posAnimator = null
        val root = rootView as? ViewGroup
        val p = lp
        val mv = mascotView
        val canTrack = viewAdded && root != null && mv != null && p != null && root.width > 0
        val oldCenter: Pair<Float, Float> = if (canTrack && mv != null) {
            val loc = IntArray(2)
            mv.getLocationOnScreen(loc)
            Pair(loc[0] + mv.width / 2f, loc[1] + mv.height / 2f)
        } else {
            currentBallCenterOnMain()
        }
        action()
        if (root != null && p != null) {
            val (_, relY, panelCY) = geometryOffsets()
            panelView?.let { pv ->
                pv.translationY = if (pv.visibility == View.VISIBLE) relY - panelCY else 0f
            }
            syncOverlayLayoutNow(root)
            if (canTrack && mv != null) {
                val loc = IntArray(2)
                mv.getLocationOnScreen(loc)
                val newCx = loc[0] + mv.width / 2f
                val newCy = loc[1] + mv.height / 2f
                p.x = p.x - (newCx - oldCenter.first).roundToInt()
                p.y = p.y - (newCy - oldCenter.second).roundToInt()
            }
        }
        updateLayout()
        logButtonRects()
        mainHandler.post { logButtonRects() }
    }

    private fun contextDm(context: Context) = context.resources.displayMetrics

    private fun setPanelVisibleOnMain(show: Boolean) {
        val panel = panelView ?: return
        val r = rootView as? ViewGroup ?: return
        val slot = mascotColumnView ?: mascotContainerView ?: return
        val wasVisible = panel.visibility == View.VISIBLE
        if (wasVisible == show) return
        val ctx = panel.context
        val mv = mascotView
        val mascotScreenCenterX = if (mv != null) {
            val loc = IntArray(2)
            mv.getLocationOnScreen(loc)
            loc[0] + mv.width / 2f
        } else {
            val loc = IntArray(2)
            slot.getLocationOnScreen(loc)
            loc[0] + slot.width / 2f
        }
        panel.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        val panelW = if (panel.measuredWidth > 0) panel.measuredWidth else dp(ctx, 98f)
        val gapPx = dp(ctx, 2f)
        val halfSlot = dp(ctx, 38f)
        if (show) {
            val dm = ctx.resources.displayMetrics
            val leftX = (mascotScreenCenterX - halfSlot - panelW - gapPx).toInt()
            panelOnLeft = if (leftX >= dp(ctx, 8f)) {
                true
            } else {
                val rightEnd = (mascotScreenCenterX + halfSlot + gapPx + panelW).toInt()
                rightEnd <= dm.widthPixels - dp(ctx, 8f)
            }
        }
        withBallPosPreservedOnMain {
            panel.visibility = if (show) View.VISIBLE else View.GONE
            addOverlayChildrenInOrder(r, panel, slot)
        }
        mainHandler.postDelayed({ logButtonRects() }, 80)
    }

    private fun pauseControl() {
        synchronized(lock) {
            paused = true
        }
        applyUiStateOnMain()
        setPanelVisibleOnMain(false)
        mainHandler.removeCallbacks(idleHideRunnable)
        mainHandler.postDelayed({ logButtonRects() }, 120)
    }

    private fun resumeControl() {
        synchronized(lock) {
            paused = false
            lock.notifyAll()
        }
        lastActivityAt = System.currentTimeMillis()
        applyUiStateOnMain()
        setPanelVisibleOnMain(false)
        markToolEnd()
        mainHandler.postDelayed({ logButtonRects() }, 120)
    }

    private fun terminateControl() {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            terminateStamp = now
            paused = false
            phoneActiveUntil = 0L
            activeToolCount = 0
            lock.notifyAll()
        }
        lastActivityAt = now
        mainHandler.removeCallbacks(idleHideRunnable)
        val app = rootView?.context?.applicationContext ?: currentAppContext
        val keepPet = app?.let { isPetEnabled(it) } ?: petEnabledFlag
        petEnabledFlag = keepPet
        mainHandler.post {
            if (keepPet && app != null) {
                showOverlayOnMain(app)
                setPanelVisibleOnMain(false)
                applyUiStateOnMain()
                mascotView?.resetAfterTerminate()
                mascotView?.startAnims()
                logButtonRects()
            } else {
                hideOverlayOnMain()
            }
            Log.i(TAG, "PET_TERMINATE keepPet=$keepPet")
        }
        Thread { cancelAgentSessions() }.apply { isDaemon = true; start() }
    }

    private fun cancelAgentSessions() {
        val port = KimiServerManager.state.value.port
        if (port <= 0) return
        val candidates = LinkedHashSet<String>()
        activeSessionId?.takeIf { it.startsWith("session_") }?.let { candidates.add(it) }
        try {
            val conn = URL("http://127.0.0.1:$port/api/v1/sessions?page_size=12").openConnection() as HttpURLConnection
            conn.connectTimeout = 3000
            conn.readTimeout = 3000
            if (conn.responseCode == 200) {
                val body = conn.inputStream.bufferedReader().readText()
                val re = Regex("\"id\"\\s*:\\s*\"(session_[A-Za-z0-9_-]+)\"")
                re.findAll(body).forEach { candidates.add(it.groupValues[1]) }
            }
            conn.disconnect()
        } catch (e: Throwable) {
            Log.w(TAG, "list sessions for cancel failed: ${e.message}")
        }
        Log.i(TAG, "Cancelling candidate sessions: $candidates")
        for (id in candidates.take(6)) {
            try {
                val conn = URL("http://127.0.0.1:$port/api/v1/sessions/${id}:cancel").openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.connectTimeout = 3000
                conn.readTimeout = 4000
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write("{}".toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                Log.i(TAG, "cancel $id -> HTTP $code")
                conn.disconnect()
            } catch (e: Throwable) {
                Log.w(TAG, "cancel $id failed: ${e.message}")
            }
        }
    }
}
