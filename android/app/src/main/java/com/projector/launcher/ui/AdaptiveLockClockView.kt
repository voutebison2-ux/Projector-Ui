package com.projector.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import com.projector.launcher.core.anim.FluidSpring
import com.projector.launcher.core.depth.DepthClockContour
import com.projector.launcher.core.depth.DepthMap
import com.projector.launcher.core.lock.ClockAnchor
import com.projector.launcher.core.lock.ClockColorPreset
import com.projector.launcher.core.lock.ClockDepthMode
import com.projector.launcher.core.lock.ClockFont
import com.projector.launcher.core.lock.ClockLayout
import com.projector.launcher.core.lock.LockClockStyle

/**
 * Renders the customizable One UI + Apple hybrid Lock Screen clock:
 * - Supports Horizontal (`21:50`) and Stacked (`21` over `50`) layouts
 * - Supports Anchor presets + free X/Y offset + scale
 * - Supports 4 fonts (`Bold`, `Serif`, `Thin`, `Mono`) & 6 colors (including `Adaptive` & `Liquid Glass`)
 * - In [ClockDepthMode.STRETCH], scans the live [DepthMap] downward under each digit and stretches
 *   each digit organically until it touches the foreground subject contour (Samsung One UI style!).
 */
class AdaptiveLockClockView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var timeText: String = "21:50"
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var dateText: String = ""
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var clockStyle: LockClockStyle = LockClockStyle()
        set(value) {
            if (field != value) {
                field = value
                applyFontAndColor()
                invalidate()
            }
        }

    var depthMap: DepthMap? = null
        set(value) {
            field = value
            invalidate()
        }

    var depthThreshold: Float = 0.36f
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var adaptiveAccentColor: Int = Color.WHITE
        set(value) {
            if (field != value) {
                field = value
                if (clockStyle.colorPreset == ClockColorPreset.ADAPTIVE) {
                    applyFontAndColor()
                    invalidate()
                }
            }
        }

    private val density = resources.displayMetrics.density
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        setShadowLayer(16f, 0f, 5f, Color.argb(115, 0, 0, 0))
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
        strokeJoin = Paint.Join.ROUND
        color = Color.argb(235, 255, 255, 255)
    }
    private val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(235, 255, 255, 255)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setShadowLayer(10f, 0f, 3f, Color.argb(115, 0, 0, 0))
    }
    private val bounds = Rect()
    private val charStr = CharArray(1)
    private val charStretchSprings = Array(8) { FluidSpring.water(1.0f) }
    private var lastFrameMs = 0L
    private var animRunning = false

    init {
        applyFontAndColor()
    }

    private fun applyFontAndColor() {
        val tf = when (clockStyle.font) {
            ClockFont.BOLD -> Typeface.create("sans-serif", Typeface.BOLD)
            ClockFont.SERIF -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
            ClockFont.THIN -> Typeface.create("sans-serif-light", Typeface.NORMAL)
            ClockFont.MONO -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        textPaint.typeface = tf
        strokePaint.typeface = tf

        when (clockStyle.colorPreset) {
            ClockColorPreset.ADAPTIVE -> textPaint.color = adaptiveAccentColor
            ClockColorPreset.WHITE -> textPaint.color = Color.WHITE
            ClockColorPreset.LIQUID_GLASS -> textPaint.color = Color.argb(118, 255, 255, 255)
            ClockColorPreset.WARM_GOLD -> textPaint.color = Color.rgb(255, 214, 140)
            ClockColorPreset.ICE_BLUE -> textPaint.color = Color.rgb(176, 224, 255)
            ClockColorPreset.OBSIDIAN -> textPaint.color = Color.rgb(22, 26, 36)
        }

        if (clockStyle.colorPreset == ClockColorPreset.OBSIDIAN) {
            textPaint.setShadowLayer(14f, 0f, 4f, Color.argb(90, 255, 255, 255))
        } else {
            textPaint.setShadowLayer(18f, 0f, 6f, Color.argb(115, 0, 0, 0))
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val viewW = width.toFloat()
        val viewH = height.toFloat()
        if (viewW <= 0f || viewH <= 0f) return

        val baseSize = viewH * (if (clockStyle.layout == ClockLayout.STACKED) 0.21f else 0.24f)
        val textSize = baseSize * clockStyle.scale
        textPaint.textSize = textSize
        strokePaint.textSize = textSize
        datePaint.textSize = (viewH * 0.036f * clockStyle.scale).coerceIn(14f * density, 38f * density)

        val anchorX = when (clockStyle.anchor) {
            ClockAnchor.TOP_LEFT -> viewW * 0.24f
            ClockAnchor.TOP_RIGHT -> viewW * 0.76f
            ClockAnchor.TOP_CENTER, ClockAnchor.CENTER -> viewW * 0.50f
        }
        val anchorTopY = when (clockStyle.anchor) {
            ClockAnchor.CENTER -> viewH * 0.24f
            else -> viewH * 0.12f
        }

        val cx = (anchorX + clockStyle.offsetXNorm * viewW).coerceIn(viewW * 0.14f, viewW * 0.86f)
        val minTopForDate = if (clockStyle.showDate && dateText.isNotBlank()) datePaint.textSize + 18f * density else 12f * density
        val maxTop = (viewH * 0.62f).coerceAtLeast(minTopForDate)
        val topY = (anchorTopY + clockStyle.offsetYNorm * viewH).coerceIn(minTopForDate, maxTop)

        if (clockStyle.showDate && dateText.isNotBlank()) {
            datePaint.color = if (clockStyle.colorPreset == ClockColorPreset.OBSIDIAN) {
                Color.argb(230, 22, 26, 36)
            } else {
                Color.argb(230, 255, 255, 255)
            }
            canvas.drawText(dateText, cx, topY - (10f * density), datePaint)
        }

        if (clockStyle.layout == ClockLayout.STACKED) {
            val parts = timeText.split(":")
            val line1 = parts.getOrNull(0) ?: timeText
            val line2 = parts.getOrNull(1) ?: ""
            drawLine(canvas, line1, cx, topY, allowStretch = false)
            if (line2.isNotEmpty()) {
                val stepY = textSize * 0.88f
                drawLine(
                    canvas,
                    line2,
                    cx,
                    topY + stepY,
                    allowStretch = clockStyle.depthMode == ClockDepthMode.STRETCH
                )
            }
        } else {
            drawLine(
                canvas,
                timeText,
                cx,
                topY,
                allowStretch = clockStyle.depthMode == ClockDepthMode.STRETCH
            )
        }
    }

    private fun drawLine(
        canvas: Canvas,
        line: String,
        centerX: Float,
        topY: Float,
        allowStretch: Boolean
    ) {
        if (line.isEmpty()) return
        val fm = textPaint.fontMetrics
        val glyphHeight = (fm.descent - fm.ascent).coerceAtLeast(textPaint.textSize * 0.72f)
        val totalWidth = textPaint.measureText(line)
        val viewW = width.toFloat()
        val viewH = height.toFloat()
        val isGlass = clockStyle.colorPreset == ClockColorPreset.LIQUID_GLASS
        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrameMs > 0L) ((now - lastFrameMs) / 1000f).coerceIn(0.004f, 0.05f) else 0.016f
        lastFrameMs = now
        var anyMoving = false

        val startX = (centerX - totalWidth * 0.5f).coerceIn(
            12f * density,
            (viewW - totalWidth - 12f * density).coerceAtLeast(12f * density)
        )
        val topV = (topY / viewH).coerceIn(0f, 0.85f)
        val baseHeightV = (glyphHeight / viewH).coerceIn(0.05f, 0.5f)
        val maxAllowedStretch = ((viewH * 0.86f - topY) / glyphHeight).coerceIn(1.0f, 2.5f)
        val baselineLocal = topY - fm.ascent

        var cursorX = startX
        for (i in line.indices) {
            val ch = line[i]
            charStr[0] = ch
            val charW = textPaint.measureText(charStr, 0, 1)
            val spring = charStretchSprings[i.coerceAtMost(charStretchSprings.lastIndex)]

            spring.target = if (!allowStretch || ch == ':') {
                1.0f
            } else {
                val uLeft = (cursorX / viewW).coerceIn(0f, 1f)
                val uRight = ((cursorX + charW) / viewW).coerceIn(uLeft, 1f)
                DepthClockContour.computeStretchFactor(
                    depthMap = depthMap,
                    uLeft = uLeft,
                    uRight = uRight,
                    topV = topV,
                    baseHeightV = baseHeightV,
                    threshold = depthThreshold,
                    maxStretch = maxAllowedStretch
                )
            }

            if (spring.step(dt)) anyMoving = true
            val stretchY = spring.value.coerceIn(0.92f, 2.6f)

            canvas.save()
            canvas.scale(1f, stretchY, cursorX + charW * 0.5f, topY)
            canvas.drawText(charStr, 0, 1, cursorX, baselineLocal, textPaint)
            if (isGlass) {
                canvas.drawText(charStr, 0, 1, cursorX, baselineLocal, strokePaint)
            }
            canvas.restore()

            cursorX += charW
        }

        if (anyMoving) {
            animRunning = true
            postInvalidateOnAnimation()
        } else {
            animRunning = false
        }
    }
}
