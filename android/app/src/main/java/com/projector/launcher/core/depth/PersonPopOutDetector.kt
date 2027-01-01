package com.projector.launcher.core.depth

import android.graphics.Bitmap
import android.graphics.PointF
import android.media.FaceDetector
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class PersonRegion(
    val centerXNorm: Float,
    val centerYNorm: Float,
    val radiusXNorm: Float,
    val radiusYNorm: Float,
    val hasTopHeadroom: Boolean,
    val depthLayer: Float
)

data class PosterPopOutAnalysis(
    val persons: List<PersonRegion>,
    val canBreakTopEdge: Boolean,
    val personCutouts: List<Bitmap>,
    val cutoutDepths: FloatArray,
    val darkenedBase: Bitmap?
)

/**
 * Person-aware multi-subject pop-out analyzer using Android's built-in zero-overhead
 * [FaceDetector].
 *
 * Eliminates ugly poster artifacts (like double-vision glasses or ragged side overhangs):
 * - Separates up to 3 detected people into INDEPENDENT feathered head-and-shoulders cutouts
 *   on distinct parallax depth planes (e.g. front person lifts more than back person).
 * - Only allows top-edge breakout when the detected head crown actually sits inside the frame
 *   with clean headroom and isn't cropped off the sides.
 * - For tight close-ups (e.g. Breaking Bad) or non-person posters, cleanly disables breakout
 *   so [com.projector.launcher.ui.PopOutPosterCardView] uses sleek 3D glass card tilt instead.
 */
object PersonPopOutDetector {

    private const val MAX_FACES = 3

