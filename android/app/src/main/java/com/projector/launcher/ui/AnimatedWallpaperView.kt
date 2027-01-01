package com.projector.launcher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SurfaceTexture
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.media.MediaPlayer
import android.os.Build
import android.os.SystemClock
import android.util.AttributeSet
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import com.projector.launcher.core.WallpaperMediaType
import com.projector.launcher.core.WallpaperOption
import com.projector.launcher.core.WallpaperRepository
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

object LiveShaderClock {
    val startMs: Long = SystemClock.uptimeMillis()
    fun elapsedSec(): Float = (SystemClock.uptimeMillis() - startMs) * 0.001f
}

/**
 * Animated wallpaper background layer (behind the clock):
 * - Looping muted MP4/WebM/MKV video via TextureView + MediaPlayer
 * - Animated GIF via API 28+ ImageDecoder / AnimatedImageDrawable
 * - 3 procedural Live Shader sky/backdrop layers whose moving foreground objects are rendered
 *   separately by [AnimatedForegroundView] IN FRONT OF the clock when depth mode is BEHIND.
 */
class AnimatedWallpaperView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private var currentOption: WallpaperOption? = null
    private var isActive: Boolean = false

    private var textureView: TextureView? = null
    private var mediaPlayer: MediaPlayer? = null
    private var gifView: ImageView? = null
    private var gifDrawable: AnimatedImageDrawable? = null
    private var shaderView: LiveShaderBackgroundView? = null
    private var gifCaptureBitmap: Bitmap? = null
    private var gifCaptureCanvas: Canvas? = null

    var minFrameIntervalMs: Long = 16L
        set(value) {
            field = value.coerceIn(12L, 80L)
            shaderView?.minFrameIntervalMs = field
        }

    fun setWallpaper(option: WallpaperOption?) {
        if (currentOption?.id == option?.id) return
        releaseAll()
        currentOption = option
        if (option == null) {
            visibility = View.GONE
            return
        }

        when (option.mediaType) {
            WallpaperMediaType.STATIC_IMAGE -> {
                visibility = View.GONE
            }
            WallpaperMediaType.ANIMATED_VIDEO -> {
                val path = option.filePath ?: return
                visibility = View.VISIBLE
                attachVideo(path)
            }
            WallpaperMediaType.ANIMATED_GIF -> {
                val path = option.filePath ?: return
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    visibility = View.VISIBLE
                    attachGif(path)
                } else {
                    visibility = View.GONE
                }
            }
            WallpaperMediaType.LIVE_SHADER -> {
                visibility = View.VISIBLE
                val view = LiveShaderBackgroundView(context, option.presetId ?: WallpaperRepository.LIVE_AURORA_FLOW)
                view.minFrameIntervalMs = minFrameIntervalMs
                shaderView = view
                addView(view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
                view.running = isActive
            }
        }
    }

    fun setActive(active: Boolean) {
        isActive = active
        shaderView?.running = active
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val gd = gifDrawable
            if (gd != null) {
                if (active) gd.start() else gd.stop()
            }
        }
        val mp = mediaPlayer
        if (mp != null) {
            try {
                if (active && !mp.isPlaying) mp.start()
                else if (!active && mp.isPlaying) mp.pause()
            } catch (_: IllegalStateException) {
                // ignore transient player state
            }
        }
    }

    /**
     * Captures a small low-cost frame for real-time video/GIF depth matting & glass clock refraction.
     */
    fun captureCurrentFrame(maxW: Int = 160, maxH: Int = 90): Bitmap? {
        val opt = currentOption ?: return null
        return when (opt.mediaType) {
            WallpaperMediaType.ANIMATED_VIDEO -> {
                val tv = textureView ?: return null
                if (!tv.isAvailable) return null
                try {
                    tv.getBitmap(maxW, maxH)
                } catch (_: Exception) {
                    null
                }
            }
            WallpaperMediaType.ANIMATED_GIF -> {
                val gd = gifDrawable ?: return null
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
                try {
                    val bmp = gifCaptureBitmap ?: Bitmap.createBitmap(maxW, maxH, Bitmap.Config.ARGB_8888).also {
                        gifCaptureBitmap = it
                        gifCaptureCanvas = Canvas(it)
                    }
                    val c = gifCaptureCanvas ?: return null
                    val prev = gd.copyBounds()
                    gd.setBounds(0, 0, maxW, maxH)
                    gd.draw(c)
                    gd.bounds = prev
                    bmp.copy(Bitmap.Config.ARGB_8888, false)
                } catch (_: Exception) {
                    null
                }
            }
            else -> null
        }
    }

    fun releaseAll() {
        shaderView?.running = false
        shaderView = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            gifDrawable?.stop()
        }
        gifDrawable = null
        gifView = null
        gifCaptureBitmap?.takeIf { !it.isRecycled }?.recycle()
        gifCaptureBitmap = null
        gifCaptureCanvas = null
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
            // ignore
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
            // ignore
        }
        mediaPlayer = null
        textureView = null
        removeAllViews()
    }

    override fun onDetachedFromWindow() {
        releaseAll()
        super.onDetachedFromWindow()
    }

    private fun attachGif(path: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        try {
            val source = ImageDecoder.createSource(File(path))
            val drawable = ImageDecoder.decodeDrawable(source)
            val iv = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageDrawable(drawable)
            }
            gifView = iv
            addView(iv, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            if (drawable is AnimatedImageDrawable) {
                gifDrawable = drawable
                drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                if (isActive) drawable.start()
            }
        } catch (_: Exception) {
            visibility = View.GONE
        }
    }

    private fun attachVideo(path: String) {
        val tv = TextureView(context)
        textureView = tv
        addView(tv, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                startMediaPlayer(path, surface, tv, width, height)
            }

            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                mediaPlayer?.let { updateVideoCenterCrop(tv, width, height, it.videoWidth, it.videoHeight) }
            }

            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                try {
                    mediaPlayer?.release()
                } catch (_: Exception) {
                    // ignore
                }
                mediaPlayer = null
                return true
            }

            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
        }
    }

    private fun startMediaPlayer(path: String, st: SurfaceTexture, tv: TextureView, viewW: Int, viewH: Int) {
        try {
            val mp = MediaPlayer().apply {
                setDataSource(path)
                setSurface(Surface(st))
                isLooping = true
                setVolume(0f, 0f)
                setOnPreparedListener { player ->
                    updateVideoCenterCrop(tv, viewW, viewH, player.videoWidth, player.videoHeight)
                    if (isActive) player.start()
                }
                prepareAsync()
            }
            mediaPlayer = mp
        } catch (_: Exception) {
            visibility = View.GONE
        }
    }

    private fun updateVideoCenterCrop(tv: TextureView, viewW: Int, viewH: Int, videoW: Int, videoH: Int) {
        if (viewW <= 0 || viewH <= 0 || videoW <= 0 || videoH <= 0) return
        val scaleX = videoW.toFloat() / viewW
        val scaleY = videoH.toFloat() / viewH
        val maxScale = maxOf(scaleX, scaleY)
        val matrix = Matrix()
        matrix.setScale(scaleX / maxScale, scaleY / maxScale, viewW * 0.5f, viewH * 0.5f)
        tv.setTransform(matrix)
    }

    private class LiveShaderBackgroundView(
        context: Context,
        private val presetId: String
    ) : View(context) {

        var minFrameIntervalMs: Long = 16L

        var running: Boolean = false
            set(value) {
                if (field != value) {
                    field = value
                    if (value) postInvalidateOnAnimation()
                }
            }

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        private val starX = FloatArray(72) { ((it * 37 + 13) % 100) / 100f }
        private val starY = FloatArray(72) { ((it * 53 + 29) % 100) / 100f }
        private val starSpeed = FloatArray(72) { 0.005f + (it % 5) * 0.003f }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val t = LiveShaderClock.elapsedSec()

            when (presetId) {
                WallpaperRepository.LIVE_STARFIELD -> drawCosmosBg(canvas, w, h, t)
                WallpaperRepository.LIVE_SUNSET_WAVES -> drawSunsetBg(canvas, w, h, t)
                else -> drawAuroraBg(canvas, w, h, t)
            }

            if (running) {
                if (minFrameIntervalMs <= 20L) postInvalidateOnAnimation()
                else postInvalidateDelayed(minFrameIntervalMs)
            }
        }

        private fun drawAuroraBg(canvas: Canvas, w: Float, h: Float, t: Float) {
            paint.shader = LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(Color.rgb(5, 10, 22), Color.rgb(10, 26, 44), Color.rgb(14, 48, 56)),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, paint)

            // Distant soft horizon aurora glow behind clock.
            paint.shader = null
            paint.color = Color.argb(55, 52, 211, 153)
            path.reset()
            path.moveTo(0f, h)
            var x = 0f
            val step = w / 10f
            while (x <= w + step) {
                val y = h * 0.62f + sin(x / w * 3.5f + t * 0.35f) * (h * 0.06f)
                path.lineTo(x, y)
                x += step
            }
            path.lineTo(w, h)
            path.close()
            canvas.drawPath(path, paint)

            // Faint far stars.
            for (i in 0 until 40) {
                val px = ((starX[i] + t * 0.002f) % 1f) * w
                val py = starY[i] * h * 0.65f
                paint.color = Color.argb(145, 226, 240, 255)
                canvas.drawCircle(px, py, if (i % 7 == 0) 2.2f else 1.2f, paint)
            }
        }

        private fun drawCosmosBg(canvas: Canvas, w: Float, h: Float, t: Float) {
            paint.shader = RadialGradient(
                w * 0.5f, h * 0.42f, maxOf(w, h) * 0.72f,
                intArrayOf(Color.rgb(22, 18, 54), Color.rgb(8, 10, 24), Color.rgb(3, 5, 12)),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = null
            for (i in starX.indices) {
                val px = ((starX[i] + t * starSpeed[i]) % 1f) * w
                val py = starY[i] * h
                val twinkle = 0.4f + 0.6f * (0.5f + 0.5f * sin(t * (1.2f + (i % 4) * 0.45f) + i))
                paint.color = Color.argb((twinkle * 210).toInt(), 216, 232, 255)
                canvas.drawCircle(px, py, if (i % 8 == 0) 2.5f else 1.4f, paint)
            }
        }

        private fun drawSunsetBg(canvas: Canvas, w: Float, h: Float, t: Float) {
            paint.shader = LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(Color.rgb(24, 20, 56), Color.rgb(112, 48, 84), Color.rgb(240, 128, 82)),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, paint)

            // Glowing setting sun behind the clock.
            val sunX = w * 0.5f + sin(t * 0.16f) * w * 0.05f
            val sunY = h * 0.52f
            val sunR = h * 0.24f
            paint.shader = RadialGradient(
                sunX, sunY, sunR * 1.4f,
                intArrayOf(Color.argb(235, 255, 224, 152), Color.argb(115, 255, 134, 92), Color.argb(0, 255, 100, 80)),
                floatArrayOf(0.45f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(sunX, sunY, sunR * 1.4f, paint)
            paint.shader = null

            // Distant misty ridge behind the clock.
            paint.color = Color.argb(165, 68, 30, 56)
            path.reset()
            path.moveTo(0f, h)
            var x = 0f
            val step = w / 10f
            while (x <= w + step) {
                val y = h * 0.68f + sin(x / w * 4.2f + t * 0.18f) * (h * 0.05f)
                path.lineTo(x, y)
                x += step
            }
            path.lineTo(w, h)
            path.close()
            canvas.drawPath(path, paint)
        }
    }
}

