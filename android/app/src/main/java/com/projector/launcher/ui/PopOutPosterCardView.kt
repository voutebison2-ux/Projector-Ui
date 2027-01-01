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
import kotlin.math.max

/**
 * Clean fluid poster card with zero depth/pop-out segmentation overhead:
 * keeps the crisp "opens in" kinetic scale, inner zoom, subtle 3D tilt sheen,
 * and luminous accent rim glow powered by [FluidSpring.HEAVY_MASS].
 */
class PopOutPosterCardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private var posterBitmap: Bitmap? = null

    private val openSpring = FluidSpring.heavyMass(0f)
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
    private val boundsRect = RectF()
    private val drawMatrix = Matrix()
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
        color = accentColor
    }

    init {
        setWillNotDraw(false)
    }

    fun setPoster(poster: Bitmap?) {
        posterBitmap = poster
        invalidate()
    }

    fun setFocusedPop(focused: Boolean) {
        val prev = openSpring.target
        openSpring.target = if (focused) 1f else 0f
        if (focused && prev == 0f) {
            openSpring.addImpulse(2.0f)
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
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrameMs > 0L) ((now - lastFrameMs) / 1000f).coerceIn(0.004f, 0.05f) else 0.016f
        lastFrameMs = now

        val pMoving = openSpring.step(dt)
        val xMoving = nxSpring.step(dt)
        val yMoving = nySpring.step(dt)

        val open = openSpring.value.coerceIn(0f, 1.3f)
        val nx = nxSpring.value
        val ny = nySpring.value
        val base = posterBitmap

        if (base != null && !base.isRecycled) {
            canvas.save()
            canvas.clipPath(clipPath)
            val dx = -nx * 4.5f * density * open
            val dy = -ny * 3.0f * density * open
            val zoom = 1.0f + 0.07f * open
            drawCenterCrop(canvas, base, dx, dy, zoom)

            if (open > 0.03f) {
                val sheenShift = nx * w * 0.42f
                sheenPaint.shader = LinearGradient(
                    -w * 0.4f + sheenShift, -h * 0.2f,
                    w * 0.9f + sheenShift, h * 0.7f,
                    intArrayOf(
                        Color.argb(0, 255, 255, 255),
                        Color.argb((open * 58).toInt().coerceIn(0, 86), 235, 246, 255),
                        Color.argb(0, 255, 255, 255)
                    ),
                    floatArrayOf(0.15f, 0.50f, 0.85f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, h, sheenPaint)
            }
            canvas.restore()
        }

        if (open > 0.04f) {
            rimPaint.alpha = (open * 235).toInt().coerceIn(0, 255)
            val inset = rimPaint.strokeWidth * 0.5f
            boundsRect.set(inset, inset, w - inset, h - inset)
            canvas.drawRoundRect(boundsRect, cornerRadius, cornerRadius, rimPaint)
        }

        super.onDraw(canvas)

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
