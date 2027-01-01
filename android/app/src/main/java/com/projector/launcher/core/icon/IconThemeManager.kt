package com.projector.launcher.core.icon

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import com.projector.launcher.core.AppEntry
import com.projector.launcher.core.AppIconStyle
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale

/**
 * Manages custom per-app icon overrides AND one-time pure Black & White (zero grey) icon
 * conversion saved permanently to disk (`filesDir/custom_icons`).
 */
class IconThemeManager(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val iconsDir = File(appContext.filesDir, "custom_icons").apply { mkdirs() }

    fun hasCustomIcon(packageName: String): Boolean = customFile(packageName).exists()

    fun isInverted(packageName: String): Boolean = prefs.getBoolean(KEY_INVERT_PREFIX + packageName, false)

    fun isForcedBw(packageName: String): Boolean = prefs.getBoolean(KEY_FORCE_BW_PREFIX + packageName, false)

    fun toggleInvert(packageName: String): Boolean {
        val next = !isInverted(packageName)
        prefs.edit().putBoolean(KEY_INVERT_PREFIX + packageName, next).apply()
        deleteCachedBw(packageName)
        return next
    }

    fun saveCustomIcon(packageName: String, uri: Uri): Boolean {
        return try {
            val raw = appContext.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return false
            val scaled = Bitmap.createScaledBitmap(raw, ICON_SIZE_PX, ICON_SIZE_PX, true)
            if (scaled !== raw) raw.recycle()
            FileOutputStream(customFile(packageName)).use { out ->
                scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            scaled.recycle()
            deleteCachedBw(packageName)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun forcePureBw(packageName: String, original: Drawable?, darkForeground: Boolean): Boolean {
        val src = original ?: return false
        prefs.edit().putBoolean(KEY_FORCE_BW_PREFIX + packageName, true).apply()
        deleteCachedBw(packageName)
        val bmp = generateAndSaveBw(packageName, src, darkForeground)
        val ok = bmp != null
        bmp?.recycle()
        return ok
    }

    fun resetAppIcon(packageName: String) {
        customFile(packageName).delete()
        deleteCachedBw(packageName)
        prefs.edit()
            .remove(KEY_INVERT_PREFIX + packageName)
            .remove(KEY_FORCE_BW_PREFIX + packageName)
            .apply()
    }

    fun preConvertAllToPureBw(
        apps: List<AppEntry>,
        iconProvider: (String) -> Drawable?,
        darkForeground: Boolean
    ): Int {
        var converted = 0
        for (app in apps) {
            val src = iconProvider(app.packageName) ?: continue
            val bmp = generateAndSaveBw(app.packageName, src, darkForeground)
            if (bmp != null) {
                bmp.recycle()
                converted++
            }
        }
        return converted
    }

    /**
     * Resolves the icon drawable to display. Returns `(drawable, isThemedPureBwOrCustom)`.
     */
    fun resolveThemedDrawable(
        packageName: String,
        original: Drawable?,
        style: AppIconStyle,
        isLightTheme: Boolean
    ): Pair<Drawable?, Boolean> {
        val custom = customFile(packageName)
        if (custom.exists() && style == AppIconStyle.ORIGINAL && !isForcedBw(packageName)) {
            val bmp = BitmapFactory.decodeFile(custom.absolutePath)
            if (bmp != null) return BitmapDrawable(appContext.resources, bmp) to true
        }

        val shouldBw = isForcedBw(packageName) || style != AppIconStyle.ORIGINAL
        if (!shouldBw) return original to false

        val darkForeground = when (style) {
            AppIconStyle.BLACK_BW -> true
            AppIconStyle.WHITE_BW -> false
            AppIconStyle.AUTO_BW, AppIconStyle.ORIGINAL -> isLightTheme
        }

        val targetFile = bwFile(packageName, darkForeground)
        if (targetFile.exists()) {
            val cached = BitmapFactory.decodeFile(targetFile.absolutePath)
            if (cached != null) return BitmapDrawable(appContext.resources, cached) to true
        }

        val sourceDrawable = if (custom.exists()) {
            BitmapFactory.decodeFile(custom.absolutePath)?.let { BitmapDrawable(appContext.resources, it) } ?: original
        } else {
            original
        } ?: return null to false

        val generated = generateAndSaveBw(packageName, sourceDrawable, darkForeground)
        return if (generated != null) {
            BitmapDrawable(appContext.resources, generated) to true
        } else {
            original to false
        }
    }

    fun getStatusBadge(packageName: String): String {
        val parts = mutableListOf<String>()
        if (hasCustomIcon(packageName)) parts.add("Custom")
        if (isForcedBw(packageName)) parts.add("B&W")
        if (isInverted(packageName)) parts.add("Inv")
        return if (parts.isEmpty()) "Default" else parts.joinToString(" · ")
    }

    private fun generateAndSaveBw(packageName: String, drawable: Drawable, darkForeground: Boolean): Bitmap? {
        val fgColor = if (darkForeground) Color.BLACK else Color.WHITE
        val bgColor = 0x00000000 // Transparent backing so card background stays pure black or pure white!
        val invert = isInverted(packageName)

        // Prefer native Android 13+ AdaptiveIconDrawable monochrome glyph when available.
        val renderTarget: Drawable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            drawable is AdaptiveIconDrawable &&
            drawable.monochrome != null
        ) {
            drawable.monochrome!!
        } else {
            drawable
        }

        return try {
            val bmp = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val prev = renderTarget.copyBounds()
            renderTarget.setBounds(0, 0, ICON_SIZE_PX, ICON_SIZE_PX)
            renderTarget.draw(canvas)
            renderTarget.bounds = prev

            val pixels = IntArray(ICON_SIZE_PX * ICON_SIZE_PX)
            bmp.getPixels(pixels, 0, ICON_SIZE_PX, 0, 0, ICON_SIZE_PX, ICON_SIZE_PX)
            val outPixels = MonochromeIconConverter.binarizePixelsPureBw(
                pixels = pixels,
                width = ICON_SIZE_PX,
                height = ICON_SIZE_PX,
                foregroundArgb = fgColor,
                backgroundArgb = bgColor,
                invert = invert
            )
            bmp.setPixels(outPixels, 0, ICON_SIZE_PX, 0, 0, ICON_SIZE_PX, ICON_SIZE_PX)

            FileOutputStream(bwFile(packageName, darkForeground)).use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            bmp
        } catch (_: Exception) {
            null
        }
    }

    private fun customFile(packageName: String): File = File(iconsDir, "custom_${safeKey(packageName)}.png")

    private fun bwFile(packageName: String, darkForeground: Boolean): File {
        val tone = if (darkForeground) "blk" else "wht"
        return File(iconsDir, "bw_${safeKey(packageName)}_$tone.png")
    }

    private fun deleteCachedBw(packageName: String) {
        bwFile(packageName, darkForeground = true).delete()
        bwFile(packageName, darkForeground = false).delete()
    }

    private fun safeKey(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.take(10).joinToString("") { "%02x".format(Locale.ROOT, it) }
    }

    companion object {
        private const val PREFS_NAME = "projector_icon_editor"
        private const val KEY_INVERT_PREFIX = "invert_"
        private const val KEY_FORCE_BW_PREFIX = "force_bw_"
        private const val ICON_SIZE_PX = 192
    }
}
