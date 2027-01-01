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
import android.os.SystemClock
import android.util.AttributeSet
import android.widget.FrameLayout
import com.projector.launcher.core.anim.FluidSpring
import com.projector.launcher.core.glass.BakedGlassBackdrop
import com.projector.launcher.core.glass.GlassStyleConfig
import kotlin.math.cos
import kotlin.math.sin

/**
 * Real optical liquid-glass container backed by a pre-rendered [BakedGlassBackdrop]:
 * 1) Curved-lens refracted magnification (1.045x) of the underlying scene slice
 * 2) Flowing caustic liquid sheen driven by time + kinetic energy impulse
 * 3) Dual-tone chromatic rim bevel (cool ice top-left highlight + subtle warm bottom-right bounce)
 * Zero per-frame blur cost so animations stay silky at 60fps on 1 GB RAM projectors.
 */
class LiquidGlassView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private var backdrop: BakedGlassBackdrop? = null
    private var styleConfig: GlassStyleConfig = GlassStyleConfig()

    private val density = resources.displayMetrics.density
    private val clipPath = Path()
    private val boundsRect = RectF()
    private val srcRect = Rect()
    private val dstRect = RectF()
    private val locationOnScreen = IntArray(2)

    private val energySpring = FluidSpring.glassTap(0f)
    private var lastFrameMs = 0L
    private val startMs = SystemClock.uptimeMillis()

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val causticPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val topRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.25f * density
    }

    var flowEnabled: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (value) postInvalidateOnAnimation()
            }
        }

    init {
        setWillNotDraw(false)
    }

    fun setBackdrop(backdrop: BakedGlassBackdrop?, config: GlassStyleConfig = this.styleConfig) {
        val radiusChanged = config.cornerRadiusDp != styleConfig.cornerRadiusDp
        this.backdrop = backdrop
        this.styleConfig = config
        if (radiusChanged && width > 0 && height > 0) {
            rebuildClipPath(width, height)
        }
        invalidate()
    }

    /** Triggers a liquid ripple / kinetic energy shimmer across the glass lens. */
    fun pulseEnergy(strength: Float = 1f) {
        energySpring.target = 0f
        energySpring.addImpulse(5.5f * strength)
        lastFrameMs = SystemClock.uptimeMillis()
        postInvalidateOnAnimation()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildClipPath(w, h)
        rebuildGradients(w, h, 0f)
    }

    private fun rebuildClipPath(w: Int, h: Int) {
        val radius = styleConfig.cornerRadiusDp * density
        boundsRect.set(0f, 0f, w.toFloat(), h.toFloat())
        clipPath.reset()
        clipPath.addRoundRect(boundsRect, radius, radius, Path.Direction.CW)
    }

    private fun rebuildGradients(w: Int, h: Int, phase: Float) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        val energy = energySpring.value.coerceIn(0f, 1.2f)
        val driftX = sin(phase) * fw * 0.22f
        val driftY = cos(phase * 0.7f) * fh * 0.18f

        causticPaint.shader = LinearGradient(
            driftX, driftY, fw + driftX * 0.4f, fh + driftY * 0.4f,
            intArrayOf(
                Color.argb((58 + energy * 55).toInt().coerceIn(0, 140), 230, 244, 255),
                Color.argb((18 + energy * 24).toInt().coerceIn(0, 90), 255, 255, 255),
                Color.argb(0, 255, 255, 255),
                Color.argb((26 + energy * 30).toInt().coerceIn(0, 100), 255, 224, 198)
            ),
            floatArrayOf(0f, 0.34f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )

        // Chromatic dual-tone specular rim bevel (cool ice top-left -> warm pearl bottom-right).
        topRimPaint.shader = LinearGradient(
            0f, 0f, fw, fh,
            intArrayOf(
                Color.argb((165 + energy * 75).toInt().coerceIn(0, 255), 220, 242, 255),
                Color.argb(55, 255, 255, 255),
                Color.argb((110 + energy * 55).toInt().coerceIn(0, 220), 255, 218, 192)
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return

        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrameMs > 0L) ((now - lastFrameMs) / 1000f).coerceIn(0.004f, 0.05f) else 0.016f
        lastFrameMs = now
        val springMoving = energySpring.step(dt)
        val radius = styleConfig.cornerRadiusDp * density
        val phase = (now - startMs) * 0.0011f

        if (flowEnabled || springMoving) {
            rebuildGradients(w, h, phase)
        }

        canvas.save()
        canvas.clipPath(clipPath)

        val baked = backdrop
        if (baked != null && !baked.bitmap.isRecycled) {
            getLocationInWindow(locationOnScreen)
            val rootW = rootView.width.coerceAtLeast(1).toFloat()
            val rootH = rootView.height.coerceAtLeast(1).toFloat()

            val cx = (locationOnScreen[0] + w * 0.5f) / rootW
            val cy = (locationOnScreen[1] + h * 0.5f) / rootH
            // Subtle curved-lens refraction magnification (content expands slightly inside glass).
            val lensFactor = 1f / (1.045f + energySpring.value.coerceIn(0f, 0.2f) * 0.06f)
            val halfW = (w * 0.5f / rootW) * lensFactor
            val halfH = (h * 0.5f / rootH) * lensFactor

            val bw = baked.bitmap.width
            val bh = baked.bitmap.height
            val left = ((cx - halfW).coerceIn(0f, 1f) * bw).toInt().coerceIn(0, bw - 1)
            val top = ((cy - halfH).coerceIn(0f, 1f) * bh).toInt().coerceIn(0, bh - 1)
            val right = ((cx + halfW).coerceIn(0f, 1f) * bw).toInt().coerceIn(left + 1, bw)
            val bottom = ((cy + halfH).coerceIn(0f, 1f) * bh).toInt().coerceIn(top + 1, bh)

            srcRect.set(left, top, right, bottom)
            dstRect.set(0f, 0f, w.toFloat(), h.toFloat())
            canvas.drawBitmap(baked.bitmap, srcRect, dstRect, bitmapPaint)
            canvas.drawColor(styleConfig.tintColorArgb)
        } else {
            canvas.drawColor(Color.argb(120, 22, 28, 38))
        }

        // Flowing caustic sheen inside the lens.
        boundsRect.set(0f, 0f, w.toFloat(), h.toFloat())
        canvas.drawRect(boundsRect, causticPaint)
        canvas.restore()

        // Crisp chromatic specular rim.
        val inset = topRimPaint.strokeWidth * 0.5f
        boundsRect.set(inset, inset, w - inset, h - inset)
        canvas.drawRoundRect(boundsRect, radius, radius, topRimPaint)

        super.onDraw(canvas)

        if (flowEnabled || springMoving) {
            postInvalidateOnAnimation()
        }
    }
}
