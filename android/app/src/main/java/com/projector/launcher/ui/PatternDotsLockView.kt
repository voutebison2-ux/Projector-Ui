package com.projector.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import com.projector.launcher.core.anim.FluidSpring
import kotlin.math.hypot
import kotlin.math.min

/**
 * Interactive 3x3 liquid pattern-dots lock view supporting BOTH mouse/touch drag
 * AND Android TV D-pad cursor navigation (`0..8`, displayed as `1..9`).
 */
class PatternDotsLockView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onPatternComplete: ((List<Int>) -> Unit)? = null
    var onSelectionChanged: ((Int) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val centers = Array(9) { PointF() }
    private val dotSprings = Array(9) { FluidSpring.glassTap(1f) }
    private val selected = mutableListOf<Int>()

    private var cursorIndex = 0
    private var dragging = false
    private var pointerX = 0f
    private var pointerY = 0f
    private var errorState = false
    private var lastFrameMs = 0L

    private val handler = Handler(Looper.getMainLooper())
    private val clearRunnable = Runnable { clearPattern() }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 6f * density
        color = Color.argb(210, 124, 196, 250)
    }

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
    }

    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    init {
        isFocusable = true
        isClickable = true
    }

    fun getSelectedDots(): List<Int> = selected.toList()

    fun submitCurrent() {
        if (selected.isNotEmpty()) {
            onPatternComplete?.invoke(selected.toList())
        }
    }

    fun clearPattern() {
        handler.removeCallbacks(clearRunnable)
        selected.clear()
        errorState = false
        dragging = false
        for (s in dotSprings) s.target = 1f
        onSelectionChanged?.invoke(0)
        invalidate()
    }

    fun showError() {
        errorState = true
        FluidViewPhysics.springShake(this, 22f * density)
        handler.removeCallbacks(clearRunnable)
        handler.postDelayed(clearRunnable, 520L)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val side = min(w, h).toFloat()
        val padding = side * 0.16f
        val step = (side - padding * 2f) / 2f
        val startX = (w - side) * 0.5f + padding
        val startY = (h - side) * 0.5f + padding

        for (r in 0..2) {
            for (c in 0..2) {
                centers[r * 3 + c].set(startX + c * step, startY + r * step)
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrameMs > 0L) ((now - lastFrameMs) / 1000f).coerceIn(0.004f, 0.05f) else 0.016f
        lastFrameMs = now
        var animating = false
        for (s in dotSprings) {
            if (s.step(dt)) animating = true
        }

        val accent = if (errorState) Color.rgb(248, 113, 113) else Color.rgb(124, 196, 250)
        linePaint.color = if (errorState) Color.argb(215, 248, 113, 113) else Color.argb(210, 124, 196, 250)

        // Draw connecting liquid lines.
        if (selected.size >= 2) {
            for (i in 0 until selected.size - 1) {
                val a = centers[selected[i]]
                val b = centers[selected[i + 1]]
                canvas.drawLine(a.x, a.y, b.x, b.y, linePaint)
            }
        }
        if (dragging && selected.isNotEmpty()) {
            val last = centers[selected.last()]
            linePaint.alpha = 140
            canvas.drawLine(last.x, last.y, pointerX, pointerY, linePaint)
            linePaint.alpha = 210
        }

        // Draw 9 nodes.
        val baseCoreR = 7.5f * density
        val baseRingR = 20f * density
        for (i in 0..8) {
            val pt = centers[i]
            val scale = dotSprings[i].value.coerceIn(0.7f, 1.65f)
            val isSel = i in selected
            val isCursor = isFocused && i == cursorIndex

            if (isSel || isCursor) {
                haloPaint.color = if (isSel) {
                    Color.argb(if (errorState) 72 else 58, Color.red(accent), Color.green(accent), Color.blue(accent))
                } else {
                    Color.argb(46, 255, 255, 255)
                }
                canvas.drawCircle(pt.x, pt.y, baseRingR * scale * 1.12f, haloPaint)
            }

            ringPaint.color = when {
                isSel -> accent
                isCursor -> Color.argb(235, 255, 255, 255)
                else -> Color.argb(95, 226, 232, 240)
            }
            ringPaint.strokeWidth = if (isSel || isCursor) 2.6f * density else 1.5f * density
            canvas.drawCircle(pt.x, pt.y, baseRingR * scale, ringPaint)

            corePaint.color = when {
                isSel -> accent
                isCursor -> Color.WHITE
                else -> Color.argb(200, 241, 245, 249)
            }
            canvas.drawCircle(pt.x, pt.y, baseCoreR * (if (isSel) scale else 1f), corePaint)
        }

        if (animating) {
            postInvalidateOnAnimation()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val hitRadius = 32f * density
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                requestFocus()
                clearPattern()
                dragging = true
                pointerX = event.x
                pointerY = event.y
                hitTest(event.x, event.y, hitRadius)?.let { addDot(it) }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return false
                pointerX = event.x
                pointerY = event.y
                hitTest(event.x, event.y, hitRadius)?.let { addDot(it) }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!dragging) return false
                dragging = false
                if (selected.isNotEmpty()) {
                    onPatternComplete?.invoke(selected.toList())
                }
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val row = cursorIndex / 3
        val col = cursorIndex % 3
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (col > 0) {
                    cursorIndex--
                    pulseDot(cursorIndex)
                    true
                } else false
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (col < 2) {
                    cursorIndex++
                    pulseDot(cursorIndex)
                    true
                } else false
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                if (row > 0) {
                    cursorIndex -= 3
                    pulseDot(cursorIndex)
                    true
                } else false
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (row < 2) {
                    cursorIndex += 3
                    pulseDot(cursorIndex)
                    true
                } else false
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_SPACE -> {
                if (errorState) {
                    clearPattern()
                }
                if (selected.isNotEmpty() && selected.last() == cursorIndex && selected.size >= 4) {
                    onPatternComplete?.invoke(selected.toList())
                } else {
                    addDot(cursorIndex)
                }
                true
            }
            KeyEvent.KEYCODE_DEL -> {
                if (selected.isNotEmpty()) {
                    val removed = selected.removeAt(selected.lastIndex)
                    dotSprings[removed].target = 1f
                    onSelectionChanged?.invoke(selected.size)
                    invalidate()
                }
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    private fun hitTest(x: Float, y: Float, radius: Float): Int? {
        for (i in 0..8) {
            val pt = centers[i]
            if (hypot(x - pt.x, y - pt.y) <= radius) return i
        }
        return null
    }

    private fun addDot(index: Int) {
        if (index in selected) return
        if (selected.isNotEmpty()) {
            val mid = middleDot(selected.last(), index)
            if (mid != null && mid !in selected) {
                selected.add(mid)
                dotSprings[mid].target = 1.15f
                dotSprings[mid].addImpulse(2.6f)
            }
        }
        selected.add(index)
        cursorIndex = index
        dotSprings[index].target = 1.18f
        dotSprings[index].addImpulse(3.2f)
        lastFrameMs = SystemClock.uptimeMillis()
        onSelectionChanged?.invoke(selected.size)
        postInvalidateOnAnimation()
    }

    private fun pulseDot(index: Int) {
        dotSprings[index].addImpulse(2.2f)
        lastFrameMs = SystemClock.uptimeMillis()
        postInvalidateOnAnimation()
    }

    private fun middleDot(a: Int, b: Int): Int? {
        val r1 = a / 3; val c1 = a % 3
        val r2 = b / 3; val c2 = b % 3
        val dr = r2 - r1
        val dc = c2 - c1
        if ((dr == 0 && kotlin.math.abs(dc) == 2) ||
            (dc == 0 && kotlin.math.abs(dr) == 2) ||
            (kotlin.math.abs(dr) == 2 && kotlin.math.abs(dc) == 2)
        ) {
            return ((r1 + r2) / 2) * 3 + ((c1 + c2) / 2)
        }
        return null
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(clearRunnable)
        super.onDetachedFromWindow()
    }
}
