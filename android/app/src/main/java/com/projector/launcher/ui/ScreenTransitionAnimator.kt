package com.projector.launcher.ui

import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator

/**
 * Choreographed fluid transitions between Lock Screen, PIN/Pattern Unlock, Home, and Tabs.
 * Invalidates dynamic [com.example.liquidglass.LiquidGlassView] panels each frame so real-time
 * SDF refraction and dispersion flow smoothly throughout the motion.
 */
object ScreenTransitionAnimator {

    private val decelerate = DecelerateInterpolator(2.1f)
    private val overshoot = OvershootInterpolator(0.95f)

    fun animateClockToUnlock(
        lockClockOverlay: View,
        clockContent: View,
        lockPinOverlay: View,
        glassUnlockCard: View,
        pinBackdrop: View,
        onShown: () -> Unit = {}
    ) {
        val density = lockClockOverlay.resources.displayMetrics.density
        cancelAll(lockClockOverlay, clockContent, lockPinOverlay, glassUnlockCard, pinBackdrop)

        lockPinOverlay.alpha = 0f
        lockPinOverlay.visibility = View.VISIBLE
        pinBackdrop.scaleX = 1.0f
        pinBackdrop.scaleY = 1.0f

        glassUnlockCard.translationY = 82f * density
        glassUnlockCard.scaleX = 0.90f
        glassUnlockCard.scaleY = 0.90f
        glassUnlockCard.alpha = 0f

        clockContent.animate()
            .translationY(-56f * density)
            .alpha(0f)
            .setDuration(220L)
            .setInterpolator(decelerate)
            .start()

        lockClockOverlay.animate()
            .alpha(0f)
            .setDuration(240L)
            .setInterpolator(decelerate)
            .withEndAction {
                lockClockOverlay.visibility = View.GONE
                lockClockOverlay.alpha = 1f
                clockContent.translationY = 0f
                clockContent.alpha = 1f
            }
            .start()

        pinBackdrop.animate()
            .scaleX(1.06f)
            .scaleY(1.06f)
            .setDuration(420L)
            .setInterpolator(decelerate)
            .setUpdateListener { glassUnlockCard.invalidate() }
            .start()

        lockPinOverlay.animate()
            .alpha(1f)
            .setDuration(260L)
            .setInterpolator(decelerate)
            .start()

        glassUnlockCard.animate()
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(380L)
            .setInterpolator(overshoot)
            .setUpdateListener { glassUnlockCard.invalidate() }
            .withEndAction {
                glassUnlockCard.invalidate()
                onShown()
            }
            .start()
    }

    fun animateUnlockToClock(
        lockClockOverlay: View,
        clockContent: View,
        lockPinOverlay: View,
        glassUnlockCard: View,
        onShown: () -> Unit = {}
    ) {
        val density = lockClockOverlay.resources.displayMetrics.density
        cancelAll(lockClockOverlay, clockContent, lockPinOverlay, glassUnlockCard)

        lockClockOverlay.alpha = 0f
        lockClockOverlay.visibility = View.VISIBLE
        clockContent.translationY = -36f * density
        clockContent.alpha = 0f

        glassUnlockCard.animate()
            .translationY(70f * density)
            .scaleX(0.92f)
            .scaleY(0.92f)
            .alpha(0f)
            .setDuration(240L)
            .setInterpolator(decelerate)
            .setUpdateListener { glassUnlockCard.invalidate() }
            .start()

        lockPinOverlay.animate()
            .alpha(0f)
            .setDuration(240L)
            .setInterpolator(decelerate)
            .withEndAction {
                lockPinOverlay.visibility = View.GONE
                lockPinOverlay.alpha = 1f
                glassUnlockCard.translationY = 0f
                glassUnlockCard.scaleX = 1f
                glassUnlockCard.scaleY = 1f
                glassUnlockCard.alpha = 1f
            }
            .start()

        lockClockOverlay.animate()
            .alpha(1f)
            .setDuration(260L)
            .setInterpolator(decelerate)
            .start()

        clockContent.animate()
            .translationY(0f)
            .alpha(1f)
            .setDuration(320L)
            .setInterpolator(overshoot)
            .withEndAction { onShown() }
            .start()
    }

