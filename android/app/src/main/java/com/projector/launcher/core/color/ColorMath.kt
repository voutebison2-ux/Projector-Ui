package com.projector.launcher.core.color

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Result of a calibration. All gains/levels are in display-encoded (gamma) space, 0..1.
 *
 * [warmth] > 0 removes blue, < 0 removes red. [tint] > 0 removes green (toward magenta), < 0 adds it.
 * [roomLight] is ambient light on the screen divided by projector white, when calibrated.
 */
data class ColorProfile(
    val warmth: Float = 0f,
    val tint: Float = 0f,
    val blackLift: Float = 0f,
    val whiteLevel: Float = 1f,
    val saturation: Float = 1f,
    val roomLight: Float = RoomPreset.DIM.ratio
) {
    fun sanitized() = ColorProfile(
        warmth = warmth.finite(0f).coerceIn(-0.35f, 0.35f),
        tint = tint.finite(0f).coerceIn(-0.2f, 0.2f),
        blackLift = blackLift.finite(0f).coerceIn(0f, ColorMath.MAX_LIFT),
        whiteLevel = whiteLevel.finite(1f).coerceIn(0.8f, 1f),
        saturation = saturation.finite(1f).coerceIn(0.8f, 1.5f),
        roomLight = roomLight.finite(RoomPreset.DIM.ratio).coerceIn(0f, ColorMath.MAX_ROOM)
    )

    private fun Float.finite(default: Float) = if (isFinite()) this else default
}

enum class RoomPreset(val label: String, val ratio: Float) {
    DARK("Dark", 0.005f),
    DIM("Dim", 0.05f),
    BRIGHT("Bright", 0.3f)
}

/** Affine RGB transform: out[row] = m[row*4..row*4+2] · rgb + m[row*4+3], everything in 0..1. */
class RgbTransform(val m: FloatArray) {

    init {
        require(m.size == 12)
    }

    fun apply(r: Float, g: Float, b: Float): FloatArray = FloatArray(3) { row ->
        (m[row * 4] * r + m[row * 4 + 1] * g + m[row * 4 + 2] * b + m[row * 4 + 3]).coerceIn(0f, 1f)
    }

    fun lerp(to: RgbTransform, t: Float) = RgbTransform(FloatArray(12) { m[it] + (to.m[it] - m[it]) * t })

    fun distance(other: RgbTransform): Float = m.indices.maxOf { abs(m[it] - other.m[it]) }

    /** android.graphics.ColorMatrix layout; its offsets are 0..255. */
    fun toAndroidMatrix(): FloatArray {
        val out = FloatArray(20)
        for (row in 0..2) {
            for (col in 0..2) out[row * 5 + col] = m[row * 4 + col]
            out[row * 5 + 4] = m[row * 4 + 3] * 255f
        }
        out[18] = 1f
        return out
    }

    /** SurfaceFlinger layout: column-major 4x4, translation in the last four values. */
    fun toSurfaceFlingerMatrix(): FloatArray {
        val out = FloatArray(16)
        for (row in 0..2) {
            for (col in 0..3) out[col * 4 + row] = m[row * 4 + col]
        }
        out[15] = 1f
        return out
    }

    companion object {
        val IDENTITY = RgbTransform(floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f))
    }
}

object ColorMath {
    const val MAX_LIFT = 0.12f
    const val MAX_ROOM = 3f
    private const val MAX_SATURATION = 1.5f
    private const val DISPLAY_GAMMA = 2.2f

    // Smallest luminance step an eye separates from its surroundings (about 2%).
    private const val JND = 0.02f

    // Light the projector itself leaks on black, relative to white (about 500:1).
    private const val BLACK_LEAK = 0.002f

    private const val LUMA_R = 0.2126f
    private const val LUMA_G = 0.7152f
    private const val LUMA_B = 0.0722f

    /** White-balance gains. The strongest channel stays at 1, so no brightness is wasted. */
    fun whiteGains(warmth: Float, tint: Float): FloatArray {
        val r = 1f - max(0f, -warmth) - max(0f, -tint)
        val g = 1f - max(0f, tint)
        val b = 1f - max(0f, warmth) - max(0f, -tint)
        val peak = max(r, max(g, b))
        return floatArrayOf(r / peak, g / peak, b / peak)
    }

    /** Darkest encoded level that can be told apart from black with this much room light. */
    fun visibleBlack(room: Float): Float =
        (JND * (room.coerceIn(0f, MAX_ROOM) + BLACK_LEAK)).pow(1f / DISPLAY_GAMMA)

    /**
     * Shadows rise only by what the room light hides, and color gets stronger to offset the
     * wash-out. When [room] equals the calibrated room, this is exactly the calibration.
     */
    fun transform(profile: ColorProfile, room: Float): RgbTransform {
        val p = profile.sanitized()
        val now = room.coerceIn(0f, MAX_ROOM)
        val lift = (p.blackLift + visibleBlack(now) - visibleBlack(p.roomLight)).coerceIn(0f, MAX_LIFT)
        val sat = (p.saturation * sqrt((1f + now) / (1f + p.roomLight))).coerceIn(0.8f, MAX_SATURATION)
        val gains = whiteGains(p.warmth, p.tint)
        val range = p.whiteLevel - lift
        val luma = floatArrayOf(LUMA_R, LUMA_G, LUMA_B)
        val m = FloatArray(12)
        for (row in 0..2) {
            for (col in 0..2) {
                val s = luma[col] * (1f - sat) + if (row == col) sat else 0f
                m[row * 4 + col] = gains[row] * range * s
            }
            m[row * 4 + 3] = gains[row] * lift
        }
        return RgbTransform(m)
    }

    fun saturationOnly(sat: Float): RgbTransform {
        val luma = floatArrayOf(LUMA_R, LUMA_G, LUMA_B)
        return RgbTransform(FloatArray(12) { i ->
            val row = i / 4
            val col = i % 4
            if (col == 3) 0f else luma[col] * (1f - sat) + if (row == col) sat else 0f
        })
    }

    /** Room light ratio from two exposure-corrected photos of the screen; null when implausible. */
    fun roomFromPhotos(black: Float, white: Float): Float? {
        if (!black.isFinite() || !white.isFinite() || black < 0f || white <= 0f) return null
        val projector = white - black
        if (projector <= 0f) return null
        val ratio = black / projector
        return ratio.takeIf { it <= MAX_ROOM }
    }
}
