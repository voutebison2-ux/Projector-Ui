package com.projector.launcher.core

import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.drawable.Drawable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Design-agnostic facade connecting any UI layer (native Views, Compose, or WebView bridge)
 * to the projector's installed apps, HDMI sources, AirPlay/mirroring receiver, and system controls.
 */
class LauncherController(private val context: Context) {

    private val appRepository = AppRepository(context.applicationContext)
    private val hdmiController = HdmiController(context.applicationContext, appRepository)
    val systemController = ProjectorSystemController(context.applicationContext)

    private val _state = MutableStateFlow(LauncherState())
    val state: StateFlow<LauncherState> = _state.asStateFlow()

    fun refresh() {
        val apps = appRepository.loadInstalledApps()
        val recentApps = apps.filter { it.lastLaunchedAt > 0L }.take(MAX_RECENT_APPS)
        val mirroringApp = appRepository.findMirroringApp(apps)
        val hdmiSources = hdmiController.listHdmiSources(apps)
        val status = systemController.readSystemStatus()

        _state.value = LauncherState(
            apps = apps,
            recentApps = recentApps,
            mirroringApp = mirroringApp,
            hdmiSources = hdmiSources,
            status = status
        )
    }

    fun refreshStatusOnly() {
        _state.value = _state.value.copy(status = systemController.readSystemStatus())
    }

    fun launchApp(packageName: String): Boolean {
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
    }
}
