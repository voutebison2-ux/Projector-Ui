package com.projector.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.SurfaceTexture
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

/**
 * Lightweight animated wallpaper surface supporting:
 * - Looping muted MP4/WebM/MKV video via TextureView + MediaPlayer
 * - Animated GIF via API 28+ ImageDecoder / AnimatedImageDrawable
 * - 3 ultra-light 60fps procedural Live Shaders (Aurora, Starfield, Sunset Waves)
 * Automatically pauses when [setActive(false)] is called so 0% CPU is used while unlocked.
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
    private var shaderView: LiveShaderView? = null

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
                val view = LiveShaderView(context, option.presetId ?: WallpaperRepository.LIVE_AURORA_FLOW)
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

    fun releaseAll() {
        shaderView?.running = false
        shaderView = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            gifDrawable?.stop()
        }
        gifDrawable = null
        gifView = null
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

    private class LiveShaderView(
        context: Context,
        private val presetId: String
    ) : View(context) {

        var running: Boolean = false
            set(value) {
                if (field != value) {
                    field = value
                    if (value) postInvalidateOnAnimation()
                }
            }

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        private val starX = FloatArray(64) { ((it * 37 + 13) % 100) / 100f }
        private val starY = FloatArray(64) { ((it * 53 + 29) % 100) / 100f }
        private val starSpeed = FloatArray(64) { 0.008f + (it % 5) * 0.004f }
        private val startMs = SystemClock.uptimeMillis()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            val t = (SystemClock.uptimeMillis() - startMs) * 0.001f

            when (presetId) {
                WallpaperRepository.LIVE_STARFIELD -> drawStarfield(canvas, w, h, t)
                WallpaperRepository.LIVE_SUNSET_WAVES -> drawSunsetWaves(canvas, w, h, t)
                else -> drawAurora(canvas, w, h, t)
            }

            if (running) {
                postInvalidateOnAnimation()
            }
        }

        private fun drawAurora(canvas: Canvas, w: Float, h: Float, t: Float) {
            paint.shader = LinearGradient(
                0f, 0f, 0f, h,
                Color.rgb(6, 12, 24),
                Color.rgb(12, 34, 46),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, paint)

            paint.shader = null
            for (band in 0..2) {
                val base = h * (0.28f + band * 0.14f)
                paint.color = when (band) {
                    0 -> Color.argb(65, 56, 217, 169)
                    1 -> Color.argb(55, 76, 166, 255)
                    else -> Color.argb(50, 148, 108, 255)
                }
                path.reset()
                path.moveTo(0f, h)
                var x = 0f
                val step = w / 8f
                while (x <= w + step) {
                    val wave = sin(x / w * 5f + t * (0.45f + band * 0.18f) + band * 1.4f) * (h * 0.09f) +
                        cos(x / w * 3f - t * 0.3f) * (h * 0.04f)
                    path.lineTo(x, base + wave)
                    x += step
                }
                path.lineTo(w, h)
                path.close()
                canvas.drawPath(path, paint)
            }
        }

        private fun drawStarfield(canvas: Canvas, w: Float, h: Float, t: Float) {
            canvas.drawColor(Color.rgb(6, 8, 18))
            paint.shader = null
            for (i in starX.indices) {
                val px = ((starX[i] + t * starSpeed[i]) % 1f) * w
                val py = starY[i] * h
                val twinkle = 0.45f + 0.55f * (0.5f + 0.5f * sin(t * (1.2f + (i % 4) * 0.5f) + i))
                paint.color = Color.argb((twinkle * 220).toInt(), 220, 232, 255)
                canvas.drawCircle(px, py, if (i % 6 == 0) 2.6f else 1.5f, paint)
            }
        }

        private fun drawSunsetWaves(canvas: Canvas, w: Float, h: Float, t: Float) {
            paint.shader = LinearGradient(
                0f, 0f, 0f, h,
                Color.rgb(30, 26, 56),
                Color.rgb(212, 118, 86),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, paint)

            paint.shader = null
            for (layer in 0..2) {
                val base = h * (0.56f + layer * 0.12f)
                paint.color = when (layer) {
                    0 -> Color.argb(135, 118, 54, 62)
                    1 -> Color.argb(190, 56, 28, 38)
                    else -> Color.argb(245, 18, 14, 24)
                }
                path.reset()
                path.moveTo(0f, h)
                var x = 0f
                val step = w / 8f
                while (x <= w + step) {
                    val y = base + sin(x / w * 4.5f + t * (0.4f + layer * 0.15f) + layer) * (h * 0.045f)
                    path.lineTo(x, y)
                    x += step
                }
                path.lineTo(w, h)
                path.close()
                canvas.drawPath(path, paint)
            }
        }
    }
}
