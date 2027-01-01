package com.projector.launcher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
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
import kotlin.math.max

/**
 * Customizable One UI + Apple hybrid Lock Screen clock with **real refracting Liquid Glass**:
 * - In [ClockColorPreset.LIQUID_GLASS], clips each stretched glyph path to sample a magnified
 *   (1.14x) slice of the live wallpaper/animated frame behind it, adds subtle RGB chromatic
 *   dispersion fringing, a vertical luminous glass sheen, and a dual-tone specular bevel stroke.
 * - Sits cleanly BETWEEN the background wallpaper and the foreground depth cutout / animated
 *   foreground objects when [ClockDepthMode.BEHIND] is enabled.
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

    var backdropBitmap: Bitmap? = null
        set(value) {
            field = value
            if (clockStyle.colorPreset == ClockColorPreset.LIQUID_GLASS) {
                invalidate()
            }
        }

    var glassRefractionScale: Float = 1.16f
    var glassDispersionPx: Float = 2.6f * resources.displayMetrics.density

    private val density = resources.displayMetrics.density
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        setShadowLayer(18f, 0f, 6f, Color.argb(120, 0, 0, 0))
    }
    private val shadowPathPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(54, 0, 0, 0)
        setShadowLayer(22f, 0f, 8f, Color.argb(135, 0, 0, 0))
    }
    private val bevelStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.6f * density
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val innerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * density
        color = Color.argb(150, 255, 255, 255)
    }
    private val glassFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val redFringePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        alpha = 68
        colorFilter = ColorMatrixColorFilter(
            ColorMatrix(
                floatArrayOf(
                    1.15f, 0f, 0f, 0f, 20f,
                    0f, 0.25f, 0f, 0f, 0f,
                    0f, 0f, 0.25f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
    }
    private val cyanFringePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        alpha = 68
        colorFilter = ColorMatrixColorFilter(
            ColorMatrix(
                floatArrayOf(
                    0.2f, 0f, 0f, 0f, 0f,
                    0f, 0.95f, 0f, 0f, 12f,
                    0f, 0f, 1.2f, 0f, 24f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
    }
    private val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(235, 255, 255, 255)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setShadowLayer(12f, 0f, 4f, Color.argb(135, 0, 0, 0))
    }

    private val glyphPath = Path()
    private val glyphBounds = RectF()
    private val drawMatrix = Matrix()
    private val charStr = CharArray(1)
    private val charStretchSprings = Array(8) { FluidSpring.water(1.0f) }
    private var lastFrameMs = 0L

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

        when (clockStyle.colorPreset) {
            ClockColorPreset.ADAPTIVE -> textPaint.color = adaptiveAccentColor
            ClockColorPreset.WHITE -> textPaint.color = Color.WHITE
            ClockColorPreset.LIQUID_GLASS -> textPaint.color = Color.argb(190, 255, 255, 255)
            ClockColorPreset.WARM_GOLD -> textPaint.color = Color.rgb(255, 214, 140)
            ClockColorPreset.ICE_BLUE -> textPaint.color = Color.rgb(176, 224, 255)
            ClockColorPreset.OBSIDIAN -> textPaint.color = Color.rgb(22, 26, 36)
        }

        if (clockStyle.colorPreset == ClockColorPreset.OBSIDIAN) {
            textPaint.setShadowLayer(14f, 0f, 4f, Color.argb(90, 255, 255, 255))
        } else {
            textPaint.setShadowLayer(18f, 0f, 6f, Color.argb(120, 0, 0, 0))
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val viewW = width.toFloat()
        val viewH = height.toFloat()
        if (viewW <= 0f || viewH <= 0f) return

        val baseSize = viewH * (if (clockStyle.layout == ClockLayout.STACKED) 0.22f else 0.25f)
        val textSize = baseSize * clockStyle.scale
        textPaint.textSize = textSize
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
                Color.argb(235, 255, 255, 255)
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
            if (isGlass) {
                drawLiquidGlassGlyph(canvas, cursorX, baselineLocal, charW, glyphHeight, viewW, viewH)
            } else {
                canvas.drawText(charStr, 0, 1, cursorX, baselineLocal, textPaint)
            }
            canvas.restore()

            cursorX += charW
        }

        if (anyMoving) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawLiquidGlassGlyph(
        canvas: Canvas,
        cursorX: Float,
        baselineY: Float,
        charW: Float,
        glyphH: Float,
        viewW: Float,
        viewH: Float
    ) {
        textPaint.getTextPath(charStr, 0, 1, cursorX, baselineY, glyphPath)
        glyphPath.computeBounds(glyphBounds, true)
        if (glyphBounds.isEmpty) return

        // Soft drop shadow behind glass glyph for contrast.
        canvas.drawPath(glyphPath, shadowPathPaint)

        // Clip inside exact glyph outline for real backdrop refraction + dispersion + caustic sheen.
        canvas.save()
        canvas.clipPath(glyphPath)

        val bg = backdropBitmap
        if (bg != null && !bg.isRecycled) {
            val baseScale = max(viewW / bg.width, viewH / bg.height)
            val lensScale = baseScale * glassRefractionScale
            val cx = glyphBounds.centerX()
            val cy = glyphBounds.centerY()
            val disp = glassDispersionPx

            // Center refracted sample (magnified inside the glass glyph).
            drawRefractedBackdrop(canvas, bg, lensScale, viewW, viewH, cx, cy, 0f, bitmapPaint)
            // Subtle spectral RGB dispersion fringes at opposite edges.
            drawRefractedBackdrop(canvas, bg, lensScale * 1.015f, viewW, viewH, cx, cy, -disp, redFringePaint)
            drawRefractedBackdrop(canvas, bg, lensScale * 1.015f, viewW, viewH, cx, cy, disp, cyanFringePaint)
        }

        // Translucent frosted glass vertical caustic gradient.
        glassFillPaint.shader = LinearGradient(
            glyphBounds.left, glyphBounds.top,
            glyphBounds.right, glyphBounds.bottom,
            intArrayOf(
                Color.argb(122, 255, 255, 255),
                Color.argb(38, 224, 240, 255),
                Color.argb(26, 200, 228, 255),
                Color.argb(92, 212, 236, 255)
            ),
            floatArrayOf(0f, 0.34f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(glyphBounds, glassFillPaint)

        // Crisp inner specular hairline.
        canvas.drawPath(glyphPath, innerRimPaint)
        canvas.restore()

        // Dual-tone outer specular bevel stroke (ice-white top-left -> transparent -> pearl bottom-right).
        bevelStrokePaint.shader = LinearGradient(
            glyphBounds.left, glyphBounds.top,
            glyphBounds.right, glyphBounds.bottom,
            intArrayOf(
                Color.argb(245, 255, 255, 255),
                Color.argb(95, 195, 230, 255),
                Color.argb(60, 255, 255, 255),
                Color.argb(225, 214, 238, 255)
            ),
            floatArrayOf(0f, 0.35f, 0.65f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(glyphPath, bevelStrokePaint)
    }

    private fun drawRefractedBackdrop(
        canvas: Canvas,
        bg: Bitmap,
        scale: Float,
        viewW: Float,
        viewH: Float,
        pivotX: Float,
        pivotY: Float,
        shiftX: Float,
        paint: Paint
    ) {
        val scaledW = bg.width * scale
        val scaledH = bg.height * scale
        val tx = (viewW - scaledW) * 0.5f + shiftX
        val ty = (viewH - scaledH) * 0.5f
        val extraPivotShiftX = (pivotX - viewW * 0.5f) * -0.06f
        val extraPivotShiftY = (pivotY - viewH * 0.5f) * -0.06f

        drawMatrix.reset()
        drawMatrix.setScale(scale, scale)
        drawMatrix.postTranslate(tx + extraPivotShiftX, ty + extraPivotShiftY)
        canvas.drawBitmap(bg, drawMatrix, paint)
    }
}
