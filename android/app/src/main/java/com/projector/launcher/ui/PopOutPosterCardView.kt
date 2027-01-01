package com.projector.launcher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.max

/**
 * 3D pop-out series poster card:
 * - Draws the rounded portrait poster cleanly inside the card bounds.
 * - On focus, smoothly animates [popProgress] so the depth-segmented foreground cutout
 *   scales up and rises ABOVE the top edge of the card frame (Apple TV / streaming card pop-out),
 *   accompanied by a crisp accent rim glow and gentle 3D parallax tilt.
 */
class PopOutPosterCardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private var posterBitmap: Bitmap? = null
    private var cutoutBitmap: Bitmap? = null

    private var targetPop = 0f
    private var currentPop = 0f
    private var targetNx = 0f
    private var targetNy = 0f
    private var currentNx = 0f
    private var currentNy = 0f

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
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
        color = accentColor
    }

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
    }

    fun setArtwork(poster: Bitmap?, cutout: Bitmap?) {
        posterBitmap = poster
        cutoutBitmap = cutout
        invalidate()
    }

    fun setFocusedPop(focused: Boolean) {
        targetPop = if (focused) 1f else 0f
        if (!focused) {
            targetNx = 0f
            targetNy = 0f
        }
        postInvalidateOnAnimation()
    }

    fun setParallaxInput(normX: Float, normY: Float) {
        targetNx = normX.coerceIn(-1f, 1f)
        targetNy = normY.coerceIn(-1f, 1f)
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

        // 1. Clipped rounded base poster layer with subtle opposite parallax shift.
        val poster = posterBitmap
        if (poster != null && !poster.isRecycled) {
            canvas.save()
            canvas.clipPath(clipPath)
            val dx = -currentNx * 6f * density * currentPop
            val dy = -currentNy * 4f * density * currentPop
            drawCenterCrop(canvas, poster, dx, dy, 1.0f + 0.05f * currentPop)
            canvas.restore()
        }

        // 2. Crisp accent rim border when focused.
        if (currentPop > 0.04f) {
            rimPaint.alpha = (currentPop * 235).toInt().coerceIn(0, 255)
            val inset = rimPaint.strokeWidth * 0.5f
            boundsRect.set(inset, inset, w - inset, h - inset)
            canvas.drawRoundRect(boundsRect, cornerRadius, cornerRadius, rimPaint)
        }

        super.onDraw(canvas)

        // 3. Unclipped 3D foreground cutout popping ABOVE the top border of the card on focus!
        val cutout = cutoutBitmap
        if (cutout != null && !cutout.isRecycled && currentPop > 0.02f) {
            val popScale = 1.0f + 0.13f * currentPop
            val liftY = -14f * density * currentPop + currentNy * 5f * density * currentPop
            val shiftX = currentNx * 9f * density * currentPop
            bitmapPaint.alpha = (currentPop * 255).toInt().coerceIn(0, 255)
            drawCenterCrop(canvas, cutout, shiftX, liftY, popScale)
            bitmapPaint.alpha = 255
        }

        // Smooth animation tick.
        var keepAnimating = false
        if (abs(targetPop - currentPop) > 0.005f) {
            currentPop += (targetPop - currentPop) * 0.18f
            keepAnimating = true
        } else {
            currentPop = targetPop
        }
        if (abs(targetNx - currentNx) > 0.005f || abs(targetNy - currentNy) > 0.005f) {
            currentNx += (targetNx - currentNx) * 0.16f
            currentNy += (targetNy - currentNy) * 0.16f
            keepAnimating = true
        } else {
            currentNx = targetNx
            currentNy = targetNy
        }
        if (keepAnimating) {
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
