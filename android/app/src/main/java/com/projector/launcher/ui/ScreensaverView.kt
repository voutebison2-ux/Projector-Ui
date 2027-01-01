package com.projector.launcher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.projector.launcher.core.ScreensaverMode
import com.projector.launcher.core.media.GalleryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Low-CPU OLED/projector screensaver supporting Floating Clock (~6 fps),
 * Liquid Ripples (~15 fps), and Photo Slideshow (9s crossfade).
 * Completely dormant (0 ticks, 0 bitmaps) when hidden.
 */
class ScreensaverView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onDismissRequest: (() -> Unit)? = null
    var wakeHintText: String = "Press any key to wake"

    private var mode: ScreensaverMode = ScreensaverMode.OFF
    private var running = false
    val isRunning: Boolean get() = running

    private var startMs = 0L
    private var photoPaths: List<String> = emptyList()
    private var photoIndex = 0
    private var currentPhoto: Bitmap? = null
    private var nextPhoto: Bitmap? = null
    private var photoFadeStartMs = 0L
    private var scope: CoroutineScope? = null
    private var photoJob: Job? = null

    private val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dateFmt = SimpleDateFormat("EEEE, MMM d", Locale.getDefault())

    private val density = resources.displayMetrics.density
    private val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(230, 240, 245, 255)
        textSize = 96f * density
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(150, 142, 225, 198)
        textSize = 20f * density
        textAlign = Paint.Align.CENTER
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(95, 200, 210, 225)
        textSize = 12f * density
        textAlign = Paint.Align.CENTER
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
    }
    private val photoPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dstRect = RectF()

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (!running) return
            invalidate()
            val intervalMs = when (mode) {
                ScreensaverMode.FLOATING_CLOCK -> 160L
                ScreensaverMode.AMBIENT_DROPLETS -> 66L
                ScreensaverMode.PHOTO_FRAME -> 50L
                ScreensaverMode.OFF -> return
            }
            postDelayed(this, intervalMs)
        }
    }

    private val nextPhotoRunnable = object : Runnable {
        override fun run() {
            if (!running || mode != ScreensaverMode.PHOTO_FRAME || photoPaths.isEmpty()) return
            loadNextPhoto()
            postDelayed(this, PHOTO_INTERVAL_MS)
        }
    }

    init {
        visibility = GONE
        isClickable = true
        isFocusable = true
    }

    fun start(newMode: ScreensaverMode, imagePaths: List<String> = emptyList()) {
        stop()
        if (newMode == ScreensaverMode.OFF) return
        mode = newMode
        photoPaths = imagePaths
        photoIndex = 0
        startMs = android.os.SystemClock.uptimeMillis()
        running = true
        visibility = VISIBLE

        if (mode == ScreensaverMode.PHOTO_FRAME && photoPaths.isNotEmpty()) {
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            loadNextPhoto()
            postDelayed(nextPhotoRunnable, PHOTO_INTERVAL_MS)
        }
        post(tickRunnable)
        requestFocus()
    }

    fun stop() {
        running = false
        removeCallbacks(tickRunnable)
        removeCallbacks(nextPhotoRunnable)
        photoJob?.cancel()
        photoJob = null
        scope?.cancel()
        scope = null
        currentPhoto?.takeIf { !it.isRecycled }?.recycle()
        currentPhoto = null
        nextPhoto?.takeIf { !it.isRecycled }?.recycle()
        nextPhoto = null
        visibility = GONE
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            onDismissRequest?.invoke()
            return true
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!running || width <= 0 || height <= 0) return

        val elapsedSec = (android.os.SystemClock.uptimeMillis() - startMs) / 1000f
        when (mode) {
            ScreensaverMode.FLOATING_CLOCK -> drawFloatingClock(canvas, elapsedSec)
            ScreensaverMode.AMBIENT_DROPLETS -> drawAmbientDroplets(canvas, elapsedSec)
            ScreensaverMode.PHOTO_FRAME -> drawPhotoFrame(canvas, elapsedSec)
            ScreensaverMode.OFF -> Unit
        }
    }

    private fun drawFloatingClock(canvas: Canvas, elapsedSec: Float) {
        canvas.drawColor(Color.BLACK)
        // Smooth Lissajous drift across screen to prevent burn-in
        val cx = width * 0.5f + sin(elapsedSec * 0.17f) * (width * 0.22f)
        val cy = height * 0.5f + cos(elapsedSec * 0.13f) * (height * 0.18f)
        val now = Date()
        canvas.drawText(timeFmt.format(now), cx, cy, clockPaint)
        canvas.drawText(dateFmt.format(now), cx, cy + 38f * density, datePaint)
        canvas.drawText(wakeHintText, width * 0.5f, height - 28f * density, hintPaint)
    }

    private fun drawAmbientDroplets(canvas: Canvas, elapsedSec: Float) {
        canvas.drawColor(Color.rgb(5, 9, 15))
        val maxR = min(width, height) * 0.52f
        val seeds = arrayOf(
            floatArrayOf(0.28f, 0.36f, 0.0f, 142f, 225f, 198f),
            floatArrayOf(0.72f, 0.58f, 2.3f, 125f, 195f, 255f),
            floatArrayOf(0.48f, 0.48f, 4.6f, 192f, 156f, 255f),
            floatArrayOf(0.62f, 0.28f, 1.2f, 120f, 220f, 240f),
            floatArrayOf(0.32f, 0.72f, 3.5f, 142f, 225f, 198f)
        )
        for (s in seeds) {
            val phase = ((elapsedSec * 0.16f + s[2]) % 1f)
            val r = maxR * phase
            val alpha = ((1f - phase) * (1f - phase) * 140f).toInt().coerceIn(0, 140)
            ringPaint.color = Color.argb(alpha, s[3].toInt(), s[4].toInt(), s[5].toInt())
            canvas.drawCircle(width * s[0], height * s[1], r, ringPaint)
        }
        val now = Date()
        clockPaint.alpha = 185
        canvas.drawText(timeFmt.format(now), width * 0.5f, height * 0.53f, clockPaint)
        clockPaint.alpha = 230
        canvas.drawText(wakeHintText, width * 0.5f, height - 28f * density, hintPaint)
    }

    private fun drawPhotoFrame(canvas: Canvas, elapsedSec: Float) {
        canvas.drawColor(Color.BLACK)
        val cur = currentPhoto
        val nxt = nextPhoto
        if (cur == null && nxt == null) {
            drawFloatingClock(canvas, elapsedSec)
            return
        }
        val fadeProgress = ((android.os.SystemClock.uptimeMillis() - photoFadeStartMs) / FADE_MS.toFloat())
            .coerceIn(0f, 1f)

        if (cur != null && !cur.isRecycled) {
            photoPaint.alpha = if (nxt != null) ((1f - fadeProgress) * 255).toInt() else 255
            drawCenterCrop(canvas, cur, photoPaint)
        }
        if (nxt != null && !nxt.isRecycled) {
            photoPaint.alpha = (fadeProgress * 255).toInt()
            drawCenterCrop(canvas, nxt, photoPaint)
            if (fadeProgress >= 1f) {
                currentPhoto?.takeIf { !it.isRecycled }?.recycle()
                currentPhoto = nxt
                nextPhoto = null
            }
        }
        val now = Date()
        val oldAlign = clockPaint.textAlign
        val oldSize = clockPaint.textSize
        clockPaint.textAlign = Paint.Align.RIGHT
        clockPaint.textSize = 42f * density
        clockPaint.setShadowLayer(10f, 0f, 2f, Color.argb(190, 0, 0, 0))
        canvas.drawText(timeFmt.format(now), width - 32f * density, height - 30f * density, clockPaint)
        clockPaint.clearShadowLayer()
        clockPaint.textAlign = oldAlign
        clockPaint.textSize = oldSize
    }

    private fun drawCenterCrop(canvas: Canvas, bmp: Bitmap, paint: Paint) {
        val scale = maxOf(width.toFloat() / bmp.width, height.toFloat() / bmp.height)
        val drawW = bmp.width * scale
        val drawH = bmp.height * scale
        val left = (width - drawW) * 0.5f
        val top = (height - drawH) * 0.5f
        dstRect.set(left, top, left + drawW, top + drawH)
        canvas.drawBitmap(bmp, null, dstRect, paint)
    }

    private fun loadNextPhoto() {
        val path = photoPaths.getOrNull(photoIndex % photoPaths.size) ?: return
        photoIndex++
        val s = scope ?: return
        photoJob?.cancel()
        photoJob = s.launch {
            val bmp = GalleryRepository.loadFullPhoto(path, maxW = 1280, maxH = 720) ?: return@launch
            if (!running) {
                bmp.recycle()
                return@launch
            }
            nextPhoto?.takeIf { !it.isRecycled }?.recycle()
            if (currentPhoto == null) {
                currentPhoto = bmp
            } else {
                nextPhoto = bmp
                photoFadeStartMs = android.os.SystemClock.uptimeMillis()
            }
            invalidate()
        }
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    companion object {
        private const val PHOTO_INTERVAL_MS = 9_000L
        private const val FADE_MS = 1_100L
    }
}
