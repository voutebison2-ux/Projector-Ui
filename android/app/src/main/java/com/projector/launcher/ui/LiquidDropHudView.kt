package com.projector.launcher.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import android.view.animation.OvershootInterpolator
import kotlin.math.max
import kotlin.math.min

/**
 * Water-drop liquid HUD anchored to the top-center bezel.
 * Emerges like a viscous drop from the top edge, stretches a concave quadratic-Bezier neck,
 * detaches into a floating frosted-glass pill showing icon + animated bar + %,
 * holds for 1.8s (re-extending smoothly on repeat events), then glides back up and merges.
 * Remains `GONE` with zero animators or CPU usage when idle.
 */
class LiquidDropHudView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density

    var cleanMatteMode: Boolean = false
    var lightTheme: Boolean = false

    private var iconText = "🔊"
    private var labelText = "Volume"
    private var targetPercent = 50
    private var displayedPercent = 50f
    private var isMuted = false
    private var accentColor = Color.rgb(142, 225, 198)

    // 0f = hidden inside top bezel, 1f = fully detached floating pill
    private var phase = 0f
    private var phaseAnimator: ValueAnimator? = null
    private var valueAnimator: ValueAnimator? = null
    private val holdRunnable = Runnable { startRetract() }

    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
    }
    private val specularPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(65, 255, 255, 255)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 16f * density
        textAlign = Paint.Align.CENTER
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 12.5f * density
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.RIGHT
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(215, 226, 232, 240)
        textSize = 10f * density
        textAlign = Paint.Align.LEFT
    }

    private val neckPath = Path()
    private val pillRect = RectF()
    private val trackRect = RectF()
    private val fillRect = RectF()
    private val overshoot = OvershootInterpolator(1.05f)

    init {
        isClickable = false
        isFocusable = false
        visibility = GONE
    }

    fun showVolume(percent: Int, muted: Boolean, labelOverride: String? = null) {
        val clamped = percent.coerceIn(0, 100)
        isMuted = muted || clamped == 0
        iconText = if (isMuted) "🔇" else "🔊"
        labelText = labelOverride ?: if (isMuted) "Muted" else "Volume"
        accentColor = when {
            isMuted && lightTheme -> Color.rgb(220, 38, 38)
            isMuted -> Color.rgb(248, 113, 113)
            lightTheme -> Color.rgb(13, 148, 136)
            else -> Color.rgb(142, 225, 198)
        }
        trigger(clamped)
    }

    fun showBrightness(percent: Int, label: String = "Brightness") {
        val clamped = percent.coerceIn(0, 100)
        isMuted = false
        iconText = "☀"
        labelText = label
        accentColor = if (lightTheme) Color.rgb(217, 119, 6) else Color.rgb(253, 224, 71)
        trigger(clamped)
    }

    fun cancelAndHide() {
        removeCallbacks(holdRunnable)
        phaseAnimator?.cancel()
        phaseAnimator = null
        valueAnimator?.cancel()
        valueAnimator = null
        phase = 0f
        visibility = GONE
    }

    private fun trigger(newPercent: Int) {
        targetPercent = newPercent
        removeCallbacks(holdRunnable)

        if (visibility != VISIBLE) {
            displayedPercent = newPercent.toFloat()
            visibility = VISIBLE
            startEmerge()
        } else {
            animateDisplayedValue(newPercent.toFloat())
            if (phase < 0.99f) {
                startEmerge()
            } else {
                invalidate()
            }
        }
        postDelayed(holdRunnable, HOLD_MS)
    }

    private fun animateDisplayedValue(to: Float) {
        valueAnimator?.cancel()
        valueAnimator = ValueAnimator.ofFloat(displayedPercent, to).apply {
            duration = 160L
            addUpdateListener {
                displayedPercent = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun startEmerge() {
        phaseAnimator?.cancel()
        phaseAnimator = ValueAnimator.ofFloat(phase, 1f).apply {
            duration = (360L * (1f - phase)).toLong().coerceAtLeast(120L)
            interpolator = overshoot
            addUpdateListener {
                phase = (it.animatedValue as Float).coerceIn(0f, 1.12f)
                invalidate()
            }
            start()
        }
    }

    private fun startRetract() {
        phaseAnimator?.cancel()
        phaseAnimator = ValueAnimator.ofFloat(phase.coerceIn(0f, 1f), 0f).apply {
            duration = 340L
            addUpdateListener {
                val raw = it.animatedValue as Float
                // Smooth cubic ease-in back toward bezel
                phase = raw * raw
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (phase <= 0.01f) {
                        visibility = GONE
                    }
                }
            })
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (visibility != VISIBLE || width <= 0 || phase <= 0.005f) return

        val p = phase.coerceIn(0f, 1.12f)
        val clamped = p.coerceIn(0f, 1f)
        val cx = width * 0.5f

        val targetW = 240f * density
        val targetH = 46f * density
        val targetTop = 24f * density

        // Droplet expands horizontally as it detaches from the top edge
        val pillW = (44f * density) + (targetW - 44f * density) * smoothStep(0.18f, 0.92f, clamped)
        val pillH = (18f * density) + (targetH - 18f * density) * smoothStep(0.08f, 0.85f, clamped)
        val pillTop = -pillH * (1f - smoothStep(0f, 0.55f, p)) + targetTop * smoothStep(0.28f, 1f, p)
        val pillBottom = pillTop + pillH
        val pillLeft = cx - pillW * 0.5f
        val pillRight = cx + pillW * 0.5f
        val corner = pillH * 0.5f

        pillRect.set(pillLeft, pillTop, pillRight, pillBottom)

        // Liquid neck visible while emerging / retracting before snap-off (~0.56)
        val neckStrength = if (clamped < 0.58f) {
            1f - (clamped / 0.58f)
        } else {
            0f
        }
        val showNeck = neckStrength > 0.04f && pillTop > -pillH * 0.6f

        if (cleanMatteMode) {
            val matteAlpha = (255 * clamped).toInt().coerceIn(0, 255)
            bodyPaint.shader = null
            bodyPaint.color = if (lightTheme) {
                Color.argb(matteAlpha, 255, 255, 255)
            } else {
                Color.argb(matteAlpha, 24, 30, 40)
            }
        } else if (lightTheme) {
            val bgTopAlpha = (232 * clamped).toInt().coerceIn(0, 240)
            val bgBotAlpha = (244 * clamped).toInt().coerceIn(0, 250)
            bodyPaint.shader = LinearGradient(
                0f, max(0f, pillTop), 0f, max(1f, pillBottom),
                Color.argb(bgTopAlpha, 255, 255, 255),
                Color.argb(bgBotAlpha, 236, 242, 250),
                Shader.TileMode.CLAMP
            )
        } else {
            val bgTopAlpha = (205 * clamped).toInt().coerceIn(0, 215)
            val bgBotAlpha = (232 * clamped).toInt().coerceIn(0, 238)
            bodyPaint.shader = LinearGradient(
                0f, max(0f, pillTop), 0f, max(1f, pillBottom),
                Color.argb(bgTopAlpha, 26, 36, 54),
                Color.argb(bgBotAlpha, 12, 18, 30),
                Shader.TileMode.CLAMP
            )
        }

        if (showNeck) {
            val topHalfW = (52f * density) * (0.45f + 0.55f * neckStrength)
            val waistHalfW = (10f * density) + (pillW * 0.22f) * neckStrength
            val attachY = pillTop + pillH * 0.22f
            val midY = attachY * 0.52f

            neckPath.reset()
            neckPath.moveTo(cx - topHalfW, 0f)
            neckPath.lineTo(cx + topHalfW, 0f)
            neckPath.quadTo(cx + waistHalfW, midY, cx + min(pillW * 0.36f, topHalfW * 0.9f), attachY)
            neckPath.lineTo(cx - min(pillW * 0.36f, topHalfW * 0.9f), attachY)
            neckPath.quadTo(cx - waistHalfW, midY, cx - topHalfW, 0f)
            neckPath.close()
            canvas.drawPath(neckPath, bodyPaint)
        }

        // Translucent floating glass pill (or solid matte RecsUi pill in Clean Matte mode)
        canvas.drawRoundRect(pillRect, corner, corner, bodyPaint)

        if (!cleanMatteMode) {
            // Subtle chromatic glass specular highlight along the top bevel
            specularPaint.shader = LinearGradient(
                pillLeft, pillTop, pillRight, pillTop + pillH * 0.5f,
                intArrayOf(
                    Color.argb((70 * clamped).toInt(), 180, 225, 255),
                    Color.argb((36 * clamped).toInt(), 255, 255, 255),
                    Color.argb((58 * clamped).toInt(), 200, 190, 255)
                ),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(
                pillLeft + 1.5f * density,
                pillTop + 1.5f * density,
                pillRight - 1.5f * density,
                pillTop + pillH * 0.45f,
                corner * 0.85f,
                corner * 0.85f,
                specularPaint
            )
        }

        // Outer glass / matte rim
        rimPaint.strokeWidth = if (cleanMatteMode) 1.2f * density else 1.4f * density
        rimPaint.color = when {
            lightTheme -> Color.argb((220 * clamped).toInt(), 203, 213, 225)
            cleanMatteMode -> Color.argb((255 * clamped).toInt(), 46, 58, 72)
            else -> Color.argb((115 * clamped).toInt(), 255, 255, 255)
        }
        canvas.drawRoundRect(pillRect, corner, corner, rimPaint)

        // Fade inner controls in once the pill starts detaching cleanly
        val contentAlpha = smoothStep(0.38f, 0.88f, clamped)
        if (contentAlpha <= 0.02f) return
        val a = (255 * contentAlpha).toInt().coerceIn(0, 255)

        val cy = pillRect.centerY()
        iconPaint.color = if (lightTheme) Color.rgb(15, 23, 42) else Color.WHITE
        iconPaint.alpha = a
        val iconBaseline = cy - (iconPaint.descent() + iconPaint.ascent()) * 0.5f
        canvas.drawText(iconText, pillLeft + 26f * density, iconBaseline, iconPaint)

        val barLeft = pillLeft + 46f * density
        val barRight = pillRight - 46f * density
        val barW = max(20f * density, barRight - barLeft)

        labelPaint.color = if (lightTheme) Color.rgb(71, 85, 105) else Color.argb(215, 226, 232, 240)
        labelPaint.alpha = (225 * contentAlpha).toInt()
        canvas.drawText(labelText, barLeft, cy - 5f * density, labelPaint)

        val trackH = 6f * density
        val trackTop = cy + 3f * density
        trackRect.set(barLeft, trackTop, barLeft + barW, trackTop + trackH)
        trackPaint.color = if (lightTheme) Color.rgb(203, 213, 225) else Color.WHITE
        trackPaint.alpha = if (lightTheme) (210 * contentAlpha).toInt() else (80 * contentAlpha).toInt()
        canvas.drawRoundRect(trackRect, trackH * 0.5f, trackH * 0.5f, trackPaint)

        val pct = (displayedPercent / 100f).coerceIn(0f, 1f)
        if (pct > 0.005f) {
            fillRect.set(barLeft, trackTop, barLeft + barW * pct, trackTop + trackH)
            fillPaint.color = Color.argb(a, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
            canvas.drawRoundRect(fillRect, trackH * 0.5f, trackH * 0.5f, fillPaint)
        }

        valuePaint.color = if (lightTheme) Color.rgb(15, 23, 42) else Color.WHITE
        valuePaint.alpha = a
        val valText = "${displayedPercent.toInt().coerceIn(0, 100)}%"
        val valBaseline = cy - (valuePaint.descent() + valuePaint.ascent()) * 0.5f
        canvas.drawText(valText, pillRight - 14f * density, valBaseline, valuePaint)
    }

    override fun onDetachedFromWindow() {
        cancelAndHide()
        super.onDetachedFromWindow()
    }

    private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    companion object {
        private const val HOLD_MS = 1_800L
    }
}
