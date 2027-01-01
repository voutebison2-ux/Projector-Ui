package com.projector.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import com.projector.launcher.core.anim.FluidSpring
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * Interactive 3x3 liquid pattern-dots lock view tuned for BOTH mouse/touch drag
 * AND full TV remote / game controller navigation:
 * - D-pad / Left analog stick moves cursor (`1..9` labels shown inside dots)
 * - `OK` / `Enter` / `Button A`: pick current dot (live auto-unlocks as soon as pattern matches!)
 * - `Del` / `Button B`: undo last dot (or cancel if empty)
 * - `Button X`: clear pattern
 * - `Button Y`: switch to PIN fallback
 * - Traps focus inside the 3x3 grid while drawing so the cursor never slips off mid-pattern!
 */
class PatternDotsLockView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onPatternComplete: ((List<Int>) -> Unit)? = null
    var onLivePatternChanged: ((List<Int>) -> Boolean)? = null
    var onSelectionChanged: ((Int) -> Unit)? = null
    var onRequestPinFallback: (() -> Unit)? = null
    var onRequestBack: (() -> Unit)? = null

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
    private var lastStickStepMs = 0L

    private val handler = Handler(Looper.getMainLooper())
    private val clearRunnable = Runnable { clearPattern() }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 6.5f * density
        color = Color.argb(225, 124, 196, 250)
    }

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f * density
    }

    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 13f * density
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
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
        FluidViewPhysics.springShake(this, 24f * density)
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
        linePaint.color = if (errorState) Color.argb(225, 248, 113, 113) else Color.argb(225, 124, 196, 250)

        if (selected.size >= 2) {
            for (i in 0 until selected.size - 1) {
                val a = centers[selected[i]]
                val b = centers[selected[i + 1]]
                canvas.drawLine(a.x, a.y, b.x, b.y, linePaint)
            }
        }
        if (dragging && selected.isNotEmpty()) {
            val last = centers[selected.last()]
            linePaint.alpha = 145
            canvas.drawLine(last.x, last.y, pointerX, pointerY, linePaint)
            linePaint.alpha = 225
        }

        val baseRingR = 22f * density
        val textOffsetY = -(labelPaint.descent() + labelPaint.ascent()) * 0.5f
        for (i in 0..8) {
            val pt = centers[i]
            val scale = dotSprings[i].value.coerceIn(0.75f, 1.65f)
            val isSel = i in selected
            val isCursor = isFocused && i == cursorIndex

            if (isSel || isCursor) {
                haloPaint.color = when {
                    isSel && errorState -> Color.argb(85, 248, 113, 113)
                    isSel -> Color.argb(72, 124, 196, 250)
                    else -> Color.argb(58, 255, 255, 255)
                }
                canvas.drawCircle(pt.x, pt.y, baseRingR * scale * 1.18f, haloPaint)
            }

            if (isSel) {
                corePaint.color = accent
                canvas.drawCircle(pt.x, pt.y, (baseRingR - 4f * density) * scale, corePaint)
            } else {
                corePaint.color = Color.argb(42, 255, 255, 255)
                canvas.drawCircle(pt.x, pt.y, baseRingR * scale, corePaint)
            }

            ringPaint.color = when {
                isCursor -> Color.WHITE
                isSel -> accent
                else -> Color.argb(120, 226, 232, 240)
            }
            ringPaint.strokeWidth = when {
                isCursor -> 3.2f * density
                isSel -> 2.4f * density
                else -> 1.5f * density
            }
            canvas.drawCircle(pt.x, pt.y, baseRingR * scale, ringPaint)

            // Crisp index number (1..9) inside every dot for controller & remote clarity.
            labelPaint.color = if (isSel) Color.rgb(10, 14, 22) else Color.argb(230, 241, 245, 249)
            canvas.drawText((i + 1).toString(), pt.x, pt.y + textOffsetY, labelPaint)
        }

        if (animating) {
            postInvalidateOnAnimation()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val hitRadius = 34f * density
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                requestFocus()
                clearPattern()
                dragging = true
                pointerX = event.x
                pointerY = event.y
                hitTest(event.x, event.y, hitRadius)?.let { addDot(it, triggerLiveUnlock = false) }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return false
                pointerX = event.x
                pointerY = event.y
                hitTest(event.x, event.y, hitRadius)?.let { addDot(it, triggerLiveUnlock = false) }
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

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK &&
            event.action == MotionEvent.ACTION_MOVE
        ) {
            val now = SystemClock.uptimeMillis()
            if (now - lastStickStepMs < STICK_REPEAT_MS) return true

            val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
            val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
            val stickX = event.getAxisValue(MotionEvent.AXIS_X)
            val stickY = event.getAxisValue(MotionEvent.AXIS_Y)
            val dx = if (abs(hatX) > 0.45f) hatX else if (abs(stickX) > 0.55f) stickX else 0f
            val dy = if (abs(hatY) > 0.45f) hatY else if (abs(stickY) > 0.55f) stickY else 0f

            if (abs(dx) >= abs(dy) && dx != 0f) {
                moveCursorHorizontal(if (dx > 0f) 1 else -1)
                lastStickStepMs = now
                return true
            } else if (dy != 0f) {
                moveCursorVertical(if (dy > 0f) 1 else -1)
                lastStickStepMs = now
                return true
            }
        }
        return super.onGenericMotionEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                moveCursorHorizontal(-1)
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                moveCursorHorizontal(1)
                true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                moveCursorVertical(-1)
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (selected.isEmpty() && cursorIndex / 3 == 2) {
                    false // allow stepping down to Clear/Unlock/PIN fallback when no pattern started
                } else {
                    moveCursorVertical(1)
                    true
                }
            }
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_SPACE,
            KeyEvent.KEYCODE_BUTTON_A -> {
                if (errorState) clearPattern()
                if (selected.isNotEmpty() && selected.last() == cursorIndex && selected.size >= 4) {
                    onPatternComplete?.invoke(selected.toList())
                } else {
                    addDot(cursorIndex, triggerLiveUnlock = true)
                }
                true
            }
            KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_BUTTON_B -> {
                if (selected.isNotEmpty()) {
                    val removed = selected.removeAt(selected.lastIndex)
                    dotSprings[removed].target = 1f
                    onSelectionChanged?.invoke(selected.size)
                    invalidate()
                } else {
                    onRequestBack?.invoke()
                }
                true
            }
            KeyEvent.KEYCODE_BUTTON_X -> {
                clearPattern()
                true
            }
            KeyEvent.KEYCODE_BUTTON_Y -> {
                onRequestPinFallback?.invoke()
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    private fun moveCursorHorizontal(delta: Int) {
        val row = cursorIndex / 3
        val col = cursorIndex % 3
        val nextCol = (col + delta + 3) % 3
        cursorIndex = row * 3 + nextCol
        pulseDot(cursorIndex)
    }

    private fun moveCursorVertical(delta: Int) {
        val row = cursorIndex / 3
        val col = cursorIndex % 3
        val nextRow = (row + delta + 3) % 3
        cursorIndex = nextRow * 3 + col
        pulseDot(cursorIndex)
    }

    private fun hitTest(x: Float, y: Float, radius: Float): Int? {
        for (i in 0..8) {
            val pt = centers[i]
            if (hypot(x - pt.x, y - pt.y) <= radius) return i
        }
        return null
    }

    private fun addDot(index: Int, triggerLiveUnlock: Boolean) {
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
        invalidate()

        // Instant auto-unlock for controller/remote users once the matching sequence is picked!
        if (triggerLiveUnlock && selected.size >= 4) {
            onLivePatternChanged?.invoke(selected.toList())
        }
    }

    private fun pulseDot(index: Int) {
        dotSprings[index].addImpulse(2.4f)
        lastFrameMs = SystemClock.uptimeMillis()
        postInvalidateOnAnimation()
    }

    private fun middleDot(a: Int, b: Int): Int? {
        val r1 = a / 3; val c1 = a % 3
        val r2 = b / 3; val c2 = b % 3
        val dr = r2 - r1
        val dc = c2 - c1
        if ((dr == 0 && abs(dc) == 2) ||
            (dc == 0 && abs(dr) == 2) ||
            (abs(dr) == 2 && abs(dc) == 2)
        ) {
            return ((r1 + r2) / 2) * 3 + ((c1 + c2) / 2)
        }
        return null
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(clearRunnable)
        super.onDetachedFromWindow()
    }

    companion object {
        private const val STICK_REPEAT_MS = 190L
    }
}
