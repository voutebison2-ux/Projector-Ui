package com.projector.launcher.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.core.content.ContextCompat
import com.projector.launcher.R
import com.projector.launcher.core.browser.WebAppStore
import com.projector.launcher.core.browser.WebAppUrl
import com.projector.launcher.core.icon.IconThemeManager
import java.util.Calendar

data class AppVisual(
    val drawable: Drawable?,
    val isBanner: Boolean,
    val dominantColor: Int
)

class AppRepository(
    private val context: Context,
    private val iconManager: IconThemeManager? = null
) {

    private val packageManager: PackageManager = context.packageManager
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val webAppStore = WebAppStore(context.applicationContext)
    private val iconCache = LruCache<String, Drawable>(MAX_CACHED_ICONS)
    private val visualCache = LruCache<String, AppVisual>(MAX_CACHED_ICONS)

    fun loadInstalledApps(): List<AppEntry> {
        val entries = linkedMapOf<String, AppEntry>()
        val pinned = getPinnedPackages()
        val hidden = getHiddenPackages()

        // Prefer Leanback/TV activities first so isTvApp stays true when an app declares both.
        queryActivities(Intent.CATEGORY_LEANBACK_LAUNCHER, isTvApp = true, pinned = pinned, hidden = hidden, into = entries)
        queryActivities(Intent.CATEGORY_LAUNCHER, isTvApp = false, pinned = pinned, hidden = hidden, into = entries)

        // Include built-in PIC apps (Browser, Gallery, File Explorer, Storage, Phone Remote) with their own icons.
        for (spec in BuiltinApps.all) {
            if (spec.packageName in hidden || entries.containsKey(spec.packageName)) continue
            entries[spec.packageName] = AppEntry(
                packageName = spec.packageName,
                label = spec.label,
                category = spec.category,
                isTvApp = true,
                lastLaunchedAt = getLastLaunchTime(spec.packageName),
                launchCount = getLaunchCount(spec.packageName),
                isPinned = spec.packageName in pinned
            )
        }

        // Include user-saved website apps (`pic.webapp.*`).
        for (webApp in webAppStore.list()) {
            val pkg = WebAppUrl.makePackageId(webApp.id)
            if (pkg in hidden || entries.containsKey(pkg)) continue
            entries[pkg] = AppEntry(
                packageName = pkg,
                label = webApp.name,
                category = AppCategory.STREAMING,
                isTvApp = true,
                lastLaunchedAt = getLastLaunchTime(pkg),
                launchCount = getLaunchCount(pkg),
                isPinned = pkg in pinned
            )
        }

        return AppClassifier.sortApps(entries.values.toList())
    }

    fun getAppIcon(packageName: String): Drawable? {
        iconCache.get(packageName)?.let { return it }
        BuiltinApps.find(packageName)?.let { spec ->
            return ContextCompat.getDrawable(context, spec.iconRes)?.also {
                iconCache.put(packageName, it)
            }
        }
        if (WebAppUrl.isWebApp(packageName)) {
            return ContextCompat.getDrawable(context, R.drawable.ic_app_webapp)?.also {
                iconCache.put(packageName, it)
            }
        }
        return try {
            val drawable = packageManager.getApplicationIcon(packageName)
            iconCache.put(packageName, drawable)
            drawable
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    /**
     * Prefers the real Android TV 16:9 banner when the app ships one. Otherwise returns the
     * standard app icon plus a sleek darkened dominant brand color so square icons NEVER crop.
     */
    fun getAppVisual(
        packageName: String,
        iconStyle: AppIconStyle = AppIconStyle.ORIGINAL,
        isLightTheme: Boolean = false
    ): AppVisual {
        val cacheKey = "$packageName|${iconStyle.name}|$isLightTheme"
        visualCache.get(cacheKey)?.let { return it }

        val mgr = iconManager
        val originalIcon = getAppIcon(packageName)
        if (mgr != null && (iconStyle != AppIconStyle.ORIGINAL || mgr.hasCustomIcon(packageName) || mgr.isForcedBw(packageName))) {
            val (themed, applied) = mgr.resolveThemedDrawable(packageName, originalIcon, iconStyle, isLightTheme)
            if (applied && themed != null) {
                val isBw = iconStyle != AppIconStyle.ORIGINAL || mgr.isForcedBw(packageName)
                val darkBg = when (iconStyle) {
                    AppIconStyle.BLACK_BW -> false
                    AppIconStyle.WHITE_BW -> true
                    else -> !isLightTheme
                }
                val pureBg = if (isBw) {
                    if (darkBg) Color.BLACK else Color.WHITE
                } else {
                    Color.rgb(24, 30, 42)
                }
                val visual = AppVisual(drawable = themed, isBanner = false, dominantColor = pureBg)
                visualCache.put(cacheKey, visual)
                return visual
            }
        }

        BuiltinApps.find(packageName)?.let { spec ->
            val cardColor = if (isLightTheme) blendWithWhite(spec.brandColor, 0.78f) else spec.brandColor
            val visual = AppVisual(drawable = originalIcon, isBanner = false, dominantColor = cardColor)
            visualCache.put(cacheKey, visual)
            return visual
        }

        webAppStore.findByPackage(packageName)?.let { webApp ->
            val cardColor = if (isLightTheme) blendWithWhite(webApp.color, 0.78f) else webApp.color
            val visual = AppVisual(drawable = originalIcon, isBanner = false, dominantColor = cardColor)
            visualCache.put(cacheKey, visual)
            return visual
        }

        val banner = try {
            val leanbackComp = packageManager.getLeanbackLaunchIntentForPackage(packageName)?.component
            (if (leanbackComp != null) packageManager.getActivityBanner(leanbackComp) else null)
                ?: packageManager.getApplicationBanner(packageName)
        } catch (_: Exception) {
            null
        }

        val visual = if (banner != null) {
            AppVisual(drawable = banner, isBanner = true, dominantColor = if (isLightTheme) Color.rgb(230, 236, 245) else Color.rgb(24, 30, 42))
        } else {
            val isWide = originalIcon != null && originalIcon.intrinsicWidth > 0 && originalIcon.intrinsicHeight > 0 &&
                originalIcon.intrinsicWidth > (originalIcon.intrinsicHeight * 1.35f)
            val baseColor = if (!isWide && originalIcon != null) sampleDominantBrandColor(originalIcon) else Color.rgb(28, 34, 48)
            val domColor = if (isLightTheme && !isWide) blendWithWhite(baseColor, 0.80f) else baseColor
            AppVisual(drawable = originalIcon, isBanner = isWide, dominantColor = domColor)
        }
        visualCache.put(cacheKey, visual)
        return visual
    }

    fun evictVisualCache() {
        visualCache.evictAll()
    }

    private fun blendWithWhite(color: Int, whiteWeight: Float): Int {
        val inv = 1f - whiteWeight
        val r = (Color.red(color) * inv + 255f * whiteWeight).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * inv + 255f * whiteWeight).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * inv + 255f * whiteWeight).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun sampleDominantBrandColor(drawable: Drawable): Int {
        return try {
            val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val prev = drawable.copyBounds()
            drawable.setBounds(0, 0, 16, 16)
            drawable.draw(canvas)
            drawable.bounds = prev

            var rSum = 0L; var gSum = 0L; var bSum = 0L; var count = 0
            for (y in 0 until 16) {
                for (x in 0 until 16) {
                    val c = bmp.getPixel(x, y)
                    val a = (c ushr 24) and 0xFF
                    if (a < 180) continue
                    val r = (c shr 16) and 0xFF
                    val g = (c shr 8) and 0xFF
                    val b = c and 0xFF
                    val maxC = maxOf(r, g, b)
                    val minC = minOf(r, g, b)
                    // Skip near-white/black neutral pixels so vibrant brand hues win.
                    if (maxC > 240 && minC > 220) continue
                    if (maxC < 24) continue
                    val wt = if (maxC - minC > 35) 3 else 1
                    rSum += r * wt; gSum += g * wt; bSum += b * wt
                    count += wt
                }
            }
            bmp.recycle()
            if (count == 0) {
                Color.rgb(30, 36, 52)
            } else {
                // Darken slightly so centered icons pop crisply against the card.
                val r = ((rSum / count) * 0.56f).toInt().coerceIn(22, 160)
                val g = ((gSum / count) * 0.56f).toInt().coerceIn(22, 160)
                val b = ((bSum / count) * 0.56f).toInt().coerceIn(22, 160)
                Color.rgb(r, g, b)
            }
        } catch (_: Exception) {
            Color.rgb(30, 36, 52)
        }
    }

    fun getLaunchIntent(packageName: String): Intent? {
        val intent = packageManager.getLeanbackLaunchIntentForPackage(packageName)
            ?: packageManager.getLaunchIntentForPackage(packageName)
        return intent?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
    }

    fun recordLaunch(
        packageName: String,
        timestampMs: Long = System.currentTimeMillis(),
        hourOfDay: Int = Calendar.getInstance().apply { timeInMillis = timestampMs }.get(Calendar.HOUR_OF_DAY),
        isStartupContext: Boolean = false
    ) {
        val nextCount = getLaunchCount(packageName) + 1
        val period = DayPeriod.periodForHour(hourOfDay)
        val nextPeriodCount = getPeriodLaunchCount(packageName, period) + 1
        val editor = prefs.edit()
            .putLong(KEY_LAST_LAUNCH_PREFIX + packageName, timestampMs)
            .putInt(KEY_LAUNCH_COUNT_PREFIX + packageName, nextCount)
            .putInt(KEY_PERIOD_LAUNCH_PREFIX + period.name + "_" + packageName, nextPeriodCount)
        if (isStartupContext) {
            editor.putInt(KEY_STARTUP_LAUNCH_PREFIX + packageName, getStartupLaunchCount(packageName) + 1)
        }
        editor.apply()
    }

    fun getPeriodLaunchCount(packageName: String, period: DayPeriod): Int {
        return prefs.getInt(KEY_PERIOD_LAUNCH_PREFIX + period.name + "_" + packageName, 0)
    }

    fun getStartupLaunchCount(packageName: String): Int {
        return prefs.getInt(KEY_STARTUP_LAUNCH_PREFIX + packageName, 0)
    }

    fun getLastLaunchTime(packageName: String): Long {
        return prefs.getLong(KEY_LAST_LAUNCH_PREFIX + packageName, 0L)
    }

    fun getLaunchCount(packageName: String): Int {
        return prefs.getInt(KEY_LAUNCH_COUNT_PREFIX + packageName, 0)
    }

    fun isPinned(packageName: String): Boolean = packageName in getPinnedPackages()

    fun togglePin(packageName: String): Boolean {
        val set = getPinnedPackages().toMutableSet()
        val nowPinned = if (set.contains(packageName)) {
            set.remove(packageName)
            false
        } else {
            set.add(packageName)
            true
        }
        prefs.edit().putStringSet(KEY_PINNED_PACKAGES, set).apply()
        return nowPinned
    }

    fun getPinnedPackages(): Set<String> {
        return prefs.getStringSet(KEY_PINNED_PACKAGES, emptySet())?.toSet() ?: emptySet()
    }

    fun hideApp(packageName: String) {
        val set = getHiddenPackages().toMutableSet()
        set.add(packageName)
        prefs.edit().putStringSet(KEY_HIDDEN_PACKAGES, set).apply()
    }

    fun unhideApp(packageName: String) {
        val set = getHiddenPackages().toMutableSet()
        set.remove(packageName)
        prefs.edit().putStringSet(KEY_HIDDEN_PACKAGES, set).apply()
    }

    fun getHiddenPackages(): Set<String> {
        return prefs.getStringSet(KEY_HIDDEN_PACKAGES, emptySet())?.toSet() ?: emptySet()
    }

    fun getOverrideMirroringPackage(): String? {
        return prefs.getString(KEY_OVERRIDE_MIRRORING, null)?.takeIf { it.isNotBlank() }
    }

    fun setOverrideMirroringPackage(packageName: String?) {
        prefs.edit().apply {
            if (packageName.isNullOrBlank()) remove(KEY_OVERRIDE_MIRRORING)
            else putString(KEY_OVERRIDE_MIRRORING, packageName)
        }.apply()
    }

    fun getOverrideHdmiPackage(): String? {
        return prefs.getString(KEY_OVERRIDE_HDMI, null)?.takeIf { it.isNotBlank() }
    }

    fun setOverrideHdmiPackage(packageName: String?) {
        prefs.edit().apply {
            if (packageName.isNullOrBlank()) remove(KEY_OVERRIDE_HDMI)
            else putString(KEY_OVERRIDE_HDMI, packageName)
        }.apply()
    }

    fun findMirroringApp(apps: List<AppEntry>): AppEntry? {
        val overridePkg = getOverrideMirroringPackage()
        if (overridePkg != null) {
            apps.firstOrNull { it.packageName == overridePkg }?.let { return it }
            if (getLaunchIntent(overridePkg) != null) {
                return AppEntry(
                    packageName = overridePkg,
                    label = resolveLabel(overridePkg),
                    category = AppCategory.MIRRORING,
                    isTvApp = true,
                    lastLaunchedAt = getLastLaunchTime(overridePkg),
                    launchCount = getLaunchCount(overridePkg),
                    isPinned = isPinned(overridePkg)
                )
            }
        }
        return apps.firstOrNull { it.category == AppCategory.MIRRORING }
    }

    fun trimMemory() {
        iconCache.evictAll()
        visualCache.evictAll()
    }

    private fun queryActivities(
        category: String,
        isTvApp: Boolean,
        pinned: Set<String>,
        hidden: Set<String>,
        into: MutableMap<String, AppEntry>
    ) {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
        val resolveInfos = packageManager.queryIntentActivities(intent, 0)
        for (info in resolveInfos) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (pkg == context.packageName || pkg in hidden || into.containsKey(pkg)) continue

            val label = info.loadLabel(packageManager)?.toString()?.trim().takeUnless { it.isNullOrEmpty() } ?: pkg
            into[pkg] = AppEntry(
                packageName = pkg,
                label = label,
                category = AppClassifier.classify(pkg, label),
                isTvApp = isTvApp,
                lastLaunchedAt = getLastLaunchTime(pkg),
                launchCount = getLaunchCount(pkg),
                isPinned = pkg in pinned
            )
        }
    }

    private fun resolveLabel(packageName: String): String {
        return try {
            val info = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            packageName
        }
    }

    companion object {
        private const val PREFS_NAME = "projector_launcher_prefs"
        private const val KEY_LAST_LAUNCH_PREFIX = "last_launch_"
        private const val KEY_LAUNCH_COUNT_PREFIX = "launch_count_"
        private const val KEY_PERIOD_LAUNCH_PREFIX = "period_launch_"
        private const val KEY_STARTUP_LAUNCH_PREFIX = "startup_launch_"
        private const val KEY_OVERRIDE_MIRRORING = "override_mirroring_pkg"
        private const val KEY_OVERRIDE_HDMI = "override_hdmi_pkg"
        private const val KEY_PINNED_PACKAGES = "pinned_packages"
        private const val KEY_HIDDEN_PACKAGES = "hidden_packages"
        private const val MAX_CACHED_ICONS = 64
    }
}
