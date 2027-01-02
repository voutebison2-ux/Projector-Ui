package com.projector.launcher.core

import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Build
import java.io.File
import com.projector.launcher.core.depth.DepthCache
import com.projector.launcher.core.depth.HeuristicDepthEstimator
import com.projector.launcher.core.glass.LiquidGlassBaker
import com.projector.launcher.core.icon.IconThemeManager
import com.projector.launcher.core.lock.LockClockStyle
import com.projector.launcher.core.lock.LockClockStyleStore
import com.projector.launcher.core.lock.LockScreenController
import com.projector.launcher.core.lock.PhoneProximityController
import com.projector.launcher.core.media.LockMediaController
import com.projector.launcher.core.media.SeriesArtworkService
import com.projector.launcher.core.perf.DebugLimitsConfig
import com.projector.launcher.core.perf.DebugLimitsStore
import com.projector.launcher.core.perf.IdleProcessingScheduler
import com.projector.launcher.core.perf.PosterDepthPipeline
import com.projector.launcher.core.perf.PreRenderCacheManager
import com.projector.launcher.core.perf.ProcessingPriority
import com.projector.launcher.core.sleep.SleepTimerController
import com.projector.launcher.core.update.SelfUpdateController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Single cohesive coordinator uniting all projector subsystems:
 * apps/HDMI/mirroring/settings, GitHub self-updater, 2-stage lock screen + PIN pad,
 * One UI + Apple clock customization, real-time uncached depth/matte/glass telemetry,
 * sleep timer, night dimmer, and idle scheduler.
 */
class ProjectorEngine(context: Context) {

    private val appContext = context.applicationContext
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val iconManager = IconThemeManager(appContext)
    val launcher = LauncherController(context, iconManager)
    val updater = SelfUpdateController(context)
    val lockScreen = LockScreenController(appContext)
    val proximity = PhoneProximityController(appContext)
    val lockMedia = LockMediaController(appContext)
    val clockStyleStore = LockClockStyleStore(appContext)
    val wallpapers = WallpaperRepository(appContext)
    val seriesArtCacheDir = File(appContext.cacheDir, "series_art_v2")
    val seriesArtwork = SeriesArtworkService(seriesArtCacheDir)
    val networkBt = InAppNetworkBluetoothController(appContext).apply {
        onDeviceRssi = { addr, rssi -> proximity.onRssiReading(addr, rssi) }
    }
    val debugLimitsStore = DebugLimitsStore(appContext)
    private val _debugLimits = MutableStateFlow(debugLimitsStore.load())
    val debugLimits: StateFlow<DebugLimitsConfig> = _debugLimits.asStateFlow()

    val displayPrefsStore = DisplayPrefsStore(appContext)
    private val _displayPrefs = MutableStateFlow(displayPrefsStore.load())
    val displayPrefs: StateFlow<DisplayPrefs> = _displayPrefs.asStateFlow()

    val scheduler = IdleProcessingScheduler(idleQuietWindowMs = _debugLimits.value.schedulerQuietWindowMs())
    val depthCache = DepthCache(appContext)
    val depthEstimator = HeuristicDepthEstimator()
    val posterPipeline = PosterDepthPipeline(
        estimator = depthEstimator,
        depthCache = depthCache,
        scheduler = scheduler
    )
    val glassBaker = LiquidGlassBaker()
    val preRenderCache = PreRenderCacheManager(appContext)
    val sceneBackdrop = SceneBackdropManager(
        depthEstimator = depthEstimator,
        posterPipeline = posterPipeline,
        glassBaker = glassBaker,
        scheduler = scheduler,
        preRenderCache = preRenderCache
    )

    private val _clockStyle = MutableStateFlow(clockStyleStore.load())
    val clockStyle: StateFlow<LockClockStyle> = _clockStyle.asStateFlow()

    private val _nightDimAlpha = MutableStateFlow(launcher.systemController.getNightDimAlpha())
    val nightDimAlpha: StateFlow<Float> = _nightDimAlpha.asStateFlow()

