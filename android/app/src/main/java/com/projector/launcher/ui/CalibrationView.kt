package com.projector.launcher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.projector.launcher.core.color.CalibrationSession
import com.projector.launcher.core.color.CalibrationState
import com.projector.launcher.core.color.CalibrationStep
import com.projector.launcher.core.color.ColorMath
import com.projector.launcher.core.color.RoomPattern
import com.projector.launcher.core.color.RoomPreset
import java.util.Locale
import kotlin.math.roundToInt

/** Draws the test patterns and instructions of the calibration wizard. */
class CalibrationView(context: Context) : View(context) {

    var state: CalibrationState = CalibrationState()
        set(value) {
            field = value
            contentDescription = titleFor(value)
            invalidate()
        }

    /** Reference picture for the color and review steps. */
    var photo: Bitmap? = null
        set(value) {
            field = value
            invalidate()
        }

    var roomOnly = false

    private var phoneUrl: String? = null
    private var qr: Bitmap? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val image = Paint(Paint.FILTER_BITMAP_FLAG)
    private val qrPaint = Paint().apply { isFilterBitmap = false }
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG)

    fun setPhoneUrl(url: String?) {
        phoneUrl = url
        qr = url?.let(::encodeQr)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        when (state.step) {
            CalibrationStep.INTRO -> drawIntro(canvas)
            CalibrationStep.ROOM -> drawRoom(canvas)
            CalibrationStep.WHITE -> drawWhite(canvas)
            CalibrationStep.BLACK -> drawBlack(canvas)
            CalibrationStep.PEAK -> drawPeak(canvas)
            CalibrationStep.COLOR -> drawColorTest(canvas)
            CalibrationStep.REVIEW -> drawReview(canvas)
        }
    }

    private fun drawIntro(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        var y = heading(c, "Calibrate your colors", w * 0.07f, h * 0.2f, w * 0.48f)
        y = body(
            c,
            "Five short tests tune white, shadows, highlights and color for your projector, your wall and your room. " +
                "It takes a few minutes.\n\nLet the projector warm up for 15 minutes first, and set its own picture " +
                "mode to Standard.",
            w * 0.07f, y + h * 0.04f, w * 0.48f
        )
        body(c, "Press OK to start", w * 0.07f, y + h * 0.05f, w * 0.48f, ACCENT)
        drawPhoneLink(c, "Scan to use your phone as the white reference and light meter")
    }

    private fun drawRoom(c: Canvas) {
        if (state.roomPattern == RoomPattern.BLACK) return
        if (state.roomPattern == RoomPattern.WHITE) {
            c.drawColor(Color.WHITE)
            return
        }
        val w = width.toFloat()
        val h = height.toFloat()
        var y = heading(c, "How bright is the room?", w * 0.07f, h * 0.2f, w * 0.48f)
        y = body(
            c,
            "Set the lights and curtains the way they are when you watch. Take the two photos with your phone, or choose below.",
            w * 0.07f, y + h * 0.04f, w * 0.48f
        ) + h * 0.06f

        val measured = state.measuredRoom
        val gap = w * 0.012f
        val cardW = (w * 0.48f - 2 * gap) / 3f
        RoomPreset.entries.forEachIndexed { i, preset ->
            val selected = measured == null && preset == state.preset
            val rect = RectF(w * 0.07f + i * (cardW + gap), y, w * 0.07f + i * (cardW + gap) + cardW, y + h * 0.12f)
            fill.color = if (selected) ACCENT else Color.rgb(35, 41, 54)
            c.drawRoundRect(rect, h * 0.02f, h * 0.02f, fill)
            label(c, preset.label, rect.centerX(), rect.centerY(), if (selected) Color.BLACK else Color.WHITE)
        }
        y += h * 0.17f
        val note = when {
            state.photoError -> "The two photos don't fit together. Take both again from the same spot."
            measured != null -> String.format(
                Locale.ROOT, "Measured with your phone: %.1f%% of projector white. Press OK to use it.", measured * 100f
            )
            roomOnly -> "◀ ▶ choose    OK save"
            else -> "◀ ▶ choose    OK continue"
        }
        body(c, note, w * 0.07f, y, w * 0.48f, if (state.photoError) Color.rgb(255, 180, 120) else ACCENT)
        drawPhoneLink(c, "Scan to measure with your phone's camera")
    }

    private fun drawWhite(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        fill.color = Color.WHITE
        c.drawRect(w * 0.2f, h * 0.1f, w * 0.8f, h * 0.72f, fill)
        footer(
            c, "Match white",
            "Hold your phone, showing its white page, beside this patch. Adjust until both are the same color.",
            "◀ cooler   ▶ warmer     ▲ less green   ▼ more green     OK next"
        )
    }

    private fun drawBlack(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val barW = w * 0.1f
        val gap = w * 0.035f
        val total = BLACK_BARS.size * barW + (BLACK_BARS.size - 1) * gap
        BLACK_BARS.forEachIndexed { i, level ->
            val x = (w - total) / 2f + i * (barW + gap)
            val v = (level * 255f).roundToInt()
            fill.color = Color.rgb(v, v, v)
            c.drawRect(x, h * 0.12f, x + barW, h * 0.6f, fill)
            label(c, "${i + 1}", x + barW / 2f, h * 0.66f, Color.rgb(70, 70, 70))
        }
        footer(
            c, "Shadow detail",
            "Adjust until bar 2 is only just visible. Bar 1 should stay hidden.",
            "◀ darker   ▶ lighter     OK next", dim = true
        )
    }

    private fun drawPeak(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        fill.color = Color.WHITE
        c.drawRect(0f, 0f, w, h * 0.76f, fill)
        val barW = w * 0.12f
        val gap = w * 0.04f
        val total = WHITE_BARS.size * barW + (WHITE_BARS.size - 1) * gap
        WHITE_BARS.forEachIndexed { i, level ->
            val x = (w - total) / 2f + i * (barW + gap)
            val v = (level * 255f).roundToInt()
            fill.color = Color.rgb(v, v, v)
            c.drawRect(x, h * 0.12f, x + barW, h * 0.6f, fill)
            label(c, "${i + 1}", x + barW / 2f, h * 0.67f, Color.rgb(150, 150, 150))
        }
        footer(
            c, "Bright detail",
            "You should see five bars. If some are missing, lower white until all five appear.",
            "◀ lower   ▶ higher     OK next"
        )
    }

    private fun drawColorTest(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val gap = w * 0.012f
        val halfW = (w - 3 * gap) / 2f
        for (side in 0..1) {
            val left = gap + side * (halfW + gap)
            val area = RectF(left, gap, left + halfW, h * 0.74f)
            val sat = if (side == 0) state.leftSaturation else state.rightSaturation
            drawScene(c, area, ColorMath.saturationOnly(sat).let(ColorLayer::filterOf))
            if ((side == 1) == state.pickedRight) {
                fill.style = Paint.Style.STROKE
                fill.strokeWidth = gap * 0.45f
                fill.color = ACCENT
                c.drawRect(area, fill)
                fill.style = Paint.Style.FILL
            }
        }
        footer(
            c, "Which side looks better?  ${state.colorRound + 1} of ${CalibrationSession.COLOR_ROUNDS}",
            "Go by what you like. Skin should still look natural.",
            "◀ ▶ select     OK choose"
        )
    }

    private fun drawReview(c: Canvas) {
        drawScene(c, RectF(0f, 0f, width.toFloat(), height * 0.78f), null)
        footer(
            c, if (state.showBefore) "Before" else "After: your calibrated picture",
            "Switch back and forth, then save.",
            "◀ ▶ before / after     OK save     Back change"
        )
    }

    /** The picture plus colors everyone knows by heart: skin, sky, leaves, fruit. */
    private fun drawScene(c: Canvas, area: RectF, filter: android.graphics.ColorFilter?) {
        image.colorFilter = filter
        fill.colorFilter = filter
        val stripTop = area.bottom - area.height() * 0.16f
        val bmp = photo
        if (bmp != null && !bmp.isRecycled) {
            val dst = RectF(area.left, area.top, area.right, stripTop)
            val scale = maxOf(dst.width() / bmp.width, dst.height() / bmp.height)
            val sw = (dst.width() / scale).roundToInt()
            val sh = (dst.height() / scale).roundToInt()
            val sx = (bmp.width - sw) / 2
            val sy = (bmp.height - sh) / 2
            c.drawBitmap(bmp, Rect(sx, sy, sx + sw, sy + sh), dst, image)
        }
        val patchW = area.width() / MEMORY_COLORS.size
        MEMORY_COLORS.forEachIndexed { i, color ->
            fill.color = color
            c.drawRect(area.left + i * patchW, stripTop, area.left + (i + 1) * patchW, area.bottom, fill)
        }
        fill.colorFilter = null
    }

    private fun drawPhoneLink(c: Canvas, caption: String) {
        val w = width.toFloat()
        val h = height.toFloat()
        val size = h * 0.4f
        val left = w * 0.66f
        val top = h * 0.2f
        val code = qr
        if (code == null) {
            body(c, "Connect the projector to Wi-Fi to use your phone. You can also calibrate with the remote alone.", left, top, w * 0.27f)
            return
        }
        c.drawBitmap(code, null, RectF(left, top, left + size, top + size), qrPaint)
        val y = body(c, caption, left, top + size + h * 0.03f, w * 0.29f)
        text.textSize = h * 0.022f
        body(c, phoneUrl.orEmpty(), left, y + h * 0.01f, w * 0.31f, Color.WHITE, 0.024f)
    }

    private fun footer(c: Canvas, title: String, help: String, keys: String, dim: Boolean = false) {
        val w = width.toFloat()
        val h = height.toFloat()
        // Bright text would hide the darkest bars, so the shadow test uses dim text.
        val titleColor = if (dim) Color.rgb(95, 95, 95) else Color.WHITE
        val otherColor = if (dim) Color.rgb(75, 75, 75) else MUTED
        text.typeface = Typeface.DEFAULT_BOLD
        text.textAlign = Paint.Align.CENTER
        text.textSize = h * 0.038f
        text.color = titleColor
        c.drawText(title, w / 2f, h * 0.835f, text)
        text.typeface = Typeface.DEFAULT
        text.textSize = h * 0.028f
        text.color = otherColor
        c.drawText(help, w / 2f, h * 0.885f, text)
        text.color = if (dim) otherColor else ACCENT
        c.drawText(keys, w / 2f, h * 0.94f, text)
        text.textAlign = Paint.Align.LEFT
    }

    private fun heading(c: Canvas, value: String, x: Float, y: Float, width: Float): Float {
        text.typeface = Typeface.DEFAULT_BOLD
        return block(c, value, x, y, width, Color.WHITE, 0.064f)
    }

    private fun body(
        c: Canvas, value: String, x: Float, y: Float, width: Float, color: Int = MUTED, size: Float = 0.031f
    ): Float {
        text.typeface = Typeface.DEFAULT
        return block(c, value, x, y, width, color, size)
    }

    private fun block(c: Canvas, value: String, x: Float, y: Float, width: Float, color: Int, size: Float): Float {
        text.color = color
        text.textSize = height * size
        text.textAlign = Paint.Align.LEFT
        val layout = StaticLayout.Builder.obtain(value, 0, value.length, text, width.toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.2f)
            .build()
        c.save()
        c.translate(x, y)
        layout.draw(c)
        c.restore()
        return y + layout.height
    }

    private fun label(c: Canvas, value: String, x: Float, y: Float, color: Int) {
        text.typeface = Typeface.DEFAULT_BOLD
        text.textSize = height * 0.032f
        text.textAlign = Paint.Align.CENTER
        text.color = color
        c.drawText(value, x, y - (text.ascent() + text.descent()) / 2f, text)
        text.textAlign = Paint.Align.LEFT
    }

    private fun titleFor(s: CalibrationState) = when (s.step) {
        CalibrationStep.INTRO -> "Calibrate your colors. Press OK to start."
        CalibrationStep.ROOM -> "How bright is the room? ${s.preset.label} selected."
        CalibrationStep.WHITE -> "Match white to your phone"
        CalibrationStep.BLACK -> "Shadow detail"
        CalibrationStep.PEAK -> "Bright detail"
        CalibrationStep.COLOR -> "Which side looks better? ${if (s.pickedRight) "Right" else "Left"} selected."
        CalibrationStep.REVIEW -> if (s.showBefore) "Before" else "After"
    }

    private fun encodeQr(value: String): Bitmap {
        val matrix = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 3))
        val pixels = IntArray(matrix.width * matrix.height) { i ->
            if (matrix.get(i % matrix.width, i / matrix.width)) Color.BLACK else Color.WHITE
        }
        return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
    }

    companion object {
        private val ACCENT = Color.rgb(142, 225, 198)
        private val MUTED = Color.rgb(184, 192, 208)
        private val BLACK_BARS = floatArrayOf(0.01f, 0.02f, 0.035f, 0.05f, 0.075f, 0.1f)
        private val WHITE_BARS = floatArrayOf(0.985f, 0.97f, 0.955f, 0.94f, 0.92f)
        private val MEMORY_COLORS = intArrayOf(
            Color.rgb(244, 208, 177), Color.rgb(224, 172, 138), Color.rgb(176, 118, 84), Color.rgb(104, 66, 48),
            Color.rgb(98, 156, 214), Color.rgb(84, 130, 62), Color.rgb(200, 48, 44), Color.rgb(240, 160, 40),
            Color.rgb(128, 128, 128)
        )
    }
}
