package com.projector.launcher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.widget.FrameLayout
import com.projector.launcher.core.anim.FluidSpring
import com.projector.launcher.core.depth.PosterPopOutAnalysis
import kotlin.math.max

/**
 * Fluid 3D poster card powered by [FluidSpring.HEAVY_MASS]:
 * - If [PosterPopOutAnalysis] detected people with clean headroom, each person pops out on their
 *   OWN SEPARATED depth layer (different lift height & parallax speed!), strictly clipped on the
 *   left, right, and bottom so NO ragged side overhangs or double-vision artifacts ever appear!
 * - For tight close-ups (e.g. Breaking Bad) or non-person posters, uses sleek 3D physical card
 *   tilt, inner depth zoom, flowing Liquid Glass specular sheen, and luminous rim accent.
 */
class PopOutPosterCardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private var posterBitmap: Bitmap? = null
    private var analysis: PosterPopOutAnalysis? = null

    private val popSpring = FluidSpring.heavyMass(0f)
    private val nxSpring = FluidSpring.water(0f)
    private val nySpring = FluidSpring.water(0f)
    private var lastFrameMs = 0L

    var accentColor: Int = Color.rgb(124, 196, 250)
        set(value) {
            field = value
            rimPaint.color = value
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private val cornerRadius = 14f * density
    private val clipPath = Path()
    private val topOpenClipPath = Path()
    private val boundsRect = RectF()
    private val drawMatrix = Matrix()
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f * density
        color = accentColor
    }

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
    }

    fun setPoster(poster: Bitmap?, popOut: PosterPopOutAnalysis? = null) {
        posterBitmap = poster
        analysis = popOut
        invalidate()
    }

    fun setFocusedPop(focused: Boolean) {
        val prev = popSpring.target
        popSpring.target = if (focused) 1f else 0f
        if (focused && prev == 0f) {
            popSpring.addImpulse(2.1f) // physical kinetic lift
        }
        if (!focused) {
            nxSpring.target = 0f
            nySpring.target = 0f
        }
        lastFrameMs = SystemClock.uptimeMillis()
        postInvalidateOnAnimation()
    }

    fun setParallaxInput(normX: Float, normY: Float) {
        nxSpring.target = normX.coerceIn(-1f, 1f)
        nySpring.target = normY.coerceIn(-1f, 1f)
        lastFrameMs = SystemClock.uptimeMillis()
        postInvalidateOnAnimation()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        boundsRect.set(0f, 0f, w.toFloat(), h.toFloat())
        clipPath.reset()
        clipPath.addRoundRect(boundsRect, cornerRadius, cornerRadius, Path.Direction.CW)

        // Clips strictly left/right/bottom inside card frame while allowing ONLY top headroom breakout!
        topOpenClipPath.reset()
        topOpenClipPath.addRect(0f, -h * 0.35f, w.toFloat(), h.toFloat(), Path.Direction.CW)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrameMs > 0L) ((now - lastFrameMs) / 1000f).coerceIn(0.004f, 0.05f) else 0.016f
        lastFrameMs = now

        val pMoving = popSpring.step(dt)
        val xMoving = nxSpring.step(dt)
        val yMoving = nySpring.step(dt)

        val pop = popSpring.value.coerceIn(0f, 1.35f)
        val nx = nxSpring.value
        val ny = nySpring.value
        val a = analysis
        val hasSeparatedPeople = a != null && a.canBreakTopEdge && a.personCutouts.isNotEmpty()

        // 1. Rounded clipped base poster (slightly dimmed when separated people lift forward).
        val base = if (hasSeparatedPeople && pop > 0.1f && a?.darkenedBase != null && !a.darkenedBase.isRecycled) {
            a.darkenedBase
        } else {
            posterBitmap
        }

        if (base != null && !base.isRecycled) {
            canvas.save()
            canvas.clipPath(clipPath)
            val dx = -nx * 5f * density * pop
            val dy = -ny * 3.5f * density * pop
            val zoom = if (hasSeparatedPeople) 1.0f + 0.03f * pop else 1.0f + 0.07f * pop
            drawCenterCrop(canvas, base, dx, dy, zoom)

            // 2. Flowing Liquid Glass specular sheen sweeping across the poster with 3D tilt angle.
            if (pop > 0.03f) {
                val sheenShift = nx * w * 0.45f
                sheenPaint.shader = LinearGradient(
                    -w * 0.4f + sheenShift, -h * 0.2f,
                    w * 0.9f + sheenShift, h * 0.7f,
                    intArrayOf(
                        Color.argb(0, 255, 255, 255),
                        Color.argb((pop * 54).toInt().coerceIn(0, 80), 235, 246, 255),
                        Color.argb(0, 255, 255, 255)
                    ),
                    floatArrayOf(0.15f, 0.50f, 0.85f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, h, sheenPaint)
            }
            canvas.restore()
        }

        // 3. Crisp accent rim border.
        if (pop > 0.04f) {
            rimPaint.alpha = (pop * 230).toInt().coerceIn(0, 255)
            val inset = rimPaint.strokeWidth * 0.5f
            boundsRect.set(inset, inset, w - inset, h - inset)
            canvas.drawRoundRect(boundsRect, cornerRadius, cornerRadius, rimPaint)
        }

        super.onDraw(canvas)

        // 4. Separated multi-person layers: each person floats on their OWN depth plane!
        //    Strictly clipped on LEFT, RIGHT, and BOTTOM — ZERO side overhangs or double-vision.
        if (hasSeparatedPeople && a != null && pop > 0.02f) {
            canvas.save()
            canvas.clipPath(topOpenClipPath)
            for (i in a.personCutouts.indices) {
                val cutout = a.personCutouts[i]
                if (cutout.isRecycled) continue
                val layerDepth = a.cutoutDepths.getOrElse(i) { 1f }
                val liftY = -(10f + 8f * layerDepth) * density * pop + ny * (3f + 3f * layerDepth) * density * pop
                val shiftX = nx * (4f + 5f * layerDepth) * density * pop
                val scale = 1.0f + (0.04f + 0.06f * layerDepth) * pop
                bitmapPaint.alpha = (pop * 255).toInt().coerceIn(0, 255)
                drawCenterCrop(canvas, cutout, shiftX, liftY, scale)
            }
            bitmapPaint.alpha = 255
            canvas.restore()
        }

        if (pMoving || xMoving || yMoving) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawCenterCrop(canvas: Canvas, bitmap: Bitmap, dx: Float, dy: Float, extraScale: Float) {
        val viewW = width.toFloat()
        val viewH = height.toFloat()
        val baseScale = max(viewW / bitmap.width, viewH / bitmap.height)
        val scale = baseScale * extraScale
        val scaledW = bitmap.width * scale
        val scaledH = bitmap.height * scale

        drawMatrix.reset()
        drawMatrix.setScale(scale, scale)
        drawMatrix.postTranslate((viewW - scaledW) * 0.5f + dx, (viewH - scaledH) * 0.5f + dy)
        canvas.drawBitmap(bitmap, drawMatrix, bitmapPaint)
    }
}
