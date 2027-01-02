package com.projector.launcher.ui

import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator

/**
 * Bold, physical, unmistakable fluid transitions between Lock Screen, Unlock, Home, and Tabs.
 * Zero home-screen bleed-through: `lockClockOverlay` stays opaque beneath `lockPinOverlay`
 * until the fade completes, and `homeContainer` stays `INVISIBLE` whenever locked.
 */
object ScreenTransitionAnimator {

    private val decelerate = DecelerateInterpolator(2.0f)
    private val overshoot = OvershootInterpolator(1.32f)
    private val softOvershoot = OvershootInterpolator(0.65f)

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

        // Keep lockClockOverlay opaque BEHIND lockPinOverlay so homeContainer can NEVER flash through.
        lockClockOverlay.alpha = 1f
        lockClockOverlay.visibility = View.VISIBLE
        setOverlayInteractive(lockClockOverlay, true)

        lockPinOverlay.alpha = 0f
        lockPinOverlay.visibility = View.VISIBLE
        setOverlayInteractive(lockPinOverlay, true)
        pinBackdrop.scaleX = 1.0f
        pinBackdrop.scaleY = 1.0f

        glassUnlockCard.translationY = 180f * density
        glassUnlockCard.scaleX = 0.78f
        glassUnlockCard.scaleY = 0.78f
        glassUnlockCard.alpha = 0f

        clockContent.animate()
            .translationY(-120f * density)
            .scaleX(0.82f)
            .scaleY(0.82f)
            .alpha(0f)
            .setDuration(300L)
            .setInterpolator(decelerate)
            .start()

        pinBackdrop.animate()
            .scaleX(1.12f)
            .scaleY(1.12f)
            .setDuration(480L)
            .setInterpolator(decelerate)
            .setUpdateListener { glassUnlockCard.invalidate() }
            .start()

        lockPinOverlay.animate()
            .alpha(1f)
            .setDuration(260L)
            .setInterpolator(decelerate)
            .withEndAction {
                lockClockOverlay.visibility = View.GONE
                clockContent.translationY = 0f
                clockContent.scaleX = 1f
                clockContent.scaleY = 1f
                clockContent.alpha = 1f
            }
            .start()

        glassUnlockCard.animate()
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(480L)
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

        // Show lockClockOverlay opaque underneath FIRST so homeContainer is never exposed.
        lockClockOverlay.alpha = 1f
        lockClockOverlay.visibility = View.VISIBLE
        setOverlayInteractive(lockClockOverlay, true)
        setOverlayInteractive(lockPinOverlay, false)
        clockContent.translationY = -72f * density
        clockContent.scaleX = 0.88f
        clockContent.scaleY = 0.88f
        clockContent.alpha = 0f

        glassUnlockCard.animate()
            .translationY(140f * density)
            .scaleX(0.84f)
            .scaleY(0.84f)
            .alpha(0f)
            .setDuration(280L)
            .setInterpolator(decelerate)
            .setUpdateListener { glassUnlockCard.invalidate() }
            .start()

        lockPinOverlay.animate()
            .alpha(0f)
            .setDuration(280L)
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

        clockContent.animate()
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(400L)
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

        // Immediately release input/focus interception so Home is responsive on frame 0.
        setOverlayInteractive(lockClockOverlay, false)
        setOverlayInteractive(lockPinOverlay, false)

        homeContainer.alpha = 0f
        homeContainer.scaleX = 0.88f
        homeContainer.scaleY = 0.88f
        homeContainer.translationY = 48f * density
        homeContainer.visibility = View.VISIBLE

        navGlass.translationY = -42f * density
        navGlass.alpha = 0f

        if (activeOverlay != null) {
            if (activeOverlay === lockPinOverlay && glassUnlockCard != null) {
                glassUnlockCard.animate()
                    .scaleX(1.24f)
                    .scaleY(1.24f)
                    .alpha(0f)
                    .setDuration(260L)
                    .setInterpolator(decelerate)
                    .start()
            }
            activeOverlay.animate()
                .alpha(0f)
                .setDuration(280L)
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
            .translationY(0f)
            .setDuration(320L)
            .setInterpolator(decelerate)
            .withEndAction {
                navGlass.invalidate()
                onShown()
            }
            .start()

        navGlass.animate()
            .translationY(0f)
            .alpha(1f)
            .setStartDelay(50L)
            .setDuration(300L)
            .setInterpolator(overshoot)
            .withEndAction { navGlass.invalidate() }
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
        setOverlayInteractive(lockPinOverlay, false)

        lockClockOverlay.alpha = 0f
        lockClockOverlay.scaleX = 1.08f
        lockClockOverlay.scaleY = 1.08f
        lockClockOverlay.visibility = View.VISIBLE
        setOverlayInteractive(lockClockOverlay, true)

        lockClockOverlay.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(380L)
            .setInterpolator(decelerate)
            .withEndAction {
                homeContainer.visibility = View.INVISIBLE
                onShown()
            }
            .start()
    }

    fun animateTabPaneIn(pane: View, direction: Int = 1, glassToInvalidate: View? = null) {
        val density = pane.resources.displayMetrics.density
        pane.animate().cancel()
        pane.alpha = 0f
        pane.translationX = direction * 76f * density
        pane.scaleX = 0.95f
        pane.scaleY = 0.95f
        pane.visibility = View.VISIBLE
        pane.animate()
            .alpha(1f)
            .translationX(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(320L)
            .setInterpolator(softOvershoot)
            .setUpdateListener { glassToInvalidate?.invalidate() }
            .start()
    }

    /**
     * Smooth fluid return animation when closing an external app back into PIC.
     */
    fun animateAppCloseReturn(
        homeContainer: View,
        activePane: View?,
        navGlass: View
    ) {
        val density = homeContainer.resources.displayMetrics.density
        homeContainer.animate().cancel()
        navGlass.animate().cancel()
        activePane?.animate()?.cancel()

        homeContainer.scaleX = 1.12f
        homeContainer.scaleY = 1.12f
        homeContainer.alpha = 0.32f
        homeContainer.animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(380L)
            .setInterpolator(decelerate)
            .setUpdateListener { navGlass.invalidate() }
            .start()

        activePane?.apply {
            scaleX = 0.94f
            scaleY = 0.94f
            translationY = 18f * density
            animate()
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(400L)
                .setInterpolator(softOvershoot)
                .start()
        }

        navGlass.translationY = -22f * density
        navGlass.animate()
            .translationY(0f)
            .setDuration(380L)
            .setInterpolator(OvershootInterpolator(1.0f))
            .setUpdateListener { navGlass.invalidate() }
            .start()
    }

    private fun setOverlayInteractive(view: View, interactive: Boolean) {
        view.isClickable = interactive
        view.isFocusable = interactive
        (view as? ViewGroup)?.descendantFocusability = if (interactive) {
            ViewGroup.FOCUS_AFTER_DESCENDANTS
        } else {
            ViewGroup.FOCUS_BLOCK_DESCENDANTS
        }
    }

    private fun cancelAll(vararg views: View) {
        for (v in views) v.animate().cancel()
    }
}
