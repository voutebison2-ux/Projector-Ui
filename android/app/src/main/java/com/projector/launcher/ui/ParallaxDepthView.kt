package com.projector.launcher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.util.AttributeSet
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.max

/**
 * Zero-allocation 60fps container supporting BOTH:
 * 1) iOS-style lock screen depth layering (child views such as the clock sit between
 *    the background wallpaper and the foreground subject cutout).
 * 2) 3D parallax shifting for wallpapers and movie posters.
 */
class ParallaxDepthView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private var backgroundBitmap: Bitmap? = null
    private var foregroundBitmap: Bitmap? = null

    private var targetNormX = 0f
    private var targetNormY = 0f
    private var currentNormX = 0f
    private var currentNormY = 0f

    var depthEffectEnabled: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidate()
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

    private val drawMatrix = Matrix()
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    init {
        setWillNotDraw(false)
    }

    fun setLayers(background: Bitmap?, foreground: Bitmap?) {
        if (backgroundBitmap === background && foregroundBitmap === foreground) return
        backgroundBitmap = background
        foregroundBitmap = foreground
        invalidate()
    }

    fun setParallaxInput(normX: Float, normY: Float) {
        val cx = normX.coerceIn(-1f, 1f)
        val cy = normY.coerceIn(-1f, 1f)
        if (cx == targetNormX && cy == targetNormY) return
        targetNormX = cx
        targetNormY = cy
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val bg = backgroundBitmap
        if (bg != null && !bg.isRecycled) {
            val dx: Float
            val dy: Float
            if (parallaxEnabled) {
                val signedDepth = (BG_DEPTH - 0.5f) * 2f
                dx = currentNormX * signedDepth * maxShiftPx
                dy = currentNormY * signedDepth * maxShiftPx
            } else {
                dx = 0f
                dy = 0f
            }
            drawCenterCropWithOffset(canvas, bg, dx, dy)
        }
        super.onDraw(canvas)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)

        val fg = foregroundBitmap
        if (depthEffectEnabled && fg != null && !fg.isRecycled) {
            val dx: Float
            val dy: Float
            if (parallaxEnabled) {
                val signedDepth = (FG_DEPTH - 0.5f) * 2f
                dx = currentNormX * signedDepth * maxShiftPx
                dy = currentNormY * signedDepth * maxShiftPx
            } else {
                dx = 0f
                dy = 0f
            }
            drawCenterCropWithOffset(canvas, fg, dx, dy)
        }

        if (parallaxEnabled && (abs(targetNormX - currentNormX) > EPSILON ||
                abs(targetNormY - currentNormY) > EPSILON)
        ) {
            currentNormX += (targetNormX - currentNormX) * 0.14f
            currentNormY += (targetNormY - currentNormY) * 0.14f
            postInvalidateOnAnimation()
        } else {
            currentNormX = targetNormX
            currentNormY = targetNormY
        }
    }

    private fun drawCenterCropWithOffset(canvas: Canvas, bitmap: Bitmap, dx: Float, dy: Float) {
        val viewW = width.toFloat()
        val viewH = height.toFloat()
        if (viewW <= 0f || viewH <= 0f) return

        val overscan = if (parallaxEnabled) maxShiftPx * 2.2f else 0f
        val scale = max((viewW + overscan) / bitmap.width, (viewH + overscan) / bitmap.height)
        val scaledW = bitmap.width * scale
        val scaledH = bitmap.height * scale

        drawMatrix.reset()
        drawMatrix.setScale(scale, scale)
        drawMatrix.postTranslate((viewW - scaledW) * 0.5f + dx, (viewH - scaledH) * 0.5f + dy)
        canvas.drawBitmap(bitmap, drawMatrix, bitmapPaint)
    }

    companion object {
        private const val BG_DEPTH = 0.2f
        private const val FG_DEPTH = 0.92f
        private const val EPSILON = 0.004f
    }
}
