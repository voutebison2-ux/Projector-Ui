package com.projector.launcher.ui

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Outline
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import kotlin.math.cos
import kotlin.math.sin
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.liquidglass.GlassMaterial
import com.example.liquidglass.LiquidGlassView
import com.projector.launcher.BuildConfig
import com.projector.launcher.R
import com.projector.launcher.core.AppCategory
import com.projector.launcher.core.AppEntry
import com.projector.launcher.core.AppIconStyle
import com.projector.launcher.core.AppLanguage
import com.projector.launcher.core.AppThemeMode
import com.projector.launcher.core.AppVisual
import com.projector.launcher.core.BtDeviceItem
import com.projector.launcher.core.BuiltinApps
import com.projector.launcher.core.DisplayPrefs
import com.projector.launcher.core.InterfaceStyle
import com.projector.launcher.core.LauncherState
import com.projector.launcher.core.ProjectorEngine
import com.projector.launcher.core.SceneBackdropState
import com.projector.launcher.core.ScreensaverMode
import com.projector.launcher.core.SeriesBackdropMode
import com.projector.launcher.core.SettingsTarget
import com.projector.launcher.core.ShowCardItem
import com.projector.launcher.core.ShowCatalog
import com.projector.launcher.core.WallpaperMediaType
import com.projector.launcher.core.WallpaperOption
import com.projector.launcher.core.WifiNetworkItem
import com.projector.launcher.core.audio.LiquidSoundEngine
import com.projector.launcher.core.browser.BrowserAddress
import com.projector.launcher.core.browser.WebAppUrl
import com.projector.launcher.core.color.ColorManager
import com.projector.launcher.core.color.ColorMath
import com.projector.launcher.core.color.ColorService
import com.projector.launcher.core.color.RoomMode
import com.projector.launcher.core.i18n.AppStrings
import com.projector.launcher.core.i18n.PicStrings
import com.projector.launcher.core.recs.RecommendationEngine
import com.projector.launcher.core.recs.StreamingService
import com.projector.launcher.core.depth.DepthLayerCompositor
import com.projector.launcher.core.depth.DetachedDepthLayers
import com.projector.launcher.core.lock.ClockAnchor
import com.projector.launcher.core.lock.ClockColorPreset
import com.projector.launcher.core.lock.ClockDepthMode
import com.projector.launcher.core.lock.ClockFont
import com.projector.launcher.core.lock.ClockLayout
import com.projector.launcher.core.lock.LockClockStyle
import com.projector.launcher.core.lock.LockScreenController
import com.projector.launcher.core.lock.LockScreenState
import com.projector.launcher.core.lock.LockStage
import com.projector.launcher.core.lock.LockoutPolicy
import com.projector.launcher.core.lock.ProximityState
import com.projector.launcher.core.lock.UnlockMode
import com.projector.launcher.core.media.GalleryItem
import com.projector.launcher.core.media.GalleryMediaType
import com.projector.launcher.core.media.GalleryRepository
import com.projector.launcher.core.media.LockMediaState
import com.projector.launcher.core.remote.WebRemoteProtocol
import com.projector.launcher.core.remote.WebRemoteServer
import com.projector.launcher.core.storage.ExplorerEntry
import com.projector.launcher.core.storage.ExplorerEntryKind
import com.projector.launcher.core.storage.FileExplorerRepository
import com.projector.launcher.core.storage.StorageAnalyzer
import com.projector.launcher.core.storage.StorageFormat
import com.projector.launcher.core.weather.WeatherService
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import com.projector.launcher.core.perf.DebugLimitsConfig
import com.projector.launcher.core.perf.DynamicFpsGovernor
import com.projector.launcher.core.perf.GlassBendPreset
import com.projector.launcher.core.perf.GlassPipelineOverride
import com.projector.launcher.core.perf.PreRenderProgress
import com.projector.launcher.core.sleep.SleepTimerState
import com.projector.launcher.core.update.ReleaseInfo
import com.projector.launcher.core.update.UpdateState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * PIC projector launcher (`v2.00.000`):
 * - Real-time `QWEA0/Liquid-Glass-Android` SDF refraction, dispersion & sensor-driven specular
 * - Pre-Render Fast Mode (disk-cached artwork, scaled wallpapers, detached 3D layers & 3× glass)
 * - Universal Search, Optional Live Weather Pill, Built-In Gallery & Storage Manager
 * - Subtle synthesized water/glass UI sounds, low-CPU Screensavers, Liquid Water-Drop HUD
 * - On-device QR-paired Phone Web Remote (0 background threads/sockets when stopped)
 */
class MainActivity : Activity() {

    private enum class HomeTab { HOME, APPS, HDMI, SETTINGS }
    private enum class EditorTab { IMAGE, DEPTH, POSITION, STYLE }
    private enum class SettingsCategory { CONNECTIONS, DISPLAY, APP_SETTINGS, AUDIO }
    private enum class AppFilter(val label: String, val category: AppCategory?) {
        ALL("All", null),
        RECOMMENDED("Recommended", null),
        PINNED("Pinned", null),
        STREAMING("Streaming", AppCategory.STREAMING),
        MEDIA("Media", AppCategory.MEDIA),
        MIRRORING("Mirroring", AppCategory.MIRRORING),
        HDMI("HDMI", AppCategory.HDMI),
        UTILITY("Utility", AppCategory.UTILITY),
        OTHER("Other", AppCategory.OTHER)
    }

    private lateinit var engine: ProjectorEngine
    private lateinit var color: ColorManager
    private lateinit var recommendations: RecommendationEngine
    private var ratingDialog: RatingDialog? = null
    private lateinit var soundEngine: LiquidSoundEngine
    private lateinit var weatherService: WeatherService
    private lateinit var webRemoteServer: WebRemoteServer
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var screensaverView: ScreensaverView
    private lateinit var txtHomeWeather: TextView
    private lateinit var txtLockWeather: TextView
    private lateinit var homeHeaderRow: View
    private lateinit var matteDummyBackdrop: View
    private lateinit var btnSearchBubble: View
    private lateinit var glassSearchBubble: LiquidGlassView
    private lateinit var imgSearchBubbleIcon: ImageView
    private lateinit var expandedSearchBar: View
    private lateinit var imgExpandedSearchIcon: ImageView
    private lateinit var btnCloseSearch: TextView

    // v2 Overlays: Universal Search, Storage Manager, Gallery, Phone Web Remote
    private lateinit var searchOverlay: View
    private lateinit var etUniversalSearch: EditText
    private lateinit var txtSearchEmptyCenter: TextView
    private lateinit var searchResultsScroll: View
    private lateinit var txtSearchStatus: TextView
    private lateinit var txtSearchAppsHeader: TextView
    private lateinit var txtSearchShowsHeader: TextView
    private lateinit var searchAppsScroll: View
    private lateinit var searchShowsScroll: View
    private lateinit var searchAppsContainer: LinearLayout
    private lateinit var searchShowsContainer: LinearLayout
    private lateinit var storageOverlay: View
    private lateinit var storageCard: View
    private lateinit var txtStorageTitle: TextView
    private lateinit var txtStorageAppsHeader: TextView
    private lateinit var txtStorageSummary: TextView
    private lateinit var pbStorageUsage: ProgressBar
    private lateinit var txtCacheBreakdown: TextView
    private lateinit var storageAppsList: LinearLayout
    private lateinit var galleryOverlay: View
    private lateinit var txtGalleryTitle: TextView
    private lateinit var btnGalleryAll: TextView
    private lateinit var btnGalleryPhotos: TextView
    private lateinit var btnGalleryVideos: TextView
    private lateinit var txtGalleryStatus: TextView
    private lateinit var rvGallery: RecyclerView
    private lateinit var galleryViewerOverlay: View
    private lateinit var imgGalleryFull: ImageView
    private lateinit var vvGalleryPlayer: VideoView
    private lateinit var txtViewerTitle: TextView
    private lateinit var btnViewerPlayPause: TextView
    private lateinit var webRemoteOverlay: View
    private lateinit var webRemoteCard: View
    private lateinit var imgRemoteQr: ImageView
    private lateinit var txtRemoteStatus: TextView
    private lateinit var txtRemoteToken: TextView
    private lateinit var txtFilesTitle: TextView
    private lateinit var txtFilesStorageSummary: TextView
    private lateinit var txtIconEditorTitle: TextView
    private var strings: PicStrings = AppStrings.english
    private lateinit var fileExplorerOverlay: View
    private lateinit var filesRootsRow: LinearLayout
    private lateinit var txtFilesPath: TextView
    private lateinit var rvFiles: RecyclerView
    private lateinit var fileTileAdapter: FileTileAdapter
    private var currentExplorerDir: File? = null
    private var currentExplorerRoot: File? = null
    private lateinit var lockoutContainer: View
    private lateinit var imgLockoutIcon: ImageView
    private lateinit var txtLockoutTitle: TextView
    private lateinit var txtLockoutCountdown: TextView
    private var wasLockedOut = false

    private lateinit var galleryAdapter: GalleryAdapter
    private var galleryItems: List<GalleryItem> = emptyList()
    private var filteredGalleryItems: List<GalleryItem> = emptyList()
    private var galleryFilter: GalleryMediaType? = null
    private var currentViewerIndex = -1
    private var viewerPhotoBitmap: Bitmap? = null
    private var remoteQrBitmap: Bitmap? = null
    private var searchJob: Job? = null
    private var idleScreensaverJob: Job? = null
    private var lockoutCountdownJob: Job? = null
    private var lastFastModeState: Boolean = false

    private lateinit var rootFrame: View
    private lateinit var homeBackdropScrim: View
    private lateinit var nonHomeBlurScrim: View
    private lateinit var topBrandBar: View
    private lateinit var topBrandLeft: View
    private lateinit var txtTopBarClock: TextView
    private lateinit var heroClockGroup: View
    private lateinit var txtBrandLogo: TextView
    private lateinit var txtShowsHeader: TextView
    private lateinit var txtMostUsedHeader: TextView
    private lateinit var txtHdmiHeader: TextView
    private lateinit var txtSettingsSidebarHeader: TextView
    private lateinit var homeContainer: View
    private lateinit var homeBackdropLayer: View
    private lateinit var lockWallpaperHost: View
    private lateinit var depthHomeBackdrop: ParallaxDepthView
    private lateinit var paneHomeScroll: ScrollView
    private lateinit var appsFilterRow: LinearLayout
    private lateinit var txtClock: TextView
    private lateinit var txtVersion: TextView
    private lateinit var txtAppsHeader: TextView
    private var headerAtHomeTop: Boolean = true
    private var nonHomeBlurAnimator: android.animation.ValueAnimator? = null
    private var currentBlurRadius: Float = 0f
    private var lastHighConfidencePkg: String? = null
    private lateinit var txtHeroSeriesInfo: TextView
    private lateinit var continueWatchingHero: View
    private lateinit var heroSlideContent: View
    private lateinit var txtHeroEyebrow: TextView
    private lateinit var txtHeroTitle: TextView
    private lateinit var txtHeroMeta: TextView
    private lateinit var pbHeroProgress: ProgressBar
    private lateinit var btnHeroResume: TextView
    private lateinit var heroDotsRow: LinearLayout
    private lateinit var txtHeroScrollCue: TextView
    private var continueWatchingItems: List<ContinueWatchingItem> = emptyList()
    private var activeHeroIndex: Int = 0
    private var homeScrollAnimator: android.animation.ObjectAnimator? = null
    private lateinit var txtWallpaperCount: TextView
    private lateinit var homeHdmiRow: LinearLayout
    private lateinit var hdmiFrostedScrim: View
    private lateinit var hdmiContainer: LinearLayout
    private lateinit var startupSplashOverlay: View
    private lateinit var startupSplashLogo: View
    private lateinit var txtStartupSplashWordmark: TextView
    private lateinit var startupSplashAccentBar: View

    // Real QWEA0 LiquidGlassView instances
    private lateinit var glassNavRail: LiquidGlassView
    private lateinit var glassSettingsSidebar: LiquidGlassView
    private lateinit var glassSettingsDetail: LiquidGlassView
    private lateinit var glassLockMedia: LiquidGlassView
    private lateinit var unlockContentContainer: View
    private lateinit var glassPinDisplay: LiquidGlassView
    private lateinit var glassSwitchChallenge: LiquidGlassView
    private lateinit var pinGlassViews: List<LiquidGlassView>
    private lateinit var glassEditorDock: LiquidGlassView
    private lateinit var allShowsOverlay: View
    private lateinit var iconEditorOverlay: View
    private lateinit var iconEditorActionsBar: View
    private lateinit var txtSelectedIconApp: TextView
    private lateinit var iconEditorList: LinearLayout
    private var editingIconPackage: String? = null
    private var editingIconLabel: String? = null

    // Settings 2-pane UI
    private lateinit var setCats: Map<SettingsCategory, TextView>
    private lateinit var txtSettingsTitle: TextView
    private lateinit var txtSettingsSubtitle: TextView
    private lateinit var wifiConnectBar: View
    private lateinit var txtSelectedSsid: TextView
    private lateinit var etWifiPassword: EditText
    private lateinit var audioVolumeBar: ProgressBar
    private lateinit var settingsDetailScroll: ScrollView
    private lateinit var settingsRowsContainer: LinearLayout

    // Lock / Unlock / Editor
    private lateinit var navTabs: Map<HomeTab, TextView>
    private lateinit var panes: Map<HomeTab, View>
    private lateinit var edTabs: Map<EditorTab, TextView>
    private lateinit var edPanes: Map<EditorTab, View>

    private lateinit var lockClockOverlay: View
    private lateinit var lockPinOverlay: View
    private lateinit var wallpaperOverlay: View
    private lateinit var animatedLockWallpaper: AnimatedWallpaperView
    private lateinit var animatedLockForeground: AnimatedForegroundView
    private lateinit var depthLockView: ParallaxDepthView
    private lateinit var adaptiveClockView: AdaptiveLockClockView
    private lateinit var imgPinBackdrop: ImageView
    private lateinit var imgLockMediaArt: ImageView
    private lateinit var txtLockMediaTitle: TextView
    private lateinit var txtLockMediaSubtitle: TextView
    private lateinit var pbLockMediaProgress: ProgressBar
    private lateinit var btnMediaPlayPause: TextView
    private lateinit var txtPinValue: TextView
    private lateinit var txtPinHint: TextView
    private lateinit var pinKeypadContainer: View
    private lateinit var patternDotsContainer: View
    private lateinit var patternDotsView: PatternDotsLockView
    private lateinit var btnSwitchUnlockChallenge: TextView
    private lateinit var btnClockDepthMode: TextView
    private lateinit var btnClockAnchor: TextView
    private lateinit var btnClockLayout: TextView
    private lateinit var btnClockFont: TextView
    private lateinit var btnClockColor: TextView
    private lateinit var btnToggleDate: TextView
    private var editorOpenedFromSettings = false
    private var anchorSnapActive = true
    private var fileExplorerPickingWallpaper = false

    private lateinit var appsAdapter: AppGridAdapter
    private lateinit var mostUsedAdapter: AppGridAdapter
    private lateinit var showsAdapter: ShowRailAdapter
    private lateinit var allShowsAdapter: ShowRailAdapter
    private lateinit var wallpaperAdapter: WallpaperAdapter

    private val posterBitmaps = mutableMapOf<String, Bitmap>()
    private val wallpaperThumbs = mutableMapOf<String, Bitmap>()
    private var activeBackdropQuery: String? = null
    private var selectedWifiSsid: String? = null
    private var currentTab: HomeTab = HomeTab.HOME
    private var currentSettingsCat: SettingsCategory = SettingsCategory.CONNECTIONS
    private var lastLockStage: LockStage? = null
    private var lastObservedFailedAttempts = 0
    private var networkAutoScanJob: Job? = null
    private var parallaxX = 0f
    private var parallaxY = 0f
    private val dateFormat = SimpleDateFormat("EEE, MMM d", Locale.getDefault())

    private var latestRollbacks: List<ReleaseInfo> = emptyList()
    private var latestUpdateMessage: String = "Current: PIC v${BuildConfig.VERSION_NAME} (Big.Release.Fix)"
    private var animatedDepthJob: Job? = null
    private var homeBackdropDriftJob: Job? = null
    private var dynamicHomeGlassCards: MutableList<LiquidGlassView> = mutableListOf()
    private val seriesDetachedLayers = mutableMapOf<String, DetachedDepthLayers>()
    private var activeSeriesItem: ShowCardItem? = null
    private var activeRawBackdrop: Bitmap? = null
    private var activeRawBackdropKey: String? = null
    private var seriesBackdropJob: Job? = null
    private var lastAppliedThemeMode: AppThemeMode? = null
    private var lastAppliedLanguage: AppLanguage? = null
    private var lastAppliedInterfaceStyle: InterfaceStyle? = null
    private var suppressHeroFocusAutoScroll = false
    private var activeAppFilter: AppFilter = AppFilter.ALL
    private var latestAllApps: List<AppEntry> = emptyList()
    private var returningFromExternalApp = false
    private var homeBaseParallaxX = 0f
    private var homeScrollParallaxY = 0f
    private var homeHoverParallaxX = 0f
    private var homeHoverParallaxY = 0f
    private var lastDynamicInteractionMs = SystemClock.uptimeMillis()
    private val homeDriftStartMs = SystemClock.uptimeMillis()
    private var latestPreRender: PreRenderProgress = PreRenderProgress()
    private var latestSceneCached = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        engine = ProjectorEngine(this)
        engine.launcher.builtinAppLauncher = { pkg -> launchBuiltinApp(pkg) }
        engine.launcher.webAppLauncher = { webApp ->
            returningFromExternalApp = true
            startActivity(BrowserActivity.intent(this, webApp.url))
            true
        }
        color = ColorManager.get(this)
        recommendations = RecommendationEngine.get(this)
        soundEngine = LiquidSoundEngine(engine.displayPrefs.value.uiSoundsEnabled)
        weatherService = WeatherService(this)
        strings = AppStrings.of(engine.displayPrefs.value.language)
        webRemoteServer = WebRemoteServer(
            onCommand = { action, value -> runOnUiThread { handleWebRemoteCommand(action, value) } },
            stateProvider = { buildWebRemoteStateJson() },
            onClientConnected = {
                runOnUiThread {
                    if (!isDestroyed && webRemoteOverlay.visibility == View.VISIBLE) {
                        showToast(strings.remoteConnectedToast)
                        hideWebRemoteOverlay(keepConnectedServer = true)
                    }
                }
            },
            uploadDir = File(cacheDir, "updates"),
            onApkUploaded = { file ->
                runOnUiThread {
                    if (!isDestroyed) installUploadedApk(file)
                }
            }
        )
        webRemoteServer.isFrench = engine.displayPrefs.value.language == AppLanguage.FRENCH
        lastFastModeState = engine.preRenderCache.fastModeEnabled

        bindViews()
        setupLiquidGlass()
        setupRecyclerViews()
        wireNavTabs()
        wireSettingsCategories()
        wireLockAndUnlockOverlays()
        wireLockEditor()

        // Wire phone proximity auto-unlock (triggers fluid transition to Home).
        engine.proximity.onAutoUnlockTriggered = {
            if (engine.lockScreen.state.value.stage == LockStage.CLOCK &&
                wallpaperOverlay.visibility != View.VISIBLE
            ) {
                showToast("Phone nearby — auto-unlocking")
                engine.lockScreen.unlockImmediate()
            }
        }

        // Keep home hidden until unlocked so it NEVER flashes during Lock -> PIN/Dots transitions.
        homeContainer.visibility = View.INVISIBLE
        engine.loadActiveWallpaper(forceReload = true)
        engine.lockScreen.lockNow()
        engine.lockMedia.refresh()
        selectTab(HomeTab.HOME)
        updateHeaderClockPosition(atHomeTop = true, animate = false)
        selectEditorTab(EditorTab.IMAGE)
        selectSettingsCategory(SettingsCategory.CONNECTIONS)
        refreshRecommendedShowsRow()
        engine.scheduleAutoPreRenderWallpaperDepth()
        runStartupSplashAnimation()

