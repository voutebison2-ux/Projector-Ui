package com.projector.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.Choreographer
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View

/**
 * Pointer for remotes without a mouse: arrows move it and speed up while held, edges scroll, OK
 * clicks. Draws only while it moves, so it costs nothing during playback.
 */
internal class BrowserCursor(context: Context, private val onLeaveTop: () -> Unit, private val onLeaveBottom: () -> Boolean) : View(context), Choreographer.FrameCallback {

    var target: View? = null
    private val d = resources.displayMetrics.density
    private var px = -1f
    private var py = -1f
    private var dx = 0
    private var dy = 0
    private var heldSince = 0L
    private var lastFrame = 0L
    private val hide = Runnable { animate().alpha(0f).setDuration(200).start() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * d
        color = Color.rgb(142, 225, 198)
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(110, 0, 0, 0) }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (px < 0) {
            px = w / 2f
            py = h / 2f
        }
        px = px.coerceIn(0f, w.toFloat())
        py = py.coerceIn(0f, h.toFloat())
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawCircle(px, py, 12 * d, shade)
        canvas.drawCircle(px, py, 11 * d, ring)
        canvas.drawCircle(px, py, 2.5f * d, dot)
    }

    /** Returns true when the key belongs to the pointer. */
    fun onKey(event: KeyEvent): Boolean {
        val down = event.action == KeyEvent.ACTION_DOWN
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> steer(if (down) -1 else 0, null, event)
            KeyEvent.KEYCODE_DPAD_RIGHT -> steer(if (down) 1 else 0, null, event)
            KeyEvent.KEYCODE_DPAD_UP -> {
                if (down && event.repeatCount == 0 && py <= 1f && target?.canScrollVertically(-1) != true) {
                    onLeaveTop()
                    return true
                }
                steer(null, if (down) -1 else 0, event)
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                val atEnd = py >= height - 1f && target?.canScrollVertically(1) != true
                if (down && event.repeatCount == 0 && atEnd && onLeaveBottom()) return true
                steer(null, if (down) 1 else 0, event)
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (!down) click()
            else -> return false
        }
        return true
    }

    fun stop() {
        dx = 0
        dy = 0
    }

    private fun steer(x: Int?, y: Int?, event: KeyEvent) {
        if (event.repeatCount > 0) return
        val wasStill = dx == 0 && dy == 0
        x?.let { dx = it }
        y?.let { dy = it }
        wake()
        if (wasStill && (dx != 0 || dy != 0)) {
            heldSince = SystemClock.uptimeMillis()
            lastFrame = 0
            // A short press still moves a useful step.
            move(dx * 9 * d, dy * 9 * d)
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun doFrame(now: Long) {
        if ((dx == 0 && dy == 0) || !isAttachedToWindow) return
        val seconds = if (lastFrame == 0L) 0.016f else ((now - lastFrame) / 1e9f).coerceAtMost(0.05f)
        lastFrame = now
        val held = (SystemClock.uptimeMillis() - heldSince) / 1000f
        val speed = (170f + 620f * (held / 0.9f).coerceAtMost(1f)) * d * seconds
        move(dx * speed, dy * speed)
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun move(x: Float, y: Float) {
        val edge = 2 * d
        if (y < 0 && py <= edge || y > 0 && py >= height - edge) scroll(0f, -y / (80 * d))
        if (x < 0 && px <= edge || x > 0 && px >= width - edge) scroll(x / (80 * d), 0f)
        px = (px + x).coerceIn(0f, width.toFloat())
        py = (py + y).coerceIn(0f, height.toFloat())
        send(MotionEvent.ACTION_HOVER_MOVE, 0f, 0f)
        invalidate()
    }

    private fun scroll(h: Float, v: Float) = send(MotionEvent.ACTION_SCROLL, h, v)

    /** Mouse movement, so players show their controls and menus open. */
    private fun send(action: Int, h: Float, v: Float) {
        val now = SystemClock.uptimeMillis()
        val properties = arrayOf(MotionEvent.PointerProperties().apply { toolType = MotionEvent.TOOL_TYPE_MOUSE })
        val coords = arrayOf(MotionEvent.PointerCoords().apply {
            x = px
            y = py
            setAxisValue(MotionEvent.AXIS_HSCROLL, h)
            setAxisValue(MotionEvent.AXIS_VSCROLL, v)
        })
        val event = MotionEvent.obtain(now, now, action, 1, properties, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0)
        target?.dispatchGenericMotionEvent(event)
        event.recycle()
    }

    private fun click() {
        wake()
        val now = SystemClock.uptimeMillis()
        for ((action, time) in listOf(MotionEvent.ACTION_DOWN to now, MotionEvent.ACTION_UP to now + 40)) {
            val event = MotionEvent.obtain(now, time, action, px, py, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            target?.dispatchTouchEvent(event)
            event.recycle()
        }
        scaleAndRestore()
    }

    private fun scaleAndRestore() {
        ring.strokeWidth = 5 * d
        invalidate()
        postDelayed({
            ring.strokeWidth = 2.5f * d
            invalidate()
        }, 120)
    }

    private fun wake() {
        removeCallbacks(hide)
        animate().cancel()
        alpha = 1f
        postDelayed(hide, 4_000)
    }
}
