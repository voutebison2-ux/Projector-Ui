package com.projector.launcher.core.anim

import kotlin.math.abs

/**
 * Pure-Kotlin damped harmonic oscillator representing physical mass, stiffness, damping,
 * and momentum so every UI motion flows like water with real kinetic energy.
 */
class FluidSpring(
    initialValue: Float = 0f,
    var stiffness: Float = WATER_STIFFNESS,
    var damping: Float = WATER_DAMPING,
    var mass: Float = WATER_MASS
) {
    var value: Float = initialValue
    var target: Float = initialValue
    var velocity: Float = 0f

    fun snapTo(v: Float) {
        value = v
        target = v
        velocity = 0f
    }

    fun addImpulse(dv: Float) {
        velocity += dv / mass.coerceAtLeast(0.1f)
    }

    /**
     * Advances simulation by [dtSec] using stable semi-implicit Euler substeps.
     * Returns true while the spring is still in motion.
     */
    fun step(dtSec: Float): Boolean {
        val clampedDt = dtSec.coerceIn(0.001f, 0.05f)
        val subSteps = if (clampedDt > 0.02f) 2 else 1
        val h = clampedDt / subSteps
        val invMass = 1f / mass.coerceAtLeast(0.1f)

        repeat(subSteps) {
            val force = -stiffness * (value - target) - damping * velocity
            val accel = force * invMass
            velocity += accel * h
            value += velocity * h
        }

        val settled = abs(value - target) < POSITION_EPS && abs(velocity) < VELOCITY_EPS
        if (settled) {
            value = target
            velocity = 0f
            return false
        }
        return true
    }

    companion object {
        // Buoyant water-like flow with gentle natural overshoot.
        const val WATER_STIFFNESS = 210f
        const val WATER_DAMPING = 15.5f
        const val WATER_MASS = 1.0f

        // Physical heavy mass & momentum for cards, modals, and depth layers.
        const val HEAVY_STIFFNESS = 260f
        const val HEAVY_DAMPING = 21f
        const val HEAVY_MASS = 1.45f

        // Energetic crisp tap & rebound for glass buttons & keys.
        const val GLASS_STIFFNESS = 480f
        const val GLASS_DAMPING = 24f
        const val GLASS_MASS = 0.85f

        private const val POSITION_EPS = 0.0015f
        private const val VELOCITY_EPS = 0.004f

        fun water(initial: Float = 0f) = FluidSpring(initial, WATER_STIFFNESS, WATER_DAMPING, WATER_MASS)
        fun heavyMass(initial: Float = 0f) = FluidSpring(initial, HEAVY_STIFFNESS, HEAVY_DAMPING, HEAVY_MASS)
        fun glassTap(initial: Float = 0f) = FluidSpring(initial, GLASS_STIFFNESS, GLASS_DAMPING, GLASS_MASS)
    }
}