/**
 * Companion foreground layer rendered IN FRONT OF [AdaptiveLockClockView] for animated live
 * shader wallpapers when Lock Screen depth mode is set to `BEHIND`.
 * Gives unmistakable real-time occlusion as curtains, nebula orbs, streaks & waves sweep across digits.
 */
class AnimatedForegroundView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var presetId: String? = null
        set(value) {
            if (field != value) {
                field = value
                visibility = if (value != null && running) View.VISIBLE else View.GONE
                invalidate()
            }
        }

    var minFrameIntervalMs: Long = 16L

    var running: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                visibility = if (value && presetId != null) View.VISIBLE else View.GONE
                if (value && presetId != null) postInvalidateOnAnimation()
            }
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val orbSeeds = FloatArray(10) { it * 0.17f + 0.08f }

    override fun onDraw(canvas: Canvas) {
        val id = presetId ?: return
        if (!running) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val t = LiveShaderClock.elapsedSec()

        when (id) {
            WallpaperRepository.LIVE_STARFIELD -> drawCosmosFg(canvas, w, h, t)
            WallpaperRepository.LIVE_SUNSET_WAVES -> drawSunsetFg(canvas, w, h, t)
            else -> drawAuroraFg(canvas, w, h, t)
        }

        if (running) {
            if (minFrameIntervalMs <= 20L) postInvalidateOnAnimation()
            else postInvalidateDelayed(minFrameIntervalMs)
        }
    }

    private fun drawAuroraFg(canvas: Canvas, w: Float, h: Float, t: Float) {
        // Bold sweeping aurora silk curtains passing directly across the clock!
        for (band in 0..1) {
            val sweepX = ((t * (0.14f + band * 0.07f) + band * 0.45f) % 1.5f - 0.25f) * w
            val curtainW = w * 0.34f
            paint.shader = LinearGradient(
                sweepX - curtainW * 0.5f, 0f,
                sweepX + curtainW * 0.5f, h * 0.85f,
                if (band == 0) {
                    intArrayOf(
                        Color.argb(0, 56, 217, 169),
                        Color.argb(175, 56, 232, 180),
                        Color.argb(110, 96, 178, 255),
                        Color.argb(0, 148, 108, 255)
                    )
                } else {
                    intArrayOf(
                        Color.argb(0, 162, 108, 255),
                        Color.argb(155, 138, 114, 255),
                        Color.argb(95, 76, 224, 210),
                        Color.argb(0, 56, 217, 169)
                    )
                },
                floatArrayOf(0f, 0.38f, 0.68f, 1f),
                Shader.TileMode.CLAMP
            )
            path.reset()
            path.moveTo(sweepX - curtainW * 0.55f, h)
            var y = 0f
            val step = h / 8f
            while (y <= h + step) {
                val sway = sin(y / h * 4.5f + t * 1.1f + band * 1.7f) * (w * 0.065f)
                path.lineTo(sweepX - curtainW * 0.28f + sway, y)
                y += step
            }
            y = h
            while (y >= 0f) {
                val sway = sin(y / h * 4.5f + t * 1.1f + band * 1.7f + 0.8f) * (w * 0.065f)
                path.lineTo(sweepX + curtainW * 0.28f + sway, y)
                y -= step
            }
            path.close()
            canvas.drawPath(path, paint)
        }

        // Bright near-field drifting polar wisps right over the digits.
        paint.shader = null
        for (i in 0..7) {
            val px = ((t * (0.09f + i * 0.015f) + orbSeeds[i]) % 1.15f - 0.07f) * w
            val py = h * (0.14f + (i % 4) * 0.14f) + sin(t * 1.3f + i) * h * 0.04f
            val r = h * (0.024f + (i % 3) * 0.012f)
            paint.shader = RadialGradient(
                px, py, r,
                intArrayOf(Color.argb(195, 220, 255, 245), Color.argb(0, 56, 217, 169)),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(px, py, r, paint)
        }
        paint.shader = null
    }

    private fun drawCosmosFg(canvas: Canvas, w: Float, h: Float, t: Float) {
        // Large near-field glowing nebula bokeh orbs drifting across the clock.
        for (i in 0..7) {
            val speed = 0.065f + (i % 4) * 0.028f
            val px = ((orbSeeds[i] + t * speed) % 1.25f - 0.12f) * w
            val py = h * (0.12f + ((i * 29) % 60) / 100f) + sin(t * 0.9f + i) * (h * 0.04f)
            val r = h * (0.045f + (i % 3) * 0.028f)
            val tint = when (i % 3) {
                0 -> Color.argb(185, 110, 226, 255)
                1 -> Color.argb(175, 192, 132, 252)
                else -> Color.argb(185, 255, 244, 214)
            }
            paint.shader = RadialGradient(
                px, py, r,
                intArrayOf(tint, Color.argb(0, Color.red(tint), Color.green(tint), Color.blue(tint))),
                floatArrayOf(0.1f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(px, py, r, paint)
        }

        // Fast shooting light streaks crossing in front of the clock.
        paint.shader = null
        paint.strokeCap = Paint.Cap.ROUND
        for (s in 0..1) {
            val cycle = (t * (0.45f + s * 0.18f) + s * 0.55f) % 1.8f
            if (cycle <= 1.0f) {
                val sx = (cycle * 1.3f - 0.15f) * w
                val sy = h * (0.16f + s * 0.18f) + cycle * h * 0.16f
                paint.strokeWidth = 4.5f
                paint.color = Color.argb(((1f - cycle * 0.4f) * 235).toInt(), 235, 248, 255)
                canvas.drawLine(sx - 95f, sy - 24f, sx, sy, paint)
            }
        }
    }

    private fun drawSunsetFg(canvas: Canvas, w: Float, h: Float, t: Float) {
        // Dramatic high-amplitude dark silhouette ocean/mountain waves surging over the lower digits!
        for (layer in 0..1) {
            val base = h * (0.37f + layer * 0.14f)
            paint.shader = LinearGradient(
                0f, base - h * 0.1f, 0f, h,
                if (layer == 0) {
                    intArrayOf(Color.argb(215, 84, 30, 54), Color.argb(245, 32, 16, 30))
                } else {
                    intArrayOf(Color.argb(242, 24, 14, 28), Color.argb(255, 8, 8, 14))
                },
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            path.reset()
            path.moveTo(0f, h)
            var x = 0f
            val step = w / 12f
            while (x <= w + step) {
                val wave = sin(x / w * 4.8f + t * (0.95f + layer * 0.45f) + layer * 1.6f) * (h * 0.085f) +
                    cos(x / w * 8.2f - t * 0.7f) * (h * 0.032f)
                path.lineTo(x, base + wave)
                x += step
            }
            path.lineTo(w, h)
            path.close()
            canvas.drawPath(path, paint)
        }
        paint.shader = null
    }
}
