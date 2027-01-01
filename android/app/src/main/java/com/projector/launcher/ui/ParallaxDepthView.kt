package com.projector.launcher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.os.SystemClock
import android.util.AttributeSet
import android.widget.FrameLayout
import com.projector.launcher.core.anim.FluidSpring
import kotlin.math.max

/**
 * Water-smooth depth-layered container driven by [FluidSpring.WATER]:
 * - Smoothly cross-fades the foreground cutout whenever `depthEffectEnabled` toggles
 *   (`Behind <-> Front/Stretch`) or a new wallpaper matte finishes computing.
 * - Zero-allocation parallax rendering with physical mass & fluid inertia.
 */
class ParallaxDepthView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private var backgroundBitmap: Bitmap? = null
    private var foregroundBitmap: Bitmap? = null

    private val nxSpring = FluidSpring.water(0f)
    private val nySpring = FluidSpring.water(0f)
    private val cutoutAlphaSpring = FluidSpring.water(1f)
    private var lastFrameMs = 0L

    var depthEffectEnabled: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                cutoutAlphaSpring.target = if (value) 1f else 0f
                lastFrameMs = SystemClock.uptimeMillis()
                postInvalidateOnAnimation()
            }
        }

    var parallaxEnabled: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var maxShiftPx: Float = 28f
    var baseOverscanScale: Float = 1.0f
        set(value) {
            val clamped = value.coerceIn(1.0f, 1.35f)
            if (field != clamped) {
                field = clamped
                invalidate()
            }
        }

    private val drawMatrix = Matrix()
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    init {
        setWillNotDraw(false)
    }

    fun setLayers(background: Bitmap?, foreground: Bitmap?) {
        val bgChanged = backgroundBitmap !== background
        val fgChanged = foregroundBitmap !== foreground
        backgroundBitmap = background
        if (bgChanged && foreground == null) {
            foregroundBitmap = null
        } else if (fgChanged) {
            val hadNone = foregroundBitmap == null && foreground != null
            foregroundBitmap = foreground
            if (hadNone && depthEffectEnabled) {
                cutoutAlphaSpring.snapTo(0f)
                cutoutAlphaSpring.target = 1f
            }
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

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrameMs > 0L) ((now - lastFrameMs) / 1000f).coerceIn(0.004f, 0.05f) else 0.016f
        lastFrameMs = now

        val xMoving = nxSpring.step(dt)
        val yMoving = nySpring.step(dt)
        val aMoving = cutoutAlphaSpring.step(dt)

        val bg = backgroundBitmap
        if (bg != null && !bg.isRecycled) {
            val dx: Float
            val dy: Float
            if (parallaxEnabled) {
                val signedDepth = (BG_DEPTH - 0.5f) * 2f
                dx = nxSpring.value * signedDepth * maxShiftPx
                dy = nySpring.value * signedDepth * maxShiftPx
            } else {
                dx = 0f
                dy = 0f
            }
            drawCenterCropWithOffset(canvas, bg, dx, dy, 255)
        }
        super.onDraw(canvas)

        if (xMoving || yMoving || aMoving) {
            postInvalidateOnAnimation()
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)

        val fg = foregroundBitmap
        val alphaFloat = cutoutAlphaSpring.value.coerceIn(0f, 1f)
        if (fg != null && !fg.isRecycled && alphaFloat > 0.01f) {
            val dx: Float
            val dy: Float
            if (parallaxEnabled) {
                val signedDepth = (FG_DEPTH - 0.5f) * 2f
                dx = nxSpring.value * signedDepth * maxShiftPx
                dy = nySpring.value * signedDepth * maxShiftPx
            } else {
                dx = 0f
                dy = 0f
            }
            drawCenterCropWithOffset(canvas, fg, dx, dy, (alphaFloat * 255f).toInt().coerceIn(0, 255))
        }
    }

    private fun drawCenterCropWithOffset(canvas: Canvas, bitmap: Bitmap, dx: Float, dy: Float, alpha: Int) {
        val viewW = width.toFloat()
        val viewH = height.toFloat()
        if (viewW <= 0f || viewH <= 0f) return

        val overscan = if (parallaxEnabled) maxShiftPx * 2.2f else 0f
        val scale = max((viewW + overscan) / bitmap.width, (viewH + overscan) / bitmap.height) * baseOverscanScale
        val scaledW = bitmap.width * scale
        val scaledH = bitmap.height * scale

        drawMatrix.reset()
        drawMatrix.setScale(scale, scale)
        drawMatrix.postTranslate((viewW - scaledW) * 0.5f + dx, (viewH - scaledH) * 0.5f + dy)
        bitmapPaint.alpha = alpha
        canvas.drawBitmap(bitmap, drawMatrix, bitmapPaint)
        bitmapPaint.alpha = 255
    }

    companion object {
        private const val BG_DEPTH = 0.2f
        private const val FG_DEPTH = 0.92f
    }
}