    fun analyze(
        poster: Bitmap,
        depthMap: DepthMap,
        threshold: Float = 0.44f
    ): PosterPopOutAnalysis {
        val w = poster.width
        val h = poster.height
        if (w < 40 || h < 40 || poster.isRecycled) {
            return emptyAnalysis()
        }

        val faces = detectFaces(poster)
        if (faces.isEmpty()) {
            return emptyAnalysis()
        }

        val regions = faces.mapIndexed { idx, face ->
            val eyeDist = face.eyeDist
            val cx = face.midX
            val cy = face.midY

            val headRadiusX = (eyeDist * 1.45f).coerceIn(0.11f, 0.34f)
            val headTopY = cy - eyeDist * 1.35f
            val bodyCenterY = cy + eyeDist * 0.85f
            val bodyRadiusY = (eyeDist * 2.7f).coerceIn(0.22f, 0.65f)

            val hasHeadroom = headTopY > 0.06f &&
                cx in 0.16f..0.84f &&
                eyeDist < 0.24f // reject extreme face close-ups cropped across the entire card

            // Largest face = closest foreground layer (1.0), secondary = 0.65, tertiary = 0.38.
            val layer = when (idx) {
                0 -> 1.0f
                1 -> 0.66f
                else -> 0.40f
            }

            PersonRegion(
                centerXNorm = cx,
                centerYNorm = bodyCenterY,
                radiusXNorm = headRadiusX,
                radiusYNorm = bodyRadiusY,
                hasTopHeadroom = hasHeadroom,
                depthLayer = layer
            )
        }

        // Only break out the top edge for people with genuine headroom inside the poster frame.
        val breakable = regions.filter { it.hasTopHeadroom }
        if (breakable.isEmpty()) {
            return PosterPopOutAnalysis(
                persons = regions,
                canBreakTopEdge = false,
                personCutouts = emptyList(),
                cutoutDepths = FloatArray(0),
                darkenedBase = null
            )
        }

        val count = w * h
        val srcPixels = IntArray(count)
        poster.getPixels(srcPixels, 0, w, 0, 0, w, h)
        val rawMask = depthMap.computeForegroundMask(threshold = threshold, feather = 0.14f)
        val maskMap = DepthMap(depthMap.width, depthMap.height, rawMask)
        val invW = if (w > 1) 1f / (w - 1) else 0f
        val invH = if (h > 1) 1f / (h - 1) else 0f

        val cutouts = mutableListOf<Bitmap>()
        val depths = mutableListOf<Float>()

        // Render farthest-to-nearest so closer person draws cleanly on top of farther person.
        val sorted = breakable.sortedBy { it.depthLayer }
        val unionAlpha = FloatArray(count)

        for (person in sorted) {
            val outPixels = IntArray(count)
            val cx = person.centerXNorm
            val cy = person.centerYNorm
            val rx = max(0.08f, person.radiusXNorm)
            val ry = max(0.14f, person.radiusYNorm)

            for (y in 0 until h) {
                val v = y * invH
                val dy = (v - cy) / ry
                val dy2 = dy * dy
                if (dy2 > 1.35f) continue
                val row = y * w
                for (x in 0 until w) {
                    val u = x * invW
                    val dx = (u - cx) / rx
                    val dist = sqrt(dx * dx + dy2)
                    if (dist >= 1.15f) continue

                    // Smooth elliptical feather around head & shoulders.
                    val ellipseT = ((1.12f - dist) / 0.36f).coerceIn(0f, 1f)
                    val ellipseAlpha = ellipseT * ellipseT * (3f - 2f * ellipseT)

                    // Gently combine with geodesic depth so background corners fall off cleanly.
                    val depthAlpha = maskMap.sample(u, v).coerceIn(0.28f, 1f)
                    val a = (ellipseAlpha * depthAlpha).coerceIn(0f, 1f)

                    if (a > 0.02f) {
                        val idx = row + x
                        if (a > unionAlpha[idx]) unionAlpha[idx] = a
                        val c = srcPixels[idx]
                        val outA = (a * 255f).toInt().coerceIn(0, 255)
                        outPixels[idx] = (outA shl 24) or (c and 0x00FFFFFF)
                    }
                }
            }

            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bmp.setPixels(outPixels, 0, w, 0, 0, w, h)
            cutouts.add(bmp)
            depths.add(person.depthLayer)
        }

        // Create a slightly darkened base behind separated cutouts so they pop with zero ghosting.
        val basePixels = IntArray(count)
        for (i in 0 until count) {
            val c = srcPixels[i]
            val dim = 1f - unionAlpha[i] * 0.28f
            val r = (((c shr 16) and 0xFF) * dim).toInt().coerceIn(0, 255)
            val g = (((c shr 8) and 0xFF) * dim).toInt().coerceIn(0, 255)
            val b = ((c and 0xFF) * dim).toInt().coerceIn(0, 255)
            basePixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        val darkened = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        darkened.setPixels(basePixels, 0, w, 0, 0, w, h)

        return PosterPopOutAnalysis(
            persons = regions,
            canBreakTopEdge = true,
            personCutouts = cutouts,
            cutoutDepths = depths.toFloatArray(),
            darkenedBase = darkened
        )
    }

    private data class DetectedFace(val midX: Float, val midY: Float, val eyeDist: Float, val conf: Float)

    private fun detectFaces(poster: Bitmap): List<DetectedFace> {
        // FaceDetector requires RGB_565 and EVEN width.
        val targetW = min(320, poster.width).let { if (it % 2 == 0) it else it - 1 }.coerceAtLeast(32)
        val targetH = ((poster.height.toFloat() / poster.width) * targetW).toInt().coerceAtLeast(32)
        val scaled = Bitmap.createScaledBitmap(poster, targetW, targetH, true)
        val rgb565 = scaled.copy(Bitmap.Config.RGB_565, false)
        if (scaled !== poster) scaled.recycle()

        return try {
            val detector = FaceDetector(targetW, targetH, MAX_FACES)
            val found = arrayOfNulls<FaceDetector.Face>(MAX_FACES)
            val count = detector.findFaces(rgb565, found)
            val mid = PointF()
            val results = mutableListOf<DetectedFace>()

            for (i in 0 until count) {
                val f = found[i] ?: continue
                if (f.confidence() < 0.42f) continue
                f.getMidPoint(mid)
                val cx = (mid.x / targetW).coerceIn(0f, 1f)
                val cy = (mid.y / targetH).coerceIn(0f, 1f)
                val eye = (f.eyesDistance() / targetW).coerceIn(0.04f, 0.5f)
                // Deduplicate overlapping detections.
                if (results.none { abs(it.midX - cx) < 0.12f && abs(it.midY - cy) < 0.12f }) {
                    results.add(DetectedFace(cx, cy, eye, f.confidence()))
                }
            }
            results.sortedByDescending { it.eyeDist }
        } catch (_: Exception) {
            emptyList()
        } finally {
            rgb565.recycle()
        }
    }

    private fun emptyAnalysis() = PosterPopOutAnalysis(
        persons = emptyList(),
        canBreakTopEdge = false,
        personCutouts = emptyList(),
        cutoutDepths = FloatArray(0),
        darkenedBase = null
    )
}
