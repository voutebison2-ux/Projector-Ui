package com.projector.launcher.core.anim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FluidSpringTest {

    @Test
    fun waterSpringConvergesToTargetWithNaturalOvershoot() {
        val spring = FluidSpring.water(0f)
        spring.target = 1f

        var maxSeen = 0f
        var steps = 0
        while (spring.step(0.016f) && steps < 200) {
            if (spring.value > maxSeen) maxSeen = spring.value
            steps++
        }

        assertEquals(1f, spring.value, 0.01f)
        assertTrue("Expected water spring to gently overshoot (> 1.0), got $maxSeen", maxSeen > 1.01f)
    }

    @Test
    fun impulseAddsKineticVelocity() {
        val spring = FluidSpring.glassTap(1f)
        spring.addImpulse(-2f)
        assertTrue("Expected negative velocity after press impulse", spring.velocity < -1f)
    }
}
