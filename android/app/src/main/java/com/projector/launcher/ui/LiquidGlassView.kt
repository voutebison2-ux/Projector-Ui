package com.projector.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.widget.FrameLayout
import com.projector.launcher.core.glass.BakedGlassBackdrop
import com.projector.launcher.core.glass.GlassStyleConfig

/**
 * Lightweight 60fps liquid-glass container backed by a pre-rendered [BakedGlassBackdrop].
 * Clips the exact screen-aligned slice of the baked frosted backdrop, adds a subtle
 * specular sheen, and draws a crisp luminous border — zero per-frame blur or allocation.
 */
class LiquidGlassView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private var backdrop: BakedGlassBackdrop? = null
    private var styleConfig: GlassStyleConfig = GlassStyleConfig()

    private val clipPath = Path()
    private val boundsRect = RectF()
    private val srcRect = Rect()
    private val dstRect = RectF()
    private val locationOnScreen = IntArray(2)

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = styleConfig.borderHighlightArgb
        strokeWidth = dp(1f)
    }

    init {
        setWillNotDraw(false)
    }

    fun setBackdrop(backdrop: BakedGlassBackdrop?, config: GlassStyleConfig = this.styleConfig) {
        val radiusChanged = config.cornerRadiusDp != styleConfig.cornerRadiusDp
        this.backdrop = backdrop
        this.styleConfig = config
        borderPaint.color = config.borderHighlightArgb
        borderPaint.strokeWidth = dp(1f)
        if (radiusChanged && width > 0 && height > 0) {
            rebuildClipPath(width, height)
        }
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildClipPath(w, h)

        sheenPaint.shader = LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            intArrayOf(
                Color.argb(46, 255, 255, 255),
                Color.argb(12, 255, 255, 255),
                Color.argb(0, 255, 255, 255),
                Color.argb(26, 255, 255, 255)
            ),
            floatArrayOf(0f, 0.35f, 0.65f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    private fun rebuildClipPath(w: Int, h: Int) {
        val radius = dp(styleConfig.cornerRadiusDp)
        boundsRect.set(0f, 0f, w.toFloat(), h.toFloat())
        clipPath.reset()
        clipPath.addRoundRect(boundsRect, radius, radius, Path.Direction.CW)
    }

    override fun onDraw(canvas: Canvas) {
        val baked = backdrop
        val radius = dp(styleConfig.cornerRadiusDp)

        canvas.save()
        canvas.clipPath(clipPath)

        if (baked != null && !baked.bitmap.isRecycled && width > 0 && height > 0) {
            getLocationInWindow(locationOnScreen)
            val rootW = rootView.width.coerceAtLeast(1).toFloat()
            val rootH = rootView.height.coerceAtLeast(1).toFloat()

            val normLeft = (locationOnScreen[0] / rootW).coerceIn(0f, 1f)
            val normTop = (locationOnScreen[1] / rootH).coerceIn(0f, 1f)
            val normRight = ((locationOnScreen[0] + width) / rootW).coerceIn(0f, 1f)
            val normBottom = ((locationOnScreen[1] + height) / rootH).coerceIn(0f, 1f)

            val bw = baked.bitmap.width
            val bh = baked.bitmap.height
            srcRect.set(
                (normLeft * bw).toInt().coerceIn(0, bw - 1),
                (normTop * bh).toInt().coerceIn(0, bh - 1),
                (normRight * bw).toInt().coerceIn(1, bw),
                (normBottom * bh).toInt().coerceIn(1, bh)
            )
            dstRect.set(0f, 0f, width.toFloat(), height.toFloat())
            canvas.drawBitmap(baked.bitmap, srcRect, dstRect, bitmapPaint)
        } else {
            canvas.drawColor(styleConfig.tintColorArgb)
        }

        boundsRect.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRect(boundsRect, sheenPaint)
        canvas.restore()

        val inset = borderPaint.strokeWidth * 0.5f
        boundsRect.set(inset, inset, width - inset, height - inset)
        canvas.drawRoundRect(boundsRect, radius, radius, borderPaint)

        super.onDraw(canvas)
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}
