package com.projector.launcher.core.depth

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.max
import kotlin.math.roundToInt

data class DetachedDepthLayers(
    val inpaintedBackground: Bitmap,
    val foregroundCutout: Bitmap
)

/**
 * Turns a coarse [DepthMap] into a pixel-sharp iOS-style foreground cutout layer using a
 * fast O(W*H) Joint Guided Filter anchored on the source image luminance, so cutouts snap
 * cleanly to real silhouettes with zero blurry halo/fog over Lock Screen clock digits.
 */
object DepthLayerCompositor {

    /**
     * Separates the foreground subject from the scene AND inpaints the vacated background area
     * using fast O(W*H) 4-way scanline boundary interpolation + masked feather blur, so moving
     * the detached subject in 3D parallax shows ZERO duplication or ghosting underneath.
     */
    fun createDetachedScene(
        source: Bitmap,
        depthMap: DepthMap,
        threshold: Float = 0.44f,
        feather: Float = 0.14f,
        maxDimension: Int = 720
    ): DetachedDepthLayers {
        val largest = max(source.width, source.height)
        val working = if (largest > maxDimension) {
            val scale = maxDimension.toFloat() / largest
            val targetW = (source.width * scale).roundToInt().coerceAtLeast(1)
            val targetH = (source.height * scale).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(source, targetW, targetH, true)
        } else {
            source.copy(Bitmap.Config.ARGB_8888, false)
        }

        val cutout = createForegroundCutout(
            source = working,
            depthMap = depthMap,
            threshold = threshold,
            feather = feather,
            maxDimension = maxDimension
        )

        val w = working.width
        val h = working.height
        val count = w * h
        val bgPixels = IntArray(count)
        val fgPixels = IntArray(count)
        working.getPixels(bgPixels, 0, w, 0, 0, w, h)
        cutout.getPixels(fgPixels, 0, w, 0, 0, w, h)
        if (working !== source) working.recycle()

        // 1. Mark foreground pixels and dilate by 4px so halo fringes are erased.
        val rawMask = BooleanArray(count)
        for (i in 0 until count) {
            rawMask[i] = ((fgPixels[i] ushr 24) and 0xFF) >= 26
        }
        val holeMask = dilateMask(rawMask, w, h, radius = 4)

        // 2. Compute 4-way nearest valid background pixel interpolation (O(W*H)).
        val rOut = FloatArray(count)
        val gOut = FloatArray(count)
        val bOut = FloatArray(count)
        val wSum = FloatArray(count)

        // Left -> Right pass
        for (y in 0 until h) {
            val row = y * w
            var lastValid = -1
            for (x in 0 until w) {
                val idx = row + x
                if (!holeMask[idx]) {
                    lastValid = idx
                } else if (lastValid >= 0) {
                    val dist = x - (lastValid - row)
                    val wt = 1f / (dist + 1f)
                    val c = bgPixels[lastValid]
                    rOut[idx] += ((c shr 16) and 0xFF) * wt
                    gOut[idx] += ((c shr 8) and 0xFF) * wt
                    bOut[idx] += (c and 0xFF) * wt
                    wSum[idx] += wt
                }
            }
        }
        // Right -> Left pass
        for (y in 0 until h) {
            val row = y * w
            var lastValid = -1
            for (x in w - 1 downTo 0) {
                val idx = row + x
                if (!holeMask[idx]) {
                    lastValid = idx
                } else if (lastValid >= 0) {
                    val dist = (lastValid - row) - x
                    val wt = 1f / (dist + 1f)
                    val c = bgPixels[lastValid]
                    rOut[idx] += ((c shr 16) and 0xFF) * wt
                    gOut[idx] += ((c shr 8) and 0xFF) * wt
                    bOut[idx] += (c and 0xFF) * wt
                    wSum[idx] += wt
                }
            }
        }
        // Top -> Bottom pass
        for (x in 0 until w) {
            var lastValid = -1
            var lastY = 0
            for (y in 0 until h) {
                val idx = y * w + x
                if (!holeMask[idx]) {
                    lastValid = idx
                    lastY = y
                } else if (lastValid >= 0) {
                    val dist = y - lastY
                    val wt = 1f / (dist + 1f)
                    val c = bgPixels[lastValid]
                    rOut[idx] += ((c shr 16) and 0xFF) * wt
                    gOut[idx] += ((c shr 8) and 0xFF) * wt
                    bOut[idx] += (c and 0xFF) * wt
                    wSum[idx] += wt
                }
            }
        }
        // Bottom -> Top pass
        for (x in 0 until w) {
            var lastValid = -1
            var lastY = 0
            for (y in h - 1 downTo 0) {
                val idx = y * w + x
                if (!holeMask[idx]) {
                    lastValid = idx
                    lastY = y
                } else if (lastValid >= 0) {
                    val dist = lastY - y
                    val wt = 1f / (dist + 1f)
                    val c = bgPixels[lastValid]
                    rOut[idx] += ((c shr 16) and 0xFF) * wt
                    gOut[idx] += ((c shr 8) and 0xFF) * wt
                    bOut[idx] += (c and 0xFF) * wt
                    wSum[idx] += wt
                }
            }
        }

        // Fallback average color for scenes where an entire edge is masked.
        var avgR = 16; var avgG = 20; var avgB = 28; var avgCount = 0
        var sumR = 0L; var sumG = 0L; var sumB = 0L
        for (i in 0 until count) {
            if (!holeMask[i]) {
                val c = bgPixels[i]
                sumR += (c shr 16) and 0xFF
                sumG += (c shr 8) and 0xFF
                sumB += c and 0xFF
                avgCount++
            }
        }
        if (avgCount > 0) {
            avgR = (sumR / avgCount).toInt()
            avgG = (sumG / avgCount).toInt()
            avgB = (sumB / avgCount).toInt()
        }

        val chR = FloatArray(count)
        val chG = FloatArray(count)
        val chB = FloatArray(count)
        for (i in 0 until count) {
            if (holeMask[i]) {
                val wt = wSum[i]
                if (wt > 0.0001f) {
                    chR[i] = rOut[i] / wt
                    chG[i] = gOut[i] / wt
                    chB[i] = bOut[i] / wt
                } else {
                    chR[i] = avgR.toFloat()
                    chG[i] = avgG.toFloat()
                    chB[i] = avgB.toFloat()
                }
            } else {
                val c = bgPixels[i]
                chR[i] = ((c shr 16) and 0xFF).toFloat()
                chG[i] = ((c shr 8) and 0xFF).toFloat()
                chB[i] = (c and 0xFF).toFloat()
            }
        }

        // 3. Two light separable box-blur passes strictly over the hole pixels so seams vanish.
        val scratch = FloatArray(count)
        val blurR = FloatArray(count)
        val blurG = FloatArray(count)
        val blurB = FloatArray(count)
        repeat(2) {
            boxMean(chR, scratch, blurR, w, h, radius = 6)
            boxMean(chG, scratch, blurG, w, h, radius = 6)
            boxMean(chB, scratch, blurB, w, h, radius = 6)
            for (i in 0 until count) {
                if (holeMask[i]) {
                    chR[i] = blurR[i]
                    chG[i] = blurG[i]
                    chB[i] = blurB[i]
                }
            }
        }

        for (i in 0 until count) {
            if (holeMask[i]) {
                val r = chR[i].roundToInt().coerceIn(0, 255)
                val g = chG[i].roundToInt().coerceIn(0, 255)
                val b = chB[i].roundToInt().coerceIn(0, 255)
                bgPixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }

        val inpainted = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        inpainted.setPixels(bgPixels, 0, w, 0, 0, w, h)
        return DetachedDepthLayers(inpaintedBackground = inpainted, foregroundCutout = cutout)
    }

    private fun dilateMask(src: BooleanArray, w: Int, h: Int, radius: Int): BooleanArray {
        val horiz = BooleanArray(src.size)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val x0 = (x - radius).coerceAtLeast(0)
                val x1 = (x + radius).coerceAtMost(w - 1)
                var hit = false
                for (nx in x0..x1) {
                    if (src[row + nx]) { hit = true; break }
                }
                horiz[row + x] = hit
            }
        }
        val out = BooleanArray(src.size)
        for (y in 0 until h) {
            val y0 = (y - radius).coerceAtLeast(0)
            val y1 = (y + radius).coerceAtMost(h - 1)
            for (x in 0 until w) {
                var hit = false
                for (ny in y0..y1) {
                    if (horiz[ny * w + x]) { hit = true; break }
                }
                out[y * w + x] = hit
            }
        }
        return out
    }

    fun createForegroundCutout(
        source: Bitmap,
        depthMap: DepthMap,
        threshold: Float = 0.52f,
        feather: Float = 0.10f,
        maxDimension: Int = 960
    ): Bitmap {
        val largest = max(source.width, source.height)
        val working = if (largest > maxDimension) {
            val scale = maxDimension.toFloat() / largest
            val targetW = (source.width * scale).roundToInt().coerceAtLeast(1)
            val targetH = (source.height * scale).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(source, targetW, targetH, true)
        } else {
            source
        }

        val width = working.width
        val height = working.height
        val count = width * height
        val pixels = IntArray(count)
        working.getPixels(pixels, 0, width, 0, 0, width, height)
        if (working !== source) {
            working.recycle()
        }

        // 1. Bilinearly upsample the coarse soft mask & extract full-res guidance luminance.
        val rawMask = depthMap.computeForegroundMask(threshold = threshold, feather = feather)
        val maskMap = DepthMap(depthMap.width, depthMap.height, rawMask)
        val guidance = FloatArray(count)
        val coarseP = FloatArray(count)
        val invW = if (width > 1) 1f / (width - 1) else 0f
        val invH = if (height > 1) 1f / (height - 1) else 0f

        for (y in 0 until height) {
            val v = y * invH
            val row = y * width
            for (x in 0 until width) {
                val idx = row + x
                val c = pixels[idx]
                val r = ((c shr 16) and 0xFF) * INV_255
                val g = ((c shr 8) and 0xFF) * INV_255
                val b = (c and 0xFF) * INV_255
                guidance[idx] = 0.299f * r + 0.587f * g + 0.114f * b
                coarseP[idx] = maskMap.sample(x * invW, v)
            }
        }

        // 2. Fast O(W*H) Joint Guided Filter snaps mask edges directly onto image boundaries.
        val refinedAlpha = guidedFilter(
            guide = guidance,
            input = coarseP,
            width = width,
            height = height,
            radius = 4,
            eps = 0.0018f
        )

        // 3. Tighten alpha edges AND solidify clear foreground interiors so bright faces/shirts
        //    never turn translucent and let the Lock Screen clock bleed to the front.
        val solidFloor = (threshold + 0.09f).coerceAtMost(0.95f)
        for (y in 0 until height) {
            val v = y * invH
            val row = y * width
            for (x in 0 until width) {
                val idx = row + x
                val rawDepth = depthMap.sample(x * invW, v)
                val alphaFactor = if (rawDepth >= solidFloor) {
                    1f
                } else {
                    val t = ((refinedAlpha[idx] - 0.16f) / 0.62f).coerceIn(0f, 1f)
                    t * t * (3f - 2f * t)
                }
                val color = pixels[idx]
                val origA = (color ushr 24) and 0xFF
                val newA = (origA * alphaFactor).toInt().coerceIn(0, 255)
                pixels[idx] = (newA shl 24) or (color and 0x00FFFFFF)
            }
        }

        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        result.setPixels(pixels, 0, width, 0, 0, width, height)
        return result
    }

    private fun guidedFilter(
        guide: FloatArray,
        input: FloatArray,
        width: Int,
        height: Int,
        radius: Int,
        eps: Float
    ): FloatArray {
        val count = width * height
        val scratch = FloatArray(count)
        val meanI = FloatArray(count)
        val meanP = FloatArray(count)
        val prodII = FloatArray(count)
        val prodIP = FloatArray(count)
        val meanII = FloatArray(count)
        val meanIP = FloatArray(count)

        for (i in 0 until count) {
            val g = guide[i]
            prodII[i] = g * g
            prodIP[i] = g * input[i]
        }

        boxMean(guide, scratch, meanI, width, height, radius)
        boxMean(input, scratch, meanP, width, height, radius)
        boxMean(prodII, scratch, meanII, width, height, radius)
        boxMean(prodIP, scratch, meanIP, width, height, radius)

        val a = prodII
        val b = prodIP
        for (i in 0 until count) {
            val mi = meanI[i]
            val mp = meanP[i]
            val varI = (meanII[i] - mi * mi).coerceAtLeast(0f)
            val covIP = meanIP[i] - mi * mp
            val ai = covIP / (varI + eps)
            a[i] = ai
            b[i] = mp - ai * mi
        }

        val meanA = meanII
        val meanB = meanIP
        boxMean(a, scratch, meanA, width, height, radius)
        boxMean(b, scratch, meanB, width, height, radius)

        val out = meanP
        for (i in 0 until count) {
            out[i] = (meanA[i] * guide[i] + meanB[i]).coerceIn(0f, 1f)
        }
        return out
    }

    private fun boxMean(
        input: FloatArray,
        temp: FloatArray,
        output: FloatArray,
        width: Int,
        height: Int,
        radius: Int
    ) {
        val window = radius * 2 + 1
        val invWindow = 1f / window

        for (y in 0 until height) {
            val row = y * width
            var sum = 0f
            for (k in -radius..radius) {
                sum += input[row + k.coerceIn(0, width - 1)]
            }
            for (x in 0 until width) {
                temp[row + x] = sum * invWindow
                val outX = (x - radius).coerceIn(0, width - 1)
                val inX = (x + radius + 1).coerceIn(0, width - 1)
                sum += input[row + inX] - input[row + outX]
            }
        }

        for (x in 0 until width) {
            var sum = 0f
            for (k in -radius..radius) {
                sum += temp[k.coerceIn(0, height - 1) * width + x]
            }
            for (y in 0 until height) {
                output[y * width + x] = sum * invWindow
                val outY = (y - radius).coerceIn(0, height - 1)
                val inY = (y + radius + 1).coerceIn(0, height - 1)
                sum += temp[inY * width + x] - temp[outY * width + x]
            }
        }
    }

    fun createDepthPreviewBitmap(depthMap: DepthMap): Bitmap {
        val bmp = Bitmap.createBitmap(depthMap.width, depthMap.height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(depthMap.values.size)
        for (i in depthMap.values.indices) {
            val v = (depthMap.values[i].coerceIn(0f, 1f) * 255f).toInt()
            pixels[i] = Color.rgb(v, v, v)
        }
        bmp.setPixels(pixels, 0, depthMap.width, 0, 0, depthMap.width, depthMap.height)
        return bmp
    }

    /**
     * Clean, atmospheric twilight alpine wallpaper (layered misty peaks, starlight sky,
     * foreground summit peaking cleanly across the lower edge of the Lock Screen clock).
     */
    fun createDemoWallpaper(width: Int = 960, height: Int = 540): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Twilight sky gradient.
        paint.shader = LinearGradient(
            0f, 0f, 0f, height * 0.72f,
            intArrayOf(
                Color.rgb(10, 18, 38),
                Color.rgb(26, 44, 78),
                Color.rgb(86, 78, 108),
                Color.rgb(198, 126, 104)
            ),
            floatArrayOf(0f, 0.40f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)

        // Subtle starfield in upper sky.
        paint.shader = null
        val starCoords = floatArrayOf(
            0.08f, 0.10f, 0.16f, 0.18f, 0.24f, 0.08f, 0.34f, 0.14f, 0.44f, 0.06f,
            0.60f, 0.09f, 0.71f, 0.15f, 0.80f, 0.07f, 0.89f, 0.17f, 0.94f, 0.11f,
            0.12f, 0.26f, 0.29f, 0.22f, 0.67f, 0.23f, 0.84f, 0.26f
        )
        for (i in starCoords.indices step 2) {
            paint.color = Color.argb(120 + (i * 7 % 100), 235, 242, 255)
            val radius = if (i % 4 == 0) 1.6f else 1.1f
            canvas.drawCircle(width * starCoords[i], height * starCoords[i + 1], radius, paint)
        }

        // Soft horizon glow low behind the mountain range.
        paint.shader = RadialGradient(
            width * 0.50f, height * 0.58f, width * 0.48f,
            intArrayOf(Color.argb(110, 255, 186, 138), Color.argb(0, 255, 186, 138)),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)

        // Distant hazy alpine range.
        paint.shader = null
        paint.color = Color.rgb(52, 58, 84)
        val far = Path().apply {
            moveTo(0f, height * 0.66f)
            lineTo(width * 0.12f, height * 0.54f)
            lineTo(width * 0.24f, height * 0.60f)
            lineTo(width * 0.36f, height * 0.49f)
            lineTo(width * 0.46f, height * 0.58f)
            lineTo(width * 0.58f, height * 0.47f)
            lineTo(width * 0.72f, height * 0.56f)
            lineTo(width * 0.86f, height * 0.48f)
            lineTo(width.toFloat(), height * 0.59f)
            lineTo(width.toFloat(), height.toFloat())
            lineTo(0f, height.toFloat())
            close()
        }
        canvas.drawPath(far, paint)

        // Mid ridge for layered depth.
        paint.color = Color.rgb(30, 36, 56)
        val mid = Path().apply {
            moveTo(0f, height * 0.74f)
            lineTo(width * 0.16f, height * 0.62f)
            lineTo(width * 0.30f, height * 0.68f)
            lineTo(width * 0.42f, height * 0.56f)
            lineTo(width * 0.54f, height * 0.65f)
            lineTo(width * 0.70f, height * 0.57f)
            lineTo(width * 0.84f, height * 0.66f)
            lineTo(width.toFloat(), height * 0.61f)
            lineTo(width.toFloat(), height.toFloat())
            lineTo(0f, height.toFloat())
            close()
        }
        canvas.drawPath(mid, paint)

        // Prominent foreground summit cleanly overlapping ONLY the lower third of the clock.
        paint.shader = LinearGradient(
            0f, height * 0.32f, 0f, height.toFloat(),
            intArrayOf(Color.rgb(18, 22, 34), Color.rgb(7, 9, 15)),
            null,
            Shader.TileMode.CLAMP
        )
        val heroPeak = Path().apply {
            moveTo(width * 0.10f, height.toFloat())
            lineTo(width * 0.28f, height * 0.66f)
            lineTo(width * 0.37f, height * 0.58f)
            lineTo(width * 0.46f, height * 0.41f)
            lineTo(width * 0.51f, height * 0.33f) // Crisp alpine peak overlapping lower clock digits
            lineTo(width * 0.56f, height * 0.43f)
            lineTo(width * 0.66f, height * 0.56f)
            lineTo(width * 0.75f, height * 0.64f)
            lineTo(width * 0.94f, height.toFloat())
            close()
        }
        canvas.drawPath(heroPeak, paint)

        // Subtle sunlit snow facet on right side of the main summit (very natural, no outline stroke).
        paint.shader = null
        paint.color = Color.argb(58, 255, 206, 174)
        val snowFacet = Path().apply {
            moveTo(width * 0.51f, height * 0.33f)
            lineTo(width * 0.56f, height * 0.43f)
            lineTo(width * 0.61f, height * 0.51f)
            lineTo(width * 0.54f, height * 0.48f)
            lineTo(width * 0.50f, height * 0.53f)
            close()
        }
        canvas.drawPath(snowFacet, paint)

        return bitmap
    }

    private const val INV_255 = 1f / 255f
}
