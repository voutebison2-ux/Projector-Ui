package com.projector.launcher.core

import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.drawable.Drawable
import com.projector.launcher.core.browser.WebAppEntry
import com.projector.launcher.core.browser.WebAppUrl
import com.projector.launcher.core.icon.IconThemeManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Design-agnostic facade connecting any UI layer (native Views, Compose, or WebView bridge)
 * to the projector's installed apps, HDMI sources, AirPlay/mirroring receiver, and system controls.
 */
class LauncherController(
    private val context: Context,
    iconManager: IconThemeManager? = null
) {

    private val appRepository = AppRepository(context.applicationContext, iconManager)
    private val hdmiController = HdmiController(context.applicationContext, appRepository)
    val systemController = ProjectorSystemController(context.applicationContext)

    var builtinAppLauncher: ((String) -> Boolean)? = null
    var webAppLauncher: ((WebAppEntry) -> Boolean)? = null

    private val _state = MutableStateFlow(LauncherState())
    val state: StateFlow<LauncherState> = _state.asStateFlow()

    fun refresh() {
        val apps = appRepository.loadInstalledApps()
        val recentApps = apps.filter { it.lastLaunchedAt > 0L }
            .sortedByDescending { it.lastLaunchedAt }
            .take(MAX_RECENT_APPS)

        val used = apps
            .filter { it.launchCount > 0 || it.lastLaunchedAt > 0L }
            .sortedWith(
                compareByDescending<AppEntry> { it.launchCount }
                    .thenByDescending { it.lastLaunchedAt }
            )
        val mostUsed = linkedMapOf<String, AppEntry>()
        for (app in used) {
            if (mostUsed.size >= MAX_MOST_USED_APPS) break
            mostUsed[app.packageName] = app
        }
        if (mostUsed.size < MAX_MOST_USED_APPS) {
            val fallback = apps.sortedWith(
                compareByDescending<AppEntry> { it.isPinned }
                    .thenBy { categoryRank(it.category) }
                    .thenByDescending { it.isTvApp }
                    .thenBy { it.label.lowercase() }
            )
            for (app in fallback) {
                if (mostUsed.size >= MAX_MOST_USED_APPS) break
                mostUsed.putIfAbsent(app.packageName, app)
            }
        }

        val mirroringApp = appRepository.findMirroringApp(apps)
        val hdmiSources = hdmiController.listHdmiSources(apps)
        val status = systemController.readSystemStatus()

        _state.value = LauncherState(
            apps = apps,
            recentApps = recentApps,
            mostUsedApps = mostUsed.values.toList(),
            mirroringApp = mirroringApp,
            hdmiSources = hdmiSources,
            status = status
        )
    }

    private fun categoryRank(category: AppCategory): Int = when (category) {
        AppCategory.STREAMING -> 0
        AppCategory.MEDIA -> 1
        AppCategory.MIRRORING -> 2
        AppCategory.HDMI -> 3
        AppCategory.UTILITY -> 4
        AppCategory.OTHER -> 5
    }

    fun refreshStatusOnly() {
        _state.value = _state.value.copy(status = systemController.readSystemStatus())
    }

    fun launchApp(packageName: String): Boolean {
        if (BuiltinApps.isBuiltin(packageName)) {
            val launched = builtinAppLauncher?.invoke(packageName) == true
            if (launched) {
                appRepository.recordLaunch(packageName)
                refresh()
            }
            return launched
        }
        if (WebAppUrl.isWebApp(packageName)) {
            val webApp = appRepository.webAppStore.findByPackage(packageName) ?: return false
            val launched = webAppLauncher?.invoke(webApp) == true
            if (launched) {
                appRepository.recordLaunch(packageName)
                refresh()
            }
            return launched
        }
        val intent = appRepository.getLaunchIntent(packageName) ?: return false
        return try {
            context.startActivity(intent)
            appRepository.recordLaunch(packageName)
            refresh()
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    fun togglePin(packageName: String): Boolean {
        val pinned = appRepository.togglePin(packageName)
        refresh()
        return pinned
    }

    fun hideApp(packageName: String) {
        appRepository.hideApp(packageName)
        refresh()
    }

    fun addWebApp(name: String, rawUrl: String): WebAppEntry? {
        val added = appRepository.webAppStore.add(name, rawUrl) ?: return null
        appRepository.evictVisualCache()
        refresh()
        return added
    }

    fun removeWebApp(packageName: String): Boolean {
        val removed = appRepository.webAppStore.removeByPackage(packageName)
        if (removed) {
            appRepository.evictVisualCache()
            refresh()
        }
        return removed
    }

    fun findWebApp(packageName: String): WebAppEntry? = appRepository.webAppStore.findByPackage(packageName)

    fun launchMirroring(): Boolean {
        val app = _state.value.mirroringApp ?: appRepository.findMirroringApp(_state.value.apps) ?: return false
        return launchApp(app.packageName)
    }

    fun launchHdmi(source: HdmiSource): Boolean {
        val launched = hdmiController.launchHdmi(source)
        if (launched && source.fallbackPackage != null) {
            appRepository.recordLaunch(source.fallbackPackage)
            refresh()
        }
        return launched
    }

    fun openSettings(target: SettingsTarget): Boolean = systemController.openSettings(target)

    fun getAppIcon(packageName: String): Drawable? = appRepository.getAppIcon(packageName)

    fun getAppVisual(
        packageName: String,
        iconStyle: AppIconStyle = AppIconStyle.ORIGINAL,
        isLightTheme: Boolean = false
    ): AppVisual = appRepository.getAppVisual(packageName, iconStyle, isLightTheme)

    fun evictVisualCache() {
        appRepository.evictVisualCache()
    }

    fun setOverrideMirroringPackage(packageName: String?) {
        appRepository.setOverrideMirroringPackage(packageName)
        refresh()
    }

    fun setOverrideHdmiPackage(packageName: String?) {
        appRepository.setOverrideHdmiPackage(packageName)
        refresh()
    }

    fun trimMemory() {
        appRepository.trimMemory()
    }

    companion object {
        private const val MAX_RECENT_APPS = 8
        private const val MAX_MOST_USED_APPS = 8
    }
}
