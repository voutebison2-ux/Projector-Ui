package com.projector.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View

/**
 * Renders crisp hollow outlined ranking digits (e.g. "1", "2", "3") beside portrait poster cards,
 * matching the PIC wireframe with zero external fonts or images.
 */
class OutlinedRankView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var rankText: String = "1"
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var strokeColor: Int = Color.argb(215, 255, 255, 255)
        set(value) {
            if (field != value) {
                field = value
                strokePaint.color = value
                invalidate()
            }
        }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * resources.displayMetrics.density
        strokeJoin = Paint.Join.ROUND
        color = Color.argb(215, 255, 255, 255)
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0 || rankText.isEmpty()) return

        strokePaint.textSize = (height * 0.72f).coerceAtLeast(24f)
        val cx = width * 0.5f
        val fm = strokePaint.fontMetrics
        val baseline = height - (height * 0.08f) - fm.descent
        canvas.drawText(rankText, cx, baseline, strokePaint)
    }
}