        uiScope.launch { engine.launcher.state.collectLatest { renderLauncher(it) } }
        uiScope.launch { engine.lockScreen.state.collectLatest { renderLockState(it) } }
        uiScope.launch { engine.clockStyle.collectLatest { renderClockStyle(it) } }
        uiScope.launch { engine.sceneBackdrop.state.collectLatest { renderScene(it) } }
        uiScope.launch { engine.sleepTimer.state.collectLatest { renderSleepState(it) } }
        uiScope.launch { engine.wallpapersVersion.collectLatest { refreshWallpaperList() } }
        uiScope.launch { engine.proximity.state.collectLatest { renderProximity(it) } }
        uiScope.launch { engine.lockMedia.state.collectLatest { renderLockMedia(it) } }
        uiScope.launch { engine.debugLimits.collectLatest { applyDebugLimits(it) } }
        uiScope.launch { engine.displayPrefs.collectLatest { applyDisplayPrefs(it) } }
        uiScope.launch {
            engine.preRenderCache.progress.collectLatest {
                latestPreRender = it
                if (it.fastModeEnabled != lastFastModeState) {
                    lastFastModeState = it.fastModeEnabled
                    applyDebugLimits(engine.debugLimits.value)
                }
                if (isSettingsShowing(SettingsCategory.APP_SETTINGS)) {
                    renderSettingsCategory()
                }
            }
        }
        ColorLayer.attach(rootFrame, uiScope, color)
        uiScope.launch {
            recommendations.log.collectLatest {
                refreshContinueWatching(triggerBackdrop = false)
                refreshRecommendedShowsRow()
            }
        }
        uiScope.launch {
            engine.lockScreen.state.collectLatest {
                if (it.stage == LockStage.UNLOCKED) askForRating() else ratingDialog?.dismiss()
            }
        }
        uiScope.launch {
            color.status.collectLatest {
                ColorService.update(this@MainActivity, run = it.systemWide && it.calibrated && it.enabled)
                if (isSettingsShowing(SettingsCategory.DISPLAY)) renderSettingsCategory()
            }
        }
        uiScope.launch { engine.networkBt.wifiSummary.collectLatest { if (isSettingsShowing(SettingsCategory.CONNECTIONS)) renderSettingsCategory() } }
        uiScope.launch { engine.networkBt.wifiNetworks.collectLatest { if (isSettingsShowing(SettingsCategory.CONNECTIONS)) renderSettingsCategory() } }
        uiScope.launch { engine.networkBt.btStatus.collectLatest { if (isSettingsShowing(SettingsCategory.CONNECTIONS)) renderSettingsCategory() } }
        uiScope.launch { engine.networkBt.btDevices.collectLatest { if (isSettingsShowing(SettingsCategory.CONNECTIONS)) renderSettingsCategory() } }
        uiScope.launch {
            engine.updater.rollbacks.collectLatest {
                latestRollbacks = it
                if (isSettingsShowing(SettingsCategory.APP_SETTINGS)) renderSettingsCategory()
            }
        }
    }

    private fun runStartupSplashAnimation() {
        val isLight = engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT
        startupSplashOverlay.setBackgroundColor(if (isLight) Color.rgb(238, 242, 248) else Color.rgb(9, 12, 18))
        txtStartupSplashWordmark.setTextColor(if (isLight) Color.rgb(15, 23, 42) else Color.WHITE)
        startupSplashAccentBar.setBackgroundColor(if (isLight) Color.rgb(13, 148, 136) else Color.rgb(142, 225, 198))
        startupSplashOverlay.alpha = 1f
        startupSplashOverlay.isClickable = true
        startupSplashOverlay.isFocusable = false
        startupSplashOverlay.visibility = View.VISIBLE
        startupSplashLogo.alpha = 0f
        startupSplashLogo.scaleX = 0.90f
        startupSplashLogo.scaleY = 0.90f
        rootFrame.post {
            startupSplashLogo.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(150L)
                .withEndAction {
                    startupSplashOverlay.isClickable = false
                    startupSplashOverlay.isFocusable = false
                    startupSplashOverlay.animate()
                        .alpha(0f)
                        .setStartDelay(110L)
                        .setDuration(170L)
                        .withEndAction {
                            startupSplashOverlay.visibility = View.GONE
                            if (engine.lockScreen.state.value.stage == LockStage.UNLOCKED &&
                                currentTab == HomeTab.HOME
                            ) {
                                focusInitialHomeTarget()
                            }
                        }
                        .start()
                }
                .start()
        }
    }

    private fun bindViews() {
        rootFrame = findViewById(R.id.rootFrame)
        homeBackdropScrim = findViewById(R.id.homeBackdropScrim)
        nonHomeBlurScrim = findViewById(R.id.nonHomeBlurScrim)
        topBrandBar = findViewById(R.id.topBrandBar)
        topBrandLeft = findViewById(R.id.topBrandLeft)
        txtTopBarClock = findViewById(R.id.txtTopBarClock)
        heroClockGroup = findViewById(R.id.heroClockGroup)
        txtBrandLogo = findViewById(R.id.txtBrandLogo)
        txtShowsHeader = findViewById(R.id.txtShowsHeader)
        txtMostUsedHeader = findViewById(R.id.txtMostUsedHeader)
        txtHdmiHeader = findViewById(R.id.txtHdmiHeader)
        txtSettingsSidebarHeader = findViewById(R.id.txtSettingsSidebarHeader)
        homeContainer = findViewById(R.id.homeContainer)
        homeBackdropLayer = findViewById(R.id.homeBackdropLayer)
        lockWallpaperHost = findViewById(R.id.lockWallpaperHost)
        depthHomeBackdrop = findViewById(R.id.depthHomeBackdrop)
        paneHomeScroll = findViewById(R.id.paneHome)
        paneHomeScroll.isFocusable = false
        appsFilterRow = findViewById(R.id.appsFilterRow)

        // Slightly enlarged 3D depth backdrop behind Home & Liquid Glass.
        // Hardware layer lets ALL LiquidGlassViews share a single cached GPU texture (huge FPS win!).
        homeBackdropLayer.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        depthHomeBackdrop.depthEffectEnabled = true
        depthHomeBackdrop.parallaxEnabled = true
        depthHomeBackdrop.baseOverscanScale = 1.10f
        depthHomeBackdrop.maxShiftPx = 34f

        paneHomeScroll.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            lastDynamicInteractionMs = SystemClock.uptimeMillis()
            homeScrollParallaxY = -(scrollY / 500f).coerceIn(0f, 0.65f)
            applyHomeBackdropParallax(0f, 0f)
            val fadeRange = (txtHeroSeriesInfo.top.takeIf { it > 0 } ?: 260).toFloat()
            val progress = (scrollY / fadeRange).coerceIn(0f, 1f)
            continueWatchingHero.alpha = 1f - (0.72f * progress)
            continueWatchingHero.translationY = -18f * resources.displayMetrics.density * progress
            val atTop = currentTab == HomeTab.HOME && scrollY < (40 * resources.displayMetrics.density)
            if (atTop != headerAtHomeTop) {
                updateHeaderClockPosition(atTop, animate = true)
            }
        }
        homeContainer.setOnGenericMotionListener { v, event ->
            if (event.action == MotionEvent.ACTION_HOVER_MOVE &&
                engine.lockScreen.state.value.stage == LockStage.UNLOCKED &&
                v.width > 0 && v.height > 0
            ) {
                lastDynamicInteractionMs = SystemClock.uptimeMillis()
                homeHoverParallaxX = (((event.x / v.width) - 0.5f) * 0.7f).coerceIn(-0.45f, 0.45f)
                homeHoverParallaxY = (((event.y / v.height) - 0.5f) * 0.5f).coerceIn(-0.35f, 0.35f)
                applyHomeBackdropParallax(0f, 0f)
            }
            false
        }
        txtClock = findViewById(R.id.txtClock)
        txtVersion = findViewById(R.id.txtVersion)
        txtAppsHeader = findViewById(R.id.txtAppsHeader)
        txtHeroSeriesInfo = findViewById(R.id.txtHeroSeriesInfo)
        continueWatchingHero = findViewById(R.id.continueWatchingHero)
        heroSlideContent = findViewById(R.id.heroSlideContent)
        txtHeroEyebrow = findViewById(R.id.txtHeroEyebrow)
        txtHeroTitle = findViewById(R.id.txtHeroTitle)
        txtHeroMeta = findViewById(R.id.txtHeroMeta)
        pbHeroProgress = findViewById(R.id.pbHeroProgress)
        btnHeroResume = findViewById(R.id.btnHeroResume)
        heroDotsRow = findViewById(R.id.heroDotsRow)
        txtHeroScrollCue = findViewById(R.id.txtHeroScrollCue)
        wireContinueWatchingHero()
        refreshContinueWatching(triggerBackdrop = true)
        txtWallpaperCount = findViewById(R.id.txtWallpaperCount)
        homeHdmiRow = findViewById(R.id.homeHdmiRow)
        hdmiFrostedScrim = findViewById(R.id.hdmiFrostedScrim)
        hdmiContainer = findViewById(R.id.hdmiContainer)
        startupSplashOverlay = findViewById(R.id.startupSplashOverlay)
        startupSplashLogo = findViewById(R.id.startupSplashLogo)
        txtStartupSplashWordmark = findViewById(R.id.txtStartupSplashWordmark)
        startupSplashAccentBar = findViewById(R.id.startupSplashAccentBar)

        glassNavRail = findViewById(R.id.glassNavRail)
        glassSettingsSidebar = findViewById(R.id.glassSettingsSidebar)
        glassSettingsDetail = findViewById(R.id.glassSettingsDetail)
        glassLockMedia = findViewById(R.id.glassLockMedia)
        unlockContentContainer = findViewById(R.id.unlockContentContainer)
        glassPinDisplay = findViewById(R.id.glassPinDisplay)
        glassSwitchChallenge = findViewById(R.id.glassSwitchChallenge)
        glassEditorDock = findViewById(R.id.glassEditorDock)
        allShowsOverlay = findViewById(R.id.allShowsOverlay)
        iconEditorOverlay = findViewById(R.id.iconEditorOverlay)
        iconEditorActionsBar = findViewById(R.id.iconEditorActionsBar)
        txtSelectedIconApp = findViewById(R.id.txtSelectedIconApp)
        iconEditorList = findViewById(R.id.iconEditorList)
        wireIconEditorOverlay()
        pinGlassViews = listOf(
            findViewById(R.id.key0), findViewById(R.id.key1), findViewById(R.id.key2),
            findViewById(R.id.key3), findViewById(R.id.key4), findViewById(R.id.key5),
            findViewById(R.id.key6), findViewById(R.id.key7), findViewById(R.id.key8),
            findViewById(R.id.key9), findViewById(R.id.keyBack), findViewById(R.id.keyDel),
            glassPinDisplay, glassSwitchChallenge
        )

        txtSettingsTitle = findViewById(R.id.txtSettingsTitle)
        txtSettingsSubtitle = findViewById(R.id.txtSettingsSubtitle)
        wifiConnectBar = findViewById(R.id.wifiConnectBar)
        txtSelectedSsid = findViewById(R.id.txtSelectedSsid)
        etWifiPassword = findViewById(R.id.etWifiPassword)
        audioVolumeBar = findViewById(R.id.audioVolumeBar)
        settingsDetailScroll = findViewById(R.id.settingsDetailScroll)
        settingsRowsContainer = findViewById(R.id.settingsRowsContainer)

        lockClockOverlay = findViewById(R.id.lockClockOverlay)
        lockPinOverlay = findViewById(R.id.lockPinOverlay)
        wallpaperOverlay = findViewById(R.id.wallpaperOverlay)
        animatedLockWallpaper = findViewById(R.id.animatedLockWallpaper)
        animatedLockForeground = findViewById(R.id.animatedLockForeground)
        depthLockView = findViewById(R.id.depthLockView)
        adaptiveClockView = findViewById(R.id.adaptiveClockView)
        imgPinBackdrop = findViewById(R.id.imgPinBackdrop)
        imgLockMediaArt = findViewById(R.id.imgLockMediaArt)
        val artRadius = 12f * resources.displayMetrics.density
        imgLockMediaArt.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, artRadius)
            }
        }
        imgLockMediaArt.clipToOutline = true
        txtLockMediaTitle = findViewById(R.id.txtLockMediaTitle)
        txtLockMediaSubtitle = findViewById(R.id.txtLockMediaSubtitle)
        pbLockMediaProgress = findViewById(R.id.pbLockMediaProgress)
        btnMediaPlayPause = findViewById(R.id.btnMediaPlayPause)
        txtPinValue = findViewById(R.id.txtPinValue)
        txtPinHint = findViewById(R.id.txtPinHint)
        pinKeypadContainer = findViewById(R.id.pinKeypadContainer)
        patternDotsContainer = findViewById(R.id.patternDotsContainer)
        patternDotsView = findViewById(R.id.patternDotsView)
        btnSwitchUnlockChallenge = findViewById(R.id.btnSwitchUnlockChallenge)
        btnClockDepthMode = findViewById(R.id.btnClockDepthMode)
        btnClockAnchor = findViewById(R.id.btnClockAnchor)
        btnClockLayout = findViewById(R.id.btnClockLayout)
        btnClockFont = findViewById(R.id.btnClockFont)
        btnClockColor = findViewById(R.id.btnClockColor)
        btnToggleDate = findViewById(R.id.btnToggleDate)
        screensaverView = findViewById(R.id.screensaverView)
        txtHomeWeather = findViewById(R.id.txtHomeWeather)
        txtLockWeather = findViewById(R.id.txtLockWeather)
        homeHeaderRow = findViewById(R.id.homeHeaderRow)
        matteDummyBackdrop = findViewById(R.id.matteDummyBackdrop)
        btnSearchBubble = findViewById(R.id.btnSearchBubble)
        glassSearchBubble = findViewById(R.id.glassSearchBubble)
        imgSearchBubbleIcon = findViewById(R.id.imgSearchBubbleIcon)
        expandedSearchBar = findViewById(R.id.expandedSearchBar)
        imgExpandedSearchIcon = findViewById(R.id.imgExpandedSearchIcon)
        btnCloseSearch = findViewById(R.id.btnCloseSearch)

        searchOverlay = findViewById(R.id.searchOverlay)
        etUniversalSearch = findViewById(R.id.etUniversalSearch)
        txtSearchEmptyCenter = findViewById(R.id.txtSearchEmptyCenter)
        searchResultsScroll = findViewById(R.id.searchResultsScroll)
        txtSearchStatus = findViewById(R.id.txtSearchStatus)
        txtSearchAppsHeader = findViewById(R.id.txtSearchAppsHeader)
        txtSearchShowsHeader = findViewById(R.id.txtSearchShowsHeader)
        searchAppsScroll = findViewById(R.id.searchAppsScroll)
        searchShowsScroll = findViewById(R.id.searchShowsScroll)
        searchAppsContainer = findViewById(R.id.searchAppsContainer)
        searchShowsContainer = findViewById(R.id.searchShowsContainer)

        storageOverlay = findViewById(R.id.storageOverlay)
        storageCard = findViewById(R.id.storageCard)
        txtStorageTitle = findViewById(R.id.txtStorageTitle)
        txtStorageAppsHeader = findViewById(R.id.txtStorageAppsHeader)
        txtStorageSummary = findViewById(R.id.txtStorageSummary)
        pbStorageUsage = findViewById(R.id.pbStorageUsage)
        txtCacheBreakdown = findViewById(R.id.txtCacheBreakdown)
        storageAppsList = findViewById(R.id.storageAppsList)

        galleryOverlay = findViewById(R.id.galleryOverlay)
        txtGalleryTitle = findViewById(R.id.txtGalleryTitle)
        btnGalleryAll = findViewById(R.id.btnGalleryAll)
        btnGalleryPhotos = findViewById(R.id.btnGalleryPhotos)
        btnGalleryVideos = findViewById(R.id.btnGalleryVideos)
        txtGalleryStatus = findViewById(R.id.txtGalleryStatus)
        rvGallery = findViewById(R.id.rvGallery)
        galleryViewerOverlay = findViewById(R.id.galleryViewerOverlay)
        imgGalleryFull = findViewById(R.id.imgGalleryFull)
        vvGalleryPlayer = findViewById(R.id.vvGalleryPlayer)
        txtViewerTitle = findViewById(R.id.txtViewerTitle)
        btnViewerPlayPause = findViewById(R.id.btnViewerPlayPause)

        webRemoteOverlay = findViewById(R.id.webRemoteOverlay)
        webRemoteCard = findViewById(R.id.webRemoteCard)
        imgRemoteQr = findViewById(R.id.imgRemoteQr)
        txtRemoteStatus = findViewById(R.id.txtRemoteStatus)
        txtRemoteToken = findViewById(R.id.txtRemoteToken)
        txtFilesTitle = findViewById(R.id.txtFilesTitle)
        txtFilesStorageSummary = findViewById(R.id.txtFilesStorageSummary)
        txtIconEditorTitle = findViewById(R.id.txtIconEditorTitle)

        fileExplorerOverlay = findViewById(R.id.fileExplorerOverlay)
        filesRootsRow = findViewById(R.id.filesRootsRow)
        txtFilesPath = findViewById(R.id.txtFilesPath)
        rvFiles = findViewById(R.id.rvFiles)
        lockoutContainer = findViewById(R.id.lockoutContainer)
        imgLockoutIcon = findViewById(R.id.imgLockoutIcon)
        txtLockoutTitle = findViewById(R.id.txtLockoutTitle)
        txtLockoutCountdown = findViewById(R.id.txtLockoutCountdown)

        wireV2Overlays()

        txtVersion.text = "v${BuildConfig.VERSION_NAME}"

        navTabs = mapOf(
            HomeTab.HOME to findViewById(R.id.navHome),
            HomeTab.APPS to findViewById(R.id.navApps),
            HomeTab.HDMI to findViewById(R.id.navHdmi),
            HomeTab.SETTINGS to findViewById(R.id.navSettings)
        )
        panes = mapOf(
            HomeTab.HOME to findViewById(R.id.paneHome),
            HomeTab.APPS to findViewById(R.id.paneApps),
            HomeTab.HDMI to findViewById(R.id.paneHdmi),
            HomeTab.SETTINGS to findViewById(R.id.paneSettings)
        )
        setCats = mapOf(
            SettingsCategory.CONNECTIONS to findViewById(R.id.setCatConnections),
            SettingsCategory.DISPLAY to findViewById(R.id.setCatDisplay),
            SettingsCategory.APP_SETTINGS to findViewById(R.id.setCatAppSettings),
            SettingsCategory.AUDIO to findViewById(R.id.setCatAudio)
        )
        edTabs = mapOf(
            EditorTab.IMAGE to findViewById(R.id.edTabImage),
            EditorTab.DEPTH to findViewById(R.id.edTabDepth),
            EditorTab.POSITION to findViewById(R.id.edTabPosition),
            EditorTab.STYLE to findViewById(R.id.edTabStyle)
        )
        edPanes = mapOf(
            EditorTab.IMAGE to findViewById(R.id.edPaneImage),
            EditorTab.DEPTH to findViewById(R.id.edPaneDepth),
            EditorTab.POSITION to findViewById(R.id.edPanePosition),
            EditorTab.STYLE to findViewById(R.id.edPaneStyle)
        )
    }

    private fun configureLiveGlass(
        glass: LiquidGlassView,
        backdrop: View,
        pressScale: Float = 1.03f,
        dynamic: Boolean = false
    ) {
        glass.enableDynamicBackground = dynamic
        glass.backdropSource = backdrop
        glass.material = GlassMaterial.REGULAR
        glass.enableSensorHighlight = true
        glass.enableAdaptiveTint = false
        glass.enablePressEffect = true
        glass.pressScale = pressScale
        glass.collectFrameStats = false
        applyBendParamsTo(glass, engine.debugLimits.value)
    }

    private fun isCleanMatte(): Boolean =
        engine.displayPrefs.value.interfaceStyle == InterfaceStyle.CLEAN_MATTE

    private fun applyBendParamsTo(glass: LiquidGlassView, limits: DebugLimitsConfig) {
        if (isCleanMatte()) {
            applyMatteSurfaceTo(glass)
            return
        }
        val d = resources.displayMetrics.density
        val bend = limits.glassBend
        glass.background = null
        glass.enableSensorHighlight = true
        glass.refractionHeight = bend.refractionDp * d
        glass.bevelWidth = bend.bevelDp * d
        glass.refractionFalloff = bend.falloff
        glass.dispersionStrength = bend.dispersion
        glass.saturation = 155f
        glass.downsampleScale = if (engine.preRenderCache.fastModeEnabled) {
            maxOf(3, limits.glassDownsampleScale())
        } else {
            limits.glassDownsampleScale()
        }
        glass.debugApiLevelCap = limits.glassPipeline.apiCap
        val extraContrast = if (glass === glassSettingsSidebar || glass === glassSettingsDetail || glass === glassEditorDock) {
            0.10f
        } else {
            0f
        }
        val isLight = engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT &&
            (glass === glassNavRail || glass === glassSettingsSidebar || glass === glassSettingsDetail || glass in dynamicHomeGlassCards)
        if (isLight) {
            glass.setGlassTint(Color.rgb(245, 249, 255), (bend.tintStrength + 0.16f + extraContrast).coerceIn(0.45f, 0.78f))
        } else {
            glass.setGlassTint(Color.rgb(8, 12, 20), (bend.tintStrength + extraContrast).coerceIn(0.25f, 0.72f))
        }
        glass.invalidate()
    }

    private fun applyMatteSurfaceTo(glass: LiquidGlassView) {
        val d = resources.displayMetrics.density
        val isLight = engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT &&
            (glass === glassNavRail || glass === glassSettingsSidebar || glass === glassSettingsDetail || glass in dynamicHomeGlassCards)
        val isPanel = glass === glassSettingsSidebar || glass === glassSettingsDetail ||
            glass === glassEditorDock || glass === glassLockMedia
        val surfaceColor = when {
            isLight && isPanel -> Color.WHITE
            isLight -> Color.rgb(230, 236, 245)
            isPanel -> Color.rgb(24, 30, 40)
            else -> Color.rgb(35, 41, 54)
        }
        val radius = when {
            glass in pinGlassViews && glass !== glassPinDisplay && glass !== glassSwitchChallenge -> 999f * d
            glass === glassNavRail || glass === glassSearchBubble ||
                glass === glassPinDisplay || glass === glassSwitchChallenge -> 999f * d
            else -> 14f * d
        }
        glass.enableDynamicBackground = false
        // NEVER set backdropSource = null — QWEA0 LiquidGlassView falls back to its own parent
        // tree when null, triggering a RenderNode cycle SIGSEGV!
        glass.backdropSource = matteDummyBackdrop
        glass.downsampleScale = 8
        glass.enableSensorHighlight = false
        glass.refractionHeight = 0f
        glass.bevelWidth = 0f
        glass.dispersionStrength = 0f
        glass.setGlassTint(surfaceColor, 1f)
        glass.background = RecsUi.rounded(surfaceColor, radius)
        glass.invalidate()
    }

    private fun applySearchBubbleStyle(isLight: Boolean, matte: Boolean, focused: Boolean) {
        val iconColor: Int
        when {
            focused -> {
                btnSearchBubble.setBackgroundResource(
                    if (isLight && !matte) R.drawable.nav_tab_active_light_bg else R.drawable.nav_tab_active_bg
                )
                iconColor = if (isLight && !matte) Color.WHITE else Color.rgb(14, 16, 20)
            }
            else -> {
                btnSearchBubble.setBackgroundResource(R.drawable.nav_tab_idle_bg)
                iconColor = if (isLight) Color.rgb(15, 23, 42) else Color.WHITE
            }
        }
        imgSearchBubbleIcon.setColorFilter(iconColor)
    }

    private fun applyInterfaceStyle() {
        val matte = isCleanMatte()
        val isLight = engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT

        if (matte) {
            depthHomeBackdrop.visibility = View.GONE
            homeBackdropScrim.visibility = View.GONE
            stopHomeBackdropDrift()
            val bg = if (isLight) Color.rgb(243, 245, 249) else Color.rgb(13, 16, 22)
            rootFrame.setBackgroundColor(bg)
            homeContainer.setBackgroundColor(bg)
            topBrandBar.setBackgroundColor(if (isLight) Color.rgb(237, 241, 247) else Color.rgb(13, 16, 22))
            txtHomeWeather.background = null
            txtLockWeather.background = null
            (listOf(
                glassNavRail, glassSearchBubble, glassSettingsSidebar, glassSettingsDetail,
                glassLockMedia, glassEditorDock
            ) + pinGlassViews + dynamicHomeGlassCards).forEach { applyMatteSurfaceTo(it) }
        } else {
            depthHomeBackdrop.visibility = View.VISIBLE
            homeBackdropScrim.visibility = View.VISIBLE
            homeContainer.setBackgroundColor(Color.TRANSPARENT)
            rootFrame.setBackgroundColor(if (isLight) Color.rgb(238, 242, 248) else Color.rgb(13, 16, 22))
            topBrandBar.setBackgroundColor(if (isLight) Color.argb(188, 244, 247, 252) else Color.argb(88, 16, 20, 28))
            txtHomeWeather.background = null
            txtLockWeather.background = null
            setupLiquidGlass()
            dynamicHomeGlassCards.forEach {
                it.backdropSource = homeBackdropLayer
                it.enableDynamicBackground = false
                applyBendParamsTo(it, engine.debugLimits.value)
            }
            if (currentTab == HomeTab.HOME &&
                engine.lockScreen.state.value.stage == LockStage.UNLOCKED &&
                engine.displayPrefs.value.seriesBackdropMode == SeriesBackdropMode.DEPTH_DETACHED
            ) {
                startHomeBackdropDrift()
            }
        }
        applyOverlayThemes(isLight, matte)
    }

    private fun applyLanguage(lang: AppLanguage) {
        strings = AppStrings.of(lang)
        webRemoteServer.isFrench = lang == AppLanguage.FRENCH
        screensaverView.wakeHintText = strings.screensaverWakeHint

        navTabs[HomeTab.HOME]?.text = strings.navHome
        navTabs[HomeTab.APPS]?.text = strings.navApps
        navTabs[HomeTab.HDMI]?.text = strings.navHdmi
        navTabs[HomeTab.SETTINGS]?.text = strings.navSettings

        txtShowsHeader.text = strings.recommendedShows
        txtMostUsedHeader.text = strings.recommendedApps
        txtHdmiHeader.text = strings.hdmiAndInputs
        txtSettingsSidebarHeader.text = strings.settingsHeader
        if (continueWatchingItems.isNotEmpty()) {
            renderHeroSlide(animateDir = 0, loadBackdrop = false)
        }

        setCats[SettingsCategory.CONNECTIONS]?.text = strings.catConnections
        setCats[SettingsCategory.DISPLAY]?.text = strings.catDisplay
        setCats[SettingsCategory.APP_SETTINGS]?.text = strings.catAppSettings
        setCats[SettingsCategory.AUDIO]?.text = strings.catAudioClean

        etUniversalSearch.hint = strings.search
        txtSearchEmptyCenter.text = strings.search
        txtSearchAppsHeader.text = strings.installedApps
        txtSearchShowsHeader.text = strings.showsAndSeries
        txtGalleryTitle.text = strings.galleryTitle
        btnGalleryAll.text = strings.filterAll
        btnGalleryPhotos.text = strings.galleryPhotos
        btnGalleryVideos.text = strings.galleryVideos
        txtFilesTitle.text = strings.filesTitle
        txtStorageTitle.text = strings.storageTitle
        txtStorageAppsHeader.text = strings.storageLargestApps
        txtIconEditorTitle.text = strings.iconEditorTitle
        findViewById<TextView>(R.id.btnCloseStorage).text = strings.done
        findViewById<TextView>(R.id.btnClearPicCache).text = strings.storageClearCache
        findViewById<TextView>(R.id.btnCloseGallery).text = strings.close
        findViewById<TextView>(R.id.btnCloseFiles).text = strings.close
        findViewById<TextView>(R.id.btnFilesUp).text = strings.up
        findViewById<TextView>(R.id.btnFilesStorage).text = strings.appStorage
        findViewById<TextView>(R.id.btnCloseWebRemote).text = strings.close
        findViewById<TextView>(R.id.btnCloseIconEditor).text = strings.done
        findViewById<TextView>(R.id.btnViewerSetWallpaper).text = strings.gallerySetWallpaper
        findViewById<TextView>(R.id.btnViewerPrev).text = strings.prev
        findViewById<TextView>(R.id.btnViewerNext).text = strings.next
        findViewById<TextView>(R.id.btnViewerClose).text = strings.back
        edTabs[EditorTab.IMAGE]?.text = strings.edTabImage
        edTabs[EditorTab.DEPTH]?.text = strings.edTabDepth
        edTabs[EditorTab.POSITION]?.text = strings.edTabPosition
        edTabs[EditorTab.STYLE]?.text = strings.edTabStyle

        if (::appsAdapter.isInitialized) appsAdapter.notifyDataSetChanged()
        if (::mostUsedAdapter.isInitialized) mostUsedAdapter.notifyDataSetChanged()
        renderAppsFilterBar(latestAllApps)
        rebuildHomeHdmiRow(engine.launcher.state.value)
        if (currentTab == HomeTab.SETTINGS) renderSettingsCategory()
    }

    private fun applyOverlayThemes(isLight: Boolean, matte: Boolean) {
        val d = resources.displayMetrics.density
        val overlayBg = if (isLight) Color.argb(245, 243, 245, 249) else Color.argb(236, 9, 12, 18)
        val cardBg = if (isLight) Color.WHITE else Color.rgb(24, 30, 40)
        val textColor = if (isLight) Color.rgb(15, 23, 42) else Color.WHITE
        val mutedColor = if (isLight) Color.rgb(71, 85, 105) else Color.rgb(148, 163, 184)
        val accentColor = if (isLight) Color.rgb(13, 148, 136) else Color.rgb(142, 225, 198)

        applySearchBubbleStyle(isLight, matte, btnSearchBubble.isFocused)
        imgExpandedSearchIcon.setColorFilter(textColor)
        expandedSearchBar.background = RecsUi.rounded(
            if (isLight) Color.WHITE else if (matte) Color.rgb(35, 41, 54) else Color.argb(230, 22, 28, 40),
            999f * d
        )
        etUniversalSearch.setTextColor(textColor)
        etUniversalSearch.setHintTextColor(mutedColor)
        btnCloseSearch.setTextColor(textColor)
        txtSearchEmptyCenter.setTextColor(textColor)
        txtSearchStatus.setTextColor(mutedColor)
        txtSearchAppsHeader.setTextColor(accentColor)
        txtSearchShowsHeader.setTextColor(accentColor)
        txtHomeWeather.setTextColor(if (isLight) Color.rgb(51, 65, 85) else Color.rgb(203, 213, 225))
        hdmiFrostedScrim.background = RecsUi.rounded(
            if (isLight) Color.argb(136, 238, 242, 248) else Color.argb(82, 9, 13, 22),
            20f * d
        )

        searchOverlay.setBackgroundColor(Color.TRANSPARENT)
        listOf(storageOverlay, galleryOverlay, fileExplorerOverlay, webRemoteOverlay, iconEditorOverlay, allShowsOverlay).forEach {
            it.setBackgroundColor(overlayBg)
        }
        storageCard.background = RecsUi.rounded(cardBg, 14f * d)
        webRemoteCard.background = RecsUi.rounded(cardBg, 18f * d)

        listOf(txtStorageTitle, txtStorageSummary, txtGalleryTitle, txtFilesTitle, txtRemoteToken, txtIconEditorTitle).forEach {
            it.setTextColor(textColor)
        }
        listOf(txtCacheBreakdown, txtGalleryStatus, txtFilesPath, txtRemoteStatus).forEach {
            it.setTextColor(mutedColor)
        }
        txtStorageAppsHeader.setTextColor(accentColor)
        txtFilesStorageSummary.setTextColor(accentColor)
        nonHomeBlurScrim.setBackgroundColor(
            if (isLight) Color.argb(132, 238, 242, 248) else Color.argb(82, 9, 13, 22)
        )
    }

    private fun applyDisplayPrefs(prefs: DisplayPrefs) {
        soundEngine.enabled = prefs.uiSoundsEnabled
        val langChanged = lastAppliedLanguage != prefs.language
        val themeChanged = lastAppliedThemeMode != prefs.themeMode
        val styleChanged = lastAppliedInterfaceStyle != prefs.interfaceStyle
        if (langChanged) {
            applyLanguage(prefs.language)
            lastAppliedLanguage = prefs.language
        }
        if (themeChanged) {
            applyThemeMode(prefs.themeMode)
            lastAppliedThemeMode = prefs.themeMode
        }
        if (styleChanged) {
            applyInterfaceStyle()
            lastAppliedInterfaceStyle = prefs.interfaceStyle
        }
        applySeriesBackdropMode(prefs.seriesBackdropMode)
        refreshWeatherIfEnabled(force = false)
        resetIdleScreensaverTimer()
        if (!themeChanged && (isSettingsShowing(SettingsCategory.DISPLAY) || isSettingsShowing(SettingsCategory.AUDIO))) {
            renderSettingsCategory()
        }
    }

    private fun applyThemeMode(mode: AppThemeMode) {
        val isLight = mode == AppThemeMode.LIGHT
        engine.launcher.evictVisualCache()
        if (::appsAdapter.isInitialized) appsAdapter.notifyDataSetChanged()
        if (::mostUsedAdapter.isInitialized) mostUsedAdapter.notifyDataSetChanged()
        if (::showsAdapter.isInitialized) showsAdapter.notifyDataSetChanged()
        if (::allShowsAdapter.isInitialized) allShowsAdapter.notifyDataSetChanged()
        rootFrame.setBackgroundColor(if (isLight) Color.rgb(238, 242, 248) else Color.rgb(13, 16, 22))
        homeBackdropScrim.setBackgroundResource(if (isLight) R.drawable.home_backdrop_scrim_light else R.drawable.home_backdrop_scrim)
        topBrandBar.setBackgroundColor(if (isLight) Color.argb(188, 244, 247, 252) else Color.argb(88, 16, 20, 28))

        val primaryText = if (isLight) Color.rgb(15, 23, 42) else Color.WHITE
        val secondaryText = if (isLight) Color.rgb(51, 65, 85) else Color.rgb(203, 213, 225)
        val accentText = if (isLight) Color.rgb(4, 120, 87) else Color.rgb(142, 225, 198)
        val shadowColor = if (isLight) Color.argb(110, 255, 255, 255) else Color.argb(224, 0, 0, 0)

        txtBrandLogo.setTextColor(primaryText)
        txtVersion.setTextColor(secondaryText)
        txtTopBarClock.setTextColor(primaryText)
        txtClock.setTextColor(primaryText)
        txtHomeWeather.setTextColor(secondaryText)
        txtHeroSeriesInfo.setTextColor(secondaryText)
        txtShowsHeader.setTextColor(primaryText)
        txtMostUsedHeader.setTextColor(primaryText)
        txtHdmiHeader.setTextColor(primaryText)
        applyHeroCarouselTheme(isLight, isCleanMatte())
        txtAppsHeader.setTextColor(secondaryText)
        txtSettingsSidebarHeader.setTextColor(secondaryText)
        txtSettingsTitle.setTextColor(primaryText)
        txtSettingsTitle.setShadowLayer(6f, 0f, 1.5f, shadowColor)
        txtSettingsSubtitle.setTextColor(secondaryText)
        txtSettingsSubtitle.setShadowLayer(6f, 0f, 1.5f, shadowColor)

        val limits = engine.debugLimits.value
        (listOf(glassNavRail, glassSearchBubble, glassSettingsSidebar, glassSettingsDetail) + dynamicHomeGlassCards).forEach {
            applyBendParamsTo(it, limits)
        }
        applyOverlayThemes(isLight, isCleanMatte())
        refreshTabVisuals()
        refreshSettingsCatVisuals()
        renderAppsFilterBar(latestAllApps)
        rebuildHomeHdmiRow(engine.launcher.state.value)
        rebuildHdmiPane(engine.launcher.state.value)
        if (currentTab == HomeTab.SETTINGS) renderSettingsCategory()
    }

    private fun updateBackdropRipplePlayback() {
        val shouldAnimateRipple = currentTab == HomeTab.HOME &&
            !isCleanMatte() &&
            engine.lockScreen.state.value.stage == LockStage.UNLOCKED &&
            engine.displayPrefs.value.seriesBackdropMode == SeriesBackdropMode.WATER_RIPPLE
        depthHomeBackdrop.ripplePaused = !shouldAnimateRipple
    }

    private fun applySeriesBackdropMode(mode: SeriesBackdropMode) {
        if (isCleanMatte()) {
            stopHomeBackdropDrift()
            depthHomeBackdrop.ripplePaused = true
            return
        }
        val limits = engine.debugLimits.value
        depthHomeBackdrop.minFrameIntervalMs = limits.frameMinIntervalMs()
        when (mode) {
            SeriesBackdropMode.WATER_RIPPLE -> {
                seriesBackdropJob?.cancel()
                seriesBackdropJob = null
                depthHomeBackdrop.rippleEnabled = true
                depthHomeBackdrop.baseOverscanScale = 1.10f
                val item = activeSeriesItem
                val intact = if (item != null) {
                    activeRawBackdrop?.takeIf { !it.isRecycled && activeRawBackdropKey == item.id }
                        ?: engine.seriesArtwork.getCachedBackdrop(item.id)?.takeIf { !it.isRecycled }
                        ?: engine.seriesArtwork.getCachedBackdrop(item.query)?.takeIf { !it.isRecycled }
                } else {
                    null
                }
                if (intact != null) {
                    depthHomeBackdrop.setLayers(intact, null)
                } else if (item != null) {
                    loadSeriesBackdrop(item)
                }
                stopHomeBackdropDrift()
            }
            SeriesBackdropMode.STATIC -> {
                seriesBackdropJob?.cancel()
                seriesBackdropJob = null
                depthHomeBackdrop.rippleEnabled = false
                val item = activeSeriesItem
                val intact = if (item != null) {
                    activeRawBackdrop?.takeIf { !it.isRecycled && activeRawBackdropKey == item.id }
                        ?: engine.seriesArtwork.getCachedBackdrop(item.id)?.takeIf { !it.isRecycled }
                        ?: engine.seriesArtwork.getCachedBackdrop(item.query)?.takeIf { !it.isRecycled }
                } else {
                    null
                }
                if (intact != null) {
                    depthHomeBackdrop.setLayers(intact, null)
                } else if (item != null) {
                    loadSeriesBackdrop(item)
                }
                stopHomeBackdropDrift()
            }
            SeriesBackdropMode.DEPTH_DETACHED -> {
                depthHomeBackdrop.rippleEnabled = false
                depthHomeBackdrop.baseOverscanScale = 1.10f
                val item = activeSeriesItem
                if (item != null) loadSeriesBackdrop(item)
                if (currentTab == HomeTab.HOME && engine.lockScreen.state.value.stage == LockStage.UNLOCKED) {
                    startHomeBackdropDrift()
                }
            }
        }
        updateBackdropRipplePlayback()
    }

    private fun refreshTabVisuals() {
        val isLight = engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT
        val matte = isCleanMatte()
        val d = resources.displayMetrics.density
        for ((tab, view) in navTabs) {
            val active = tab == currentTab
            if (matte) {
                view.background = RecsUi.focusable(
                    normal = when {
                        active -> RecsUi.ACCENT
                        else -> Color.TRANSPARENT
                    },
                    focused = RecsUi.ACCENT,
                    radius = 999f * d
                )
                view.setTextColor(
                    when {
                        active -> Color.rgb(8, 17, 14)
                        isLight -> Color.rgb(15, 23, 42)
                        else -> Color.WHITE
                    }
                )
                view.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
                continue
            }
            view.setBackgroundResource(
                when {
                    active && isLight -> R.drawable.nav_tab_active_light_bg
                    active -> R.drawable.nav_tab_active_bg
                    else -> R.drawable.nav_tab_idle_bg
                }
            )
            view.setTextColor(
                when {
                    active && isLight -> Color.WHITE
                    active -> Color.rgb(14, 16, 20)
                    isLight -> Color.rgb(15, 23, 42)
                    else -> Color.WHITE
                }
            )
            view.setShadowLayer(
                if (active) 0f else 6f,
                0f,
                if (active) 0f else 1.5f,
                if (isLight) Color.argb(120, 255, 255, 255) else Color.argb(224, 0, 0, 0)
            )
        }
    }

    private fun refreshSettingsCatVisuals() {
        val isLight = engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT
        val matte = isCleanMatte()
        val d = resources.displayMetrics.density
        for ((cat, view) in setCats) {
            val active = cat == currentSettingsCat
            if (matte) {
                view.background = RecsUi.focusable(
                    normal = if (active) RecsUi.ACCENT else Color.TRANSPARENT,
                    focused = RecsUi.ACCENT,
                    radius = 12f * d
                )
                view.setTextColor(
                    when {
                        active -> Color.rgb(8, 17, 14)
                        isLight -> Color.rgb(15, 23, 42)
                        else -> Color.WHITE
                    }
                )
                view.setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
                continue
            }
            view.setBackgroundResource(
                when {
                    active && isLight -> R.drawable.nav_tab_active_light_bg
                    active -> R.drawable.settings_cat_active_bg
                    else -> R.drawable.nav_tab_idle_bg
                }
            )
            view.setTextColor(
                when {
                    active && isLight -> Color.WHITE
                    active -> Color.rgb(14, 16, 20)
                    isLight -> Color.rgb(15, 23, 42)
                    else -> Color.rgb(241, 245, 249)
                }
            )
            view.setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun isDefaultLauncher(): Boolean {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName == packageName
    }

    private fun requestDefaultLauncher() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val rm = getSystemService(RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                    @Suppress("DEPRECATION")
                    startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), REQ_HOME_ROLE)
                    returningFromExternalApp = true
                    return
                }
            }
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
            returningFromExternalApp = true
        } catch (_: Exception) {
            showToast("Open Android Settings → Default Apps → Home to set PIC")
        }
    }

    private fun applyDebugLimits(limits: DebugLimitsConfig) {
        val allGlass = listOf(
            glassNavRail, glassSearchBubble, glassSettingsSidebar, glassSettingsDetail,
            glassLockMedia, glassEditorDock
        ) + dynamicHomeGlassCards
        allGlass.forEach { applyBendParamsTo(it, limits) }

        val minFrameMs = limits.frameMinIntervalMs()
        animatedLockWallpaper.minFrameIntervalMs = minFrameMs
        animatedLockForeground.minFrameIntervalMs = minFrameMs
        depthHomeBackdrop.minFrameIntervalMs = minFrameMs

        adaptiveClockView.glassRefractionScale = when (limits.glassBend) {
            GlassBendPreset.NORMAL -> 1.12f
            GlassBendPreset.STRONG -> 1.18f
            GlassBendPreset.EXTREME -> 1.25f
        }
        adaptiveClockView.glassDispersionPx = limits.glassBend.dispersion * 14f * resources.displayMetrics.density
        adaptiveClockView.invalidate()

        updateAnimatedForegroundState()
    }

    private fun setupLiquidGlass() {
        configureLiveGlass(glassNavRail, homeBackdropLayer, pressScale = 1.02f, dynamic = false)
        configureLiveGlass(glassSearchBubble, homeBackdropLayer, pressScale = 1.02f, dynamic = false)
        configureLiveGlass(glassSettingsSidebar, homeBackdropLayer, pressScale = 1.01f, dynamic = false)
        configureLiveGlass(glassSettingsDetail, homeBackdropLayer, pressScale = 1.0f, dynamic = false)
        glassSettingsDetail.enablePressEffect = false

        configureLiveGlass(glassLockMedia, lockWallpaperHost, pressScale = 1.02f, dynamic = false)
        configureLiveGlass(glassEditorDock, lockWallpaperHost, pressScale = 1.0f, dynamic = false)
        glassEditorDock.enablePressEffect = false

        // Individual circular Liquid Glass PIN keys + pill readout capture live wallpaper once per lock screen open!
        val d = resources.displayMetrics.density
        for (gv in pinGlassViews) {
            gv.background = null
            gv.enableDynamicBackground = false
            gv.backdropSource = imgPinBackdrop
            gv.material = GlassMaterial.REGULAR
            gv.enableAdaptiveTint = false
            gv.enableSensorHighlight = true
            gv.enablePressEffect = true
            gv.pressScale = if (gv === glassPinDisplay) 1.0f else 1.12f
            gv.refractionHeight = 22f * d
            gv.bevelWidth = 14f * d
            gv.dispersionStrength = 0.22f
            gv.downsampleScale = 2
            gv.collectFrameStats = false
            gv.setGlassTint(Color.rgb(12, 18, 30), 0.28f)
        }
        if (isCleanMatte()) {
            (listOf(
                glassNavRail, glassSearchBubble, glassSettingsSidebar, glassSettingsDetail,
                glassLockMedia, glassEditorDock
            ) + pinGlassViews + dynamicHomeGlassCards).forEach { applyMatteSurfaceTo(it) }
        }
    }

    private fun glassTierLabel(): String {
        if (isCleanMatte()) return "MATTE"
        val api = glassNavRail.effectiveApiLevel
        return when {
            api >= 36 -> "AGSL36"
            api >= 33 -> "AGSL33"
            else -> "NEON"
        }
    }

    override fun onStart() {
        super.onStart()
        engine.startListening()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (engine.lockScreen.state.value.stage == LockStage.UNLOCKED) {
            if (galleryViewerOverlay.visibility == View.VISIBLE) closeGalleryViewer()
            if (galleryOverlay.visibility == View.VISIBLE) hideGalleryOverlay()
            if (fileExplorerOverlay.visibility == View.VISIBLE) hideFileExplorerOverlay()
            if (storageOverlay.visibility == View.VISIBLE) hideStorageOverlay()
            if (searchOverlay.visibility == View.VISIBLE) hideSearchOverlay()
            if (webRemoteOverlay.visibility == View.VISIBLE) hideWebRemoteOverlay()
            if (iconEditorOverlay.visibility == View.VISIBLE) hideIconEditorOverlay()
            if (allShowsOverlay.visibility == View.VISIBLE) hideAllShowsOverlay()
            if (wallpaperOverlay.visibility == View.VISIBLE) hideLockEditor()
            selectTab(HomeTab.HOME, fromFocus = false, focusContent = true)
        }
    }

    override fun onResume() {
        super.onResume()
        engine.launcher.refresh()
        engine.lockMedia.refresh()
        engine.lockScreen.checkSleepLockOnResume()
        engine.resetIdleTimer()
        resetIdleScreensaverTimer()
        refreshWeatherIfEnabled(force = false)
        val stage = engine.lockScreen.state.value.stage
        if (stage == LockStage.CLOCK) {
            animatedLockWallpaper.setActive(true)
            engine.proximity.startMonitoring()
            stopHomeBackdropDrift()
        } else if (stage == LockStage.PIN_PAD) {
            engine.lockScreen.refreshLockout()
        } else if (stage == LockStage.UNLOCKED && currentTab == HomeTab.HOME) {
            startHomeBackdropDrift()
        }
        updateBackdropRipplePlayback()
        if (returningFromExternalApp && stage == LockStage.UNLOCKED) {
            returningFromExternalApp = false
            ScreenTransitionAnimator.animateAppCloseReturn(homeContainer, panes[currentTab], glassNavRail)
        }
        recommendations.update { it.returned(System.currentTimeMillis()) }
        if (isSettingsShowing(SettingsCategory.APP_SETTINGS)) renderSettingsCategory()
        uiScope.launch { askForRating() }
    }

    /** Asks about the last thing watched, once the home screen has settled. */
    private suspend fun askForRating() {
        delay(1_500)
        val unlocked = engine.lockScreen.state.value.stage == LockStage.UNLOCKED
        if (!unlocked || !hasWindowFocus() || isFinishing || ratingDialog?.isShowing == true) return
        val question = recommendations.log.value.nextQuestion(System.currentTimeMillis()) ?: return
        ratingDialog = RatingDialog(this, question.title, askedAfterWatching = true).also { it.show() }
    }

    override fun onPause() {
        engine.lockScreen.markScreenOffOrPaused()
        engine.pauseIdleTimer()
        idleScreensaverJob?.cancel()
        lockoutCountdownJob?.cancel()
        networkAutoScanJob?.cancel()
        engine.networkBt.stopBtScan()
        screensaverView.stop()
        if (WebRemoteProtocol.shouldAutoStopOnUiClose(webRemoteServer.isRunning, webRemoteServer.hasConnectedPhone)) {
            webRemoteServer.stop()
        }
        try {
            if (vvGalleryPlayer.isPlaying) vvGalleryPlayer.stopPlayback()
        } catch (_: Exception) {
        }
        engine.proximity.stopMonitoring()
        animatedDepthJob?.cancel()
        depthHomeBackdrop.ripplePaused = true
        stopHomeBackdropDrift()
        animatedLockWallpaper.setActive(false)
        animatedLockForeground.running = false
        super.onPause()
    }

    override fun onStop() {
        engine.stopListening()
        super.onStop()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        engine.onTrimMemory(level)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        lastDynamicInteractionMs = SystemClock.uptimeMillis()
        engine.notifyUserInteraction()
        resetIdleScreensaverTimer()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN && screensaverView.isRunning) {
            screensaverView.stop()
            resetIdleScreensaverTimer()
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            lastDynamicInteractionMs = SystemClock.uptimeMillis()
            if (screensaverView.isRunning) {
                screensaverView.stop()
                resetIdleScreensaverTimer()
                return true
            }
            resetIdleScreensaverTimer()

            // Hardware / remote volume keys trigger the Liquid Water-Drop HUD!
            when (event.keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    engine.launcher.systemController.adjustVolume(AudioManager.ADJUST_RAISE)
                    engine.launcher.refreshStatusOnly()
                    soundEngine.playFocus()
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    engine.launcher.systemController.adjustVolume(AudioManager.ADJUST_LOWER)
                    engine.launcher.refreshStatusOnly()
                    soundEngine.playFocus()
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_MUTE -> {
                    engine.launcher.systemController.toggleMute()
                    engine.launcher.refreshStatusOnly()
                    return true
                }
                KeyEvent.KEYCODE_SEARCH -> {
                    if (engine.lockScreen.state.value.stage == LockStage.UNLOCKED) {
                        showSearchOverlay()
                        return true
                    }
                }
            }
        }

        if (galleryViewerOverlay.visibility == View.VISIBLE) {
            if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_BACK) {
                closeGalleryViewer()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        if (galleryOverlay.visibility == View.VISIBLE) {
            if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_BACK) {
                hideGalleryOverlay()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        if (fileExplorerOverlay.visibility == View.VISIBLE) {
            if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_BACK) {
                navigateExplorerBackOrClose()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        if (storageOverlay.visibility == View.VISIBLE) {
            if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_BACK) {
                hideStorageOverlay()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        if (searchOverlay.visibility == View.VISIBLE) {
            if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_BACK) {
                hideSearchOverlay()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        if (webRemoteOverlay.visibility == View.VISIBLE) {
            if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_BACK) {
                hideWebRemoteOverlay()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        if (iconEditorOverlay.visibility == View.VISIBLE) {
            if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_BACK) {
                hideIconEditorOverlay()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        if (allShowsOverlay.visibility == View.VISIBLE) {
            if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_BACK) {
                hideAllShowsOverlay()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        if (wallpaperOverlay.visibility == View.VISIBLE) {
            if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_BACK) {
                hideLockEditor()
                return true
            }
            return super.dispatchKeyEvent(event)
        }

        val lockState = engine.lockScreen.state.value
        if (lockState.stage == LockStage.CLOCK) {
            val focusedId = currentFocus?.id
            val onLockControl = focusedId == R.id.btnMediaPrev ||
                focusedId == R.id.btnMediaPlayPause ||
                focusedId == R.id.btnMediaNext
            if (event.action == KeyEvent.ACTION_DOWN) {
                engine.scheduler.notifyUserInteraction()
                val digit = keyCodeToDigit(event.keyCode)
                if (digit != null) {
                    engine.lockScreen.onDigit(digit)
                    return true
                }
                when (event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT,
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (onLockControl) return super.dispatchKeyEvent(event)
                        val delta = if (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) -0.35f else 0.35f
                        parallaxX = (parallaxX + delta).coerceIn(-1f, 1f)
                        depthLockView.setParallaxInput(parallaxX, parallaxY)
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (!onLockControl && glassLockMedia.visibility == View.VISIBLE) {
                            findViewById<View>(R.id.btnMediaPlayPause).requestFocus()
                            return true
                        }
                        return super.dispatchKeyEvent(event)
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        if (onLockControl) {
                            lockClockOverlay.requestFocus()
                            return true
                        }
                        engine.lockScreen.showPinPad()
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_SPACE -> {
                        if (onLockControl) return super.dispatchKeyEvent(event)
                        engine.lockScreen.showPinPad()
                        return true
                    }
                }
            }
            return super.dispatchKeyEvent(event)
        }

        if (lockState.stage == LockStage.PIN_PAD) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                engine.scheduler.notifyUserInteraction()
                if (lockState.activeChallengeMode == UnlockMode.PIN) {
                    val digit = keyCodeToDigit(event.keyCode)
                    if (digit != null) {
                        engine.lockScreen.onDigit(digit)
                        return true
                    }
                    if (event.keyCode == KeyEvent.KEYCODE_DEL) {
                        engine.lockScreen.onBackspace()
                        return true
                    }
                }
                if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                    engine.lockScreen.returnToClock()
                    return true
                }
            }
            return super.dispatchKeyEvent(event)
        }

        if (event.action == KeyEvent.ACTION_DOWN) {
            engine.notifyUserInteraction()
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (currentTab != HomeTab.HOME) {
                selectTab(HomeTab.HOME, fromFocus = false, focusContent = true)
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    @Deprecated("Using lightweight framework Activity without androidx.activity-ktx")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PICK_IMAGE && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            val imported = engine.importWallpaperUri(uri)
            if (imported != null) {
                showToast("Loaded wallpaper: ${imported.label}")
                refreshWallpaperList()
            } else {
                showToast("Could not read selected image")
            }
        } else if (requestCode == REQ_RECOMMENDATIONS && resultCode == RecommendationsActivity.RESULT_OPEN_SETTINGS) {
            selectTab(HomeTab.SETTINGS)
            selectSettingsCategory(SettingsCategory.APP_SETTINGS)
            setCats[SettingsCategory.APP_SETTINGS]?.requestFocus()
        } else if (requestCode == REQ_PICK_CUSTOM_ICON && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            val pkg = editingIconPackage ?: return
            if (engine.iconManager.saveCustomIcon(pkg, uri)) {
                engine.launcher.evictVisualCache()
                appsAdapter.notifyDataSetChanged()
                mostUsedAdapter.notifyDataSetChanged()
                renderIconEditorList()
                showToast("Saved custom icon for ${editingIconLabel ?: pkg}")
            } else {
                showToast("Could not save custom icon")
            }
        }
    }

    private fun setupRecyclerViews() {
        val showCardBinder: (ShowCardItem, PopOutPosterCardView, TextView, TextView) -> Unit =
            { item, cardView, titleView, metaView ->
                cardView.tag = item.id
                cardView.accentColor = item.accent
                val directUrl = item.posterUrl
                val cachedPoster = engine.seriesArtwork.getCachedPoster(item.id)
                    ?: engine.seriesArtwork.getCachedPoster(item.query)
                val basePoster = cachedPoster ?: posterBitmaps.getOrPut(item.id) {
                    ShowCatalog.createPlaceholderBitmap(item)
                }
                cardView.setPoster(basePoster)

                if (directUrl == null) {
                    val cachedInfo = engine.seriesArtwork.getCachedInfo(item.query)
                    if (cachedInfo != null) {
                        titleView.text = cachedInfo.showName
                        metaView.text = listOfNotNull(cachedInfo.year, cachedInfo.genres.takeIf { it.isNotBlank() }).joinToString(" · ")
                    }
                }

                uiScope.launch {
                    if (directUrl != null) {
                        val directBmp = engine.seriesArtwork.fetchDirectPoster(item.id, directUrl)
                        if (directBmp != null && !isDestroyed && cardView.tag == item.id) {
                            cardView.setPoster(directBmp)
                            if (item.rank == 1 && activeBackdropQuery == null) {
                                loadSeriesBackdrop(item)
                            }
                            return@launch
                        }
                    }

                    val info = engine.seriesArtwork.fetchInfo(item.query) ?: return@launch
                    if (isDestroyed || cardView.tag != item.id) return@launch
                    if (item.recTitle == null) {
                        titleView.text = info.showName
                        val metaText = listOfNotNull(info.year, info.genres.takeIf { it.isNotBlank() }).joinToString(" · ")
                        if (metaText.isNotBlank()) metaView.text = metaText
                    }

                    val posterUrl = info.posterUrl
                    if (posterUrl != null) {
                        val realPoster = engine.seriesArtwork.fetchPoster(item.query, posterUrl)
                        if (realPoster != null && !isDestroyed && cardView.tag == item.id) {
                            cardView.setPoster(realPoster)
                        }
                    }

                    if (item.rank == 1 && activeBackdropQuery == null) {
                        loadSeriesBackdrop(item)
                    }
                }
            }

        showsAdapter = ShowRailAdapter(
            items = ShowCatalog.items,
            showSeeAllCard = true,
            totalCatalogCount = ShowCatalog.allItems.size,
            isLightProvider = { engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT },
            bindCard = showCardBinder,
            onFocused = { item, _ ->
                loadSeriesBackdrop(item)
                val targetY = (txtHeroSeriesInfo.top - (56 * resources.displayMetrics.density).toInt()).coerceAtLeast(0)
                if (paneHomeScroll.scrollY < targetY - 12) {
                    smoothScrollHomeTo(targetY)
                }
            },
            onUpPressed = { pos ->
                if (ContinueWatchingHelper.shouldReturnToCarouselOnUp(pos)) {
                    focusHeroCarousel(scrollSmooth = true)
                } else {
                    navTabs[currentTab]?.requestFocus()
                }
                true
            },
            onClick = { item ->
                val recTitle = item.recTitle
                if (recTitle != null) {
                    ratingDialog?.dismiss()
                    ratingDialog = RatingDialog(this, recTitle, askedAfterWatching = false).also { it.show() }
                } else {
                    launchShow(item)
                }
            },
            onSeeAllClick = {
                returningFromExternalApp = true
                @Suppress("DEPRECATION")
                startActivityForResult(Intent(this, RecommendationsActivity::class.java), REQ_RECOMMENDATIONS)
            }
        )

        findViewById<RecyclerView>(R.id.rvShows).apply {
            isFocusable = false
            setItemViewCacheSize(6)
            itemAnimator = null
            layoutManager = FocusLockedHorizontalLayoutManager(this@MainActivity)
            adapter = showsAdapter
        }

        allShowsAdapter = ShowRailAdapter(
            items = ShowCatalog.allItems,
            showSeeAllCard = false,
            totalCatalogCount = ShowCatalog.allItems.size,
            isLightProvider = { engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT },
            bindCard = showCardBinder,
            onFocused = { item, _ -> loadSeriesBackdrop(item) },
            onClick = { item ->
                hideAllShowsOverlay()
                launchShow(item)
            },
            onSeeAllClick = {}
        )

        findViewById<RecyclerView>(R.id.rvAllShows).apply {
            layoutManager = GridLayoutManager(this@MainActivity, 4)
            adapter = allShowsAdapter
        }
        findViewById<View>(R.id.btnCloseAllShows).setOnClickListener { hideAllShowsOverlay() }

        val appVisualProvider: (String) -> AppVisual = { pkg ->
            val prefs = engine.displayPrefs.value
            engine.launcher.getAppVisual(
                packageName = pkg,
                iconStyle = prefs.iconStyle,
                isLightTheme = prefs.themeMode == AppThemeMode.LIGHT
            )
        }

        mostUsedAdapter = AppGridAdapter(
            layoutRes = R.layout.item_home_app_card,
            visualProvider = appVisualProvider,
            labelProvider = { entry -> AppStrings.builtinLabel(entry.packageName, entry.label, strings.language) },
            isLightProvider = { engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT },
            isMatteProvider = { isCleanMatte() },
            onClick = { entry ->
                if (engine.launcher.launchApp(entry.packageName)) {
                    if (!BuiltinApps.isBuiltin(entry.packageName)) returningFromExternalApp = true
                } else {
                    showToast("Unable to launch ${entry.label}")
                }
            },
            onLongClick = { entry ->
                showAppOptionsDialog(entry)
            }
        )

        findViewById<RecyclerView>(R.id.rvMostUsedApps).apply {
            isFocusable = false
            setItemViewCacheSize(6)
            layoutManager = FocusLockedHorizontalLayoutManager(this@MainActivity)
            adapter = mostUsedAdapter
        }

        appsAdapter = AppGridAdapter(
            layoutRes = R.layout.item_app_tile,
            visualProvider = appVisualProvider,
            labelProvider = { entry -> AppStrings.builtinLabel(entry.packageName, entry.label, strings.language) },
            isLightProvider = { engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT },
            isMatteProvider = { isCleanMatte() },
            onClick = { entry ->
                if (engine.launcher.launchApp(entry.packageName)) {
                    if (!BuiltinApps.isBuiltin(entry.packageName)) returningFromExternalApp = true
                } else {
                    showToast("Unable to launch ${entry.label}")
                }
            },
            onLongClick = { entry ->
                showAppOptionsDialog(entry)
            }
        )

        findViewById<RecyclerView>(R.id.rvApps).apply {
            layoutManager = GridLayoutManager(this@MainActivity, GRID_COLUMNS)
            adapter = appsAdapter
        }

        wallpaperAdapter = WallpaperAdapter(
            thumbProvider = { opt ->
                val rot = engine.wallpapers.getRotationDegrees(opt.id)
                val key = "${opt.id}|r$rot"
                wallpaperThumbs.getOrPut(key) {
                    engine.wallpapers.loadBitmap(opt, maxWidth = 320, maxHeight = 180)
                }
            },
            onClick = { opt ->
                engine.selectWallpaper(opt)
                showToast("Live depth: ${opt.label}")
            }
        )

        findViewById<RecyclerView>(R.id.rvWallpapers).apply {
            isFocusable = false
            layoutManager = FocusLockedHorizontalLayoutManager(this@MainActivity)
            adapter = wallpaperAdapter
        }
    }

    private fun wireNavTabs() {
        for ((tab, view) in navTabs) {
            view.setOnClickListener {
                soundEngine.playClick()
                FluidViewPhysics.kickEnergy(view, 0.7f)
                selectTab(tab, fromFocus = false, focusContent = true)
            }
            view.setOnFocusChangeListener { v, focused ->
                if (focused) {
                    soundEngine.playFocus()
                    if (currentTab != tab) {
                        selectTab(tab, fromFocus = true, focusContent = false)
                    }
                }
                FluidViewPhysics.springScale(v, if (focused) 1.05f else 1.0f)
                glassNavRail.invalidate()
                glassSearchBubble.invalidate()
            }
            view.setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    when (tab) {
                        HomeTab.HOME -> focusHeroCarousel(scrollSmooth = true)
                        HomeTab.APPS -> (appsFilterRow.getChildAt(0) ?: findViewById<RecyclerView>(R.id.rvApps).getChildAt(0))?.requestFocus()
                        HomeTab.HDMI -> hdmiContainer.getChildAt(0)?.requestFocus()
                        HomeTab.SETTINGS -> setCats[currentSettingsCat]?.requestFocus()
                    }
                    true
                } else {
                    false
                }
            }
        }
    }

    private fun wireSettingsCategories() {
        for ((cat, view) in setCats) {
            view.setOnClickListener {
                FluidViewPhysics.kickEnergy(view, 0.6f)
                selectSettingsCategory(cat)
            }
            view.setOnFocusChangeListener { v, focused ->
                FluidViewPhysics.springScale(v, if (focused) 1.03f else 1.0f)
                glassSettingsSidebar.invalidate()
            }
        }
        findViewById<View>(R.id.btnConnectWifi).setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            val ssid = selectedWifiSsid ?: return@setOnClickListener
            val pwd = etWifiPassword.text?.toString().orEmpty()
            showToast(engine.networkBt.connectWifi(ssid, pwd))
            wifiConnectBar.visibility = View.GONE
            etWifiPassword.setText("")
            renderSettingsCategory()
        }
    }

    private fun refreshRecommendedShowsRow() {
        if (!::showsAdapter.isInitialized) return
        uiScope.launch {
            val feed = withContext(Dispatchers.IO) {
                try {
                    recommendations.feed()
                } catch (_: Exception) {
                    null
                }
            } ?: return@launch
            if (isDestroyed) return@launch
            val wlData = WatchlistStore.get(this@MainActivity).data.value
            val adjusted = WatchlistRecommendationHelper.applyWatchlist(
                seen = feed.seen,
                matches = feed.matches,
                watchlist = wlData.watchlist,
                playlists = wlData.playlists
            )
            val source = adjusted.matches.take(5)
            if (source.isEmpty()) return@launch
            val palettes = ShowCatalog.items
            val mapped = source.mapIndexed { idx, rec ->
                val t = rec.title
                val pal = palettes[idx % palettes.size]
                val meta = listOfNotNull(
                    t.year?.toString(),
                    t.genres.take(2).joinToString(" · ").takeIf { it.isNotBlank() }
                ).joinToString(" · ")
                ShowCardItem(
                    id = "rec_${t.id}",
                    rank = idx + 1,
                    title = t.name,
                    query = t.name,
                    meta = meta,
                    targetAppHints = emptyList(),
                    colorTop = pal.colorTop,
                    colorBottom = pal.colorBottom,
                    accent = pal.accent,
                    posterUrl = t.poster,
                    backdropUrl = t.id.takeIf { it.startsWith("tt") }?.let {
                        "https://images.metahub.space/background/medium/$it/img"
                    },
                    recTitle = t
                )
            }
            val totalCount = maxOf(adjusted.matches.size, mapped.size)
            showsAdapter.submitItems(mapped, totalCount)
        }
    }

    private fun updateHeaderClockPosition(atHomeTop: Boolean, animate: Boolean = true) {
        headerAtHomeTop = atHomeTop
        val d = resources.displayMetrics.density
        if (!animate) {
            heroClockGroup.animate().cancel()
            topBrandLeft.animate().cancel()
            txtTopBarClock.animate().cancel()
            heroClockGroup.alpha = if (atHomeTop) 1f else 0f
            heroClockGroup.translationY = if (atHomeTop) 0f else -22f * d
            heroClockGroup.scaleX = if (atHomeTop) 1f else 0.78f
            heroClockGroup.scaleY = if (atHomeTop) 1f else 0.78f
            topBrandLeft.alpha = if (atHomeTop) 0f else 1f
            txtTopBarClock.alpha = if (atHomeTop) 0f else 1f
            txtTopBarClock.translationY = if (atHomeTop) 10f * d else 0f
            return
        }
        val dur = 230L
        val interp = android.view.animation.DecelerateInterpolator(1.6f)
        heroClockGroup.animate()
            .alpha(if (atHomeTop) 1f else 0f)
            .translationY(if (atHomeTop) 0f else -22f * d)
            .scaleX(if (atHomeTop) 1f else 0.78f)
            .scaleY(if (atHomeTop) 1f else 0.78f)
            .setDuration(dur)
            .setInterpolator(interp)
            .start()
        topBrandLeft.animate()
            .alpha(if (atHomeTop) 0f else 1f)
            .setDuration(dur)
            .setInterpolator(interp)
            .start()
        txtTopBarClock.animate()
            .alpha(if (atHomeTop) 0f else 1f)
            .translationY(if (atHomeTop) 10f * d else 0f)
            .setDuration(dur)
            .setInterpolator(interp)
            .start()
    }

    private fun animateNonHomeBackdropBlur(enabled: Boolean) {
        val targetBlur = if (enabled && !isCleanMatte()) 12f else 0f
        val targetScrimAlpha = if (enabled) 1f else 0f
        nonHomeBlurAnimator?.cancel()
        if (enabled) nonHomeBlurScrim.visibility = View.VISIBLE
        nonHomeBlurAnimator = android.animation.ValueAnimator.ofFloat(currentBlurRadius, targetBlur).apply {
            duration = 240L
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { anim ->
                val r = anim.animatedValue as Float
                currentBlurRadius = r
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    homeBackdropLayer.setRenderEffect(
                        if (r > 0.25f && !isCleanMatte()) {
                            RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP)
                        } else {
                            null
                        }
                    )
                }
            }
            start()
        }
        nonHomeBlurScrim.animate()
            .alpha(targetScrimAlpha)
            .setDuration(240L)
            .withEndAction {
                if (!enabled) nonHomeBlurScrim.visibility = View.GONE
            }
            .start()
    }

    private fun selectTab(
        selected: HomeTab,
        fromFocus: Boolean = false,
        focusContent: Boolean = false
    ) {
        if (selected == HomeTab.HDMI && !fromFocus) {
            engine.launcher.refresh()
            val detectedHdmi = engine.launcher.state.value.hdmiSources.firstOrNull {
                it.isConnected && it.fallbackPackage == null
            }
            if (detectedHdmi != null && engine.launcher.launchHdmi(detectedHdmi)) {
                returningFromExternalApp = true
                return
            }
        }
        val prevIdx = HomeTab.entries.indexOf(currentTab)
        val nextIdx = HomeTab.entries.indexOf(selected)
        val dir = if (nextIdx >= prevIdx) 1 else -1
        currentTab = selected
        refreshTabVisuals()
        for ((tab, _) in navTabs) {
            val active = tab == selected
            val pane = panes[tab]
            if (active && pane != null && pane.visibility != View.VISIBLE) {
                ScreenTransitionAnimator.animateTabPaneIn(pane, dir, glassNavRail)
            } else if (!active) {
                pane?.visibility = View.GONE
            }
        }
        animateNonHomeBackdropBlur(selected != HomeTab.HOME)
        val atTop = selected == HomeTab.HOME && paneHomeScroll.scrollY < (40 * resources.displayMetrics.density)
        updateHeaderClockPosition(atTop, animate = true)
        if (selected == HomeTab.HOME && atTop) {
            ensureActiveHeroBackdrop()
        }
        if (selected == HomeTab.SETTINGS) {
            renderSettingsCategory()
            glassSettingsSidebar.invalidate()
            glassSettingsDetail.invalidate()
        } else if (selected == HomeTab.APPS) {
            renderAppsFilterBar(latestAllApps)
        } else if (selected == HomeTab.HDMI) {
            rebuildHdmiPane(engine.launcher.state.value)
        }
        updateNetworkAutoScan()
        if (selected == HomeTab.HOME &&
            !isCleanMatte() &&
            engine.lockScreen.state.value.stage == LockStage.UNLOCKED &&
            engine.displayPrefs.value.seriesBackdropMode == SeriesBackdropMode.DEPTH_DETACHED
        ) {
            startHomeBackdropDrift()
        } else {
            stopHomeBackdropDrift()
        }
        updateBackdropRipplePlayback()
        glassNavRail.invalidate()
        if (focusContent) {
            when (selected) {
                HomeTab.HOME -> focusInitialHomeTarget()
                HomeTab.APPS -> (appsFilterRow.getChildAt(0) ?: findViewById<RecyclerView>(R.id.rvApps).getChildAt(0))?.requestFocus()
                HomeTab.HDMI -> hdmiContainer.getChildAt(0)?.requestFocus()
                HomeTab.SETTINGS -> setCats[currentSettingsCat]?.requestFocus()
            }
        }
    }

    private fun selectSettingsCategory(selected: SettingsCategory) {
        currentSettingsCat = selected
        refreshSettingsCatVisuals()
        if (selected == SettingsCategory.CONNECTIONS) {
            requestNetworkBtPermissionsIfNeeded()
            engine.networkBt.refreshWifiResults()
            engine.networkBt.refreshBluetooth()
        }
        renderSettingsCategory()
        updateNetworkAutoScan()
    }

    private fun updateNetworkAutoScan() {
        networkAutoScanJob?.cancel()
        networkAutoScanJob = null
        if (isSettingsShowing(SettingsCategory.CONNECTIONS)) {
            requestNetworkBtPermissionsIfNeeded()
            engine.networkBt.autoScanWifiIfDue()
            engine.networkBt.autoScanBtIfDue()
            networkAutoScanJob = uiScope.launch {
                while (isActive && isSettingsShowing(SettingsCategory.CONNECTIONS)) {
                    delay(18_000L)
                    engine.networkBt.autoScanWifiIfDue()
                    engine.networkBt.autoScanBtIfDue()
                }
            }
        } else {
            engine.networkBt.stopBtScan()
        }
    }

    private fun isSettingsShowing(cat: SettingsCategory): Boolean =
        currentTab == HomeTab.SETTINGS && currentSettingsCat == cat

    private fun renderSettingsCategory() {
        val focusedRowIdx = (0 until settingsRowsContainer.childCount)
            .firstOrNull { settingsRowsContainer.getChildAt(it).hasFocus() }
        val prevScrollY = settingsDetailScroll.scrollY

        wifiConnectBar.visibility = View.GONE
        audioVolumeBar.visibility = View.GONE
        settingsRowsContainer.removeAllViews()

        when (currentSettingsCat) {
            SettingsCategory.CONNECTIONS -> renderConnectionsSettings()
            SettingsCategory.DISPLAY -> renderDisplaySettings()
            SettingsCategory.APP_SETTINGS -> renderAppSettings()
            SettingsCategory.AUDIO -> renderAudioSettings()
        }
        glassSettingsDetail.invalidate()

        if (focusedRowIdx != null &&
            currentTab == HomeTab.SETTINGS &&
            !editorOpenedFromSettings &&
            wallpaperOverlay.visibility != View.VISIBLE
        ) {
            settingsDetailScroll.post {
                if (isDestroyed || currentTab != HomeTab.SETTINGS || editorOpenedFromSettings) return@post
                settingsDetailScroll.scrollY = prevScrollY
                val count = settingsRowsContainer.childCount
                if (count > 0) {
                    var targetIdx = focusedRowIdx.coerceIn(0, count - 1)
                    if (!settingsRowsContainer.getChildAt(targetIdx).isFocusable) {
                        targetIdx = (0 until count).minByOrNull { i ->
                            if (settingsRowsContainer.getChildAt(i).isFocusable) kotlin.math.abs(i - focusedRowIdx) else Int.MAX_VALUE
                        } ?: targetIdx
                    }
                    settingsRowsContainer.getChildAt(targetIdx).takeIf { it.isFocusable }?.requestFocus()
                }
            }
        }
    }

    private fun addSettingsSectionLabel(label: String) {
        val d = resources.displayMetrics.density
        val isLight = engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT
        settingsRowsContainer.addView(TextView(this).apply {
            text = label.uppercase(Locale.getDefault())
            setTextColor(if (isLight) Color.rgb(13, 148, 136) else Color.rgb(142, 225, 198))
            textSize = 11f
            letterSpacing = 0.08f
            setTypeface(null, Typeface.BOLD)
            setPadding((4 * d).toInt(), (14 * d).toInt(), 0, (6 * d).toInt())
        })
    }

    private fun renderConnectionsSettings() {
        txtSettingsTitle.text = strings.catConnections
        txtSettingsSubtitle.text = strings.connectionsSub

        settingsRowsContainer.addView(
            createSettingRow(
                strings.appRemote,
                strings.remoteWaiting,
                if (webRemoteServer.isRunning) strings.on else strings.off
            ) {
                showWebRemoteOverlay()
            }
        )

        addSettingsSectionLabel(strings.wifiTitle)
        settingsRowsContainer.addView(
            createSettingRow(strings.wifiScan, engine.networkBt.wifiSummary.value, strings.scan) {
                requestNetworkBtPermissionsIfNeeded()
                showToast(engine.networkBt.scanWifi())
                renderSettingsCategory()
            }
        )
        val items = engine.networkBt.wifiNetworks.value
        if (items.isEmpty()) {
            settingsRowsContainer.addView(
                createSettingRow(strings.wifiNone, strings.wifiAutoScanning, strings.empty) {}
            )
        } else {
            for (item in items) {
                val badge = when {
                    item.connected -> strings.connected
                    item.secured -> "${item.levelPercent}% · Locked"
                    else -> "${item.levelPercent}%"
                }
                settingsRowsContainer.addView(
                    createSettingRow(item.ssid, if (item.secured) "WPA/Secured network" else "Open network", badge) {
                        if (item.secured && !item.connected) {
                            selectedWifiSsid = item.ssid
                            txtSelectedSsid.text = item.ssid
                            wifiConnectBar.visibility = View.VISIBLE
                            etWifiPassword.requestFocus()
                        } else {
                            showToast(engine.networkBt.connectWifi(item.ssid, ""))
                        }
                    }
                )
            }
        }

        addSettingsSectionLabel(strings.btTitle)
        val prox = engine.proximity.state.value
        val trustedAddr = prox.trustedAddress
        settingsRowsContainer.addView(
            createSettingRow(strings.btToggle, engine.networkBt.btStatus.value, strings.toggle) {
                showToast(engine.networkBt.toggleBluetooth())
            }
        )
        settingsRowsContainer.addView(
            createSettingRow(strings.btScan, "Discover remotes, speakers & phones", strings.scan) {
                requestNetworkBtPermissionsIfNeeded()
                showToast(engine.networkBt.startBtScan())
                renderSettingsCategory()
            }
        )
        val devices = engine.networkBt.btDevices.value
        if (devices.isEmpty()) {
            settingsRowsContainer.addView(
                createSettingRow(strings.btNone, strings.btAutoScanning, strings.empty) {}
            )
        } else {
            for (device in devices) {
                val isTrusted = device.address.equals(trustedAddr, ignoreCase = true)
                settingsRowsContainer.addView(
                    createSettingRow(device.name, "${device.typeLabel} · ${device.address} (tap to pair)", if (isTrusted && prox.enabled) strings.trusted else strings.pair) {
                        showToast(engine.networkBt.pairDevice(device.address))
                    }
                )
                // Only show Trusted Phone assignment when Phone Proximity Auto-Unlock is enabled.
                if (prox.enabled) {
                    settingsRowsContainer.addView(
                        createSettingRow("Auto-Unlock", "Use ${device.name} when nearby", if (isTrusted) strings.clear else strings.trust) {
                            if (isTrusted) {
                                engine.proximity.setTrustedDevice(null, null)
                                showToast("Cleared trusted phone")
                            } else {
                                engine.proximity.setTrustedDevice(device.address, device.name)
                                showToast("Trusted ${device.name} for proximity unlock")
                            }
                            renderSettingsCategory()
                        }
                    )
                }
            }
        }
    }

    private fun renderDisplaySettings() {
        val lang = engine.displayPrefs.value.language
        txtSettingsTitle.text = strings.catDisplay
        txtSettingsSubtitle.text = strings.displayCleanSub
        val style = engine.clockStyle.value
        val sleepState = engine.sleepTimer.state.value
        val depthOn = engine.lockScreen.getConfig().depthEffectEnabled

        settingsRowsContainer.addView(
            createSettingRow(
                strings.settingTheme,
                strings.settingThemeSub,
                AppStrings.themeLabel(engine.displayPrefs.value.themeMode, lang)
            ) {
                engine.updateDisplayPrefs { p ->
                    val next = if (p.themeMode == AppThemeMode.DARK) AppThemeMode.LIGHT else AppThemeMode.DARK
                    p.copy(themeMode = next)
                }
            }
        )
        settingsRowsContainer.addView(
            createSettingRow(
                strings.settingInterfaceStyle,
                strings.settingInterfaceStyleSub,
                AppStrings.interfaceStyleLabel(engine.displayPrefs.value.interfaceStyle, lang)
            ) {
                engine.updateDisplayPrefs { p ->
                    val next = if (p.interfaceStyle == InterfaceStyle.LIQUID_GLASS) {
                        InterfaceStyle.CLEAN_MATTE
                    } else {
                        InterfaceStyle.LIQUID_GLASS
                    }
                    p.copy(interfaceStyle = next)
                }
            }
        )
        settingsRowsContainer.addView(
            createSettingRow(
                strings.settingSeriesEffect,
                strings.settingSeriesEffectSub,
                engine.displayPrefs.value.seriesBackdropMode.label
            ) {
                engine.updateDisplayPrefs { p ->
                    val modes = SeriesBackdropMode.entries
                    p.copy(seriesBackdropMode = modes[(modes.indexOf(p.seriesBackdropMode) + 1) % modes.size])
                }
            }
        )
        settingsRowsContainer.addView(
            createSettingRow(strings.settingLockEditor, strings.settingLockEditorSub, strings.customize) {
                openLockEditorFromSettings()
            }
        )
        settingsRowsContainer.addView(
            createSettingRow(strings.settingLockMedia, strings.settingLockMediaSub, if (style.showMediaPlayer) strings.on else strings.off) {
                engine.updateClockStyle { it.copy(showMediaPlayer = !it.showMediaPlayer) }
                renderSettingsCategory()
            }
        )
        settingsRowsContainer.addView(
            createSettingRow(
                strings.settingWeather,
                strings.settingWeatherSub,
                if (engine.displayPrefs.value.showWeatherPill) strings.on else strings.off
            ) {
                engine.updateDisplayPrefs { p -> p.copy(showWeatherPill = !p.showWeatherPill) }
                if (engine.displayPrefs.value.showWeatherPill) {
                    refreshWeatherIfEnabled(force = true)
                }
                renderSettingsCategory()
            }
        )
        settingsRowsContainer.addView(
            createSettingRow(
                strings.settingScreensaver,
                strings.settingScreensaverSub,
                AppStrings.screensaverLabel(engine.displayPrefs.value.screensaverMode, lang)
            ) {
                engine.updateDisplayPrefs { p ->
                    val modes = ScreensaverMode.entries
                    p.copy(screensaverMode = modes[(modes.indexOf(p.screensaverMode) + 1) % modes.size])
                }
                renderSettingsCategory()
            }
        )
        settingsRowsContainer.addView(
            createSettingRow(
                strings.settingScreensaverPreview,
                strings.settingScreensaverPreviewSub,
                strings.preview
            ) {
                startScreensaverPreview()
            }
        )
        settingsRowsContainer.addView(
            createSettingRow(strings.settingSleepTimer, strings.settingSleepTimerSub, if (sleepState.isActive) sleepState.formattedRemaining else strings.off) {
                val next = engine.sleepTimer.cyclePreset()
                showToast(if (next == 0) "Sleep Timer: Off" else "Sleep Timer: ${next}m")
                renderSettingsCategory()
            }
        )

        addSettingsSectionLabel(strings.catPictureColor)
        appendPictureSettingsRows()

        settingsRowsContainer.addView(
            createSettingRow(strings.settingKeystone, strings.settingKeystoneSub, "System") {
                openSettingsOrToast(SettingsTarget.DISPLAY_KEYSTONE, "Hardware keystone settings")
            }
        )
    }

    private fun renderAppSettings() {
        val lang = engine.displayPrefs.value.language
        txtSettingsTitle.text = strings.catAppSettings
        txtSettingsSubtitle.text = strings.appSettingsSub

        val cfg = engine.lockScreen.getConfig()
        val prox = engine.proximity.state.value

        addSettingsSectionLabel("Security")
        settingsRowsContainer.addView(
            createSettingRow("Unlock", "Tap to cycle: None → PIN Code → Pattern Dots", cfg.unlockMode.label) {
                val modes = UnlockMode.entries
                val next = modes[(modes.indexOf(cfg.unlockMode) + 1) % modes.size]
                when {
                    next == UnlockMode.PIN && !engine.lockScreen.hasCustomPin() -> showSetPinDialog(activateAfter = true)
                    next == UnlockMode.DOTS && !engine.lockScreen.hasCustomPattern() -> showSetPatternDialog(activateAfter = true)
                    else -> {
                        engine.lockScreen.setUnlockMode(next)
                        showToast("Unlock mode: ${next.label}")
                        renderSettingsCategory()
                    }
                }
            }
        )
        if (cfg.unlockMode == UnlockMode.PIN) {
            settingsRowsContainer.addView(
                createSettingRow(
                    "PIN Code",
                    if (engine.lockScreen.hasCustomPin()) "Custom PIN configured" else "No PIN set",
                    if (engine.lockScreen.hasCustomPin()) "Change" else "Set"
                ) {
                    showSetPinDialog(activateAfter = false)
                }
            )
        }
        if (cfg.unlockMode == UnlockMode.DOTS) {
            settingsRowsContainer.addView(
                createSettingRow(
                    "Pattern",
                    if (engine.lockScreen.hasCustomPattern()) "Custom 3×3 pattern configured" else "No pattern set",
                    if (engine.lockScreen.hasCustomPattern()) "Change" else "Set"
                ) {
                    showSetPatternDialog(activateAfter = false)
                }
            )
        }
        settingsRowsContainer.addView(
            createSettingRow("Phone Unlock", "Auto-open lock screen when trusted phone is nearby", if (prox.enabled) strings.on else strings.off) {
                val enabled = engine.proximity.toggleEnabled()
                showToast(if (enabled) "Proximity auto-unlock enabled" else "Proximity auto-unlock disabled")
                renderSettingsCategory()
            }
        )
        if (prox.enabled) {
            settingsRowsContainer.addView(
                createSettingRow("Trusted Phone", prox.trustedAddress ?: "Select a device inside Connections", prox.trustedName ?: "None") {
                    selectSettingsCategory(SettingsCategory.CONNECTIONS)
                }
            )
            settingsRowsContainer.addView(
                createSettingRow("Distance", "RSSI threshold for auto-unlock trigger", engine.proximity.thresholdLabel(prox.thresholdDbm)) {
                    engine.proximity.cycleThresholdDbm()
                    renderSettingsCategory()
                }
            )
            settingsRowsContainer.addView(
                createSettingRow("Status", prox.statusText, if (prox.isNearby) "Nearby" else "Away") {
                    renderSettingsCategory()
                }
            )
        }

        addSettingsSectionLabel("General")
        settingsRowsContainer.addView(
            createSettingRow(
                strings.settingLanguage,
                strings.settingLanguageSub,
                lang.label
            ) {
                engine.updateDisplayPrefs { p ->
                    val next = if (p.language == AppLanguage.ENGLISH) AppLanguage.FRENCH else AppLanguage.ENGLISH
                    p.copy(language = next)
                }
            }
        )
        settingsRowsContainer.addView(
            createSettingRow(
                strings.settingDefaultLauncher,
                strings.settingDefaultLauncherSub,
                if (isDefaultLauncher()) strings.settingDefaultActive else strings.settingDefaultSet
            ) {
                requestDefaultLauncher()
            }
        )
        settingsRowsContainer.addView(
            createSettingRow(
                strings.settingAppIcons,
                strings.settingAppIconsSub,
                engine.displayPrefs.value.iconStyle.label
            ) {
                showAppIconsDialog()
            }
        )

        addSettingsSectionLabel(strings.catTaste)
        appendTasteSettingsRows()

        addSettingsSectionLabel(strings.catUpdates)
        settingsRowsContainer.addView(
            createSettingRow(strings.updatesVersion, latestUpdateMessage, "v${BuildConfig.VERSION_NAME}") {}
        )
        settingsRowsContainer.addView(
            createSettingRow(strings.updatesCheck, strings.updatesCheckSub, strings.check) {
                runUpdateCheck()
            }
        )
        for (rel in latestRollbacks) {
            val sizeMb = String.format(Locale.ROOT, "%.2f MB", rel.apkSizeBytes / (1024f * 1024f))
            settingsRowsContainer.addView(
                createSettingRow("Rollback ${rel.tagName}", "${rel.title} ($sizeMb)", "Rollback") {
                    installRelease(rel, isRollback = true)
                }
            )
        }
        settingsRowsContainer.addView(
            createSettingRow(
                strings.debugClearCache,
                "${latestPreRender.cacheSizeKb} KB",
                strings.clear
            ) {
                engine.clearPreRenderCache()
                showToast("Pre-render cache cleared")
                renderSettingsCategory()
            }
        )
        settingsRowsContainer.addView(
            createSettingRow(strings.updatesSystem, strings.updatesSystemSub, strings.open) {
                openSettingsOrToast(SettingsTarget.SYSTEM, "System Settings")
            }
        )
    }

    private fun renderAudioSettings() {
        val vol = engine.launcher.state.value.status.volumePercent
        txtSettingsTitle.text = strings.audioTitle
        txtSettingsSubtitle.text = "${strings.audioVolSubPrefix}: $vol%"
        audioVolumeBar.visibility = View.VISIBLE
        audioVolumeBar.progress = vol

        settingsRowsContainer.addView(
            createSettingRow(strings.audioVolUp, strings.audioVolUpSub, "+") {
                engine.launcher.systemController.adjustVolume(AudioManager.ADJUST_RAISE)
                engine.launcher.refreshStatusOnly()
                renderSettingsCategory()
            }
        )
        settingsRowsContainer.addView(
            createSettingRow(strings.audioVolDown, strings.audioVolDownSub, "-") {
                engine.launcher.systemController.adjustVolume(AudioManager.ADJUST_LOWER)
                engine.launcher.refreshStatusOnly()
                renderSettingsCategory()
            }
        )
        settingsRowsContainer.addView(
            createSettingRow(strings.audioMute, strings.audioMuteSub, if (vol == 0) strings.audioMuted else "$vol%") {
                engine.launcher.systemController.toggleMute()
                engine.launcher.refreshStatusOnly()
                renderSettingsCategory()
            }
        )
        settingsRowsContainer.addView(
            createSettingRow(
                strings.audioSounds,
                strings.audioSoundsSub,
                if (engine.displayPrefs.value.uiSoundsEnabled) strings.on else strings.off
            ) {
                engine.updateDisplayPrefs { p -> p.copy(uiSoundsEnabled = !p.uiSoundsEnabled) }
                if (engine.displayPrefs.value.uiSoundsEnabled) soundEngine.playUnlock()
                renderSettingsCategory()
            }
        )
    }

    private fun showAppIconsDialog() {
        val currentStyle = engine.displayPrefs.value.iconStyle
        val items = arrayOf(
            "Icon Style: ${currentStyle.label} (Switch)",
            "Convert All Icons to Pure B&W",
            "Edit Individual App Icons"
        )
        AlertDialog.Builder(this)
            .setTitle(strings.settingAppIcons)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> {
                        engine.updateDisplayPrefs { p ->
                            val styles = AppIconStyle.entries
                            p.copy(iconStyle = styles[(styles.indexOf(p.iconStyle) + 1) % styles.size])
                        }
                        engine.launcher.evictVisualCache()
                        appsAdapter.notifyDataSetChanged()
                        mostUsedAdapter.notifyDataSetChanged()
                        renderSettingsCategory()
                    }
                    1 -> {
                        uiScope.launch {
                            val isLight = engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT
                            val style = engine.displayPrefs.value.iconStyle
                            val darkFg = when (style) {
                                AppIconStyle.BLACK_BW -> true
                                AppIconStyle.WHITE_BW -> false
                                else -> isLight
                            }
                            showToast("Converting icons to pure B&W…")
                            val count = withContext(Dispatchers.Default) {
                                engine.iconManager.preConvertAllToPureBw(
                                    apps = latestAllApps,
                                    iconProvider = { pkg -> engine.launcher.getAppIcon(pkg) },
                                    darkForeground = darkFg
                                )
                            }
                            if (style == AppIconStyle.ORIGINAL) {
                                engine.updateDisplayPrefs { it.copy(iconStyle = AppIconStyle.AUTO_BW) }
                            }
                            engine.launcher.evictVisualCache()
                            appsAdapter.notifyDataSetChanged()
                            mostUsedAdapter.notifyDataSetChanged()
                            showToast("Saved $count pure B&W icons!")
                        }
                    }
                    2 -> showIconEditorOverlay()
                }
            }
            .setNegativeButton(strings.close, null)
            .show()
    }

    private fun appendPictureSettingsRows() {
        val status = color.status.value

        fun row(title: String, subtitle: String, badge: String, onClick: () -> Unit) {
            settingsRowsContainer.addView(createSettingRow(title, subtitle, badge, onClick))
        }

        row(
            "Calibrate",
            "Guided tests for white, shadows, highlights and color",
            if (status.calibrated) "Redo" else "Start"
        ) { openCalibration(roomOnly = false) }
        if (!status.calibrated) return

        row("Color Filter", "Turn off to compare with the original picture", if (status.enabled) "On" else "Off") {
            color.setEnabled(!status.enabled)
        }
        val source = when {
            status.roomMode != RoomMode.AUTO -> "Fixed. Choose Auto to follow the room"
            status.hasLightSensor -> "Follows the room with the light sensor"
            else -> "Follows daylight, based on your room measurements"
        }
        row("Room Light", source, status.roomMode.label) { color.cycleRoomMode() }
        row(
            "Room Measure",
            "Measure once by day and once at night to improve Auto",
            String.format(Locale.ROOT, "%.0f%%", status.room * 100f)
        ) { openCalibration(roomOnly = true) }
        row(
            "System Color",
            if (status.systemWide) "Movies, apps and the launcher are all corrected"
            else "Needs root. Only this launcher is corrected now",
            if (status.systemWide) "Active" else "Launcher only"
        ) {
            if (!status.systemWide) showToast("Connect a PC and run tools/enable-system-color.ps1")
        }
        if (!status.systemWide) {
            val gains = ColorMath.whiteGains(color.profile.warmth, color.profile.tint).map { (it * 100).roundToInt() }
            row(
                "White Balance",
                "If your projector's own menu has RGB gain, enter these, then calibrate again",
                "R ${gains[0]}  G ${gains[1]}  B ${gains[2]}"
            ) { openSettingsOrToast(SettingsTarget.DISPLAY_KEYSTONE, "Projector display settings") }
        }
    }

    private fun appendTasteSettingsRows() {
        val log = recommendations.log.value

        fun row(title: String, subtitle: String, badge: String, onClick: () -> Unit) {
            settingsRowsContainer.addView(createSettingRow(title, subtitle, badge, onClick))
        }

        val detects = recommendations.canDetectPlayback()
        row(
            "App Tracking",
            if (detects) "Notices finished titles in apps that share what they play" else "Needs notification access. Notifications are never read",
            if (detects) "On" else "Turn on"
        ) { openWatchDetectionSettings() }
        val browserReady = PicWebView.canDetect()
        row(
            "Web Tracking",
            if (browserReady) "Notices long videos you play in the built-in browser" else "This projector's web engine is too old for this",
            if (!browserReady) "Unavailable" else if (recommendations.browserDetection) "On" else "Off"
        ) {
            if (browserReady) {
                recommendations.browserDetection = !recommendations.browserDetection
                renderSettingsCategory()
            }
        }

        val installed = recommendations.installedServices().keys
        StreamingService.entries
            .filter { it.history != null || it in installed }
            .sortedByDescending { it.history != null }
            .forEach { service ->
                if (service.history == null) {
                    row(service.label, "No history page to import. Detected while it plays, if the app shares it", "Installed") {
                        showToast("${service.label} has no history to import. Log titles by hand if it is not detected")
                    }
                    return@forEach
                }
                val synced = log.connections[service.code]
                row(
                    service.label,
                    when (synced) {
                        null -> "Sign in once to import what you've watched"
                        0L -> "The sign-in expired"
                        else -> "New titles are imported once a day. ${log.seen.count { it.source == service.label }} waiting for your rating"
                    },
                    when (synced) {
                        null -> "Connect"
                        0L -> "Sign in again"
                        else -> "Connected"
                    }
                ) {
                    returningFromExternalApp = true
                    startActivity(BrowserActivity.connect(this, service))
                }
            }

        row("Log Watched", "Search any movie or series and rate it", "${log.ratings.size} rated") {
            returningFromExternalApp = true
            @Suppress("DEPRECATION")
            startActivityForResult(
                Intent(this, RecommendationsActivity::class.java).putExtra(RecommendationsActivity.EXTRA_LOG, true),
                REQ_RECOMMENDATIONS
            )
        }
        row("Clear Data", "Ratings, watch history, connections and browser sign-ins", "Delete") { confirmDeleteTaste() }
    }

    private fun openWatchDetectionSettings() {
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            returningFromExternalApp = true
            showToast("Allow Projector Launcher so it can see when a title ends")
        } catch (_: ActivityNotFoundException) {
            showToast("This projector hides that setting. Run tools/enable-watch-detection.ps1 on a PC")
        }
    }

    private fun confirmDeleteTaste() {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Delete all your taste data?")
            .setMessage("This removes your ratings, watch history and connections, and signs you out of every site in the browser. It can't be undone.")
            .setNegativeButton("Keep", null)
            .setPositiveButton("Delete") { _, _ ->
                recommendations.deleteAll()
                SeenImpressionTracker(this).clearAll()
                PicWebView.deleteAllData(this)
                renderSettingsCategory()
                showToast("All taste data deleted")
            }
            .show()
            .getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus()
    }

    private fun openCalibration(roomOnly: Boolean) {
        returningFromExternalApp = true
        startActivity(
            Intent(this, CalibrationActivity::class.java).putExtra(CalibrationActivity.EXTRA_ROOM_ONLY, roomOnly)
        )
    }

    private fun createSettingRow(title: String, subtitle: String, badge: String, onClick: () -> Unit): View {
        val d = resources.displayMetrics.density
        val isLight = engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT
        val matte = isCleanMatte()
        val titleColor = if (isLight) Color.rgb(15, 23, 42) else Color.WHITE
        val subColor = if (isLight) Color.rgb(51, 65, 85) else if (matte) RecsUi.MUTED else Color.rgb(218, 226, 238)
        val badgeColor = if (isLight) Color.rgb(4, 120, 87) else Color.rgb(142, 225, 198)
        val shadowColor = if (matte) Color.TRANSPARENT else if (isLight) Color.argb(120, 255, 255, 255) else Color.argb(225, 0, 0, 0)
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            if (matte) {
                background = RecsUi.focusable(
                    normal = if (isLight) Color.rgb(230, 236, 245) else Color.rgb(35, 41, 54),
                    focused = if (isLight) Color.rgb(209, 238, 228) else Color.rgb(46, 58, 72),
                    radius = 12f * d
                )
            } else {
                setBackgroundResource(if (isLight) R.drawable.settings_row_bg_light else R.drawable.settings_row_bg)
            }
            isClickable = true
            isFocusable = true
            setPadding((16 * d).toInt(), (12 * d).toInt(), (16 * d).toInt(), (12 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (8 * d).toInt()
            }

            val textCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                addView(TextView(context).apply {
                    text = title
                    setTextColor(titleColor)
                    textSize = 14f
                    setTypeface(null, Typeface.BOLD)
                    setShadowLayer(6f, 0f, 1.5f, shadowColor)
                })
                if (subtitle.isNotBlank()) {
                    addView(TextView(context).apply {
                        text = subtitle
                        setTextColor(subColor)
                        textSize = 11.5f
                        setPadding(0, (2 * d).toInt(), 0, 0)
                        setShadowLayer(6f, 0f, 1.5f, shadowColor)
                    })
                }
            }
            addView(textCol)

            addView(TextView(context).apply {
                text = badge
                setTextColor(badgeColor)
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setShadowLayer(6f, 0f, 1.5f, shadowColor)
                setPadding((12 * d).toInt(), (4 * d).toInt(), (4 * d).toInt(), (4 * d).toInt())
            })

            setOnFocusChangeListener { v, focused ->
                if (focused) soundEngine.playFocus()
                FluidViewPhysics.springScale(v, if (focused) 1.015f else 1.0f)
                glassSettingsDetail.invalidate()
            }
            setOnClickListener { v ->
                soundEngine.playClick()
                FluidViewPhysics.kickEnergy(v, 0.55f)
                onClick()
            }
        }
    }

    private fun wireLockAndUnlockOverlays() {
        lockClockOverlay.setOnClickListener {
            engine.lockScreen.showPinPad()
        }
        lockClockOverlay.setOnGenericMotionListener { view, event ->
            if (event.action == MotionEvent.ACTION_HOVER_MOVE && view.width > 0 && view.height > 0) {
                val nx = ((event.x / view.width) - 0.5f) * 2f
                val ny = ((event.y / view.height) - 0.5f) * 2f
                depthLockView.setParallaxInput(nx, ny)
            }
            false
        }

        findViewById<View>(R.id.btnMediaPrev).setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            engine.lockMedia.previous()
        }
        btnMediaPlayPause.setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            engine.lockMedia.playPause()
        }
        findViewById<View>(R.id.btnMediaNext).setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            engine.lockMedia.next()
        }

        findViewById<View>(R.id.pinTopBar).setOnClickListener {
            engine.lockScreen.returnToClock()
        }

        val digitIds = listOf(
            R.id.key0 to 0, R.id.key1 to 1, R.id.key2 to 2, R.id.key3 to 3, R.id.key4 to 4,
            R.id.key5 to 5, R.id.key6 to 6, R.id.key7 to 7, R.id.key8 to 8, R.id.key9 to 9
        )
        for ((id, digit) in digitIds) {
            findViewById<View>(id).setOnClickListener { v ->
                FluidViewPhysics.kickEnergy(v, 1.15f)
                val ok = engine.lockScreen.onDigit(digit)
                if (!ok && engine.lockScreen.state.value.errorMessage != null) {
                    FluidViewPhysics.springShake(unlockContentContainer, 18f)
                }
            }
        }
        findViewById<View>(R.id.keyBack).setOnClickListener { v ->
            FluidViewPhysics.kickEnergy(v)
            engine.lockScreen.returnToClock()
        }
        findViewById<View>(R.id.keyDel).setOnClickListener { v ->
            FluidViewPhysics.kickEnergy(v)
            engine.lockScreen.onBackspace()
        }

        // Pattern dots unlock (controller & remote friendly + instant live match!)
        patternDotsView.onSelectionChanged = { count ->
            txtPinValue.text = if (count == 0) "••••" else "●".repeat(count)
        }
        patternDotsView.onLivePatternChanged = { dots ->
            val ok = engine.lockScreen.onPatternSubmitted(dots)
            if (ok) {
                true
            } else {
                false
            }
        }
        patternDotsView.onPatternComplete = { dots ->
            val ok = engine.lockScreen.onPatternSubmitted(dots)
            if (!ok) {
                patternDotsView.showError()
                FluidViewPhysics.springShake(unlockContentContainer, 18f)
            }
        }
        patternDotsView.onRequestPinFallback = {
            engine.lockScreen.switchChallengeToPinFallback()
        }
        patternDotsView.onRequestBack = {
            engine.lockScreen.returnToClock()
        }
        findViewById<View>(R.id.btnPatternClear).setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            patternDotsView.clearPattern()
        }
        findViewById<View>(R.id.btnPatternUnlock).setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            patternDotsView.submitCurrent()
        }
        btnSwitchUnlockChallenge.setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            val mode = engine.lockScreen.state.value.activeChallengeMode
            if (mode == UnlockMode.DOTS) {
                engine.lockScreen.switchChallengeToPinFallback()
            } else {
                engine.lockScreen.switchChallengeToDots()
            }
        }
    }

    private fun wireLockEditor() {
        for ((tab, view) in edTabs) {
            view.setOnClickListener {
                FluidViewPhysics.kickEnergy(view, 0.7f)
                selectEditorTab(tab)
            }
        }
        findViewById<View>(R.id.btnWallpaperDone).setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            hideLockEditor()
        }
        findViewById<View>(R.id.btnBrowseGallery).setOnClickListener {
            fileExplorerPickingWallpaper = true
            showFileExplorerOverlay()
        }
        findViewById<View>(R.id.btnRotateWallpaper).setOnClickListener {
            val deg = engine.rotateActiveWallpaper()
            wallpaperThumbs.clear()
            refreshWallpaperList()
            showToast("Rotated to $deg°")
        }
        btnClockDepthMode.setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            engine.updateClockStyle { s ->
                val modes = ClockDepthMode.entries
                s.copy(depthMode = modes[(modes.indexOf(s.depthMode) + 1) % modes.size])
            }
        }
        btnClockAnchor.setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            anchorSnapActive = !anchorSnapActive
            updateAnchorButtonUi(engine.clockStyle.value.anchor)
        }
        findViewById<View>(R.id.btnMoveLeft).setOnClickListener { moveOrSnapClock(-1, 0) }
        findViewById<View>(R.id.btnMoveRight).setOnClickListener { moveOrSnapClock(1, 0) }
        findViewById<View>(R.id.btnMoveUp).setOnClickListener { moveOrSnapClock(0, -1) }
        findViewById<View>(R.id.btnMoveDown).setOnClickListener { moveOrSnapClock(0, 1) }
        btnClockLayout.setOnClickListener {
            engine.updateClockStyle { s ->
                val next = if (s.layout == ClockLayout.HORIZONTAL) ClockLayout.STACKED else ClockLayout.HORIZONTAL
                s.copy(layout = next)
            }
        }
        btnClockFont.setOnClickListener {
            engine.updateClockStyle { s ->
                val fonts = ClockFont.entries
                s.copy(font = fonts[(fonts.indexOf(s.font) + 1) % fonts.size])
            }
        }
        btnClockColor.setOnClickListener {
            engine.updateClockStyle { s ->
                val colors = ClockColorPreset.entries
                s.copy(colorPreset = colors[(colors.indexOf(s.colorPreset) + 1) % colors.size])
            }
        }
        findViewById<View>(R.id.btnScaleMinus).setOnClickListener {
            engine.updateClockStyle { s -> s.copy(scale = (s.scale - 0.1f).coerceIn(0.65f, 1.45f)) }
        }
        findViewById<View>(R.id.btnScalePlus).setOnClickListener {
            engine.updateClockStyle { s -> s.copy(scale = (s.scale + 0.1f).coerceIn(0.65f, 1.45f)) }
        }
        btnToggleDate.setOnClickListener {
            engine.updateClockStyle { s -> s.copy(showDate = !s.showDate) }
        }
    }

    private fun moveOrSnapClock(dx: Int, dy: Int) {
        if (anchorSnapActive) {
            engine.updateClockStyle { s ->
                s.copy(anchor = s.anchor.snap(dx, dy), offsetXNorm = 0f, offsetYNorm = 0f)
            }
        } else {
            engine.updateClockStyle { s ->
                s.copy(
                    offsetXNorm = (s.offsetXNorm + dx * 0.04f).coerceIn(-0.4f, 0.4f),
                    offsetYNorm = (s.offsetYNorm + dy * 0.04f).coerceIn(-0.3f, 0.45f)
                )
            }
        }
    }

    private fun updateAnchorButtonUi(anchor: ClockAnchor) {
        if (anchorSnapActive) {
            btnClockAnchor.text = "Anchor: ${anchor.label}"
            btnClockAnchor.setBackgroundResource(R.drawable.nav_tab_active_bg)
            btnClockAnchor.setTextColor(Color.rgb(14, 16, 20))
        } else {
            btnClockAnchor.text = "Anchor: Off (Free)"
            btnClockAnchor.setBackgroundResource(R.drawable.tv_focus_bg)
            btnClockAnchor.setTextColor(Color.WHITE)
        }
    }

    private fun selectEditorTab(selected: EditorTab) {
        for ((tab, view) in edTabs) {
            val active = tab == selected
            view.setBackgroundResource(if (active) R.drawable.nav_tab_active_bg else R.drawable.nav_tab_idle_bg)
            view.setTextColor(if (active) Color.rgb(14, 16, 20) else Color.rgb(226, 232, 240))
            edPanes[tab]?.visibility = if (active) View.VISIBLE else View.GONE
        }
        glassEditorDock.invalidate()
    }

    private fun openLockEditorFromSettings() {
        editorOpenedFromSettings = true
        engine.loadActiveWallpaper(forceReload = false)
        lockClockOverlay.animate().cancel()
        lockClockOverlay.alpha = 1f
        lockClockOverlay.scaleX = 1f
        lockClockOverlay.scaleY = 1f
        lockClockOverlay.translationX = 0f
        lockClockOverlay.translationY = 0f
        lockClockOverlay.visibility = View.VISIBLE

        adaptiveClockView.animate().cancel()
        adaptiveClockView.alpha = 1f
        adaptiveClockView.scaleX = 1f
        adaptiveClockView.scaleY = 1f
        adaptiveClockView.translationX = 0f
        adaptiveClockView.translationY = 0f
        adaptiveClockView.visibility = View.VISIBLE
        adaptiveClockView.timeText = engine.launcher.state.value.status.timeText
        adaptiveClockView.dateText = dateFormat.format(Date())
        adaptiveClockView.invalidate()
        depthLockView.invalidate()

        val activeOpt = engine.wallpapers.getActiveOption()
        animatedLockWallpaper.setActive(activeOpt.mediaType != WallpaperMediaType.STATIC_IMAGE)
        updateAnimatedForegroundState()
        showLockEditor()
    }

    private fun showLockEditor() {
        refreshWallpaperList()
        wallpaperOverlay.alpha = 0f
        wallpaperOverlay.translationY = 48f
        wallpaperOverlay.visibility = View.VISIBLE
        wallpaperOverlay.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(260)
            .setUpdateListener { glassEditorDock.invalidate() }
            .start()
        edTabs[EditorTab.IMAGE]?.requestFocus()
    }

    private fun hideLockEditor() {
        wallpaperOverlay.animate()
            .alpha(0f)
            .translationY(42f)
            .setDuration(200)
            .withEndAction {
                wallpaperOverlay.visibility = View.GONE
                if (editorOpenedFromSettings) {
                    editorOpenedFromSettings = false
                    lockClockOverlay.visibility = View.GONE
                    animatedLockWallpaper.setActive(false)
                    animatedLockForeground.running = false
                    animatedDepthJob?.cancel()
                    homeContainer.visibility = View.VISIBLE
                    (settingsRowsContainer.getChildAt(0) ?: setCats[currentSettingsCat])?.requestFocus()
                } else if (engine.lockScreen.state.value.stage == LockStage.CLOCK) {
                    lockClockOverlay.requestFocus()
                }
            }
            .start()
    }

    private fun refreshWallpaperList() {
        val options = engine.wallpapers.listOptions()
        val customCount = options.count { it.filePath != null }
        val liveCount = options.count { it.mediaType == WallpaperMediaType.LIVE_SHADER }
        val presetCount = options.size - customCount - liveCount
        txtWallpaperCount.text = "$customCount custom · $liveCount live · $presetCount presets (${options.size} total)"
        wallpaperAdapter.submitList(options)
    }

    private fun loadSeriesBackdrop(item: ShowCardItem) {
        val cacheKey = item.id
        activeBackdropQuery = cacheKey
        activeSeriesItem = item
        homeBaseParallaxX = ((item.rank - 3) / 2.5f).coerceIn(-0.8f, 0.8f)
        applyHomeBackdropParallax(0f, 0f)
        txtHeroSeriesInfo.text = listOfNotNull(item.title, item.meta.takeIf { it.isNotBlank() }).joinToString("  ·  ")

        val instantBg = engine.seriesArtwork.getCachedBackdrop(cacheKey)
            ?: engine.seriesArtwork.getCachedBackdrop(item.query)
        if (instantBg != null && !instantBg.isRecycled) {
            activeRawBackdrop = instantBg
            activeRawBackdropKey = cacheKey
        } else if (activeRawBackdropKey != cacheKey) {
            activeRawBackdrop = null
            activeRawBackdropKey = cacheKey
        }
        val placeholder = instantBg ?: posterBitmaps.getOrPut("bg_${item.id}") {
            ShowCatalog.createPlaceholderBitmap(item, 640, 360)
        }
        depthHomeBackdrop.animate().cancel()
        depthHomeBackdrop.alpha = if (instantBg != null) 0.88f else 0.72f
        depthHomeBackdrop.setLayers(placeholder, null)

        seriesBackdropJob?.cancel()
        seriesBackdropJob = uiScope.launch {
            val directBgUrl = item.backdropUrl
            var backdrop: Bitmap? = instantBg ?: if (directBgUrl != null) {
                engine.seriesArtwork.fetchDirectBackdrop(cacheKey, directBgUrl)
            } else {
                null
            }
            if (backdrop == null) {
                val info = engine.seriesArtwork.fetchInfo(item.query)
                if (info != null && !isDestroyed && activeBackdropQuery == cacheKey) {
                    val parts = listOfNotNull(
                        info.showName,
                        info.year,
                        info.genres.takeIf { it.isNotBlank() },
                        info.rating?.let { "★ $it" }
                    )
                    txtHeroSeriesInfo.text = parts.joinToString("  ·  ")
                    val bgUrl = info.backdropUrl ?: item.posterUrl ?: info.posterUrl
                    if (bgUrl != null) {
                        backdrop = engine.seriesArtwork.fetchBackdrop(item.query, bgUrl)
                    }
                } else if (item.posterUrl != null) {
                    backdrop = engine.seriesArtwork.fetchDirectBackdrop(cacheKey, item.posterUrl)
                }
            }
            if (backdrop == null || isDestroyed || activeBackdropQuery != cacheKey) return@launch

            activeRawBackdrop = backdrop
            activeRawBackdropKey = cacheKey

            val mode = engine.displayPrefs.value.seriesBackdropMode
            depthHomeBackdrop.rippleEnabled = mode == SeriesBackdropMode.WATER_RIPPLE
            updateBackdropRipplePlayback()
            depthHomeBackdrop.animate().cancel()
            depthHomeBackdrop.alpha = 0.30f

            if (mode != SeriesBackdropMode.DEPTH_DETACHED) {
                depthHomeBackdrop.setLayers(backdrop, null)
                depthHomeBackdrop.animate().alpha(0.88f).setDuration(360).setUpdateListener {
                    glassNavRail.invalidate()
                    glassSearchBubble.invalidate()
                    if (currentTab == HomeTab.SETTINGS) {
                        glassSettingsSidebar.invalidate()
                        glassSettingsDetail.invalidate()
                    }
                }.start()
                return@launch
            }

            val cached = seriesDetachedLayers[cacheKey]
                ?.takeIf { !it.inpaintedBackground.isRecycled && !it.foregroundCutout.isRecycled }
                ?: engine.preRenderCache.getSeriesDetachedCache(item.query)?.also { disk ->
                    seriesDetachedLayers[cacheKey] = disk
                }
            if (cached != null) {
                depthHomeBackdrop.setLayers(cached.inpaintedBackground, cached.foregroundCutout)
            } else {
                depthHomeBackdrop.setLayers(backdrop, null)
            }
            depthHomeBackdrop.animate()
                .alpha(0.88f)
                .setDuration(380)
                .setUpdateListener {
                    glassNavRail.invalidate()
                    glassSearchBubble.invalidate()
                    if (currentTab == HomeTab.SETTINGS) {
                        glassSettingsSidebar.invalidate()
                        glassSettingsDetail.invalidate()
                    }
                }
                .start()

            if (cached == null) {
                val detached = withContext(Dispatchers.Default) {
                    val depthMap = engine.depthEstimator.estimate(backdrop)
                    DepthLayerCompositor.createDetachedScene(
                        source = backdrop,
                        depthMap = depthMap,
                        threshold = 0.44f,
                        feather = 0.14f,
                        maxDimension = 720
                    )
                }
                if (isDestroyed) {
                    if (!detached.inpaintedBackground.isRecycled) detached.inpaintedBackground.recycle()
                    if (!detached.foregroundCutout.isRecycled) detached.foregroundCutout.recycle()
                    return@launch
                }
                if (seriesDetachedLayers.size >= 5) {
                    val firstKey = seriesDetachedLayers.keys.first()
                    seriesDetachedLayers.remove(firstKey)?.let { old ->
                        if (!old.inpaintedBackground.isRecycled) old.inpaintedBackground.recycle()
                        if (!old.foregroundCutout.isRecycled) old.foregroundCutout.recycle()
                    }
                }
                seriesDetachedLayers[cacheKey] = detached
                if (activeBackdropQuery == cacheKey &&
                    engine.displayPrefs.value.seriesBackdropMode == SeriesBackdropMode.DEPTH_DETACHED
                ) {
                    depthHomeBackdrop.setLayers(detached.inpaintedBackground, detached.foregroundCutout)
                }
            }
        }
    }

    private fun applyHomeBackdropParallax(driftX: Float, driftY: Float) {
        val x = (homeBaseParallaxX + homeHoverParallaxX + driftX).coerceIn(-1f, 1f)
        val y = (homeScrollParallaxY + homeHoverParallaxY + driftY).coerceIn(-1f, 1f)
        depthHomeBackdrop.setParallaxInput(x, y)
    }

    private fun wireIconEditorOverlay() {
        findViewById<View>(R.id.btnCloseIconEditor).setOnClickListener { hideIconEditorOverlay() }
        findViewById<View>(R.id.btnIconPickCustom).setOnClickListener {
            val openDoc = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/*"
            }
            try {
                @Suppress("DEPRECATION")
                startActivityForResult(openDoc, REQ_PICK_CUSTOM_ICON)
            } catch (_: ActivityNotFoundException) {
                showToast("No image picker available on this TV")
            }
        }
        findViewById<View>(R.id.btnIconConvertBw).setOnClickListener {
            val pkg = editingIconPackage ?: return@setOnClickListener
            val darkFg = engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT
            if (engine.iconManager.forcePureBw(pkg, engine.launcher.getAppIcon(pkg), darkFg)) {
                engine.launcher.evictVisualCache()
                appsAdapter.notifyDataSetChanged()
                mostUsedAdapter.notifyDataSetChanged()
                renderIconEditorList()
                showToast("Saved pure B&W icon for ${editingIconLabel ?: pkg}")
            }
        }
        findViewById<View>(R.id.btnIconInvertBw).setOnClickListener {
            val pkg = editingIconPackage ?: return@setOnClickListener
            val inv = engine.iconManager.toggleInvert(pkg)
            engine.launcher.evictVisualCache()
            appsAdapter.notifyDataSetChanged()
            mostUsedAdapter.notifyDataSetChanged()
            renderIconEditorList()
            showToast(if (inv) "Inverted B&W silhouette" else "Normal B&W silhouette")
        }
        findViewById<View>(R.id.btnIconReset).setOnClickListener {
            val pkg = editingIconPackage ?: return@setOnClickListener
            engine.iconManager.resetAppIcon(pkg)
            engine.launcher.evictVisualCache()
            appsAdapter.notifyDataSetChanged()
            mostUsedAdapter.notifyDataSetChanged()
            renderIconEditorList()
            showToast("Reset icon for ${editingIconLabel ?: pkg}")
        }
    }

    private fun showIconEditorOverlay(preselectPackage: String? = null) {
        renderIconEditorList()
        if (preselectPackage != null) {
            val target = latestAllApps.firstOrNull { it.packageName == preselectPackage }
            if (target != null) {
                editingIconPackage = target.packageName
                editingIconLabel = target.label
                txtSelectedIconApp.text = "Editing: ${target.label}"
                iconEditorActionsBar.visibility = View.VISIBLE
            }
        }
        iconEditorOverlay.alpha = 0f
        iconEditorOverlay.visibility = View.VISIBLE
        iconEditorOverlay.animate().alpha(1f).setDuration(220).start()
        if (preselectPackage != null && iconEditorActionsBar.visibility == View.VISIBLE) {
            findViewById<View>(R.id.btnIconConvertBw).requestFocus()
        } else {
            findViewById<View>(R.id.btnCloseIconEditor).requestFocus()
        }
    }

    private fun showAppOptionsDialog(entry: AppEntry) {
        soundEngine.playClick()
        val displayLabel = AppStrings.builtinLabel(entry.packageName, entry.label, strings.language)
        val options = mutableListOf<Pair<String, () -> Unit>>()
        options.add((if (entry.isPinned) strings.appOptUnpin else strings.appOptPin) to {
            val pinned = engine.launcher.togglePin(entry.packageName)
            showToast(if (pinned) "Pinned $displayLabel" else "Unpinned $displayLabel")
        })
        options.add(strings.appOptEditIcon to {
            showIconEditorOverlay(preselectPackage = entry.packageName)
        })
        if (WebAppUrl.isWebApp(entry.packageName)) {
            options.add(strings.appOptRemoveWebsite to {
                if (engine.launcher.removeWebApp(entry.packageName)) {
                    showToast(String.format(strings.websiteRemovedFmt, displayLabel))
                }
            })
        } else if (!BuiltinApps.isBuiltin(entry.packageName)) {
            options.add(strings.appOptAppInfo to {
                openAppInfoSettings(entry.packageName, displayLabel)
            })
            options.add(strings.appOptUninstall to {
                launchUninstallPackage(entry.packageName, displayLabel)
            })
        }
        val labels = options.map { it.first }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(displayLabel)
            .setItems(labels) { _, which -> options.getOrNull(which)?.second?.invoke() }
            .setNegativeButton(strings.close, null)
            .show()
    }

    private fun openAppInfoSettings(packageName: String, label: String) {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
            }
            returningFromExternalApp = true
            startActivity(intent)
        } catch (_: Exception) {
            showToast("Unable to open App Info for $label")
        }
    }

    private fun launchUninstallPackage(packageName: String, label: String) {
        try {
            val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            returningFromExternalApp = true
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            openAppInfoSettings(packageName, label)
        } catch (_: Exception) {
            openAppInfoSettings(packageName, label)
        }
    }

    private fun showAddWebsiteDialog() {
        soundEngine.playClick()
        val d = resources.displayMetrics.density
        val pad = (18 * d).toInt()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, pad / 2)
        }
        val nameInput = EditText(this).apply {
            hint = strings.websiteNameHint
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        }
        val urlInput = EditText(this).apply {
            hint = strings.websiteUrlHint
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        box.addView(nameInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = (10 * d).toInt()
        })
        box.addView(urlInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        AlertDialog.Builder(this)
            .setTitle(strings.addWebsiteTitle)
            .setView(box)
            .setPositiveButton(strings.apply) { _, _ ->
                val rawUrl = urlInput.text?.toString().orEmpty()
                val rawName = nameInput.text?.toString().orEmpty()
                val added = engine.launcher.addWebApp(rawName, rawUrl)
                if (added != null) {
                    soundEngine.playClick()
                    showToast(String.format(strings.websiteAddedFmt, added.name))
                } else {
                    soundEngine.playError()
                    showToast(strings.websiteInvalidUrl)
                }
            }
            .setNegativeButton(strings.close, null)
            .show()
    }

    private fun installUploadedApk(apkFile: File) {
        soundEngine.playClick()
        showToast(String.format(strings.apkReceivedInstallingFmt, apkFile.name))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            try {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:$packageName")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                returningFromExternalApp = true
                startActivity(permIntent)
            } catch (_: Exception) {
            }
            showToast(strings.apkInstallFailed)
            return
        }
        val launched = engine.updater.installUpdate(apkFile)
        if (launched) {
            returningFromExternalApp = true
        } else {
            soundEngine.playError()
            showToast(strings.apkInstallFailed)
        }
    }

    private fun hideIconEditorOverlay() {
        iconEditorOverlay.animate().alpha(0f).setDuration(180).withEndAction {
            iconEditorOverlay.visibility = View.GONE
        }.start()
    }

    private fun renderIconEditorList() {
        iconEditorList.removeAllViews()
        for (app in latestAllApps) {
            val badge = engine.iconManager.getStatusBadge(app.packageName)
            val row = createSettingRow(app.label, app.packageName, badge) {
                editingIconPackage = app.packageName
                editingIconLabel = app.label
                txtSelectedIconApp.text = "Editing: ${app.label}"
                iconEditorActionsBar.visibility = View.VISIBLE
                findViewById<View>(R.id.btnIconConvertBw).requestFocus()
            }
            iconEditorList.addView(row)
        }
    }

    private fun showAllShowsOverlay() {
        allShowsOverlay.alpha = 0f
        allShowsOverlay.scaleX = 0.94f
        allShowsOverlay.scaleY = 0.94f
        allShowsOverlay.visibility = View.VISIBLE
        allShowsOverlay.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(260)
            .withEndAction { findViewById<View>(R.id.btnCloseAllShows).requestFocus() }
            .start()
    }

    private fun hideAllShowsOverlay() {
        allShowsOverlay.animate()
            .alpha(0f)
            .scaleX(0.95f)
            .scaleY(0.95f)
            .setDuration(200)
            .withEndAction {
                allShowsOverlay.visibility = View.GONE
                if (currentTab == HomeTab.HOME) focusInitialHomeTarget() else navTabs[currentTab]?.requestFocus()
            }
            .start()
    }

    private fun startHomeBackdropDrift() {
        if (isCleanMatte()) return
        if (homeBackdropDriftJob?.isActive == true) return
        homeBackdropDriftJob = uiScope.launch {
            while (isActive) {
                val now = SystemClock.uptimeMillis()
                val limits = engine.debugLimits.value
                val intervalMs = DynamicFpsGovernor.computeFrameIntervalMs(
                    nowMs = now,
                    lastInteractionMs = lastDynamicInteractionMs,
                    dynamicEnabled = limits.dynamicFpsEnabled,
                    maxFpsCap = limits.fpsCap
                )
                depthHomeBackdrop.minFrameIntervalMs = intervalMs
                val t = (now - homeDriftStartMs) * 0.001f
                val driftX = sin(t * 0.42f) * 0.24f
                val driftY = cos(t * 0.31f) * 0.14f
                applyHomeBackdropParallax(driftX, driftY)
                // Do NOT force-invalidate LiquidGlassViews every frame while idle — that caused the 7fps storm!
                delay(intervalMs.coerceAtLeast(33L))
            }
        }
    }

    private fun stopHomeBackdropDrift() {
        homeBackdropDriftJob?.cancel()
        homeBackdropDriftJob = null
    }

    private fun openSystemImagePicker() {
        val openDoc = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(openDoc, REQ_PICK_IMAGE)
        } catch (_: ActivityNotFoundException) {
            showToast("No file picker on this TV — use tools\\push-wallpaper.ps1 <file>")
        }
    }

    private fun requestNetworkBtPermissionsIfNeeded() {
        val needed = mutableListOf<String>()
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.BLUETOOTH_SCAN)
            }
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.BLUETOOTH_CONNECT)
            }
        }
        if (needed.isNotEmpty()) {
            requestPermissions(needed.toTypedArray(), REQ_NET_BT_PERMS)
        }
    }

    private fun smoothScrollHomeTo(targetY: Int) {
        homeScrollAnimator?.cancel()
        val start = paneHomeScroll.scrollY
        val clamped = targetY.coerceAtLeast(0)
        if (start == clamped) return
        homeScrollAnimator = android.animation.ObjectAnimator.ofInt(paneHomeScroll, "scrollY", start, clamped).apply {
            duration = 320L
            interpolator = android.view.animation.PathInterpolator(0.22f, 1f, 0.36f, 1f)
            start()
        }
    }

    private fun isContinueItemPlayable(item: ContinueWatchingItem): Boolean {
        val installedPkgs = engine.launcher.state.value.apps.mapTo(HashSet()) { it.packageName }
        val installedCodes = InstalledAppResolver.resolveInstalledServices(this, recommendations)
            .keys.mapTo(HashSet()) { it.code }
        val connectedCodes = recommendations.log.value.connections.keys
        return ContinueWatchingHelper.isPlayable(item, installedPkgs, installedCodes, connectedCodes)
    }

    private fun wireContinueWatchingHero() {
        btnHeroResume.setOnClickListener {
            val item = continueWatchingItems.getOrNull(activeHeroIndex) ?: return@setOnClickListener
            if (!isContinueItemPlayable(item)) {
                soundEngine.playBack()
                showToast(strings.unavailableForSubscriptions)
                return@setOnClickListener
            }
            soundEngine.playClick()
            FluidViewPhysics.kickEnergy(it, 0.8f)
            launchContinueWatching(item)
        }
        btnHeroResume.setOnFocusChangeListener { v, focused ->
            if (focused) {
                soundEngine.playFocus()
                ensureActiveHeroBackdrop()
                if (!suppressHeroFocusAutoScroll) smoothScrollHomeTo(0)
            }
            FluidViewPhysics.springScale(v, if (focused) 1.05f else 1.0f)
        }
        btnHeroResume.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        navTabs[HomeTab.HOME]?.requestFocus()
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        stepHeroCarousel(-1)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        stepHeroCarousel(1)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        val targetY = (txtHeroSeriesInfo.top - (56 * resources.displayMetrics.density).toInt()).coerceAtLeast(0)
                        val beforeY = paneHomeScroll.scrollY
                        val rv = findViewById<RecyclerView>(R.id.rvShows)
                        val firstCard = rv.findViewHolderForAdapterPosition(0)?.itemView?.findViewById<View>(R.id.cardPoster)
                        if (firstCard != null) {
                            firstCard.requestFocus()
                            paneHomeScroll.scrollTo(0, beforeY)
                        } else {
                            rv.scrollToPosition(0)
                            rv.post {
                                rv.findViewHolderForAdapterPosition(0)?.itemView?.findViewById<View>(R.id.cardPoster)?.requestFocus()
                            }
                        }
                        smoothScrollHomeTo(targetY)
                        true
                    }
                    else -> false
                }
            } else {
                false
            }
        }
    }

    private fun refreshContinueWatching(triggerBackdrop: Boolean = false) {
        val prevActiveId = continueWatchingItems.getOrNull(activeHeroIndex)?.id
        val highConf = engine.launcher.state.value.highConfidenceApp
        lastHighConfidencePkg = highConf?.packageName
        val next = ContinueWatchingHelper.buildItems(
            log = recommendations.log.value,
            fallbackShows = ShowCatalog.items,
            maxItems = ContinueWatchingHelper.DEFAULT_COUNT,
            highConfidenceApp = highConf
        )
        continueWatchingItems = next
        if (next.isEmpty()) {
            activeHeroIndex = 0
            continueWatchingHero.visibility = View.GONE
            return
        }
        continueWatchingHero.visibility = View.VISIBLE
        if (activeHeroIndex !in next.indices) activeHeroIndex = 0
        val activeChanged = next.getOrNull(activeHeroIndex)?.id != prevActiveId
        val carouselShowing = btnHeroResume.isFocused ||
            (currentTab == HomeTab.HOME && paneHomeScroll.scrollY < (40 * resources.displayMetrics.density))
        renderHeroSlide(animateDir = 0, loadBackdrop = triggerBackdrop || (activeChanged && carouselShowing))
    }

    private fun stepHeroCarousel(delta: Int) {
        if (continueWatchingItems.size <= 1) return
        soundEngine.playFocus()
        activeHeroIndex = ContinueWatchingHelper.wrapIndex(activeHeroIndex, delta, continueWatchingItems.size)
        renderHeroSlide(animateDir = if (delta >= 0) 1 else -1, loadBackdrop = true)
    }

    private fun renderHeroSlide(animateDir: Int, loadBackdrop: Boolean) {
        val item = continueWatchingItems.getOrNull(activeHeroIndex) ?: return
        val total = continueWatchingItems.size
        val appEntry = item.appEntry
        val playable = isContinueItemPlayable(item)
        if (appEntry != null) {
            val displayLabel = AppStrings.builtinLabel(appEntry.packageName, appEntry.label, strings.language)
            txtHeroEyebrow.text = "${strings.quickOpen.uppercase(Locale.getDefault())}  ·  ${activeHeroIndex + 1} / $total"
            txtHeroTitle.text = displayLabel
            txtHeroMeta.text = strings.recommendedRightNow
            pbHeroProgress.visibility = View.GONE
            btnHeroResume.text = String.format(strings.openAppFmt, displayLabel)
        } else {
            txtHeroEyebrow.text = "${strings.continueWatching.uppercase(Locale.getDefault())}  ·  ${activeHeroIndex + 1} / $total"
            txtHeroTitle.text = item.title
            txtHeroMeta.text = item.subtitle
            pbHeroProgress.visibility = View.VISIBLE
            pbHeroProgress.progress = item.progressPercent.coerceIn(0, 100)
            btnHeroResume.text = if (playable) strings.heroResume else strings.unavailableForSubscriptions
        }
        txtHeroScrollCue.text = strings.heroScrollDownHint

        val d = resources.displayMetrics.density
        val isLight = engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT
        val matte = isCleanMatte()
        val accentText = if (isLight) Color.rgb(13, 148, 136) else Color.rgb(142, 225, 198)
        if (playable) {
            if (matte) {
                btnHeroResume.background = RecsUi.rounded(accentText, 12f * d)
                btnHeroResume.setTextColor(if (isLight) Color.WHITE else Color.rgb(8, 17, 14))
            } else {
                btnHeroResume.setBackgroundResource(if (isLight) R.drawable.nav_tab_active_light_bg else R.drawable.nav_tab_active_bg)
                btnHeroResume.setTextColor(if (isLight) Color.WHITE else Color.rgb(14, 16, 20))
            }
        } else {
            val radius = if (matte) 12f * d else 999f * d
            val mutedBg = if (isLight) Color.argb(175, 226, 232, 240) else Color.argb(135, 30, 41, 59)
            val focusedMutedBg = GradientDrawable().apply {
                setColor(if (isLight) Color.argb(220, 203, 213, 225) else Color.argb(190, 51, 65, 85))
                setStroke((2f * d).toInt().coerceAtLeast(2), accentText)
                cornerRadius = radius
            }
            btnHeroResume.background = android.graphics.drawable.StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), focusedMutedBg)
                addState(intArrayOf(), RecsUi.rounded(mutedBg, radius))
            }
            btnHeroResume.setTextColor(if (isLight) Color.rgb(71, 85, 105) else Color.rgb(203, 213, 225))
        }

        val activeDotColor = accentText
        val idleDotColor = if (isLight) Color.argb(90, 15, 23, 42) else Color.argb(110, 255, 255, 255)
        heroDotsRow.removeAllViews()
        continueWatchingItems.forEachIndexed { idx, _ ->
            val active = idx == activeHeroIndex
            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    setColor(if (active) activeDotColor else idleDotColor)
                    cornerRadius = 999f * d
                }
                layoutParams = LinearLayout.LayoutParams(
                    ((if (active) 24 else 7) * d).toInt(),
                    ((if (active) 6 else 7) * d).toInt()
                ).apply { marginEnd = (6 * d).toInt() }
                isFocusable = false
                isFocusableInTouchMode = false
                isClickable = true
                setOnClickListener {
                    if (idx != activeHeroIndex) {
                        val dir = if (idx > activeHeroIndex) 1 else -1
                        soundEngine.playFocus()
                        activeHeroIndex = idx
                        renderHeroSlide(animateDir = dir, loadBackdrop = true)
                    }
                }
            }
            heroDotsRow.addView(dot)
        }

        if (animateDir != 0) {
            heroSlideContent.animate().cancel()
            heroSlideContent.translationX = animateDir * 28f * d
            heroSlideContent.alpha = 0.25f
            heroSlideContent.animate()
                .translationX(0f)
                .alpha(1f)
                .setDuration(200L)
                .start()
        }

        if (loadBackdrop) {
            loadHeroBackdrop(item)
        }
    }

    private fun ensureActiveHeroBackdrop(force: Boolean = false) {
        val item = continueWatchingItems.getOrNull(activeHeroIndex) ?: return
        if (!force &&
            activeBackdropQuery == item.id &&
            activeRawBackdrop?.isRecycled == false &&
            activeRawBackdropKey == item.id
        ) {
            return
        }
        loadHeroBackdrop(item)
    }

    private fun loadHeroBackdrop(item: ContinueWatchingItem) {
        val isLight = engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT
        val activeDotColor = if (isLight) Color.rgb(13, 148, 136) else Color.rgb(142, 225, 198)
        val appEntry = item.appEntry
        if (appEntry != null) {
            seriesBackdropJob?.cancel()
            seriesBackdropJob = null
            activeBackdropQuery = item.id
            val prefs = engine.displayPrefs.value
            val visual = engine.launcher.getAppVisual(
                packageName = appEntry.packageName,
                iconStyle = prefs.iconStyle,
                isLightTheme = prefs.themeMode == AppThemeMode.LIGHT
            )
            val appCard = ShowCardItem(
                id = item.id,
                rank = activeHeroIndex + 1,
                title = appEntry.label,
                query = appEntry.label,
                meta = strings.recommendedRightNow,
                targetAppHints = emptyList(),
                colorTop = visual.dominantColor,
                colorBottom = Color.rgb(10, 14, 22),
                accent = activeDotColor
            )
            activeSeriesItem = appCard
            val bmp = posterBitmaps.getOrPut("app_bg_${appEntry.packageName}") {
                ShowCatalog.createPlaceholderBitmap(appCard, 640, 360)
            }
            activeRawBackdrop = bmp
            activeRawBackdropKey = item.id
            depthHomeBackdrop.setLayers(bmp, null)
            depthHomeBackdrop.alpha = 0.88f
        } else {
            val recTitle = item.recTitle
            val card = item.fallbackShow ?: ShowCardItem(
                id = item.id,
                rank = activeHeroIndex + 1,
                title = item.title,
                query = item.query,
                meta = item.subtitle,
                targetAppHints = emptyList(),
                colorTop = Color.rgb(22, 34, 52),
                colorBottom = Color.rgb(8, 12, 20),
                accent = activeDotColor,
                posterUrl = recTitle?.poster,
                backdropUrl = recTitle?.id?.takeIf { it.startsWith("tt") }?.let {
                    "https://images.metahub.space/background/medium/$it/img"
                },
                recTitle = recTitle
            )
            loadSeriesBackdrop(card)
        }
    }

    private fun applyHeroCarouselTheme(isLight: Boolean, matte: Boolean) {
        val primaryText = if (isLight) Color.rgb(15, 23, 42) else Color.WHITE
        val secondaryText = if (isLight) Color.rgb(51, 65, 85) else Color.rgb(203, 213, 225)
        val accentText = if (isLight) Color.rgb(13, 148, 136) else Color.rgb(142, 225, 198)
        val shadow = if (isLight) Color.argb(110, 255, 255, 255) else Color.argb(210, 0, 0, 0)

        txtHeroEyebrow.setTextColor(accentText)
        txtHeroTitle.setTextColor(primaryText)
        txtHeroTitle.setShadowLayer(10f, 0f, 2f, shadow)
        txtHeroMeta.setTextColor(secondaryText)
        txtHeroScrollCue.setTextColor(secondaryText)
        pbHeroProgress.progressTintList = android.content.res.ColorStateList.valueOf(accentText)
        pbHeroProgress.progressBackgroundTintList = android.content.res.ColorStateList.valueOf(
            if (isLight) Color.argb(55, 15, 23, 42) else Color.argb(72, 255, 255, 255)
        )

        if (continueWatchingItems.isNotEmpty()) {
            renderHeroSlide(animateDir = 0, loadBackdrop = false)
        }
    }

    private fun launchContinueWatching(item: ContinueWatchingItem?) {
        if (item == null) return
        item.appEntry?.let { app ->
            if (engine.launcher.launchApp(app.packageName)) {
                if (!BuiltinApps.isBuiltin(app.packageName)) returningFromExternalApp = true
            } else {
                showToast("Unable to launch ${app.label}")
            }
            return
        }
        if (!isContinueItemPlayable(item)) {
            showToast(strings.unavailableForSubscriptions)
            return
        }
        val recTitle = item.recTitle
        if (recTitle != null) {
            val installedMap = InstalledAppResolver.resolveInstalledServices(this, recommendations)
            val svc = installedMap.keys.firstOrNull { it.code in recTitle.services }
            val pkg = svc?.let { installedMap[it] }
            if (svc != null && pkg != null &&
                InstalledAppResolver.openTitleInInstalledApp(this, recommendations, svc, pkg, recTitle)
            ) {
                returningFromExternalApp = true
                return
            }
            if (recommendations.open(recTitle)) {
                returningFromExternalApp = true
                return
            }
        }
        if (item.fallbackShow != null) {
            launchShow(item.fallbackShow)
            return
        }
        showToast(strings.unavailableForSubscriptions)
    }

    private fun launchShow(item: ShowCardItem) {
        val matchingApp = engine.launcher.state.value.apps.firstOrNull { app ->
            val pkg = app.packageName.lowercase()
            item.targetAppHints.any { hint -> pkg.contains(hint) }
        }
        if (matchingApp != null && engine.launcher.launchApp(matchingApp.packageName)) {
            returningFromExternalApp = true
            recommendations.onOpened(item.title)
            return
        }
        showToast("Opening ${item.title} (${item.meta})")
    }

    private fun runUpdateCheck() {
        uiScope.launch {
            showToast("Checking GitHub for updates…")
            when (val result = engine.updater.checkForUpdate(force = true)) {
                is UpdateState.NotConfigured -> showToast("GitHub repo not configured yet")
                is UpdateState.Offline -> showToast("No internet connection")
                is UpdateState.UpToDate -> {
                    latestUpdateMessage = "Up to date · PIC v${result.currentVersion}"
                    showToast("Up to date (v${result.currentVersion})")
                    if (isSettingsShowing(SettingsCategory.APP_SETTINGS)) renderSettingsCategory()
                }
                is UpdateState.Available -> installRelease(result.release, isRollback = false)
                is UpdateState.Error -> {
                    latestUpdateMessage = result.message
                    showToast(result.message)
                    if (isSettingsShowing(SettingsCategory.APP_SETTINGS)) renderSettingsCategory()
                }
                else -> Unit
            }
        }
    }

    private fun installRelease(release: ReleaseInfo, isRollback: Boolean) {
        uiScope.launch {
            val actionLabel = if (isRollback) "Rolling back to" else "Downloading"
            showToast("$actionLabel ${release.tagName}…")
            when (val dl = engine.updater.downloadUpdate(release)) {
                is UpdateState.ReadyToInstall -> {
                    if (!engine.updater.installUpdate(dl.apkFile)) {
                        showToast("Downloaded ${release.apkName} — unable to open installer")
                    } else if (isRollback) {
                        showToast("Android may ask to confirm downgrade to ${release.tagName}")
                    }
                }
                is UpdateState.Error -> showToast("Download error: ${dl.message}")
                is UpdateState.Offline -> showToast("Lost connection during download")
                else -> Unit
            }
        }
    }

    private fun showSetPinDialog(activateAfter: Boolean) {
        val input = EditText(this).apply {
            hint = "4–8 digits"
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        val builder = AlertDialog.Builder(this)
            .setTitle("Set Numeric PIN")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val pin = input.text?.toString().orEmpty().trim()
                if (pin.length in 4..8 && pin.all { it.isDigit() }) {
                    engine.lockScreen.setNumericPin(pin)
                    if (activateAfter) engine.lockScreen.setUnlockMode(UnlockMode.PIN)
                    showToast("PIN saved")
                    renderSettingsCategory()
                } else {
                    soundEngine.playError()
                    showToast("Enter 4 to 8 digits")
                }
            }
            .setNegativeButton(strings.close, null)
        if (engine.lockScreen.hasCustomPin()) {
            builder.setNeutralButton("Remove PIN") { _, _ ->
                engine.lockScreen.clearNumericPin()
                showToast("PIN removed")
                renderSettingsCategory()
            }
        }
        builder.show()
    }

    private fun showSetPatternDialog(activateAfter: Boolean) {
        val input = EditText(this).apply {
            hint = "4–9 digits (1–9, e.g. 1236)"
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        val builder = AlertDialog.Builder(this)
            .setTitle("Set Pattern Dots")
            .setMessage("Dots are numbered 1–9 left-to-right, top-to-bottom.")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val raw = input.text?.toString().orEmpty().trim()
                val dots = raw.mapNotNull { ch -> ch.digitToIntOrNull()?.takeIf { it in 1..9 }?.minus(1) }
                if (raw.length in 4..9 && dots.size == raw.length && dots.distinct().size == dots.size) {
                    engine.lockScreen.setPattern(dots)
                    if (activateAfter) engine.lockScreen.setUnlockMode(UnlockMode.DOTS)
                    showToast("Pattern saved")
                    renderSettingsCategory()
                } else {
                    soundEngine.playError()
                    showToast("Enter 4 to 9 unique digits from 1 to 9")
                }
            }
            .setNegativeButton(strings.close, null)
        if (engine.lockScreen.hasCustomPattern()) {
            builder.setNeutralButton("Remove Pattern") { _, _ ->
                engine.lockScreen.clearPattern()
                showToast("Pattern removed")
                renderSettingsCategory()
            }
        }
        builder.show()
    }

    private fun renderProximity(prox: ProximityState) {
        if (isSettingsShowing(SettingsCategory.APP_SETTINGS) || isSettingsShowing(SettingsCategory.CONNECTIONS)) {
            renderSettingsCategory()
        }
    }

    private fun updateLockMediaVisibility() {
        val show = engine.clockStyle.value.showMediaPlayer && engine.lockMedia.state.value.hasActiveMedia
        glassLockMedia.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun renderLockMedia(media: LockMediaState) {
        txtLockMediaTitle.text = media.title.ifBlank { "Now Playing" }
        txtLockMediaSubtitle.text = media.subtitle
        btnMediaPlayPause.text = if (media.isPlaying) "⏸" else "▶"
        pbLockMediaProgress.progress = (media.progressFraction * 100f).roundToInt().coerceIn(0, 100)
        val art = media.artwork
        if (art != null && !art.isRecycled) {
            imgLockMediaArt.setImageBitmap(art)
            imgLockMediaArt.clearColorFilter()
            imgLockMediaArt.scaleType = ImageView.ScaleType.CENTER_CROP
        } else {
            imgLockMediaArt.setImageResource(R.drawable.ic_app_gallery)
            imgLockMediaArt.setColorFilter(Color.argb(190, 255, 255, 255))
            imgLockMediaArt.scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        updateLockMediaVisibility()
    }

    private fun renderLauncher(state: LauncherState) {
        val status = state.status
        txtClock.text = status.timeText
        txtTopBarClock.text = status.timeText
        adaptiveClockView.timeText = status.timeText
        adaptiveClockView.dateText = dateFormat.format(Date())

        latestAllApps = state.apps
        renderAppsFilterBar(state.apps)
        mostUsedAdapter.submitList(state.mostUsedApps)
        if (state.highConfidenceApp?.packageName != lastHighConfidencePkg) {
            refreshContinueWatching(triggerBackdrop = false)
        }

        rebuildHomeHdmiRow(state)
        rebuildHdmiPane(state)
        if (isSettingsShowing(SettingsCategory.AUDIO)) {
            audioVolumeBar.progress = status.volumePercent
            txtSettingsSubtitle.text = "Master media volume: ${status.volumePercent}%"
        }
    }

    private fun filterApps(apps: List<AppEntry>, filter: AppFilter): List<AppEntry> = when (filter) {
        AppFilter.ALL -> apps
        AppFilter.RECOMMENDED -> engine.launcher.state.value.mostUsedApps
        AppFilter.PINNED -> apps.filter { it.isPinned }
        else -> apps.filter { it.category == filter.category }
    }

    private fun renderAppsFilterBar(apps: List<AppEntry>) {
        val d = resources.displayMetrics.density
        appsFilterRow.removeAllViews()

        val visibleFilters = AppFilter.entries.filter { filter ->
            when (filter) {
                AppFilter.ALL -> true
                AppFilter.RECOMMENDED -> engine.launcher.state.value.mostUsedApps.isNotEmpty()
                AppFilter.PINNED -> apps.any { it.isPinned }
                else -> apps.any { it.category == filter.category }
            }
        }
        if (activeAppFilter !in visibleFilters) {
            activeAppFilter = AppFilter.ALL
        }

        for (filter in visibleFilters) {
            val count = filterApps(apps, filter).size
            val active = filter == activeAppFilter
            val isLight = engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT
            val matte = isCleanMatte()
            val filterLabel = when (filter) {
                AppFilter.ALL -> strings.filterAll
                AppFilter.RECOMMENDED -> strings.filterRecommended
                AppFilter.PINNED -> strings.filterPinned
                AppFilter.STREAMING -> strings.filterStreaming
                AppFilter.MEDIA -> strings.filterMedia
                AppFilter.MIRRORING -> strings.filterMirroring
                AppFilter.HDMI -> strings.filterHdmi
                AppFilter.UTILITY -> strings.filterUtility
                AppFilter.OTHER -> strings.filterOther
            }
            val pill = TextView(this).apply {
                text = "$filterLabel ($count)"
                textSize = 12f
                setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(
                    when {
                        active && matte -> Color.rgb(8, 17, 14)
                        active && isLight -> Color.WHITE
                        active -> Color.rgb(14, 16, 20)
                        isLight -> Color.rgb(15, 23, 42)
                        else -> Color.rgb(226, 232, 240)
                    }
                )
                if (matte) {
                    background = RecsUi.focusable(
                        normal = if (active) RecsUi.ACCENT else if (isLight) Color.rgb(230, 236, 245) else Color.rgb(35, 41, 54),
                        focused = RecsUi.ACCENT,
                        radius = 12f * d
                    )
                } else {
                    setBackgroundResource(
                        when {
                            active && isLight -> R.drawable.nav_tab_active_light_bg
                            active -> R.drawable.nav_tab_active_bg
                            isLight -> R.drawable.settings_row_bg_light
                            else -> R.drawable.settings_row_bg
                        }
                    )
                }
                isClickable = true
                isFocusable = true
                gravity = Gravity.CENTER
                setPadding((14 * d).toInt(), (7 * d).toInt(), (14 * d).toInt(), (7 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = (8 * d).toInt()
                }
                setOnFocusChangeListener { v, focused ->
                    FluidViewPhysics.springScale(v, if (focused) 1.06f else 1.0f)
                }
                setOnClickListener { v ->
                    FluidViewPhysics.kickEnergy(v, 0.7f)
                    activeAppFilter = filter
                    renderAppsFilterBar(latestAllApps)
                }
            }
            appsFilterRow.addView(pill)
        }

        // "+ Website" action pill right alongside category filters
        val isLight = engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT
        val matte = isCleanMatte()
        val addWebPill = TextView(this).apply {
            text = strings.addWebsite
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(if (matte) Color.rgb(8, 17, 14) else if (isLight) Color.rgb(15, 23, 42) else Color.rgb(142, 225, 198))
            if (matte) {
                background = RecsUi.focusable(
                    normal = if (isLight) Color.rgb(218, 234, 229) else Color.rgb(34, 52, 48),
                    focused = RecsUi.ACCENT,
                    radius = 12f * d
                )
            } else {
                setBackgroundResource(if (isLight) R.drawable.settings_row_bg_light else R.drawable.settings_row_bg)
            }
            isClickable = true
            isFocusable = true
            gravity = Gravity.CENTER
            setPadding((14 * d).toInt(), (7 * d).toInt(), (14 * d).toInt(), (7 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = (8 * d).toInt()
            }
            setOnFocusChangeListener { v, focused ->
                FluidViewPhysics.springScale(v, if (focused) 1.06f else 1.0f)
            }
            setOnClickListener { v ->
                FluidViewPhysics.kickEnergy(v, 0.7f)
                showAddWebsiteDialog()
            }
        }
        appsFilterRow.addView(addWebPill)

        val filtered = filterApps(apps, activeAppFilter)
        val activeLabel = when (activeAppFilter) {
            AppFilter.ALL -> strings.filterAll
            AppFilter.RECOMMENDED -> strings.filterRecommended
            AppFilter.PINNED -> strings.filterPinned
            AppFilter.STREAMING -> strings.filterStreaming
            AppFilter.MEDIA -> strings.filterMedia
            AppFilter.MIRRORING -> strings.filterMirroring
            AppFilter.HDMI -> strings.filterHdmi
            AppFilter.UTILITY -> strings.filterUtility
            AppFilter.OTHER -> strings.filterOther
        }
        txtAppsHeader.text = "$activeLabel (${filtered.size}) · ${strings.longPressToPin}"
        appsAdapter.submitList(filtered)
    }

    private fun rebuildHomeHdmiRow(state: LauncherState) {
        homeHdmiRow.removeAllViews()
        dynamicHomeGlassCards.clear()
        val d = resources.displayMetrics.density
        val sources = state.hdmiSources
        if (sources.isEmpty()) {
            homeHdmiRow.addView(createHomeInputGlassCard("HDMI 1", "Connect source or open HDMI tab") {
                selectTab(HomeTab.HDMI)
            })
        } else {
            for (source in sources) {
                val badge = if (source.isConnected) "Connected" else "Ready"
                homeHdmiRow.addView(createHomeInputGlassCard(source.label, badge) {
                    if (engine.launcher.launchHdmi(source)) {
                        returningFromExternalApp = true
                    } else {
                        showToast("Could not open ${source.label}")
                    }
                })
            }
        }
        homeHdmiRow.addView(createHomeInputGlassCard("AirPlay / Mirror", "Wireless phone screen cast") {
            if (engine.launcher.launchMirroring()) {
                returningFromExternalApp = true
            } else {
                showToast("No AirPlay/Mirroring app detected yet")
            }
        })
        homeHdmiRow.addView(createHomeInputGlassCard(strings.lockScreen, "") {
            engine.lockManually()
        })
        homeHdmiRow.setPadding(0, 0, (12 * d).toInt(), (4 * d).toInt())
    }

    private fun createHomeInputGlassCard(title: String, subtitle: String, onClick: () -> Unit): View {
        val d = resources.displayMetrics.density
        val matte = isCleanMatte()
        val glass = LiquidGlassView(this).apply {
            cornerRadius = if (matte) 12f * d else 18f * d
            if (matte) {
                applyMatteSurfaceTo(this)
            } else {
                configureLiveGlass(this, homeBackdropLayer, pressScale = 1.06f)
            }
            isFocusable = true
            isClickable = true
            layoutParams = LinearLayout.LayoutParams((196 * d).toInt(), (74 * d).toInt()).apply {
                marginEnd = (12 * d).toInt()
            }
        }
        dynamicHomeGlassCards.add(glass)
        val isLight = engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT
        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((16 * d).toInt(), (10 * d).toInt(), (16 * d).toInt(), (10 * d).toInt())
            addView(TextView(context).apply {
                text = title
                setTextColor(if (isLight) Color.rgb(15, 23, 42) else Color.WHITE)
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                maxLines = 1
                setShadowLayer(
                    if (matte) 0f else 6f, 0f, if (matte) 0f else 1.5f,
                    if (isLight) Color.argb(120, 255, 255, 255) else Color.argb(225, 0, 0, 0)
                )
            })
            if (subtitle.isNotBlank()) {
                addView(TextView(context).apply {
                    text = subtitle
                    setTextColor(if (isLight) Color.rgb(51, 65, 85) else if (matte) RecsUi.MUTED else Color.rgb(226, 232, 240))
                    textSize = 11f
                    maxLines = 1
                    setShadowLayer(
                        if (matte) 0f else 6f, 0f, if (matte) 0f else 1.5f,
                        if (isLight) Color.argb(120, 255, 255, 255) else Color.argb(225, 0, 0, 0)
                    )
                })
            }
        }
        glass.addView(inner)
        glass.setOnFocusChangeListener { v, focused ->
            if (focused) soundEngine.playFocus()
            if (isCleanMatte()) {
                val baseBg = if (isLight) Color.rgb(230, 236, 245) else Color.rgb(35, 41, 54)
                val focusBg = if (isLight) Color.rgb(209, 238, 228) else Color.rgb(46, 58, 72)
                v.background = RecsUi.rounded(if (focused) focusBg else baseBg, 12f * d)
            }
            FluidViewPhysics.springScale(v, if (focused) 1.05f else 1.0f)
            glass.invalidate()
        }
        glass.setOnClickListener { v ->
            soundEngine.playClick()
            FluidViewPhysics.kickEnergy(v, 0.75f)
            onClick()
        }
        return glass
    }

    private fun rebuildHdmiPane(state: LauncherState) {
        hdmiContainer.removeAllViews()
        hdmiFrostedScrim.setBackgroundColor(Color.TRANSPARENT)

        val primaryHdmi = state.hdmiSources.firstOrNull()
        val hdmiTitle = primaryHdmi?.label ?: "HDMI"
        val hdmiSub = if (primaryHdmi?.isConnected == true) strings.connected else strings.hdmiNoSignalShort

        hdmiContainer.addView(
            createHdmiBoxCard(
                title = hdmiTitle,
                subtitle = hdmiSub,
                addEndMargin = true
            ) {
                if (primaryHdmi != null) {
                    if (engine.launcher.launchHdmi(primaryHdmi)) {
                        returningFromExternalApp = true
                    } else {
                        showToast("Could not open ${primaryHdmi.label}")
                    }
                } else {
                    showToast(strings.hdmiNoSignalShort)
                }
            }
        )

        hdmiContainer.addView(
            createHdmiBoxCard(
                title = strings.airplayMirror,
                subtitle = strings.hdmiWirelessCastShort,
                addEndMargin = false
            ) {
                if (engine.launcher.launchMirroring()) {
                    returningFromExternalApp = true
                } else {
                    showToast("No AirPlay/Mirroring app detected yet")
                }
            }
        )
    }

    private fun createHdmiBoxCard(
        title: String,
        subtitle: String,
        addEndMargin: Boolean,
        onClick: () -> Unit
    ): View {
        val d = resources.displayMetrics.density
        val isLight = engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT
        val matte = isCleanMatte()
        val titleColor = if (isLight) Color.rgb(15, 23, 42) else Color.WHITE
        val subColor = if (isLight) Color.rgb(71, 85, 105) else Color.rgb(203, 213, 225)
        val normalBg = when {
            isLight && matte -> Color.WHITE
            isLight -> Color.argb(200, 248, 250, 252)
            matte -> Color.rgb(30, 37, 49)
            else -> Color.argb(165, 18, 24, 36)
        }
        val focusBg = when {
            isLight -> Color.rgb(209, 238, 228)
            else -> Color.argb(215, 38, 52, 68)
        }

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = RecsUi.rounded(normalBg, 18f * d)
            isClickable = true
            isFocusable = true
            setPadding((24 * d).toInt(), (24 * d).toInt(), (24 * d).toInt(), (24 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(0, (196 * d).toInt(), 1f).apply {
                if (addEndMargin) marginEnd = (16 * d).toInt()
            }
            addView(TextView(context).apply {
                text = title
                setTextColor(titleColor)
                textSize = 24f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
            })
            addView(TextView(context).apply {
                text = subtitle
                setTextColor(subColor)
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(0, (8 * d).toInt(), 0, 0)
            })
            setOnFocusChangeListener { v, focused ->
                if (focused) soundEngine.playFocus()
                v.background = RecsUi.rounded(if (focused) focusBg else normalBg, 18f * d)
                FluidViewPhysics.springScale(v, if (focused) 1.04f else 1.0f)
            }
            setOnClickListener { v ->
                soundEngine.playClick()
                FluidViewPhysics.kickEnergy(v, 0.75f)
                onClick()
            }
        }
    }

    private fun renderClockStyle(style: LockClockStyle) {
        adaptiveClockView.clockStyle = style
        btnClockDepthMode.text = "Mode: ${style.depthMode.label}"
        updateAnchorButtonUi(style.anchor)
        btnClockLayout.text = "Layout: ${style.layout.label}"
        btnClockFont.text = "Font: ${style.font.label}"
        btnClockColor.text = "Color: ${style.colorPreset.label}"
        btnToggleDate.text = if (style.showDate) "Date: On" else "Date: Off"
        updateLockMediaVisibility()

        val lockEnabled = engine.lockScreen.getConfig().depthEffectEnabled
        depthLockView.depthEffectEnabled = lockEnabled && style.depthMode == ClockDepthMode.BEHIND
        updateAnimatedForegroundState()
    }

    private fun updateAnimatedForegroundState() {
        val activeOpt = engine.wallpapers.getActiveOption()
        val isClockVisible = engine.lockScreen.state.value.stage == LockStage.CLOCK || editorOpenedFromSettings
        val depthBehind = engine.lockScreen.getConfig().depthEffectEnabled &&
            engine.clockStyle.value.depthMode == ClockDepthMode.BEHIND
        val isLiveShader = activeOpt.mediaType == WallpaperMediaType.LIVE_SHADER
        val isVideoOrGif = activeOpt.mediaType == WallpaperMediaType.ANIMATED_VIDEO ||
            activeOpt.mediaType == WallpaperMediaType.ANIMATED_GIF

        animatedLockForeground.presetId = if (isLiveShader && depthBehind) {
            activeOpt.presetId ?: "live_aurora"
        } else {
            null
        }
        animatedLockForeground.running = isClockVisible && isLiveShader && depthBehind

        animatedDepthJob?.cancel()
        if (isClockVisible && isVideoOrGif && depthBehind) {
            animatedDepthJob = uiScope.launch {
                while (isActive) {
                    val frame = animatedLockWallpaper.captureCurrentFrame(160, 90)
                    if (frame != null && !frame.isRecycled) {
                        adaptiveClockView.backdropBitmap = frame
                        val cutout = withContext(Dispatchers.Default) {
                            val map = engine.depthEstimator.estimate(frame)
                            DepthLayerCompositor.createForegroundCutout(
                                source = frame,
                                depthMap = map,
                                threshold = engine.wallpapers.getDepthThreshold(),
                                feather = 0.12f
                            )
                        }
                        depthLockView.setLayers(null, cutout)
                    }
                    delay(engine.debugLimits.value.animatedDepthIntervalMs())
                }
            }
        }
    }

    private fun renderScene(scene: SceneBackdropState) {
        val activeOpt = engine.wallpapers.getActiveOption()
        val isAnimated = activeOpt.mediaType != WallpaperMediaType.STATIC_IMAGE
        animatedLockWallpaper.setWallpaper(if (isAnimated) activeOpt else null)
        animatedLockWallpaper.setActive(
            isAnimated && (engine.lockScreen.state.value.stage == LockStage.CLOCK || editorOpenedFromSettings)
        )

        depthLockView.setLayers(if (isAnimated) null else scene.wallpaper, scene.foregroundCutout)
        adaptiveClockView.depthMap = scene.depthMap
        adaptiveClockView.depthThreshold = scene.depthThreshold
        adaptiveClockView.adaptiveAccentColor = scene.adaptiveAccentColor
        adaptiveClockView.backdropBitmap = scene.wallpaper
        updateAnimatedForegroundState()

        latestSceneCached = scene.metrics.isCached

        // Feed LIVE unblurred wallpaper to screen 2 — real-time LiquidGlassView refracts it directly!
        if (scene.wallpaper != null && !scene.wallpaper.isRecycled) {
            imgPinBackdrop.setImageBitmap(scene.wallpaper)
        }
        glassLockMedia.invalidate()
    }

    private fun renderSleepState(sleepState: SleepTimerState) {
        if (isSettingsShowing(SettingsCategory.DISPLAY)) {
            renderSettingsCategory()
        }
    }

    private fun focusHeroCarousel(scrollSmooth: Boolean = true) {
        if (continueWatchingHero.visibility != View.VISIBLE || btnHeroResume.visibility != View.VISIBLE) {
            navTabs[currentTab]?.requestFocus()
            return
        }
        ensureActiveHeroBackdrop()
        val beforeY = paneHomeScroll.scrollY
        suppressHeroFocusAutoScroll = true
        btnHeroResume.requestFocus()
        suppressHeroFocusAutoScroll = false
        if (scrollSmooth) {
            paneHomeScroll.scrollTo(0, beforeY)
            smoothScrollHomeTo(0)
        } else {
            homeScrollAnimator?.cancel()
            paneHomeScroll.scrollTo(0, 0)
            updateHeaderClockPosition(atHomeTop = true, animate = false)
        }
    }

    private fun focusInitialHomeTarget() {
        if (currentTab == HomeTab.HOME) {
            focusHeroCarousel(scrollSmooth = false)
        } else {
            navTabs[currentTab]?.requestFocus()
        }
    }

    private fun renderLockState(lockState: LockScreenState) {
        val style = engine.clockStyle.value
        depthLockView.depthEffectEnabled = lockState.config.depthEffectEnabled && style.depthMode == ClockDepthMode.BEHIND
        depthLockView.parallaxEnabled = lockState.config.parallaxEnabled

        val prev = lastLockStage
        lastLockStage = lockState.stage

        if (lockState.failedAttempts > lastObservedFailedAttempts) {
            soundEngine.playError()
        }
        lastObservedFailedAttempts = lockState.failedAttempts

        when (lockState.stage) {
            LockStage.CLOCK -> {
                lockoutCountdownJob?.cancel()
                stopHomeBackdropDrift()
                engine.loadActiveWallpaper(forceReload = false)
                engine.lockMedia.refresh()
                engine.proximity.startMonitoring()
                val activeOpt = engine.wallpapers.getActiveOption()
                animatedLockWallpaper.setActive(activeOpt.mediaType != WallpaperMediaType.STATIC_IMAGE)
                updateAnimatedForegroundState()

                when (prev) {
                    LockStage.PIN_PAD -> ScreenTransitionAnimator.animateUnlockToClock(
                        lockClockOverlay, adaptiveClockView, lockPinOverlay, unlockContentContainer
                    ) { if (wallpaperOverlay.visibility != View.VISIBLE) lockClockOverlay.requestFocus() }
                    LockStage.UNLOCKED -> ScreenTransitionAnimator.animateHomeToClock(
                        homeContainer, lockClockOverlay, lockPinOverlay
                    ) { if (wallpaperOverlay.visibility != View.VISIBLE) lockClockOverlay.requestFocus() }
                    else -> {
                        homeContainer.visibility = View.INVISIBLE
                        lockClockOverlay.visibility = View.VISIBLE
                        lockPinOverlay.visibility = View.GONE
                        if (wallpaperOverlay.visibility != View.VISIBLE) lockClockOverlay.requestFocus()
                    }
                }
            }

            LockStage.PIN_PAD -> {
                stopHomeBackdropDrift()
                animatedLockWallpaper.setActive(false)
                animatedLockForeground.running = false
                animatedDepthJob?.cancel()
                homeContainer.visibility = View.INVISIBLE
                val isDots = lockState.activeChallengeMode == UnlockMode.DOTS
                pinKeypadContainer.visibility = if (isDots) View.GONE else View.VISIBLE
                patternDotsContainer.visibility = if (isDots) View.VISIBLE else View.GONE
                btnSwitchUnlockChallenge.text = if (isDots) strings.usePinFallback else strings.switchToDots

                if (isDots) {
                    val count = patternDotsView.getSelectedDots().size
                    txtPinValue.text = if (count == 0) "••••" else "●".repeat(count)
                } else {
                    val total = lockState.requiredKeys.coerceAtLeast(4)
                    val entered = lockState.enteredPin
                    txtPinValue.text = buildString {
                        for (i in 0 until total) append(if (i < entered.length) entered[i] else '•')
                    }
                }
                if (lockState.isLockedOut) {
                    wasLockedOut = true
                    glassPinDisplay.visibility = View.GONE
                    pinKeypadContainer.visibility = View.GONE
                    patternDotsContainer.visibility = View.GONE
                    glassSwitchChallenge.visibility = View.GONE
                    txtPinHint.visibility = View.GONE
                    imgLockoutIcon.setImageResource(R.drawable.ic_lock_closed)
                    imgLockoutIcon.setColorFilter(if (engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT) Color.rgb(15, 23, 42) else Color.WHITE)
                    txtLockoutTitle.text = strings.lockTimeoutTitle
                    txtLockoutTitle.setTextColor(if (engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT) Color.rgb(15, 23, 42) else Color.WHITE)
                    txtLockoutCountdown.text = String.format(
                        strings.lockTimeoutSubFmt,
                        LockoutPolicy.formatCountdown(lockState.lockoutRemainingSeconds)
                    )
                    lockoutContainer.alpha = 1f
                    lockoutContainer.scaleX = 1f
                    lockoutContainer.scaleY = 1f
                    lockoutContainer.visibility = View.VISIBLE
                    startLockoutCountdownLoop()
                } else {
                    lockoutCountdownJob?.cancel()
                    if (wasLockedOut) {
                        wasLockedOut = false
                        soundEngine.playUnlock()
                        imgLockoutIcon.setImageResource(R.drawable.ic_lock_open)
                        imgLockoutIcon.setColorFilter(Color.rgb(142, 225, 198))
                        txtLockoutTitle.text = strings.lockUnlockedReady
                        txtLockoutCountdown.text = ""
                        lockoutContainer.visibility = View.VISIBLE
                        lockoutContainer.animate()
                            .scaleX(1.22f)
                            .scaleY(1.22f)
                            .setDuration(260L)
                            .withEndAction {
                                lockoutContainer.animate()
                                    .alpha(0f)
                                    .scaleX(0.95f)
                                    .scaleY(0.95f)
                                    .setDuration(240L)
                                    .withEndAction {
                                        lockoutContainer.visibility = View.GONE
                                        lockoutContainer.alpha = 1f
                                        lockoutContainer.scaleX = 1f
                                        lockoutContainer.scaleY = 1f
                                        glassPinDisplay.visibility = View.VISIBLE
                                        glassSwitchChallenge.visibility = View.VISIBLE
                                        pinKeypadContainer.visibility = if (isDots) View.GONE else View.VISIBLE
                                        patternDotsContainer.visibility = if (isDots) View.VISIBLE else View.GONE
                                    }
                                    .start()
                            }
                            .start()
                    } else {
                        lockoutContainer.visibility = View.GONE
                        glassPinDisplay.visibility = View.VISIBLE
                        glassSwitchChallenge.visibility = View.VISIBLE
                        pinKeypadContainer.alpha = 1f
                        patternDotsContainer.alpha = 1f
                        val err = lockState.errorMessage
                        if (err != null) {
                            val left = LockoutPolicy.attemptsRemainingBeforeLockout(lockState.failedAttempts)
                            val base = if (err.startsWith("Wrong PIN")) strings.lockWrongPin else err
                            val suffix = when {
                                lockState.failedAttempts >= 3 && left == 1 -> " · ${strings.lockAttemptLeftOne}"
                                lockState.failedAttempts >= 3 && left > 1 -> " · ${String.format(strings.lockAttemptsLeftFmt, left)}"
                                else -> ""
                            }
                            txtPinHint.text = "$base$suffix"
                            txtPinHint.visibility = View.VISIBLE
                        } else {
                            txtPinHint.text = ""
                            txtPinHint.visibility = View.GONE
                        }
                        txtPinHint.setTextColor(Color.rgb(252, 165, 165))
                    }
                }

                if (prev == LockStage.CLOCK || prev == null) {
                    ScreenTransitionAnimator.animateClockToUnlock(
                        lockClockOverlay, adaptiveClockView, lockPinOverlay, unlockContentContainer, imgPinBackdrop
                    ) {
                        pinGlassViews.forEach { it.invalidate() }
                        if (isDots) patternDotsView.requestFocus() else findViewById<View>(R.id.key1).requestFocus()
                    }
                } else if (prev == LockStage.PIN_PAD && lockState.enteredPin.isEmpty()) {
                    pinGlassViews.forEach { it.invalidate() }
                    if (isDots) patternDotsView.requestFocus() else findViewById<View>(R.id.key1).requestFocus()
                }
                pinGlassViews.forEach { it.invalidate() }
            }

            LockStage.UNLOCKED -> {
                lockoutCountdownJob?.cancel()
                if (prev == LockStage.UNLOCKED) {
                    return
                }
                if (prev == LockStage.CLOCK || prev == LockStage.PIN_PAD) {
                    soundEngine.playUnlock()
                    engine.resetIdleTimer()
                    engine.launcher.notifySessionStarted(refreshNow = false)
                    uiScope.launch {
                        delay(550L)
                        if (!isDestroyed && engine.lockScreen.state.value.stage == LockStage.UNLOCKED) {
                            engine.launcher.refresh()
                        }
                    }
                }
                animatedLockWallpaper.setActive(false)
                animatedLockForeground.running = false
                animatedDepthJob?.cancel()
                engine.proximity.stopMonitoring()
                parallaxX = 0f
                parallaxY = 0f
                depthLockView.setParallaxInput(0f, 0f)
                updateHeaderClockPosition(
                    atHomeTop = currentTab == HomeTab.HOME && paneHomeScroll.scrollY < (40 * resources.displayMetrics.density),
                    animate = false
                )

                if (prev == LockStage.CLOCK || prev == LockStage.PIN_PAD) {
                    homeContainer.post { focusInitialHomeTarget() }
                    ScreenTransitionAnimator.animateUnlockToHome(
                        lockClockOverlay, lockPinOverlay, unlockContentContainer, homeContainer, glassNavRail
                    ) {
                        focusInitialHomeTarget()
                        if (currentTab == HomeTab.HOME) startHomeBackdropDrift()
                        updateBackdropRipplePlayback()
                    }
                } else {
                    homeContainer.visibility = View.VISIBLE
                    lockClockOverlay.visibility = View.GONE
                    lockPinOverlay.visibility = View.GONE
                    focusInitialHomeTarget()
                    if (currentTab == HomeTab.HOME) startHomeBackdropDrift()
                    updateBackdropRipplePlayback()
                }
            }
        }
    }

    private fun openSettingsOrToast(target: SettingsTarget, label: String) {
        if (engine.launcher.openSettings(target)) {
            returningFromExternalApp = true
        } else {
            showToast("Unable to open $label")
        }
    }

    private fun keyCodeToDigit(keyCode: Int): Int? = when (keyCode) {
        KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> 0
        KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_NUMPAD_1 -> 1
        KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_NUMPAD_2 -> 2
        KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_NUMPAD_3 -> 3
        KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_NUMPAD_4 -> 4
        KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_NUMPAD_5 -> 5
        KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_NUMPAD_6 -> 6
        KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_NUMPAD_7 -> 7
        KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_NUMPAD_8 -> 8
        KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_NUMPAD_9 -> 9
        else -> null
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        ratingDialog?.dismiss()
        searchJob?.cancel()
        idleScreensaverJob?.cancel()
        lockoutCountdownJob?.cancel()
        networkAutoScanJob?.cancel()
        engine.networkBt.stopBtScan()
        screensaverView.stop()
        nonHomeBlurAnimator?.cancel()
        if (WebRemoteProtocol.shouldAutoStopOnUiClose(webRemoteServer.isRunning, webRemoteServer.hasConnectedPhone)) {
            webRemoteServer.stop()
        }
        try {
            if (vvGalleryPlayer.isPlaying) vvGalleryPlayer.stopPlayback()
        } catch (_: Exception) {
        }
        webRemoteServer.stop()
        soundEngine.release()
        viewerPhotoBitmap?.takeIf { !it.isRecycled }?.recycle()
        viewerPhotoBitmap = null
        remoteQrBitmap?.takeIf { !it.isRecycled }?.recycle()
        remoteQrBitmap = null
        animatedDepthJob?.cancel()
        stopHomeBackdropDrift()
        uiScope.cancel()
        animatedLockForeground.running = false
        animatedLockWallpaper.releaseAll()
        engine.shutdown()
        seriesDetachedLayers.values.forEach { layers ->
            if (!layers.inpaintedBackground.isRecycled) layers.inpaintedBackground.recycle()
            if (!layers.foregroundCutout.isRecycled) layers.foregroundCutout.recycle()
        }
        seriesDetachedLayers.clear()
        posterBitmaps.values.forEach { if (!it.isRecycled) it.recycle() }
        posterBitmaps.clear()
        wallpaperThumbs.values.forEach { if (!it.isRecycled) it.recycle() }
        wallpaperThumbs.clear()
        super.onDestroy()
    }

    // =========================================================================
    // v2.00.000 SUBSYSTEMS: Search, Weather, Screensaver, Storage, Gallery, QR Remote
    // =========================================================================

    private fun wireV2Overlays() {
        applySearchBubbleStyle(
            isLight = engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT,
            matte = isCleanMatte(),
            focused = false
        )
        btnSearchBubble.setOnClickListener {
            soundEngine.playClick()
            showSearchOverlay()
        }
        btnSearchBubble.setOnFocusChangeListener { v, focused ->
            if (focused) soundEngine.playFocus()
            applySearchBubbleStyle(
                isLight = engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT,
                matte = isCleanMatte(),
                focused = focused
            )
            FluidViewPhysics.springScale(v, if (focused) 1.12f else 1.0f)
        }
        btnSearchBubble.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_DOWN -> if (currentTab == HomeTab.HOME) {
                        focusHeroCarousel(scrollSmooth = true)
                        true
                    } else false
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        navTabs[HomeTab.HOME]?.requestFocus()
                        true
                    }
                    else -> false
                }
            } else {
                false
            }
        }

        screensaverView.onDismissRequest = {
            soundEngine.playBack()
            screensaverView.stop()
            resetIdleScreensaverTimer()
        }

        // Universal Search (expanding full topbar, 1s pause debounce, centered empty text)
        btnCloseSearch.setOnClickListener { hideSearchOverlay() }
        etUniversalSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                performUniversalSearch(etUniversalSearch.text?.toString().orEmpty())
                true
            } else {
                false
            }
        }
        etUniversalSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString().orEmpty()
                searchJob?.cancel()
                if (q.isBlank()) {
                    txtSearchEmptyCenter.text = strings.search
                    txtSearchEmptyCenter.visibility = View.VISIBLE
                    searchResultsScroll.visibility = View.GONE
                    txtSearchStatus.visibility = View.GONE
                    txtSearchAppsHeader.visibility = View.GONE
                    searchAppsScroll.visibility = View.GONE
                    txtSearchShowsHeader.visibility = View.GONE
                    searchShowsScroll.visibility = View.GONE
                    searchAppsContainer.removeAllViews()
                    searchShowsContainer.removeAllViews()
                } else {
                    searchJob = uiScope.launch {
                        // Wait 1 full second after user stops typing before displaying results
                        delay(1_000L)
                        performUniversalSearch(q)
                    }
                }
            }
        })

        // Storage Manager
        findViewById<View>(R.id.btnCloseStorage).setOnClickListener { hideStorageOverlay() }
        findViewById<View>(R.id.btnClearPicCache).setOnClickListener {
            soundEngine.playClick()
            uiScope.launch {
                val freed = withContext(Dispatchers.IO) {
                    StorageAnalyzer.clearAllPicCaches(this@MainActivity, engine)
                }
                showToast("Freed ${StorageFormat.formatBytes(freed)}")
                refreshStorageReport()
            }
        }

        // Built-in Gallery
        galleryAdapter = GalleryAdapter { item -> openGalleryViewer(item) }
        rvGallery.layoutManager = GridLayoutManager(this, 4)
        rvGallery.adapter = galleryAdapter
        findViewById<View>(R.id.btnCloseGallery).setOnClickListener { hideGalleryOverlay() }
        btnGalleryAll.setOnClickListener { applyGalleryFilter(null) }
        btnGalleryPhotos.setOnClickListener { applyGalleryFilter(GalleryMediaType.PHOTO) }
        btnGalleryVideos.setOnClickListener { applyGalleryFilter(GalleryMediaType.VIDEO) }

        findViewById<View>(R.id.btnViewerClose).setOnClickListener { closeGalleryViewer() }
        findViewById<View>(R.id.btnViewerPrev).setOnClickListener { stepGalleryViewer(-1) }
        findViewById<View>(R.id.btnViewerNext).setOnClickListener { stepGalleryViewer(+1) }
        btnViewerPlayPause.setOnClickListener {
            try {
                if (vvGalleryPlayer.isPlaying) {
                    vvGalleryPlayer.pause()
                    btnViewerPlayPause.text = "Play"
                } else {
                    vvGalleryPlayer.start()
                    btnViewerPlayPause.text = "Pause"
                }
            } catch (_: Exception) {
            }
        }
        findViewById<View>(R.id.btnViewerSetWallpaper).setOnClickListener {
            val item = filteredGalleryItems.getOrNull(currentViewerIndex) ?: return@setOnClickListener
            if (item.type != GalleryMediaType.PHOTO) {
                showToast("Select a photo to set as Lock Wallpaper")
                return@setOnClickListener
            }
            val imported = engine.importWallpaperUri(Uri.fromFile(File(item.path)))
            if (imported != null) {
                showToast("Lock wallpaper set: ${imported.label}")
            } else {
                showToast("Could not set wallpaper from this image")
            }
        }

        // Built-in File Explorer (tile grid)
        fileTileAdapter = FileTileAdapter(
            isLightProvider = { engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT },
            isMatteProvider = { isCleanMatte() },
            onClick = { entry -> onExplorerEntryClicked(entry) }
        )
        rvFiles.layoutManager = GridLayoutManager(this, 4)
        rvFiles.adapter = fileTileAdapter
        findViewById<View>(R.id.btnCloseFiles).setOnClickListener { hideFileExplorerOverlay() }
        findViewById<View>(R.id.btnFilesUp).setOnClickListener { navigateExplorerUp() }
        findViewById<View>(R.id.btnFilesStorage).setOnClickListener {
            hideFileExplorerOverlay()
            showStorageOverlay()
        }

        // On-Device Phone Web Remote (auto-starts on open, auto-closes when phone connects)
        findViewById<View>(R.id.btnCloseWebRemote).setOnClickListener { hideWebRemoteOverlay() }
    }

    private fun refreshWeatherIfEnabled(force: Boolean) {
        val enabled = engine.displayPrefs.value.showWeatherPill
        if (!enabled) {
            txtHomeWeather.visibility = View.GONE
            txtLockWeather.visibility = View.GONE
            return
        }
        weatherService.getCached()?.let { cached ->
            val label = cached.minimalText()
            txtHomeWeather.text = label
            txtLockWeather.text = label
            txtHomeWeather.visibility = View.VISIBLE
            txtLockWeather.visibility = View.VISIBLE
        }
        uiScope.launch {
            val snap = weatherService.fetchIfEnabled(enabled = true, force = force) ?: return@launch
            if (!engine.displayPrefs.value.showWeatherPill) return@launch
            val label = snap.minimalText()
            txtHomeWeather.text = label
            txtLockWeather.text = label
            txtHomeWeather.visibility = View.VISIBLE
            txtLockWeather.visibility = View.VISIBLE
        }
    }

    private fun resetIdleScreensaverTimer() {
        idleScreensaverJob?.cancel()
        val mode = engine.displayPrefs.value.screensaverMode
        if (mode == ScreensaverMode.OFF) return
        if (engine.lockScreen.state.value.stage != LockStage.UNLOCKED) return
        idleScreensaverJob = uiScope.launch {
            delay(SCREENSAVER_IDLE_MS)
            if (engine.displayPrefs.value.screensaverMode != ScreensaverMode.OFF &&
                engine.lockScreen.state.value.stage == LockStage.UNLOCKED &&
                !isAnyModalOverlayOpen()
            ) {
                startScreensaverPreview()
            }
        }
    }

    private fun isAnyModalOverlayOpen(): Boolean =
        searchOverlay.visibility == View.VISIBLE ||
            storageOverlay.visibility == View.VISIBLE ||
            galleryOverlay.visibility == View.VISIBLE ||
            fileExplorerOverlay.visibility == View.VISIBLE ||
            webRemoteOverlay.visibility == View.VISIBLE ||
            iconEditorOverlay.visibility == View.VISIBLE ||
            allShowsOverlay.visibility == View.VISIBLE ||
            wallpaperOverlay.visibility == View.VISIBLE

    private fun startScreensaverPreview() {
        val mode = engine.displayPrefs.value.screensaverMode
        val effective = if (mode == ScreensaverMode.OFF) ScreensaverMode.FLOATING_CLOCK else mode
        if (effective == ScreensaverMode.PHOTO_FRAME) {
            uiScope.launch {
                val media = GalleryRepository.scanMedia(this@MainActivity, maxItems = 40)
                    .filter { it.type == GalleryMediaType.PHOTO }
                    .map { it.path }
                screensaverView.start(effective, media)
            }
        } else {
            screensaverView.start(effective)
        }
    }

    private fun showSearchOverlay(prefill: String = "") {
        val imm = getSystemService(InputMethodManager::class.java)
        homeHeaderRow.animate().alpha(0f).setDuration(140).withEndAction {
            homeHeaderRow.visibility = View.INVISIBLE
        }.start()

        expandedSearchBar.pivotX = expandedSearchBar.width.toFloat().coerceAtLeast(300f)
        expandedSearchBar.scaleX = 0.22f
        expandedSearchBar.alpha = 0f
        expandedSearchBar.visibility = View.VISIBLE
        expandedSearchBar.animate()
            .scaleX(1f)
            .alpha(1f)
            .setDuration(240)
            .start()

        searchOverlay.alpha = 0f
        searchOverlay.visibility = View.VISIBLE
        searchOverlay.animate().alpha(1f).setDuration(180).start()
        panes[currentTab]?.animate()?.alpha(0.14f)?.setDuration(180)?.start()

        etUniversalSearch.setText(prefill)
        etUniversalSearch.setSelection(prefill.length)
        if (prefill.isBlank()) {
            txtSearchEmptyCenter.text = strings.search
            txtSearchEmptyCenter.visibility = View.VISIBLE
            searchResultsScroll.visibility = View.GONE
            txtSearchStatus.visibility = View.GONE
            txtSearchAppsHeader.visibility = View.GONE
            searchAppsScroll.visibility = View.GONE
            txtSearchShowsHeader.visibility = View.GONE
            searchShowsScroll.visibility = View.GONE
            searchAppsContainer.removeAllViews()
            searchShowsContainer.removeAllViews()
        } else {
            performUniversalSearch(prefill)
        }
        etUniversalSearch.requestFocus()
        imm?.showSoftInput(etUniversalSearch, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideSearchOverlay() {
        searchJob?.cancel()
        soundEngine.playBack()
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(etUniversalSearch.windowToken, 0)
        expandedSearchBar.animate()
            .scaleX(0.22f)
            .alpha(0f)
            .setDuration(180)
            .withEndAction { expandedSearchBar.visibility = View.GONE }
            .start()
        homeHeaderRow.visibility = View.VISIBLE
        homeHeaderRow.alpha = 0f
        homeHeaderRow.animate().alpha(1f).setDuration(180).start()
        panes[currentTab]?.animate()?.alpha(1f)?.setDuration(180)?.start()
        searchOverlay.animate().alpha(0f).setDuration(160).withEndAction {
            searchOverlay.visibility = View.GONE
            btnSearchBubble.requestFocus()
        }.start()
    }

    private fun performUniversalSearch(raw: String) {
        val q = raw.trim()
        if (q.isEmpty()) {
            txtSearchEmptyCenter.visibility = View.VISIBLE
            searchResultsScroll.visibility = View.GONE
            return
        }
        txtSearchEmptyCenter.visibility = View.GONE
        searchResultsScroll.visibility = View.VISIBLE
        val hasApps = renderLocalSearchApps(q)
        searchJob?.cancel()
        searchJob = uiScope.launch { performShowSearch(q, hasApps) }
    }

    private fun renderLocalSearchApps(query: String): Boolean {
        searchAppsContainer.removeAllViews()
        val q = query.trim().lowercase(Locale.ROOT)
        val matches = latestAllApps.filter {
            val localized = AppStrings.builtinLabel(it.packageName, it.label, strings.language)
            localized.lowercase(Locale.ROOT).contains(q) ||
                it.label.lowercase(Locale.ROOT).contains(q) ||
                it.packageName.lowercase(Locale.ROOT).contains(q)
        }.take(12)

        if (matches.isEmpty()) {
            txtSearchAppsHeader.visibility = View.GONE
            searchAppsScroll.visibility = View.GONE
            return false
        }

        txtSearchAppsHeader.visibility = View.VISIBLE
        searchAppsScroll.visibility = View.VISIBLE
        val d = resources.displayMetrics.density
        val isLight = engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT
        val matte = isCleanMatte()
        val prefs = engine.displayPrefs.value

        for (app in matches) {
            val card = LayoutInflater.from(this).inflate(R.layout.item_home_app_card, searchAppsContainer, false)
            card.layoutParams = LinearLayout.LayoutParams((148 * d).toInt(), (92 * d).toInt()).apply {
                marginEnd = (12 * d).toInt()
            }
            val radiusPx = 16f * d
            card.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
                }
            }
            card.clipToOutline = true

            val tintBg = card.findViewById<View>(R.id.appCardTintBg)
            val imgBanner = card.findViewById<ImageView>(R.id.imgAppBanner)
            val imgIcon = card.findViewById<ImageView>(R.id.imgAppIcon)
            val txtLabel = card.findViewById<TextView>(R.id.txtAppLabel)
            val builtinRow = card.findViewById<View>(R.id.builtinRow)
            val imgBuiltinIcon = card.findViewById<ImageView>(R.id.imgBuiltinIcon)
            val txtBuiltinLabel = card.findViewById<TextView>(R.id.txtBuiltinLabel)
            val scrim = txtLabel.parent as? View

            val displayLabel = AppStrings.builtinLabel(app.packageName, app.label, strings.language)
            txtLabel.text = displayLabel
            val visual = engine.launcher.getAppVisual(app.packageName, prefs.iconStyle, isLight)
            val isHorizontalBuiltin = (BuiltinApps.isBuiltin(app.packageName) || WebAppUrl.isWebApp(app.packageName)) && !visual.isBanner
            if (isHorizontalBuiltin) {
                imgBanner.visibility = View.GONE
                imgIcon.visibility = View.GONE
                scrim?.visibility = View.GONE
                tintBg.visibility = View.VISIBLE
                tintBg.setBackgroundColor(
                    when {
                        matte && isLight -> Color.WHITE
                        matte -> Color.rgb(35, 41, 54)
                        else -> visual.dominantColor
                    }
                )
                builtinRow.visibility = View.VISIBLE
                txtBuiltinLabel.text = displayLabel
                val fg = if (isLight) Color.rgb(15, 23, 42) else Color.WHITE
                txtBuiltinLabel.setTextColor(fg)
                imgBuiltinIcon.setImageDrawable(visual.drawable)
                if (!engine.iconManager.hasCustomIcon(app.packageName) && prefs.iconStyle == AppIconStyle.ORIGINAL) {
                    imgBuiltinIcon.setColorFilter(fg)
                } else {
                    imgBuiltinIcon.clearColorFilter()
                }
            } else if (visual.isBanner && visual.drawable != null) {
                builtinRow.visibility = View.GONE
                scrim?.visibility = View.VISIBLE
                imgBanner.setImageDrawable(visual.drawable)
                imgBanner.visibility = View.VISIBLE
                imgIcon.visibility = View.GONE
                tintBg.visibility = View.GONE
                scrim?.setBackgroundResource(R.drawable.app_card_label_scrim)
                txtLabel.setTextColor(Color.WHITE)
            } else {
                builtinRow.visibility = View.GONE
                scrim?.visibility = View.VISIBLE
                imgBanner.visibility = View.GONE
                tintBg.visibility = View.VISIBLE
                tintBg.setBackgroundColor(
                    when {
                        matte && isLight -> Color.WHITE
                        matte -> Color.rgb(35, 41, 54)
                        else -> visual.dominantColor
                    }
                )
                if (isLight) {
                    scrim?.setBackgroundColor(Color.TRANSPARENT)
                    txtLabel.setTextColor(Color.rgb(15, 23, 42))
                    txtLabel.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
                } else {
                    scrim?.setBackgroundResource(R.drawable.app_card_label_scrim)
                    txtLabel.setTextColor(Color.WHITE)
                }
                imgIcon.setImageDrawable(visual.drawable)
                imgIcon.visibility = if (visual.drawable != null) View.VISIBLE else View.INVISIBLE
            }
            card.setOnFocusChangeListener { v, focused ->
                if (focused) soundEngine.playFocus()
                FluidViewPhysics.springScale(v, if (focused) 1.07f else 1.0f)
            }
            card.setOnClickListener {
                soundEngine.playClick()
                hideSearchOverlay()
                if (engine.launcher.launchApp(app.packageName) && !BuiltinApps.isBuiltin(app.packageName)) {
                    returningFromExternalApp = true
                }
            }
            searchAppsContainer.addView(card)
        }
        return true
    }

    private suspend fun performShowSearch(query: String, hasApps: Boolean) {
        txtSearchStatus.text = strings.searchingShows
        txtSearchStatus.visibility = View.VISIBLE

        val catalogRaw = withContext(Dispatchers.IO) {
            try {
                recommendations.catalog.search(query)
            } catch (_: Exception) {
                emptyList()
            }
        }
        val seenKeys = HashSet<String>()
        val catalogUnique = catalogRaw.filter { t ->
            val key = "${t.name.trim().lowercase(Locale.ROOT)}|${t.year ?: ""}"
            seenKeys.add(t.id) && seenKeys.add(key)
        }.take(8)

        val fallbackShows = if (catalogUnique.isEmpty()) {
            engine.seriesArtwork.searchShows(query, limit = 8).filter { s ->
                val key = "${s.showName.trim().lowercase(Locale.ROOT)}|${s.year.orEmpty()}"
                seenKeys.add(key)
            }
        } else {
            emptyList()
        }

        if (isDestroyed || searchOverlay.visibility != View.VISIBLE) return
        searchShowsContainer.removeAllViews()

        if (catalogUnique.isEmpty() && fallbackShows.isEmpty()) {
            txtSearchShowsHeader.visibility = View.GONE
            searchShowsScroll.visibility = View.GONE
            if (!hasApps) {
                txtSearchStatus.text = strings.searchNoResults
                txtSearchStatus.visibility = View.VISIBLE
            } else {
                txtSearchStatus.visibility = View.GONE
            }
            return
        }

        txtSearchStatus.visibility = View.GONE
        txtSearchShowsHeader.visibility = View.VISIBLE
        searchShowsScroll.visibility = View.VISIBLE
        val d = resources.displayMetrics.density
        val isLight = engine.displayPrefs.value.themeMode == AppThemeMode.LIGHT
        val cardBg = if (isLight) Color.WHITE else Color.rgb(24, 30, 40)
        val textColor = if (isLight) Color.rgb(15, 23, 42) else Color.WHITE
        val mutedColor = if (isLight) Color.rgb(71, 85, 105) else Color.rgb(184, 192, 208)

        fun addSearchCard(name: String, sub: String, posterUrl: String?, cacheKey: String, onOpen: () -> Unit) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                isClickable = true
                isFocusable = true
                background = RecsUi.rounded(cardBg, 14f * d)
                layoutParams = LinearLayout.LayoutParams((138 * d).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = (12 * d).toInt()
                }
                setPadding((6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt(), (8 * d).toInt())
                setOnFocusChangeListener { v, focused ->
                    if (focused) soundEngine.playFocus()
                    FluidViewPhysics.springScale(v, if (focused) 1.06f else 1.0f)
                }
                setOnClickListener {
                    soundEngine.playClick()
                    hideSearchOverlay()
                    onOpen()
                }
            }
            val poster = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = RecsUi.rounded(if (isLight) Color.rgb(226, 232, 240) else Color.rgb(35, 41, 54), 10f * d)
                clipToOutline = true
            }
            card.addView(poster, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (186 * d).toInt()).apply {
                bottomMargin = (6 * d).toInt()
            })
            card.addView(TextView(this).apply {
                text = name
                setTextColor(textColor)
                textSize = 12.5f
                setTypeface(null, Typeface.BOLD)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            if (sub.isNotBlank()) {
                card.addView(TextView(this).apply {
                    text = sub
                    setTextColor(mutedColor)
                    textSize = 11f
                    maxLines = 1
                })
            }
            if (!posterUrl.isNullOrBlank()) {
                uiScope.launch {
                    val bmp = engine.seriesArtwork.fetchDirectPoster(cacheKey, posterUrl)
                        ?: PosterLoader.load(posterUrl)
                    if (bmp != null && !bmp.isRecycled && !isDestroyed) {
                        poster.setImageBitmap(bmp)
                    }
                }
            }
            searchShowsContainer.addView(card)
        }

        if (catalogUnique.isNotEmpty()) {
            for (t in catalogUnique) {
                val sub = listOfNotNull(if (t.isSeries) "Series" else "Movie", t.year?.toString()).joinToString(" · ")
                addSearchCard(t.name, sub, t.poster, "search_${t.id}") {
                    uiScope.launch {
                        val detailed = withContext(Dispatchers.IO) {
                            try {
                                recommendations.catalog.details(t)
                            } catch (_: Exception) {
                                t
                            }
                        }
                        if (!isDestroyed) {
                            ratingDialog?.dismiss()
                            ratingDialog = RatingDialog(this@MainActivity, detailed, askedAfterWatching = false).also { it.show() }
                        }
                    }
                }
            }
        } else {
            for (show in fallbackShows) {
                val sub = listOfNotNull(show.year, show.rating?.let { "★ $it" }).joinToString(" · ")
                addSearchCard(show.showName, sub, show.posterUrl, "search_tv_${show.showName.lowercase(Locale.ROOT)}") {
                    val fallbackTitle = com.projector.launcher.core.recs.Title(
                        id = "tvmaze_${show.showName.lowercase(Locale.ROOT).hashCode()}",
                        name = show.showName,
                        year = show.year?.toIntOrNull(),
                        isSeries = true,
                        poster = show.posterUrl.orEmpty(),
                        genres = show.genres.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    )
                    ratingDialog?.dismiss()
                    ratingDialog = RatingDialog(this@MainActivity, fallbackTitle, askedAfterWatching = false).also { it.show() }
                }
            }
        }
    }

    private fun showStorageOverlay() {
        storageOverlay.alpha = 0f
        storageOverlay.visibility = View.VISIBLE
        storageOverlay.animate().alpha(1f).setDuration(200).start()
        refreshStorageReport()
        findViewById<View>(R.id.btnCloseStorage).requestFocus()
    }

    private fun hideStorageOverlay() {
        soundEngine.playBack()
        storageOverlay.animate().alpha(0f).setDuration(160).withEndAction {
            storageOverlay.visibility = View.GONE
            if (currentTab == HomeTab.HOME) focusInitialHomeTarget()
        }.start()
    }

    private fun refreshStorageReport() {
        txtStorageSummary.text = "Analyzing storage…"
        uiScope.launch {
            val report = StorageAnalyzer.analyze(this@MainActivity)
            if (isDestroyed) return@launch
            val o = report.overview
            val c = report.cache
            txtStorageSummary.text = "Used ${StorageFormat.formatBytes(o.usedBytes)} / ${StorageFormat.formatBytes(o.totalBytes)} (${o.usedPercent}%) · Free: ${StorageFormat.formatBytes(o.freeBytes)}"
            pbStorageUsage.progress = o.usedPercent
            txtCacheBreakdown.text =
                "PIC Cache ${StorageFormat.formatBytes(c.totalBytes)} — Pre-Render: ${StorageFormat.formatBytes(c.preRenderBytes)} · " +
                    "Artwork: ${StorageFormat.formatBytes(c.seriesArtBytes)} · Icons: ${StorageFormat.formatBytes(c.iconCacheBytes)} · " +
                    "Other: ${StorageFormat.formatBytes(c.otherCacheBytes)}"
            storageAppsList.removeAllViews()
            for (app in report.apps) {
                storageAppsList.addView(
                    createSettingRow(app.label, app.packageName, StorageFormat.formatBytes(app.apkSizeBytes)) {
                        val choices = arrayOf(strings.appOptUninstall, strings.appOptAppInfo)
                        AlertDialog.Builder(this@MainActivity)
                            .setTitle(app.label)
                            .setItems(choices) { _, which ->
                                if (which == 0) {
                                    launchUninstallPackage(app.packageName, app.label)
                                } else {
                                    openAppInfoSettings(app.packageName, app.label)
                                }
                            }
                            .setNegativeButton(strings.close, null)
                            .show()
                    }
                )
            }
        }
    }

    private fun showGalleryOverlay() {
        galleryOverlay.alpha = 0f
        galleryOverlay.visibility = View.VISIBLE
        galleryOverlay.animate().alpha(1f).setDuration(200).start()
        txtGalleryStatus.text = "Scanning wallpapers, Pictures, DCIM, Movies & Download…"
        uiScope.launch {
            galleryItems = GalleryRepository.scanMedia(this@MainActivity, maxItems = 120)
            if (isDestroyed) return@launch
            applyGalleryFilter(galleryFilter)
        }
        findViewById<View>(R.id.btnCloseGallery).requestFocus()
    }

    private fun hideGalleryOverlay() {
        closeGalleryViewer()
        soundEngine.playBack()
        galleryOverlay.animate().alpha(0f).setDuration(160).withEndAction {
            galleryOverlay.visibility = View.GONE
            galleryAdapter.submitList(emptyList())
            if (currentTab == HomeTab.HOME) focusInitialHomeTarget()
        }.start()
    }

    private fun applyGalleryFilter(filter: GalleryMediaType?) {
        galleryFilter = filter
        filteredGalleryItems = if (filter == null) galleryItems else galleryItems.filter { it.type == filter }
        val buttons = listOf(btnGalleryAll to null, btnGalleryPhotos to GalleryMediaType.PHOTO, btnGalleryVideos to GalleryMediaType.VIDEO)
        for ((btn, f) in buttons) {
            val active = f == filter
            btn.setBackgroundResource(if (active) R.drawable.nav_tab_active_bg else R.drawable.settings_row_bg)
            btn.setTextColor(if (active) Color.rgb(14, 16, 20) else Color.WHITE)
        }
        txtGalleryStatus.text = if (filteredGalleryItems.isEmpty()) {
            "No media found. Add photos or videos to Pictures / Movies / Wallpapers."
        } else {
            "${filteredGalleryItems.size} items · tap to view"
        }
        galleryAdapter.submitList(filteredGalleryItems)
    }

    private fun openGalleryViewer(item: GalleryItem) {
        currentViewerIndex = filteredGalleryItems.indexOfFirst { it.id == item.id }
        txtViewerTitle.text = "${item.title} (${StorageFormat.formatBytes(item.sizeBytes)})"
        galleryViewerOverlay.visibility = View.VISIBLE

        try {
            if (vvGalleryPlayer.isPlaying) vvGalleryPlayer.stopPlayback()
        } catch (_: Exception) {
        }
        viewerPhotoBitmap?.takeIf { !it.isRecycled }?.recycle()
        viewerPhotoBitmap = null

        if (item.type == GalleryMediaType.VIDEO) {
            imgGalleryFull.visibility = View.GONE
            vvGalleryPlayer.visibility = View.VISIBLE
            btnViewerPlayPause.visibility = View.VISIBLE
            btnViewerPlayPause.text = "Pause"
            vvGalleryPlayer.setVideoURI(Uri.fromFile(File(item.path)))
            vvGalleryPlayer.setOnPreparedListener { mp -> mp.isLooping = true; vvGalleryPlayer.start() }
            vvGalleryPlayer.requestFocus()
        } else {
            vvGalleryPlayer.visibility = View.GONE
            btnViewerPlayPause.visibility = View.GONE
            imgGalleryFull.visibility = View.VISIBLE
            uiScope.launch {
                val bmp = GalleryRepository.loadFullPhoto(item.path, 1280, 720)
                if (isDestroyed || galleryViewerOverlay.visibility != View.VISIBLE) {
                    bmp?.recycle()
                    return@launch
                }
                viewerPhotoBitmap = bmp
                imgGalleryFull.setImageBitmap(bmp)
            }
            findViewById<View>(R.id.btnViewerSetWallpaper).requestFocus()
        }
    }

    private fun stepGalleryViewer(delta: Int) {
        if (filteredGalleryItems.isEmpty()) return
        val next = (currentViewerIndex + delta + filteredGalleryItems.size) % filteredGalleryItems.size
        openGalleryViewer(filteredGalleryItems[next])
    }

    private fun closeGalleryViewer() {
        try {
            if (vvGalleryPlayer.isPlaying) vvGalleryPlayer.stopPlayback()
            vvGalleryPlayer.setVideoURI(null)
        } catch (_: Exception) {
        }
        imgGalleryFull.setImageDrawable(null)
        viewerPhotoBitmap?.takeIf { !it.isRecycled }?.recycle()
        viewerPhotoBitmap = null
        galleryViewerOverlay.visibility = View.GONE
    }

    private fun showWebRemoteOverlay() {
        webRemoteServer.isFrench = engine.displayPrefs.value.language == AppLanguage.FRENCH
        if (!webRemoteServer.isRunning) {
            if (!webRemoteServer.start()) {
                showToast(strings.remoteFailed)
            }
        }
        webRemoteOverlay.alpha = 0f
        webRemoteOverlay.visibility = View.VISIBLE
        webRemoteOverlay.animate().alpha(1f).setDuration(200).start()
        refreshWebRemoteUi()
        findViewById<View>(R.id.btnCloseWebRemote).requestFocus()
    }

    private fun hideWebRemoteOverlay(keepConnectedServer: Boolean = false) {
        soundEngine.playBack()
        if (!keepConnectedServer && WebRemoteProtocol.shouldAutoStopOnUiClose(webRemoteServer.isRunning, webRemoteServer.hasConnectedPhone)) {
            webRemoteServer.stop()
            showToast(strings.remoteStoppedToast)
        }
        webRemoteOverlay.animate().alpha(0f).setDuration(160).withEndAction {
            webRemoteOverlay.visibility = View.GONE
            if (currentTab == HomeTab.HOME) focusInitialHomeTarget()
        }.start()
    }

    private fun refreshWebRemoteUi() {
        if (webRemoteServer.isRunning) {
            txtRemoteStatus.text = if (webRemoteServer.hasConnectedPhone) {
                strings.remoteConnected
            } else {
                strings.scanToConnectPhone
            }
            txtRemoteToken.text = webRemoteServer.token
            remoteQrBitmap?.takeIf { !it.isRecycled }?.recycle()
            remoteQrBitmap = WebRemoteServer.generateQrBitmap(webRemoteServer.connectUrl, 260)
            imgRemoteQr.setImageBitmap(remoteQrBitmap)
        } else {
            txtRemoteStatus.text = strings.remoteStarting
            txtRemoteToken.text = "----"
            imgRemoteQr.setImageDrawable(null)
            remoteQrBitmap?.takeIf { !it.isRecycled }?.recycle()
            remoteQrBitmap = null
        }
    }

    private fun buildWebRemoteStateJson(): String {
        val obj = JSONObject()
        obj.put("version", BuildConfig.VERSION_NAME)
        obj.put("vol", engine.launcher.state.value.status.volumePercent)
        obj.put("tab", currentTab.name)
        obj.put("theme", engine.displayPrefs.value.themeMode.label)
        val appsArr = JSONArray()
        latestAllApps.take(12).forEach { app ->
            appsArr.put(JSONObject().put("pkg", app.packageName).put("label", app.label))
        }
        obj.put("apps", appsArr)
        return obj.toString()
    }

    private fun handleWebRemoteCommand(action: String, value: String) {
        if (screensaverView.isRunning && action != "screensaver") {
            screensaverView.stop()
        }
        when (action) {
            "up" -> moveFocusInDirection(View.FOCUS_UP)
            "down" -> moveFocusInDirection(View.FOCUS_DOWN)
            "left" -> moveFocusInDirection(View.FOCUS_LEFT)
            "right" -> moveFocusInDirection(View.FOCUS_RIGHT)
            "ok" -> currentFocus?.performClick()
            "back" -> handleRemoteBack()
            "home" -> {
                if (engine.lockScreen.state.value.stage != LockStage.UNLOCKED) {
                    engine.lockScreen.unlockImmediate()
                }
                selectTab(HomeTab.HOME, fromFocus = false, focusContent = true)
            }
            "lock" -> engine.lockManually()
            "screensaver" -> if (screensaverView.isRunning) screensaverView.stop() else startScreensaverPreview()
            "vol_up" -> {
                engine.launcher.systemController.adjustVolume(AudioManager.ADJUST_RAISE)
                engine.launcher.refreshStatusOnly()
            }
            "vol_down" -> {
                engine.launcher.systemController.adjustVolume(AudioManager.ADJUST_LOWER)
                engine.launcher.refreshStatusOnly()
            }
            "vol_mute" -> {
                engine.launcher.systemController.toggleMute()
                engine.launcher.refreshStatusOnly()
            }
            "dim_cycle" -> Unit
            "media_prev" -> engine.lockMedia.previous()
            "media_play" -> engine.lockMedia.playPause()
            "media_next" -> engine.lockMedia.next()
            "tab" -> {
                val target = HomeTab.entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: return
                selectTab(target)
            }
            "theme" -> {
                engine.updateDisplayPrefs { p ->
                    p.copy(themeMode = if (p.themeMode == AppThemeMode.DARK) AppThemeMode.LIGHT else AppThemeMode.DARK)
                }
            }
            "search" -> showSearchOverlay(value)
            "launch" -> {
                if (value.isNotBlank() && engine.launcher.launchApp(value)) {
                    returningFromExternalApp = true
                }
            }
        }
    }

    private fun launchBuiltinApp(packageName: String): Boolean = when (packageName) {
        BuiltinApps.PKG_RECS -> {
            returningFromExternalApp = true
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(this, RecommendationsActivity::class.java), REQ_RECOMMENDATIONS)
            true
        }
        BuiltinApps.PKG_BROWSER -> {
            returningFromExternalApp = true
            startActivity(BrowserActivity.intent(this))
            true
        }
        BuiltinApps.PKG_GALLERY -> {
            showGalleryOverlay()
            true
        }
        BuiltinApps.PKG_FILES -> {
            showFileExplorerOverlay()
            true
        }
        BuiltinApps.PKG_STORAGE -> {
            showStorageOverlay()
            true
        }
        BuiltinApps.PKG_REMOTE -> {
            showWebRemoteOverlay()
            true
        }
        else -> false
    }

    private fun showFileExplorerOverlay(initialDir: File? = null) {
        val roots = FileExplorerRepository.quickRoots(this)
        val d = resources.displayMetrics.density
        filesRootsRow.removeAllViews()
        for ((label, dir) in roots) {
            filesRootsRow.addView(TextView(this).apply {
                text = label
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                setBackgroundResource(R.drawable.settings_row_bg)
                isClickable = true
                isFocusable = true
                setPadding((14 * d).toInt(), (7 * d).toInt(), (14 * d).toInt(), (7 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (8 * d).toInt() }
                setOnClickListener {
                    soundEngine.playClick()
                    currentExplorerRoot = dir
                    loadExplorerDirectory(dir)
                }
            })
        }
        val start = initialDir ?: roots.firstOrNull()?.second ?: filesDir
        currentExplorerRoot = start
        fileExplorerOverlay.alpha = 0f
        fileExplorerOverlay.visibility = View.VISIBLE
        fileExplorerOverlay.animate().alpha(1f).setDuration(200).start()
        loadExplorerDirectory(start)
        txtFilesStorageSummary.text = ""
        uiScope.launch {
            val report = StorageAnalyzer.analyze(this@MainActivity)
            if (isDestroyed || fileExplorerOverlay.visibility != View.VISIBLE) return@launch
            val o = report.overview
            txtFilesStorageSummary.text =
                "${StorageFormat.formatBytes(o.usedBytes)} / ${StorageFormat.formatBytes(o.totalBytes)} (${o.usedPercent}%) · Free: ${StorageFormat.formatBytes(o.freeBytes)}"
        }
        findViewById<View>(R.id.btnCloseFiles).requestFocus()
    }

    private fun hideFileExplorerOverlay() {
        fileExplorerPickingWallpaper = false
        soundEngine.playBack()
        fileExplorerOverlay.animate().alpha(0f).setDuration(160).withEndAction {
            fileExplorerOverlay.visibility = View.GONE
            if (wallpaperOverlay.visibility == View.VISIBLE) {
                findViewById<View>(R.id.btnBrowseGallery).requestFocus()
            } else if (currentTab == HomeTab.HOME) {
                focusInitialHomeTarget()
            }
        }.start()
    }

    private fun navigateExplorerUp() {
        val cur = currentExplorerDir ?: return
        val parent = cur.parentFile ?: return
        if (parent.exists() && parent.canRead()) {
            loadExplorerDirectory(parent)
        } else {
            showToast("Reached top directory")
        }
    }

    private fun navigateExplorerBackOrClose() {
        val cur = currentExplorerDir
        val root = currentExplorerRoot
        if (cur != null && root != null && cur.absolutePath != root.absolutePath) {
            val parent = cur.parentFile
            if (parent != null && parent.exists() && parent.canRead()) {
                loadExplorerDirectory(parent)
                return
            }
        }
        hideFileExplorerOverlay()
    }

    private fun loadExplorerDirectory(dir: File) {
        currentExplorerDir = dir
        txtFilesPath.text = dir.absolutePath
        fileTileAdapter.submitList(emptyList())
        uiScope.launch {
            val entries = FileExplorerRepository.listDirectory(dir)
            if (isDestroyed || currentExplorerDir?.absolutePath != dir.absolutePath) return@launch
            fileTileAdapter.submitList(entries)
        }
    }

    private fun onExplorerEntryClicked(entry: ExplorerEntry) {
        val file = File(entry.path)
        if (fileExplorerPickingWallpaper) {
            when (entry.kind) {
                ExplorerEntryKind.FOLDER -> loadExplorerDirectory(file)
                ExplorerEntryKind.PHOTO, ExplorerEntryKind.VIDEO -> {
                    val imported = engine.importWallpaperUri(Uri.fromFile(file))
                    if (imported != null) {
                        wallpaperThumbs.clear()
                        refreshWallpaperList()
                        showToast("Loaded wallpaper: ${imported.label}")
                        if (editorOpenedFromSettings) {
                            lockClockOverlay.visibility = View.VISIBLE
                            adaptiveClockView.visibility = View.VISIBLE
                        }
                        hideFileExplorerOverlay()
                    } else {
                        showToast("Could not read selected file")
                    }
                }
                else -> showToast("Select an image or video file")
            }
            return
        }
        when (entry.kind) {
            ExplorerEntryKind.FOLDER -> loadExplorerDirectory(file)
            ExplorerEntryKind.PHOTO, ExplorerEntryKind.VIDEO -> {
                val mediaType = if (entry.kind == ExplorerEntryKind.VIDEO) GalleryMediaType.VIDEO else GalleryMediaType.PHOTO
                val gItem = GalleryItem(entry.path, entry.path, file.nameWithoutExtension, mediaType, entry.sizeBytes, entry.modifiedMs)
                filteredGalleryItems = listOf(gItem)
                galleryOverlay.visibility = View.VISIBLE
                openGalleryViewer(gItem)
            }
            ExplorerEntryKind.APK -> {
                try {
                    val uri = FileProvider.getUriForFile(this, "${BuildConfig.APPLICATION_ID}.fileprovider", file)
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    returningFromExternalApp = true
                    startActivity(intent)
                } catch (_: Exception) {
                    showToast("Unable to open installer for ${entry.name}")
                }
            }
            ExplorerEntryKind.FILE -> showToast("${entry.name} (${StorageFormat.formatBytes(entry.sizeBytes)})")
        }
    }

    private fun startLockoutCountdownLoop() {
        if (lockoutCountdownJob?.isActive == true) return
        lockoutCountdownJob = uiScope.launch {
            while (isActive) {
                delay(1_000L)
                val rem = engine.lockScreen.refreshLockout()
                if (rem <= 0) break
            }
        }
    }

    private fun handleRemoteBack() {
        when {
            galleryViewerOverlay.visibility == View.VISIBLE -> closeGalleryViewer()
            galleryOverlay.visibility == View.VISIBLE -> hideGalleryOverlay()
            fileExplorerOverlay.visibility == View.VISIBLE -> navigateExplorerBackOrClose()
            storageOverlay.visibility == View.VISIBLE -> hideStorageOverlay()
            searchOverlay.visibility == View.VISIBLE -> hideSearchOverlay()
            webRemoteOverlay.visibility == View.VISIBLE -> hideWebRemoteOverlay()
            iconEditorOverlay.visibility == View.VISIBLE -> hideIconEditorOverlay()
            allShowsOverlay.visibility == View.VISIBLE -> hideAllShowsOverlay()
            wallpaperOverlay.visibility == View.VISIBLE -> hideLockEditor()
            engine.lockScreen.state.value.stage == LockStage.PIN_PAD -> engine.lockScreen.returnToClock()
            currentTab != HomeTab.HOME -> selectTab(HomeTab.HOME, fromFocus = false, focusContent = true)
        }
    }

    private fun moveFocusInDirection(direction: Int) {
        val current = currentFocus ?: navTabs[currentTab] ?: return
        val next = current.focusSearch(direction)
        if (next != null) {
            next.requestFocus()
            soundEngine.playFocus()
        }
    }

    private class FileTileAdapter(
        private val isLightProvider: () -> Boolean,
        private val isMatteProvider: () -> Boolean,
        private val onClick: (ExplorerEntry) -> Unit
    ) : RecyclerView.Adapter<FileTileAdapter.FileTileViewHolder>() {

        private var items: List<ExplorerEntry> = emptyList()

        fun submitList(next: List<ExplorerEntry>) {
            items = next
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FileTileViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_file_tile, parent, false)
            return FileTileViewHolder(view)
        }

        override fun onBindViewHolder(holder: FileTileViewHolder, position: Int) {
            holder.bind(items[position], isLightProvider(), isMatteProvider(), onClick)
        }

        override fun getItemCount(): Int = items.size

        class FileTileViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val imgIcon: ImageView = itemView.findViewById(R.id.imgFileTileIcon)
            private val txtName: TextView = itemView.findViewById(R.id.txtFileTileName)
            private val txtMeta: TextView = itemView.findViewById(R.id.txtFileTileMeta)
            private var thumbJob: Job? = null
            private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

            fun bind(entry: ExplorerEntry, isLight: Boolean, isMatte: Boolean, onClick: (ExplorerEntry) -> Unit) {
                thumbJob?.cancel()
                val d = itemView.resources.displayMetrics.density
                val bg = when {
                    isLight -> Color.WHITE
                    isMatte -> Color.rgb(30, 37, 49)
                    else -> Color.argb(210, 26, 34, 48)
                }
                val fg = if (isLight) Color.rgb(15, 23, 42) else Color.WHITE
                val sub = if (isLight) Color.rgb(71, 85, 105) else Color.rgb(168, 180, 198)

                itemView.background = RecsUi.rounded(bg, 14f * d)
                txtName.text = entry.name
                txtName.setTextColor(fg)
                txtMeta.setTextColor(sub)
                txtMeta.text = when (entry.kind) {
                    ExplorerEntryKind.FOLDER -> "${entry.childCount} items"
                    else -> StorageFormat.formatBytes(entry.sizeBytes)
                }

                imgIcon.tag = entry.path
                imgIcon.setColorFilter(null)
                when (entry.kind) {
                    ExplorerEntryKind.FOLDER -> {
                        imgIcon.scaleType = ImageView.ScaleType.CENTER_INSIDE
                        imgIcon.setImageResource(R.drawable.ic_app_files)
                    }
                    ExplorerEntryKind.PHOTO -> {
                        imgIcon.scaleType = ImageView.ScaleType.CENTER_CROP
                        imgIcon.setImageResource(R.drawable.ic_app_gallery)
                        thumbJob = scope.launch {
                            val bmp = GalleryRepository.loadFullPhoto(entry.path, 220, 220)
                            if (bmp != null && !bmp.isRecycled && imgIcon.tag == entry.path) {
                                imgIcon.setImageBitmap(bmp)
                            } else {
                                bmp?.recycle()
                            }
                        }
                    }
                    ExplorerEntryKind.VIDEO -> {
                        imgIcon.scaleType = ImageView.ScaleType.CENTER_INSIDE
                        imgIcon.setImageResource(R.drawable.ic_app_gallery)
                    }
                    ExplorerEntryKind.APK -> {
                        imgIcon.scaleType = ImageView.ScaleType.CENTER_INSIDE
                        imgIcon.setImageResource(R.drawable.ic_app_storage)
                    }
                    ExplorerEntryKind.FILE -> {
                        imgIcon.scaleType = ImageView.ScaleType.CENTER_INSIDE
                        imgIcon.setImageResource(R.drawable.ic_app_browser)
                    }
                }

                itemView.setOnFocusChangeListener { v, focused ->
                    val focusColor = if (isLight) Color.rgb(209, 238, 228) else Color.rgb(46, 58, 72)
                    v.background = RecsUi.rounded(if (focused) focusColor else bg, 14f * d)
                    FluidViewPhysics.springScale(v, if (focused) 1.05f else 1.0f)
                }
                itemView.setOnClickListener { v ->
                    FluidViewPhysics.kickEnergy(v, 0.7f)
                    onClick(entry)
                }
            }
        }
    }

    private class GalleryAdapter(
        private val onClick: (GalleryItem) -> Unit
    ) : RecyclerView.Adapter<GalleryAdapter.GalleryViewHolder>() {

        private var items: List<GalleryItem> = emptyList()

        fun submitList(newItems: List<GalleryItem>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): GalleryViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_gallery_tile, parent, false)
            return GalleryViewHolder(view)
        }

        override fun onBindViewHolder(holder: GalleryViewHolder, position: Int) {
            holder.bind(items[position], onClick)
        }

        override fun getItemCount(): Int = items.size

        class GalleryViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val imgThumb: ImageView = itemView.findViewById(R.id.imgGalleryThumb)
            private val txtTitle: TextView = itemView.findViewById(R.id.txtGalleryTitle)
            private val txtBadge: TextView = itemView.findViewById(R.id.txtGalleryBadge)
            private var loadJob: Job? = null
            private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

            fun bind(item: GalleryItem, onClick: (GalleryItem) -> Unit) {
                loadJob?.cancel()
                txtTitle.text = item.title
                txtBadge.visibility = if (item.type == GalleryMediaType.VIDEO) View.VISIBLE else View.GONE
                imgThumb.setImageDrawable(null)
                imgThumb.tag = item.id
                loadJob = scope.launch {
                    val bmp = GalleryRepository.loadThumbnail(item)
                    if (bmp != null && imgThumb.tag == item.id) {
                        imgThumb.setImageBitmap(bmp)
                    } else {
                        bmp?.recycle()
                    }
                }
                itemView.setOnFocusChangeListener { v, focused ->
                    FluidViewPhysics.springScale(v, if (focused) 1.05f else 1.0f)
                }
                itemView.setOnClickListener { v ->
                    FluidViewPhysics.kickEnergy(v, 0.7f)
                    onClick(item)
                }
            }
        }
    }

    private class WallpaperAdapter(
        private val thumbProvider: (WallpaperOption) -> Bitmap,
        private val onClick: (WallpaperOption) -> Unit
    ) : RecyclerView.Adapter<WallpaperAdapter.WallpaperViewHolder>() {

        private var items: List<WallpaperOption> = emptyList()

        fun submitList(newItems: List<WallpaperOption>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): WallpaperViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_wallpaper_tile, parent, false)
            return WallpaperViewHolder(view)
        }

        override fun onBindViewHolder(holder: WallpaperViewHolder, position: Int) {
            holder.bind(items[position], thumbProvider, onClick)
        }

        override fun getItemCount(): Int = items.size

        class WallpaperViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val inner: View = itemView.findViewById(R.id.wallpaperTileInner)
            private val imgThumb: ImageView = itemView.findViewById(R.id.imgThumb)
            private val txtLabel: TextView = itemView.findViewById(R.id.txtWallpaperLabel)

            init {
                val radiusPx = 12f * itemView.resources.displayMetrics.density
                inner.outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
                    }
                }
                inner.clipToOutline = true
            }

            fun bind(
                option: WallpaperOption,
                thumbProvider: (WallpaperOption) -> Bitmap,
                onClick: (WallpaperOption) -> Unit
            ) {
                txtLabel.text = option.label
                imgThumb.setImageBitmap(thumbProvider(option))
                itemView.setOnFocusChangeListener { v, focused ->
                    FluidViewPhysics.springScale(v, if (focused) 1.06f else 1.0f)
                }
                itemView.setOnClickListener { v ->
                    FluidViewPhysics.kickEnergy(v, 0.8f)
                    onClick(option)
                }
            }
        }
    }

    private class ShowRailAdapter(
        private var items: List<ShowCardItem>,
        private val showSeeAllCard: Boolean,
        private var totalCatalogCount: Int,
        private val isLightProvider: () -> Boolean,
        private val bindCard: (ShowCardItem, PopOutPosterCardView, TextView, TextView) -> Unit,
        private val onFocused: (ShowCardItem, Int) -> Unit,
        private val onClick: (ShowCardItem) -> Unit,
        private val onSeeAllClick: () -> Unit,
        private val onUpPressed: ((Int) -> Boolean)? = null
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        fun submitItems(newItems: List<ShowCardItem>, totalCount: Int = newItems.size) {
            items = newItems
            totalCatalogCount = totalCount
            notifyDataSetChanged()
        }

        override fun getItemViewType(position: Int): Int {
            return if (showSeeAllCard && position == items.size) VIEW_TYPE_SEE_ALL else VIEW_TYPE_SHOW
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == VIEW_TYPE_SEE_ALL) {
                SeeAllViewHolder(inflater.inflate(R.layout.item_show_see_all, parent, false))
            } else {
                ShowViewHolder(inflater.inflate(R.layout.item_show_card, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val isLight = isLightProvider()
            if (holder is SeeAllViewHolder) {
                holder.bind(position, totalCatalogCount, isLight, onSeeAllClick, onUpPressed)
            } else if (holder is ShowViewHolder) {
                holder.bind(position, items[position], isLight, bindCard, onFocused, onClick, onUpPressed)
            }
        }

        override fun getItemCount(): Int = items.size + (if (showSeeAllCard) 1 else 0)

        class SeeAllViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val cardSeeAll: View = itemView.findViewById(R.id.cardSeeAll)
            private val txtCount: TextView = itemView.findViewById(R.id.txtSeeAllCount)

            init {
                val radiusPx = 14f * itemView.resources.displayMetrics.density
                cardSeeAll.outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
                    }
                }
                cardSeeAll.clipToOutline = true
            }

            fun bind(position: Int, totalCount: Int, isLight: Boolean, onClick: () -> Unit, onUpPressed: ((Int) -> Boolean)?) {
                txtCount.text = "$totalCount shows"
                cardSeeAll.setBackgroundResource(if (isLight) R.drawable.settings_row_bg_light else R.drawable.settings_row_bg)
                txtCount.setTextColor(if (isLight) Color.rgb(51, 65, 85) else Color.rgb(203, 213, 225))
                cardSeeAll.setOnFocusChangeListener { v, focused ->
                    FluidViewPhysics.springScale(v, if (focused) 1.13f else 1.0f, if (focused) 1.25f else 0f)
                    FluidViewPhysics.springTilt(v, if (focused) 4.5f else 0f, if (focused) -6.0f else 0f)
                }
                cardSeeAll.setOnGenericMotionListener { v, event ->
                    if (event.action == MotionEvent.ACTION_HOVER_MOVE && v.width > 0 && v.height > 0) {
                        val nx = ((event.x / v.width) - 0.5f) * 2f
                        val ny = ((event.y / v.height) - 0.5f) * 2f
                        FluidViewPhysics.springTilt(v, -ny * 8.5f, nx * 9.5f)
                    } else if (event.action == MotionEvent.ACTION_HOVER_EXIT && !v.isFocused) {
                        FluidViewPhysics.springTilt(v, 0f, 0f)
                    }
                    false
                }
                cardSeeAll.setOnKeyListener { _, keyCode, event ->
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        when (keyCode) {
                            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                FluidViewPhysics.kickEnergy(cardSeeAll, 0.9f)
                                onClick()
                                true
                            }
                            KeyEvent.KEYCODE_DPAD_UP -> onUpPressed?.invoke(position) ?: false
                            else -> false
                        }
                    } else {
                        false
                    }
                }
                cardSeeAll.setOnClickListener { v ->
                    FluidViewPhysics.kickEnergy(v, 0.9f)
                    onClick()
                }
            }
        }

        class ShowViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val txtRank: OutlinedRankView = itemView.findViewById(R.id.txtRank)
            private val cardPoster: View = itemView.findViewById(R.id.cardPoster)
            private val popOutPosterView: PopOutPosterCardView = itemView.findViewById(R.id.popOutPosterView)
            private val txtShowTitle: TextView = itemView.findViewById(R.id.txtShowTitle)
            private val txtShowMeta: TextView = itemView.findViewById(R.id.txtShowMeta)

            init {
                // Clip poster AND bottom title scrim cleanly so the bottom corners are rounded too!
                val radiusPx = 14f * itemView.resources.displayMetrics.density
                cardPoster.outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
                    }
                }
                cardPoster.clipToOutline = true
            }

            fun bind(
                position: Int,
                item: ShowCardItem,
                isLight: Boolean,
                bindCard: (ShowCardItem, PopOutPosterCardView, TextView, TextView) -> Unit,
                onFocused: (ShowCardItem, Int) -> Unit,
                onClick: (ShowCardItem) -> Unit,
                onUpPressed: ((Int) -> Boolean)?
            ) {
                txtRank.rankText = item.rank.toString()
                txtRank.strokeColor = if (isLight) Color.argb(215, 15, 23, 42) else Color.argb(215, 255, 255, 255)
                txtShowTitle.text = item.title
                txtShowMeta.text = item.meta
                bindCard(item, popOutPosterView, txtShowTitle, txtShowMeta)

                cardPoster.setOnFocusChangeListener { v, focused ->
                    FluidViewPhysics.springScale(v, if (focused) 1.13f else 1.0f, if (focused) 1.25f else 0f)
                    FluidViewPhysics.springTilt(v, if (focused) 4.5f else 0f, if (focused) -6.0f else 0f)
                    popOutPosterView.setFocusedPop(focused)
                    if (focused) {
                        popOutPosterView.setParallaxInput(0.36f, -0.24f)
                        onFocused(item, position)
                    }
                }
                cardPoster.setOnKeyListener { _, keyCode, event ->
                    if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_UP && onUpPressed != null) {
                        val livePos = bindingAdapterPosition.takeIf { it != RecyclerView.NO_POSITION } ?: position
                        onUpPressed(livePos)
                    } else {
                        false
                    }
                }
                cardPoster.setOnGenericMotionListener { v, event ->
                    if (event.action == MotionEvent.ACTION_HOVER_MOVE && v.width > 0 && v.height > 0) {
                        val nx = ((event.x / v.width) - 0.5f) * 2f
                        val ny = ((event.y / v.height) - 0.5f) * 2f
                        FluidViewPhysics.springTilt(v, -ny * 8.5f, nx * 9.5f)
                        popOutPosterView.setFocusedPop(true)
                        popOutPosterView.setParallaxInput(nx, ny)
                    } else if (event.action == MotionEvent.ACTION_HOVER_EXIT && !v.isFocused) {
                        FluidViewPhysics.springTilt(v, 0f, 0f)
                        popOutPosterView.setFocusedPop(false)
                    }
                    false
                }
                cardPoster.setOnClickListener { v ->
                    FluidViewPhysics.kickEnergy(v, 1.0f)
                    onClick(item)
                }
            }
        }

        companion object {
            private const val VIEW_TYPE_SHOW = 0
            private const val VIEW_TYPE_SEE_ALL = 1
        }
    }

    private class AppGridAdapter(
        private val layoutRes: Int,
        private val visualProvider: (String) -> AppVisual,
        private val labelProvider: (AppEntry) -> String,
        private val isLightProvider: () -> Boolean,
        private val isMatteProvider: () -> Boolean,
        private val onClick: (AppEntry) -> Unit,
        private val onLongClick: (AppEntry) -> Unit
    ) : RecyclerView.Adapter<AppGridAdapter.AppViewHolder>() {

        private var items: List<AppEntry> = emptyList()

        fun submitList(newItems: List<AppEntry>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(layoutRes, parent, false)
            return AppViewHolder(view)
        }

        override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
            holder.bind(items[position], visualProvider, labelProvider, isLightProvider(), isMatteProvider(), onClick, onLongClick)
        }

        override fun getItemCount(): Int = items.size

        class AppViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val tintBg: View? = itemView.findViewById(R.id.appCardTintBg)
            private val imgBanner: ImageView? = itemView.findViewById(R.id.imgAppBanner)
            private val imgIcon: ImageView = itemView.findViewById(R.id.imgAppIcon)
            private val builtinRow: View? = itemView.findViewById(R.id.builtinRow)
            private val imgBuiltinIcon: ImageView? = itemView.findViewById(R.id.imgBuiltinIcon)
            private val txtBuiltinLabel: TextView? = itemView.findViewById(R.id.txtBuiltinLabel)
            private val txtLabel: TextView = itemView.findViewById(R.id.txtAppLabel)
            private val txtPinBadge: TextView? = itemView.findViewById(R.id.txtAppPinBadge)
            private val labelScrim: View? = txtLabel.parent as? View

            init {
                val radiusPx = 16f * itemView.resources.displayMetrics.density
                itemView.outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
                    }
                }
                itemView.clipToOutline = true
            }

            fun bind(
                entry: AppEntry,
                visualProvider: (String) -> AppVisual,
                labelProvider: (AppEntry) -> String,
                isLight: Boolean,
                isMatte: Boolean,
                onClick: (AppEntry) -> Unit,
                onLongClick: (AppEntry) -> Unit
            ) {
                val displayLabel = labelProvider(entry)
                txtLabel.text = displayLabel
                txtPinBadge?.visibility = if (entry.isPinned) View.VISIBLE else View.GONE
                val visual = visualProvider(entry.packageName)
                val isHorizontalBuiltin = (BuiltinApps.isBuiltin(entry.packageName) || WebAppUrl.isWebApp(entry.packageName)) && !visual.isBanner
                if (isHorizontalBuiltin && builtinRow != null && imgBuiltinIcon != null && txtBuiltinLabel != null) {
                    imgBanner?.visibility = View.GONE
                    imgIcon.visibility = View.GONE
                    labelScrim?.visibility = View.GONE
                    tintBg?.visibility = View.VISIBLE
                    val bgColor = when {
                        isMatte && isLight -> Color.WHITE
                        isMatte -> Color.rgb(35, 41, 54)
                        else -> visual.dominantColor
                    }
                    tintBg?.setBackgroundColor(bgColor)
                    builtinRow.visibility = View.VISIBLE
                    txtBuiltinLabel.text = displayLabel
                    val fg = if (isLight) Color.rgb(15, 23, 42) else Color.WHITE
                    txtBuiltinLabel.setTextColor(fg)
                    imgBuiltinIcon.setImageDrawable(visual.drawable)
                    imgBuiltinIcon.setColorFilter(fg)
                } else if (visual.isBanner && visual.drawable != null) {
                    builtinRow?.visibility = View.GONE
                    labelScrim?.visibility = View.VISIBLE
                    imgBanner?.setImageDrawable(visual.drawable)
                    imgBanner?.visibility = View.VISIBLE
                    imgIcon.visibility = View.GONE
                    tintBg?.visibility = View.GONE
                    labelScrim?.setBackgroundResource(R.drawable.app_card_label_scrim)
                    txtLabel.setTextColor(Color.WHITE)
                    txtLabel.setShadowLayer(4f, 0f, 1f, Color.argb(204, 0, 0, 0))
                } else {
                    builtinRow?.visibility = View.GONE
                    labelScrim?.visibility = View.VISIBLE
                    imgBanner?.visibility = View.GONE
                    tintBg?.visibility = View.VISIBLE
                    val bgColor = when {
                        isMatte && isLight -> Color.WHITE
                        isMatte -> Color.rgb(35, 41, 54)
                        else -> visual.dominantColor
                    }
                    tintBg?.setBackgroundColor(bgColor)
                    if (isLight) {
                        labelScrim?.setBackgroundColor(Color.TRANSPARENT)
                        txtLabel.setTextColor(Color.rgb(15, 23, 42))
                        txtLabel.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
                    } else {
                        labelScrim?.setBackgroundResource(R.drawable.app_card_label_scrim)
                        txtLabel.setTextColor(Color.WHITE)
                        txtLabel.setShadowLayer(4f, 0f, 1f, Color.argb(204, 0, 0, 0))
                    }
                    if (visual.drawable != null) {
                        imgIcon.setImageDrawable(visual.drawable)
                        imgIcon.visibility = View.VISIBLE
                    } else {
                        imgIcon.setImageDrawable(null)
                        imgIcon.visibility = View.INVISIBLE
                    }
                }
                itemView.setOnFocusChangeListener { v, focused ->
                    FluidViewPhysics.springScale(v, if (focused) 1.07f else 1.0f, if (focused) 0.8f else 0f)
                }
                itemView.setOnClickListener { v ->
                    FluidViewPhysics.kickEnergy(v, 0.85f)
                    onClick(entry)
                }
                itemView.setOnLongClickListener {
                    onLongClick(entry)
                    true
                }
            }
        }
    }

    companion object {
        private const val GRID_COLUMNS = 5
        private const val REQ_PICK_IMAGE = 1001
        private const val REQ_NET_BT_PERMS = 1002
        private const val REQ_HOME_ROLE = 1003
        private const val REQ_PICK_CUSTOM_ICON = 1004
        private const val REQ_RECOMMENDATIONS = 1005
        private const val SCREENSAVER_IDLE_MS = 120_000L
    }
}