    fun animateUnlockToHome(
        lockClockOverlay: View,
        lockPinOverlay: View,
        glassUnlockCard: View?,
        homeContainer: View,
        navGlass: View,
        onShown: () -> Unit = {}
    ) {
        val density = homeContainer.resources.displayMetrics.density
        val activeOverlay = when {
            lockPinOverlay.visibility == View.VISIBLE -> lockPinOverlay
            lockClockOverlay.visibility == View.VISIBLE -> lockClockOverlay
            else -> null
        }

        cancelAll(lockClockOverlay, lockPinOverlay, homeContainer, navGlass)
        if (glassUnlockCard != null) glassUnlockCard.animate().cancel()

        homeContainer.alpha = 0f
        homeContainer.scaleX = 0.95f
        homeContainer.scaleY = 0.95f
        homeContainer.visibility = View.VISIBLE

        navGlass.translationY = -28f * density
        navGlass.alpha = 0f

        if (activeOverlay != null) {
            if (activeOverlay === lockPinOverlay && glassUnlockCard != null) {
                glassUnlockCard.animate()
                    .scaleX(1.10f)
                    .scaleY(1.10f)
                    .alpha(0f)
                    .setDuration(280L)
                    .setInterpolator(decelerate)
                    .setUpdateListener { glassUnlockCard.invalidate() }
                    .start()
            }
            activeOverlay.animate()
                .alpha(0f)
                .setDuration(300L)
                .setInterpolator(decelerate)
                .withEndAction {
                    lockClockOverlay.visibility = View.GONE
                    lockPinOverlay.visibility = View.GONE
                    lockClockOverlay.alpha = 1f
                    lockPinOverlay.alpha = 1f
                    if (glassUnlockCard != null) {
                        glassUnlockCard.scaleX = 1f
                        glassUnlockCard.scaleY = 1f
                        glassUnlockCard.alpha = 1f
                        glassUnlockCard.translationY = 0f
                    }
                }
                .start()
        }

        homeContainer.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(360L)
            .setInterpolator(decelerate)
            .setUpdateListener { navGlass.invalidate() }
            .withEndAction {
                navGlass.invalidate()
                onShown()
            }
            .start()

        navGlass.animate()
            .translationY(0f)
            .alpha(1f)
            .setStartDelay(60L)
            .setDuration(320L)
            .setInterpolator(overshoot)
            .setUpdateListener { navGlass.invalidate() }
            .start()
    }

    fun animateHomeToClock(
        homeContainer: View,
        lockClockOverlay: View,
        lockPinOverlay: View,
        onShown: () -> Unit = {}
    ) {
        cancelAll(homeContainer, lockClockOverlay, lockPinOverlay)
        lockPinOverlay.visibility = View.GONE

        lockClockOverlay.alpha = 0f
        lockClockOverlay.scaleX = 1.04f
        lockClockOverlay.scaleY = 1.04f
        lockClockOverlay.visibility = View.VISIBLE

        lockClockOverlay.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(340L)
            .setInterpolator(decelerate)
            .withEndAction { onShown() }
            .start()
    }

    fun animateTabPaneIn(pane: View, glassToInvalidate: View? = null) {
        pane.animate().cancel()
        pane.alpha = 0f
        pane.translationY = 16f
        pane.visibility = View.VISIBLE
        pane.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(240L)
            .setInterpolator(decelerate)
            .setUpdateListener { glassToInvalidate?.invalidate() }
            .start()
    }

    private fun cancelAll(vararg views: View) {
        for (v in views) v.animate().cancel()
    }
}