    private val _depthPreviewEnabled = MutableStateFlow(false)
    val depthPreviewEnabled: StateFlow<Boolean> = _depthPreviewEnabled.asStateFlow()

    private val _wallpapersVersion = MutableStateFlow(0)
    val wallpapersVersion: StateFlow<Int> = _wallpapersVersion.asStateFlow()

    val sleepTimer = SleepTimerController(engineScope) {
        loadActiveWallpaper(forceReload = false)
        lockScreen.lockNow()
    }

    private var idleJob: Job? = null
    private var listenersRegistered = false
    private var networkCallbackRegistered = false
    private var connectivityManager: ConnectivityManager? = null

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> lockScreen.markScreenOffOrPaused()
                Intent.ACTION_TIME_TICK,
                BluetoothAdapter.ACTION_STATE_CHANGED,
                ACTION_VOLUME_CHANGED -> launcher.refreshStatusOnly()
            }
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            launcher.refresh()
        }
    }

    private val wallpaperReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action != ACTION_WALLPAPER_UPDATED) return
            val filename = intent.getStringExtra("filename")
            val option = if (!filename.isNullOrBlank()) {
                wallpapers.findByFilename(filename)
            } else {
                wallpapers.listOptions().firstOrNull { it.filePath != null }
            }
            if (option != null) {
                selectWallpaper(option)
            }
            _wallpapersVersion.value++
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            engineScope.launch {
                launcher.refreshStatusOnly()
                scheduler.enqueue(key = "auto_update_check", priority = ProcessingPriority.BACKGROUND) {
                    updater.checkForUpdate(force = false)
                }
            }
        }

        override fun onLost(network: Network) {
            engineScope.launch {
                launcher.refreshStatusOnly()
            }
        }
    }

    fun lockManually() {
        proximity.notifyManualLock()
        loadActiveWallpaper(forceReload = false)
        lockScreen.lockNow()
    }

    fun updateDebugLimits(transform: (DebugLimitsConfig) -> DebugLimitsConfig) {
        val prev = _debugLimits.value
        val next = transform(prev)
        _debugLimits.value = next
        debugLimitsStore.save(next)
        scheduler.setQuietWindowMs(next.schedulerQuietWindowMs())
        seriesArtwork.setCacheLimit(next.maxArtworkCacheCount())
        if (next.ramLimitMb > 0 && next.ramLimitMb != prev.ramLimitMb) {
            launcher.trimMemory()
            sceneBackdrop.trimMemory()
            if (next.ramLimitMb <= 128) {
                seriesArtwork.trimMemory()
            }
            System.gc()
        }
        if (next.maxWallpaperWidth() != prev.maxWallpaperWidth()) {
            loadActiveWallpaper(forceReload = true)
        }
    }

    fun applyGaimoo1GbSimulation() {
        updateDebugLimits { DebugLimitsConfig.gaimoo1GbSimulation() }
    }

    fun resetDebugLimits() {
        updateDebugLimits { DebugLimitsConfig() }
    }

    fun updateDisplayPrefs(transform: (DisplayPrefs) -> DisplayPrefs) {
        val next = transform(_displayPrefs.value)
        _displayPrefs.value = next
        displayPrefsStore.save(next)
    }

    suspend fun preRenderEverything() {
        preRenderCache.preRenderAll(
            wallpapers = wallpapers,
            seriesArtwork = seriesArtwork,
            depthEstimator = depthEstimator,
            maxWallpaperWidth = _debugLimits.value.maxWallpaperWidth()
        )
    }

    fun scheduleAutoPreRenderWallpaperDepth() {
        scheduler.enqueue(key = "auto_prerender_wallpapers", priority = ProcessingPriority.BACKGROUND) {
            preRenderCache.preRenderWallpapersDepthIfNeeded(
                wallpapers = wallpapers,
                depthEstimator = depthEstimator,
                maxWallpaperWidth = _debugLimits.value.maxWallpaperWidth()
            )
        }
    }

    fun clearPreRenderCache() {
        preRenderCache.clearAll()
    }

    fun updateClockStyle(transform: (LockClockStyle) -> LockClockStyle) {
        val next = transform(_clockStyle.value)
        _clockStyle.value = next
        clockStyleStore.save(next)
    }

    /**
     * Always runs real-time (no cache / no pre-rendering) on Lock Screen wallpapers so
     * actual hardware depth/matte/glass compute timing can be observed live.
     */
    fun loadActiveWallpaper(forceReload: Boolean = false) {
        val option = wallpapers.getActiveOption()
        val currentScene = sceneBackdrop.state.value
        val threshold = wallpapers.getDepthThreshold()
        val alreadyReady = !forceReload &&
            currentScene.backgroundId == option.id &&
            kotlin.math.abs(currentScene.depthThreshold - threshold) < 0.005f &&
            currentScene.wallpaper != null && !currentScene.wallpaper.isRecycled &&
            currentScene.foregroundCutout != null
        if (alreadyReady) return

        val maxW = _debugLimits.value.maxWallpaperWidth()
        val maxH = (maxW * 9) / 16
        val bmp = if (!forceReload && currentScene.backgroundId == option.id &&
            currentScene.wallpaper != null && !currentScene.wallpaper.isRecycled
        ) {
            currentScene.wallpaper
        } else if (!forceReload && option.mediaType == WallpaperMediaType.STATIC_IMAGE) {
            preRenderCache.getCachedScaledWallpaper(option.id)
                ?: wallpapers.loadBitmap(option, maxWidth = maxW, maxHeight = maxH)
        } else {
            wallpapers.loadBitmap(option, maxWidth = maxW, maxHeight = maxH)
        }
        sceneBackdrop.setActiveScene(
            backgroundId = option.id,
            wallpaper = bmp,
            priority = ProcessingPriority.CRITICAL,
            depthThreshold = threshold,
            realTimeNoCache = true
        )
    }

    fun selectWallpaper(option: WallpaperOption) {
        wallpapers.setActiveOption(option)
        val maxW = _debugLimits.value.maxWallpaperWidth()
        val maxH = (maxW * 9) / 16
        val bmp = if (option.mediaType == WallpaperMediaType.STATIC_IMAGE) {
            preRenderCache.getCachedScaledWallpaper(option.id)
                ?: wallpapers.loadBitmap(option, maxWidth = maxW, maxHeight = maxH)
        } else {
            wallpapers.loadBitmap(option, maxWidth = maxW, maxHeight = maxH)
        }
        sceneBackdrop.setActiveScene(
            backgroundId = option.id,
            wallpaper = bmp,
            priority = ProcessingPriority.CRITICAL,
            depthThreshold = wallpapers.getDepthThreshold(),
            realTimeNoCache = true
        )
        _wallpapersVersion.value++
    }

    fun rotateActiveWallpaper(): Int {
        val option = wallpapers.getActiveOption()
        val degrees = wallpapers.rotateNext90(option.id)
        preRenderCache.invalidateWallpaper(option.id)
        loadActiveWallpaper(forceReload = true)
        scheduleAutoPreRenderWallpaperDepth()
        _wallpapersVersion.value++
        return degrees
    }

    fun importWallpaperUri(uri: Uri): WallpaperOption? {
        val imported = wallpapers.importFromUri(uri) ?: return null
        selectWallpaper(imported)
        scheduleAutoPreRenderWallpaperDepth()
        return imported
    }

    fun adjustDepthThreshold(delta: Float): Float {
        val next = wallpapers.setDepthThreshold(wallpapers.getDepthThreshold() + delta)
        val scene = sceneBackdrop.state.value
        val bmp = scene.wallpaper
        val id = scene.backgroundId
        if (bmp != null && !bmp.isRecycled && id != null) {
            sceneBackdrop.setActiveScene(
                backgroundId = id,
                wallpaper = bmp,
                priority = ProcessingPriority.CRITICAL,
                depthThreshold = next,
                realTimeNoCache = true
            )
        }
        return next
    }

    fun toggleDepthPreview(): Boolean {
        val next = !_depthPreviewEnabled.value
        _depthPreviewEnabled.value = next
        return next
    }

    fun cycleNightDim(): Float {
        val next = launcher.systemController.cycleNightDimAlpha()
        _nightDimAlpha.value = next
        return next
    }

    fun notifyUserInteraction() {
        scheduler.notifyUserInteraction()
        if (!lockScreen.state.value.isLocked) {
            resetIdleTimer()
        }
    }

    fun resetIdleTimer() {
        idleJob?.cancel()
        val cfg = lockScreen.getConfig()
        if (!cfg.enabled || lockScreen.state.value.isLocked) return

        idleJob = engineScope.launch {
            delay(cfg.idleTimeoutSeconds * 1_000L)
            if (lockScreen.getConfig().enabled && !lockScreen.state.value.isLocked) {
                loadActiveWallpaper(forceReload = false)
                lockScreen.lockNow()
            }
        }
    }

    fun pauseIdleTimer() {
        idleJob?.cancel()
    }

    fun startListening() {
        if (listenersRegistered) return
        listenersRegistered = true

        val sysFilter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_TIME_TICK)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(ACTION_VOLUME_CHANGED)
        }
        registerReceiverCompat(systemReceiver, sysFilter, exported = false)

        val pkgFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        registerReceiverCompat(packageReceiver, pkgFilter, exported = false)

        val wpFilter = IntentFilter(ACTION_WALLPAPER_UPDATED)
        registerReceiverCompat(wallpaperReceiver, wpFilter, exported = true)
        networkBt.start()

        try {
            val cm = appContext.getSystemService(ConnectivityManager::class.java)
            if (cm != null) {
                connectivityManager = cm
                cm.registerDefaultNetworkCallback(networkCallback)
                networkCallbackRegistered = true
            }
        } catch (_: Exception) {
            networkCallbackRegistered = false
        }
    }

    fun stopListening() {
        if (!listenersRegistered) return
        listenersRegistered = false

        safeUnregister(systemReceiver)
        safeUnregister(packageReceiver)
        safeUnregister(wallpaperReceiver)
        networkBt.stop()
        if (networkCallbackRegistered) {
            try {
                connectivityManager?.unregisterNetworkCallback(networkCallback)
            } catch (_: Exception) {
                // Already unregistered.
            }
            networkCallbackRegistered = false
        }
    }

    fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            launcher.trimMemory()
        }
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            sceneBackdrop.trimMemory()
            seriesArtwork.trimMemory()
        }
    }

    fun shutdown() {
        stopListening()
        proximity.stopMonitoring()
        idleJob?.cancel()
        sleepTimer.cancel()
        scheduler.shutdown()
        sceneBackdrop.trimMemory()
        seriesArtwork.trimMemory()
        launcher.trimMemory()
        sceneBackdrop.state.value.wallpaper?.takeIf { !it.isRecycled }?.recycle()
        engineScope.cancel()
    }

    private fun safeUnregister(receiver: BroadcastReceiver) {
        try {
            appContext.unregisterReceiver(receiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered.
        }
    }

    private fun registerReceiverCompat(receiver: BroadcastReceiver, filter: IntentFilter, exported: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val flag = if (exported) Context.RECEIVER_EXPORTED else Context.RECEIVER_NOT_EXPORTED
            appContext.registerReceiver(receiver, filter, flag)
        } else {
            @Suppress("DEPRECATION")
            appContext.registerReceiver(receiver, filter)
        }
    }

    companion object {
        const val ACTION_WALLPAPER_UPDATED = "com.projector.launcher.ACTION_WALLPAPER_UPDATED"
        private const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
    }
}
