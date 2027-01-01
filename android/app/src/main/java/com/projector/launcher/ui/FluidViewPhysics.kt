package com.projector.launcher.ui

import android.os.SystemClock
import android.view.Choreographer
import android.view.View
import com.projector.launcher.core.anim.FluidSpring

/**
 * Attaches physical mass-spring animations to any Android [View] with zero external libraries.
 * Supports scale momentum, 3D tilt, translation flow, and energetic tap impulses.
 */
object FluidViewPhysics {

    private class ViewSpringState(private val view: View) : Choreographer.FrameCallback {
        val scale = FluidSpring.glassTap(view.scaleX.takeIf { it > 0f } ?: 1f)
        val transX = FluidSpring.water(view.translationX)
        val transY = FluidSpring.water(view.translationY)
        val rotX = FluidSpring.heavyMass(view.rotationX)
        val rotY = FluidSpring.heavyMass(view.rotationY)
        private var lastFrameNs = 0L
        private var scheduled = false

        fun kick() {
            if (!scheduled) {
                scheduled = true
                lastFrameNs = SystemClock.elapsedRealtimeNanos()
                Choreographer.getInstance().postFrameCallback(this)
            }
        }

        override fun doFrame(frameTimeNanos: Long) {
            val dt = ((frameTimeNanos - lastFrameNs) / 1_000_000_000f).coerceIn(0.004f, 0.04f)
            lastFrameNs = frameTimeNanos

            val sMoving = scale.step(dt)
            val txMoving = transX.step(dt)
            val tyMoving = transY.step(dt)
            val rxMoving = rotX.step(dt)
            val ryMoving = rotY.step(dt)

            view.scaleX = scale.value
            view.scaleY = scale.value
            view.translationX = transX.value
            view.translationY = transY.value
            view.rotationX = rotX.value
            view.rotationY = rotY.value

            if (sMoving || txMoving || tyMoving || rxMoving || ryMoving) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                scheduled = false
            }
        }
    }

    private fun stateFor(view: View): ViewSpringState {
        val existing = view.getTag(TAG_KEY) as? ViewSpringState
        if (existing != null) return existing
        val created = ViewSpringState(view)
        view.setTag(TAG_KEY, created)
        return created
    }

    fun springScale(view: View, targetScale: Float, impulse: Float = 0f) {
        val s = stateFor(view)
        s.scale.target = targetScale
        if (impulse != 0f) s.scale.addImpulse(impulse)
        s.kick()
    }

    fun springTranslate(view: View, targetX: Float, targetY: Float) {
        val s = stateFor(view)
        s.transX.target = targetX
        s.transY.target = targetY
        s.kick()
    }

    fun springTilt(view: View, targetRotX: Float, targetRotY: Float) {
        view.cameraDistance = 8000f * view.resources.displayMetrics.density
        val s = stateFor(view)
        s.rotX.target = targetRotX
        s.rotY.target = targetRotY
        s.kick()
    }

    /**
     * Physical kinetic press + elastic rebound when clicking a key, tab, or card.
     */
    fun kickEnergy(view: View, strength: Float = 1.0f) {
        val s = stateFor(view)
        s.scale.addImpulse(-1.65f * strength)
        s.kick()
    }

    /**
     * Damped horizontal shake for incorrect PIN or pattern dot attempts.
     */
    fun springShake(view: View, amplitudePx: Float = 24f) {
        val s = stateFor(view)
        s.transX.target = 0f
        s.transX.addImpulse(amplitudePx * 18f)
        s.kick()
    }

    private const val TAG_KEY = 0x50494353 // "PICS"
}
