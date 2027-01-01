package com.projector.launcher.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.projector.launcher.BuildConfig
import com.projector.launcher.R
import com.projector.launcher.core.AppCategory
import com.projector.launcher.core.AppEntry
import com.projector.launcher.core.BtDeviceItem
import com.projector.launcher.core.LauncherState
import com.projector.launcher.core.ProjectorEngine
import com.projector.launcher.core.SceneBackdropState
import com.projector.launcher.core.SettingsTarget
import com.projector.launcher.core.ShowCardItem
import com.projector.launcher.core.ShowCatalog
import com.projector.launcher.core.WallpaperMediaType
import com.projector.launcher.core.WallpaperOption
import com.projector.launcher.core.WifiNetworkItem
import com.projector.launcher.core.depth.DepthLayerCompositor
import com.projector.launcher.core.depth.PersonPopOutDetector
import com.projector.launcher.core.depth.PosterPopOutAnalysis
import com.projector.launcher.core.lock.ClockAnchor
import com.projector.launcher.core.lock.ClockColorPreset
import com.projector.launcher.core.lock.ClockDepthMode
import com.projector.launcher.core.lock.ClockFont
import com.projector.launcher.core.lock.ClockLayout
import com.projector.launcher.core.lock.LockClockStyle
import com.projector.launcher.core.lock.LockScreenState
import com.projector.launcher.core.lock.LockStage
import com.projector.launcher.core.perf.ProcessingPriority
import com.projector.launcher.core.sleep.SleepTimerState
import com.projector.launcher.core.update.ReleaseInfo
import com.projector.launcher.core.update.UpdateState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 3-screen PIC projector interface wired to [ProjectorEngine]:
 * 1) Lock Screen (real-time depth/matte/glass + flowing water clock transitions + One UI Stretch)
 * 2) Numeric PIN Unlock (live optical liquid glass backdrop + energetic circular pad, default 1111)
 * 3) PIC Home (v0.01.000, wide live TVMaze backdrops, person-aware multi-subject 3D pop-out cards,
 *    100% in-app Wi-Fi / Bluetooth / Audio / Updates & 2-version rollback hub)
 */
class MainActivity : Activity() {

    private enum class HomeTab { HOME, TV, APPS, HDMI, SETTINGS }
    private enum class EditorTab { IMAGE, DEPTH, POSITION, STYLE }
    private enum class SettingsTab { GENERAL, WIFI, BLUETOOTH, UPDATES }

    private lateinit var engine: ProjectorEngine
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var txtClock: TextView
    private lateinit var txtVersion: TextView
    private lateinit var txtStatus: TextView
    private lateinit var txtAppsHeader: TextView
    private lateinit var txtSystemDiag: TextView
    private lateinit var txtHeroSeriesInfo: TextView
    private lateinit var txtWallpaperCount: TextView
    private lateinit var txtWifiSummary: TextView
    private lateinit var txtBtSummary: TextView
    private lateinit var txtUpdateSummary: TextView
    private lateinit var txtSelectedSsid: TextView
    private lateinit var etWifiPassword: EditText
    private lateinit var wifiConnectBar: View
    private lateinit var wifiListContainer: LinearLayout
    private lateinit var btListContainer: LinearLayout
    private lateinit var rollbackListContainer: LinearLayout
    private lateinit var imgHomeBackdrop: ImageView
    private lateinit var btnSleep: TextView
    private lateinit var btnDimmer: TextView
    private lateinit var btnTogglePin: TextView
    private lateinit var hdmiContainer: LinearLayout

    private lateinit var navTabs: Map<HomeTab, TextView>
    private lateinit var panes: Map<HomeTab, View>
    private lateinit var edTabs: Map<EditorTab, TextView>
    private lateinit var edPanes: Map<EditorTab, View>
    private lateinit var setTabs: Map<SettingsTab, TextView>
    private lateinit var setPanes: Map<SettingsTab, View>

    private lateinit var lockClockOverlay: View
    private lateinit var lockPinOverlay: View
    private lateinit var wallpaperOverlay: View
    private lateinit var animatedLockWallpaper: AnimatedWallpaperView
    private lateinit var depthLockView: ParallaxDepthView
    private lateinit var adaptiveClockView: AdaptiveLockClockView
    private lateinit var imgPinBackdrop: ImageView
    private lateinit var imgDepthPreview: ImageView
    private lateinit var txtLockPerf: TextView
    private lateinit var txtPinValue: TextView
    private lateinit var txtPinHint: TextView
    private lateinit var txtDepthThreshold: TextView
    private lateinit var btnLockDepthPreview: TextView
    private lateinit var btnModalDepthPreview: TextView
    private lateinit var btnToggleParallax: TextView
    private lateinit var btnClockDepthMode: TextView
    private lateinit var btnClockAnchor: TextView
    private lateinit var btnClockLayout: TextView
    private lateinit var btnClockFont: TextView
    private lateinit var btnClockColor: TextView
    private lateinit var btnToggleDate: TextView
    private lateinit var dimOverlay: View

    private lateinit var appsAdapter: AppGridAdapter
    private lateinit var tvAppsAdapter: AppGridAdapter
    private lateinit var showsAdapter: ShowRailAdapter
    private lateinit var wallpaperAdapter: WallpaperAdapter

    private val posterBitmaps = mutableMapOf<String, Bitmap>()
    private val popOutAnalyses = mutableMapOf<String, PosterPopOutAnalysis>()
    private val wallpaperThumbs = mutableMapOf<String, Bitmap>()
    private var depthPreviewBitmap: Bitmap? = null
    private var activeBackdropQuery: String? = null
    private var selectedWifiSsid: String? = null
    private var currentTab: HomeTab = HomeTab.HOME
    private var parallaxX = 0f
    private var parallaxY = 0f
    private val dateFormat = SimpleDateFormat("EEE, MMM d", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        engine = ProjectorEngine(this)

        txtClock = findViewById(R.id.txtClock)
        txtVersion = findViewById(R.id.txtVersion)
        txtStatus = findViewById(R.id.txtStatus)
        txtAppsHeader = findViewById(R.id.txtAppsHeader)
        txtSystemDiag = findViewById(R.id.txtSystemDiag)
        txtHeroSeriesInfo = findViewById(R.id.txtHeroSeriesInfo)
        txtWallpaperCount = findViewById(R.id.txtWallpaperCount)
        txtWifiSummary = findViewById(R.id.txtWifiSummary)
        txtBtSummary = findViewById(R.id.txtBtSummary)
        txtUpdateSummary = findViewById(R.id.txtUpdateSummary)
        txtSelectedSsid = findViewById(R.id.txtSelectedSsid)
        etWifiPassword = findViewById(R.id.etWifiPassword)
        wifiConnectBar = findViewById(R.id.wifiConnectBar)
        wifiListContainer = findViewById(R.id.wifiListContainer)
        btListContainer = findViewById(R.id.btListContainer)
        rollbackListContainer = findViewById(R.id.rollbackListContainer)
        imgHomeBackdrop = findViewById(R.id.imgHomeBackdrop)
        btnSleep = findViewById(R.id.btnSleep)
        btnDimmer = findViewById(R.id.btnDimmer)
        btnTogglePin = findViewById(R.id.btnTogglePin)
        hdmiContainer = findViewById(R.id.hdmiContainer)

        lockClockOverlay = findViewById(R.id.lockClockOverlay)
        lockPinOverlay = findViewById(R.id.lockPinOverlay)
        wallpaperOverlay = findViewById(R.id.wallpaperOverlay)
        animatedLockWallpaper = findViewById(R.id.animatedLockWallpaper)
        depthLockView = findViewById(R.id.depthLockView)
        adaptiveClockView = findViewById(R.id.adaptiveClockView)
        imgPinBackdrop = findViewById(R.id.imgPinBackdrop)
        imgDepthPreview = findViewById(R.id.imgDepthPreview)
        txtLockPerf = findViewById(R.id.txtLockPerf)
        txtPinValue = findViewById(R.id.txtPinValue)
        txtPinHint = findViewById(R.id.txtPinHint)
        txtDepthThreshold = findViewById(R.id.txtDepthThreshold)
        btnLockDepthPreview = findViewById(R.id.btnLockDepthPreview)
        btnModalDepthPreview = findViewById(R.id.btnModalDepthPreview)
        btnToggleParallax = findViewById(R.id.btnToggleParallax)
        btnClockDepthMode = findViewById(R.id.btnClockDepthMode)
        btnClockAnchor = findViewById(R.id.btnClockAnchor)
        btnClockLayout = findViewById(R.id.btnClockLayout)
        btnClockFont = findViewById(R.id.btnClockFont)
        btnClockColor = findViewById(R.id.btnClockColor)
        btnToggleDate = findViewById(R.id.btnToggleDate)
        dimOverlay = findViewById(R.id.dimOverlay)

        txtVersion.text = "v${BuildConfig.VERSION_NAME}"
        txtUpdateSummary.text = "PIC v${BuildConfig.VERSION_NAME} (Big.Release.Fix)"

        navTabs = mapOf(
            HomeTab.HOME to findViewById(R.id.navHome),
            HomeTab.TV to findViewById(R.id.navTv),
            HomeTab.APPS to findViewById(R.id.navApps),
            HomeTab.HDMI to findViewById(R.id.navHdmi),
            HomeTab.SETTINGS to findViewById(R.id.navSettings)
        )
        panes = mapOf(
            HomeTab.HOME to findViewById(R.id.paneHome),
            HomeTab.TV to findViewById(R.id.paneTv),
            HomeTab.APPS to findViewById(R.id.paneApps),
            HomeTab.HDMI to findViewById(R.id.paneHdmi),
            HomeTab.SETTINGS to findViewById(R.id.paneSettings)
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
        setTabs = mapOf(
            SettingsTab.GENERAL to findViewById(R.id.setTabGeneral),
            SettingsTab.WIFI to findViewById(R.id.setTabWifi),
            SettingsTab.BLUETOOTH to findViewById(R.id.setTabBluetooth),
            SettingsTab.UPDATES to findViewById(R.id.setTabUpdates)
        )
        setPanes = mapOf(
            SettingsTab.GENERAL to findViewById(R.id.setPaneGeneral),
            SettingsTab.WIFI to findViewById(R.id.setPaneWifi),
            SettingsTab.BLUETOOTH to findViewById(R.id.setPaneBluetooth),
            SettingsTab.UPDATES to findViewById(R.id.setPaneUpdates)
        )

        setupRecyclerViews()
        wireNavTabs()
        wireSettingsAndTvActions()
        wireLockAndPinOverlays()
        wireLockEditor()

        engine.loadActiveWallpaper(forceReload = true)
        engine.lockScreen.lockNow()
        selectTab(HomeTab.HOME)
        selectEditorTab(EditorTab.IMAGE)
        selectSettingsTab(SettingsTab.GENERAL)
        updateThresholdLabel(engine.wallpapers.getDepthThreshold())

        uiScope.launch { engine.launcher.state.collectLatest { renderLauncher(it) } }
        uiScope.launch { engine.lockScreen.state.collectLatest { renderLockState(it) } }
        uiScope.launch { engine.clockStyle.collectLatest { renderClockStyle(it) } }
        uiScope.launch { engine.sceneBackdrop.state.collectLatest { renderScene(it) } }
        uiScope.launch { engine.sleepTimer.state.collectLatest { renderSleepState(it) } }
        uiScope.launch { engine.nightDimAlpha.collectLatest { renderDimOverlay(it) } }
        uiScope.launch { engine.depthPreviewEnabled.collectLatest { renderDepthPreviewToggle(it) } }
        uiScope.launch { engine.wallpapersVersion.collectLatest { refreshWallpaperList() } }
        uiScope.launch { engine.networkBt.wifiSummary.collectLatest { txtWifiSummary.text = it } }
        uiScope.launch { engine.networkBt.wifiNetworks.collectLatest { renderWifiList(it) } }
        uiScope.launch { engine.networkBt.btStatus.collectLatest { txtBtSummary.text = it } }
        uiScope.launch { engine.networkBt.btDevices.collectLatest { renderBtList(it) } }
        uiScope.launch { engine.updater.rollbacks.collectLatest { renderRollbacks(it) } }
    }

    override fun onStart() {
        super.onStart()
        engine.startListening()
    }

    override fun onResume() {
        super.onResume()
        engine.launcher.refresh()
        engine.resetIdleTimer()
        if (engine.lockScreen.state.value.stage == LockStage.CLOCK) {
            animatedLockWallpaper.setActive(true)
        }
    }

    override fun onPause() {
        engine.pauseIdleTimer()
        animatedLockWallpaper.setActive(false)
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
        engine.notifyUserInteraction()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (wallpaperOverlay.visibility == View.VISIBLE) {
            if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_BACK) {
                hideLockEditor()
                return true
            }
            return super.dispatchKeyEvent(event)
        }

        val lockState = engine.lockScreen.state.value
        if (lockState.stage == LockStage.CLOCK) {
            val focusedOnLockButton = currentFocus?.id == R.id.btnLockPickImage ||
                currentFocus?.id == R.id.btnLockDepthPreview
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
                        if (focusedOnLockButton) return super.dispatchKeyEvent(event)
                        val delta = if (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) -0.35f else 0.35f
                        parallaxX = (parallaxX + delta).coerceIn(-1f, 1f)
                        depthLockView.setParallaxInput(parallaxX, parallaxY)
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (!focusedOnLockButton) {
                            findViewById<View>(R.id.btnLockPickImage).requestFocus()
                            return true
                        }
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        if (focusedOnLockButton) {
                            lockClockOverlay.requestFocus()
                            return true
                        }
                        engine.lockScreen.showPinPad()
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_SPACE -> {
                        if (focusedOnLockButton) return super.dispatchKeyEvent(event)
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
                val digit = keyCodeToDigit(event.keyCode)
                if (digit != null) {
                    engine.lockScreen.onDigit(digit)
                    return true
                }
                when (event.keyCode) {
                    KeyEvent.KEYCODE_DEL -> {
                        engine.lockScreen.onBackspace()
                        return true
                    }
                    KeyEvent.KEYCODE_BACK -> {
                        engine.lockScreen.returnToClock()
                        return true
                    }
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
                selectTab(HomeTab.HOME)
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
        }
    }

    private fun setupRecyclerViews() {
        showsAdapter = ShowRailAdapter(
            items = ShowCatalog.items,
            bindCard = { item, cardView, titleView, metaView ->
                cardView.tag = item.id
                cardView.accentColor = item.accent
                val cachedPoster = engine.seriesArtwork.getCachedPoster(item.query)
                val basePoster = cachedPoster ?: posterBitmaps.getOrPut(item.id) {
                    ShowCatalog.createPlaceholderBitmap(item)
                }
                cardView.setPoster(basePoster, popOutAnalyses[item.id])

                val cachedInfo = engine.seriesArtwork.getCachedInfo(item.query)
                if (cachedInfo != null) {
                    titleView.text = cachedInfo.showName
                    metaView.text = listOfNotNull(cachedInfo.year, cachedInfo.genres.takeIf { it.isNotBlank() }).joinToString(" · ")
                }

                // Fetch live poster + wide backdrop on-demand from TVMaze (ZERO pre-downloads).
                uiScope.launch {
                    val info = engine.seriesArtwork.fetchInfo(item.query) ?: return@launch
                    if (isDestroyed || cardView.tag != item.id) return@launch
                    titleView.text = info.showName
                    val metaText = listOfNotNull(info.year, info.genres.takeIf { it.isNotBlank() }).joinToString(" · ")
                    if (metaText.isNotBlank()) metaView.text = metaText

                    val posterUrl = info.posterUrl
                    if (posterUrl != null) {
                        val realPoster = engine.seriesArtwork.fetchPoster(item.query, posterUrl)
                        if (realPoster != null && !isDestroyed && cardView.tag == item.id) {
                            cardView.setPoster(realPoster, popOutAnalyses[item.id])
                            if (!popOutAnalyses.containsKey(item.id)) {
                                // Run person-aware multi-subject analysis cleanly off main thread.
                                engine.scheduler.enqueue(
                                    key = "person_popout:${item.id}",
                                    priority = if (item.rank <= 3) ProcessingPriority.VISIBLE else ProcessingPriority.PREFETCH
                                ) {
                                    val depth = engine.depthCache.get("v3:${item.id}") ?: engine.depthEstimator.estimate(realPoster).also {
                                        engine.depthCache.put("v3:${item.id}", it)
                                    }
                                    val analysis = PersonPopOutDetector.analyze(realPoster, depth, threshold = 0.44f)
                                    withContext(Dispatchers.Main) {
                                        popOutAnalyses[item.id] = analysis
                                        if (!isDestroyed && cardView.tag == item.id) {
                                            cardView.setPoster(realPoster, analysis)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (item.rank == 1 && activeBackdropQuery == null) {
                        loadSeriesBackdrop(item)
                    }
                }
            },
            onFocused = { item -> loadSeriesBackdrop(item) },
            onClick = { item -> launchShow(item) }
        )

        val rvShows = findViewById<RecyclerView>(R.id.rvShows)
        rvShows.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvShows.adapter = showsAdapter

        appsAdapter = AppGridAdapter(
            iconProvider = { pkg -> engine.launcher.getAppIcon(pkg) },
            onClick = { entry ->
                if (!engine.launcher.launchApp(entry.packageName)) {
                    showToast("Unable to launch ${entry.label}")
                }
            },
            onLongClick = { entry ->
                val pinned = engine.launcher.togglePin(entry.packageName)
                showToast(if (pinned) "Pinned ${entry.label}" else "Unpinned ${entry.label}")
            }
        )

        val rvApps = findViewById<RecyclerView>(R.id.rvApps)
        rvApps.layoutManager = GridLayoutManager(this, GRID_COLUMNS)
        rvApps.adapter = appsAdapter

        tvAppsAdapter = AppGridAdapter(
            iconProvider = { pkg -> engine.launcher.getAppIcon(pkg) },
            onClick = { entry ->
                if (!engine.launcher.launchApp(entry.packageName)) {
                    showToast("Unable to launch ${entry.label}")
                }
            },
            onLongClick = { entry ->
                val pinned = engine.launcher.togglePin(entry.packageName)
                showToast(if (pinned) "Pinned ${entry.label}" else "Unpinned ${entry.label}")
            }
        )

        val rvTvApps = findViewById<RecyclerView>(R.id.rvTvApps)
        rvTvApps.layoutManager = GridLayoutManager(this, GRID_COLUMNS)
        rvTvApps.adapter = tvAppsAdapter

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

        val rvWallpapers = findViewById<RecyclerView>(R.id.rvWallpapers)
        rvWallpapers.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvWallpapers.adapter = wallpaperAdapter
    }

    private fun wireNavTabs() {
        for ((tab, view) in navTabs) {
            view.setOnClickListener {
                FluidViewPhysics.kickEnergy(view, 0.7f)
                selectTab(tab)
            }
            view.setOnFocusChangeListener { v, focused ->
                FluidViewPhysics.springScale(v, if (focused) 1.06f else 1.0f)
            }
        }
        for ((tab, view) in setTabs) {
            view.setOnClickListener {
                FluidViewPhysics.kickEnergy(view, 0.7f)
                selectSettingsTab(tab)
            }
        }
    }

    private fun selectTab(selected: HomeTab) {
        currentTab = selected
        for ((tab, view) in navTabs) {
            val active = tab == selected
            view.setBackgroundResource(if (active) R.drawable.nav_tab_active_bg else R.drawable.nav_tab_idle_bg)
            view.setTextColor(if (active) Color.rgb(14, 16, 20) else Color.rgb(226, 232, 240))
            val pane = panes[tab]
            if (active && pane != null && pane.visibility != View.VISIBLE) {
                pane.alpha = 0f
                pane.translationY = 14f
                pane.visibility = View.VISIBLE
                pane.animate().alpha(1f).translationY(0f).setDuration(220).start()
            } else if (!active) {
                pane?.visibility = View.GONE
            }
        }
    }

    private fun selectSettingsTab(selected: SettingsTab) {
        for ((tab, view) in setTabs) {
            val active = tab == selected
            view.setBackgroundResource(if (active) R.drawable.nav_tab_active_bg else R.drawable.nav_tab_idle_bg)
            view.setTextColor(if (active) Color.rgb(14, 16, 20) else Color.rgb(226, 232, 240))
            setPanes[tab]?.visibility = if (active) View.VISIBLE else View.GONE
        }
        if (selected == SettingsTab.WIFI) {
            requestNetworkBtPermissionsIfNeeded()
            engine.networkBt.refreshWifiResults()
        } else if (selected == SettingsTab.BLUETOOTH) {
            requestNetworkBtPermissionsIfNeeded()
            engine.networkBt.refreshBluetooth()
        }
    }

    private fun selectEditorTab(selected: EditorTab) {
        for ((tab, view) in edTabs) {
            val active = tab == selected
            view.setBackgroundResource(if (active) R.drawable.nav_tab_active_bg else R.drawable.nav_tab_idle_bg)
            view.setTextColor(if (active) Color.rgb(14, 16, 20) else Color.rgb(226, 232, 240))
            edPanes[tab]?.visibility = if (active) View.VISIBLE else View.GONE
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

    private fun wireSettingsAndTvActions() {
        findViewById<View>(R.id.btnTvMirror).setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            if (!engine.launcher.launchMirroring()) {
                showToast("No AirPlay/Mirroring app detected (configure after projector audit)")
            }
        }
        findViewById<View>(R.id.btnTvHdmi).setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            selectTab(HomeTab.HDMI)
        }

        // General tab (100% in-app)
        findViewById<View>(R.id.btnLock).setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            engine.loadActiveWallpaper(forceReload = false)
            engine.lockScreen.lockNow()
        }
        findViewById<View>(R.id.btnChooseWallpaper).setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            engine.lockScreen.lockNow()
            showLockEditor()
        }
        btnTogglePin.setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            val enabled = engine.lockScreen.toggleNumericPinDefault()
            showToast(if (enabled) "PIN Lock enabled (1111)" else "PIN Lock disabled")
        }
        btnDimmer.setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            val alpha = engine.cycleNightDim()
            val pct = (alpha * 100f).roundToInt()
            showToast(if (pct == 0) "Night Dim: Off" else "Night Dim: $pct%")
        }
        btnSleep.setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            val next = engine.sleepTimer.cyclePreset()
            showToast(if (next == 0) "Sleep Timer: Off" else "Sleep Timer: ${next}m")
        }
        findViewById<View>(R.id.btnVolDown).setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            engine.launcher.systemController.adjustVolume(AudioManager.ADJUST_LOWER)
            engine.launcher.refreshStatusOnly()
        }
        findViewById<View>(R.id.btnVolUp).setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            engine.launcher.systemController.adjustVolume(AudioManager.ADJUST_RAISE)
            engine.launcher.refreshStatusOnly()
        }
        findViewById<View>(R.id.btnVolMute).setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            engine.launcher.systemController.toggleMute()
            engine.launcher.refreshStatusOnly()
        }
        findViewById<View>(R.id.btnDisplay).setOnClickListener {
            openSettingsOrToast(SettingsTarget.DISPLAY_KEYSTONE, "Hardware keystone settings")
        }

        // In-app Wi-Fi tab
        findViewById<View>(R.id.btnScanWifi).setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            requestNetworkBtPermissionsIfNeeded()
            showToast(engine.networkBt.scanWifi())
        }
        findViewById<View>(R.id.btnConnectWifi).setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            val ssid = selectedWifiSsid ?: return@setOnClickListener
            val pwd = etWifiPassword.text?.toString().orEmpty()
            showToast(engine.networkBt.connectWifi(ssid, pwd))
            wifiConnectBar.visibility = View.GONE
            etWifiPassword.setText("")
        }

        // In-app Bluetooth tab
        findViewById<View>(R.id.btnToggleBt).setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            showToast(engine.networkBt.toggleBluetooth())
        }
        findViewById<View>(R.id.btnScanBt).setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            requestNetworkBtPermissionsIfNeeded()
            showToast(engine.networkBt.startBtScan())
        }

        // In-app Updates & 2-version rollback tab
        findViewById<View>(R.id.btnUpdate).setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            runUpdateCheck()
        }
        findViewById<View>(R.id.btnSettings).setOnClickListener {
            openSettingsOrToast(SettingsTarget.SYSTEM, "System Settings")
        }
    }

    private fun wireLockAndPinOverlays() {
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

        findViewById<View>(R.id.btnLockPickImage).setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            showLockEditor()
        }
        btnLockDepthPreview.setOnClickListener {
            FluidViewPhysics.kickEnergy(it)
            engine.toggleDepthPreview()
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
                engine.lockScreen.onDigit(digit)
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

        findViewById<View>(R.id.btnBrowseGallery).setOnClickListener { openSystemImagePicker() }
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
        findViewById<View>(R.id.btnDepthMinus).setOnClickListener { updateThresholdLabel(engine.adjustDepthThreshold(-0.05f)) }
        findViewById<View>(R.id.btnDepthPlus).setOnClickListener { updateThresholdLabel(engine.adjustDepthThreshold(+0.05f)) }
        btnModalDepthPreview.setOnClickListener { engine.toggleDepthPreview() }
        btnToggleParallax.setOnClickListener {
            val next = !engine.lockScreen.getConfig().parallaxEnabled
            engine.lockScreen.setParallaxEnabled(next)
            btnToggleParallax.text = if (next) "Parallax: On" else "Parallax: Off"
        }

        btnClockAnchor.setOnClickListener {
            engine.updateClockStyle { s ->
                val anchors = ClockAnchor.entries
                s.copy(anchor = anchors[(anchors.indexOf(s.anchor) + 1) % anchors.size], offsetXNorm = 0f, offsetYNorm = 0f)
            }
        }
        findViewById<View>(R.id.btnMoveLeft).setOnClickListener {
            engine.updateClockStyle { s -> s.copy(offsetXNorm = (s.offsetXNorm - 0.04f).coerceIn(-0.4f, 0.4f)) }
        }
        findViewById<View>(R.id.btnMoveRight).setOnClickListener {
            engine.updateClockStyle { s -> s.copy(offsetXNorm = (s.offsetXNorm + 0.04f).coerceIn(-0.4f, 0.4f)) }
        }
        findViewById<View>(R.id.btnMoveUp).setOnClickListener {
            engine.updateClockStyle { s -> s.copy(offsetYNorm = (s.offsetYNorm - 0.04f).coerceIn(-0.3f, 0.45f)) }
        }
        findViewById<View>(R.id.btnMoveDown).setOnClickListener {
            engine.updateClockStyle { s -> s.copy(offsetYNorm = (s.offsetYNorm + 0.04f).coerceIn(-0.3f, 0.45f)) }
        }
        findViewById<View>(R.id.btnResetPosition).setOnClickListener {
            engine.updateClockStyle { s -> s.copy(anchor = ClockAnchor.TOP_CENTER, offsetXNorm = 0f, offsetYNorm = 0f, scale = 1.0f) }
        }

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

    private fun renderWifiList(items: List<WifiNetworkItem>) {
        wifiListContainer.removeAllViews()
        if (items.isEmpty()) {
            wifiListContainer.addView(createActionRow("No scan results yet — tap Scan Networks") {
                requestNetworkBtPermissionsIfNeeded()
                showToast(engine.networkBt.scanWifi())
            })
            return
        }
        for (item in items) {
            val lockTag = if (item.secured) "🔒 " else ""
            val activeTag = if (item.connected) "  ·  Connected" else ""
            wifiListContainer.addView(createActionRow("$lockTag${item.ssid}  (${item.levelPercent}%)$activeTag") {
                if (item.secured && !item.connected) {
                    selectedWifiSsid = item.ssid
                    txtSelectedSsid.text = item.ssid
                    wifiConnectBar.visibility = View.VISIBLE
                    etWifiPassword.requestFocus()
                } else {
                    showToast(engine.networkBt.connectWifi(item.ssid, ""))
                }
            })
        }
    }

    private fun renderBtList(items: List<BtDeviceItem>) {
        btListContainer.removeAllViews()
        if (items.isEmpty()) {
            btListContainer.addView(createActionRow("No Bluetooth devices found — tap Scan Devices") {
                requestNetworkBtPermissionsIfNeeded()
                showToast(engine.networkBt.startBtScan())
            })
            return
        }
        for (item in items) {
            btListContainer.addView(createActionRow("${item.name}  ·  ${item.typeLabel}  (${item.address})") {
                showToast(engine.networkBt.pairDevice(item.address))
            })
        }
    }

    private fun renderRollbacks(releases: List<ReleaseInfo>) {
        rollbackListContainer.removeAllViews()
        if (releases.isEmpty()) {
            rollbackListContainer.addView(createActionRow("No previous versions found yet — check for updates first") {
                runUpdateCheck()
            })
            return
        }
        for (rel in releases) {
            val sizeMb = String.format(Locale.ROOT, "%.2f MB", rel.apkSizeBytes / (1024f * 1024f))
            rollbackListContainer.addView(createActionRow("Rollback to ${rel.tagName}  ·  ${rel.title}  ($sizeMb)") {
                installRelease(rel, isRollback = true)
            })
        }
    }

    private fun showLockEditor() {
        refreshWallpaperList()
        wallpaperOverlay.alpha = 0f
        wallpaperOverlay.translationY = 42f
        wallpaperOverlay.visibility = View.VISIBLE
        wallpaperOverlay.animate().alpha(1f).translationY(0f).setDuration(240).start()
        edTabs[EditorTab.IMAGE]?.requestFocus()
    }

    private fun hideLockEditor() {
        wallpaperOverlay.animate().alpha(0f).translationY(36f).setDuration(180).withEndAction {
            wallpaperOverlay.visibility = View.GONE
            if (engine.lockScreen.state.value.stage == LockStage.CLOCK) {
                lockClockOverlay.requestFocus()
            }
        }.start()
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
        activeBackdropQuery = item.query
        uiScope.launch {
            val info = engine.seriesArtwork.fetchInfo(item.query) ?: return@launch
            if (isDestroyed || activeBackdropQuery != item.query) return@launch

            val parts = listOfNotNull(
                info.showName,
                info.year,
                info.genres.takeIf { it.isNotBlank() },
                info.rating?.let { "★ $it" }
            )
            txtHeroSeriesInfo.text = parts.joinToString("  ·  ")

            val bgUrl = info.backdropUrl ?: info.posterUrl ?: return@launch
            val backdrop = engine.seriesArtwork.fetchBackdrop(item.query, bgUrl) ?: return@launch
            if (isDestroyed || activeBackdropQuery != item.query) return@launch

            imgHomeBackdrop.animate().cancel()
            imgHomeBackdrop.alpha = 0.16f
            imgHomeBackdrop.setImageBitmap(backdrop)
            imgHomeBackdrop.animate().alpha(0.62f).setDuration(380).start()
        }
    }

    private fun updateThresholdLabel(threshold: Float) {
        val pct = (threshold * 100f).roundToInt()
        txtDepthThreshold.text = "Depth Cut: $pct%"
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

    private fun launchShow(item: ShowCardItem) {
        val matchingApp = engine.launcher.state.value.apps.firstOrNull { app ->
            val pkg = app.packageName.lowercase()
            item.targetAppHints.any { hint -> pkg.contains(hint) }
        }
        if (matchingApp != null && engine.launcher.launchApp(matchingApp.packageName)) {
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
                    txtUpdateSummary.text = "Up to date · PIC v${result.currentVersion}"
                    showToast("Up to date (v${result.currentVersion})")
                }
                is UpdateState.Available -> installRelease(result.release, isRollback = false)
                is UpdateState.Error -> {
                    txtUpdateSummary.text = result.message
                    showToast(result.message)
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

    private fun renderLauncher(state: LauncherState) {
        val status = state.status
        txtClock.text = status.timeText
        adaptiveClockView.timeText = status.timeText
        adaptiveClockView.dateText = dateFormat.format(Date())

        val wifiLabel = when {
            status.wifiConnected && !status.wifiName.isNullOrBlank() -> "Wi-Fi: ${status.wifiName}"
            status.wifiConnected -> "Wi-Fi: On"
            else -> "Wi-Fi: Off"
        }
        val btLabel = if (status.bluetoothEnabled) "BT: On" else "BT: Off"
        val sleepState = engine.sleepTimer.state.value
        val sleepPart = if (sleepState.isActive) "  ·  Sleep: ${sleepState.formattedRemaining}" else ""
        txtStatus.text = "$wifiLabel  ·  $btLabel  ·  Vol: ${status.volumePercent}%$sleepPart"

        val (usedMb, totalMb) = engine.launcher.systemController.readMemorySummary()
        txtSystemDiag.text = "PIC v${BuildConfig.VERSION_NAME} (Big.Release.Fix)  ·  RAM: ${usedMb}/${totalMb} MB  ·  Apps: ${state.apps.size}"

        txtAppsHeader.text = "installed apps (${state.apps.size}) · long-press to pin"
        appsAdapter.submitList(state.apps)

        val tvApps = state.apps.filter {
            it.category == AppCategory.STREAMING ||
                it.category == AppCategory.MIRRORING ||
                it.category == AppCategory.MEDIA
        }
        tvAppsAdapter.submitList(if (tvApps.isNotEmpty()) tvApps else state.apps.take(10))

        rebuildHdmiPane(state)
    }

    private fun rebuildHdmiPane(state: LauncherState) {
        hdmiContainer.removeAllViews()
        val sources = state.hdmiSources
        if (sources.isEmpty()) {
            hdmiContainer.addView(createActionRow("No hardware HDMI input detected — tap to open AirPlay / Screen Mirror") {
                if (!engine.launcher.launchMirroring()) {
                    showToast("No AirPlay/Mirroring app detected yet")
                }
            })
        } else {
            for (source in sources) {
                val badge = if (source.isConnected) "Connected" else "Ready"
                hdmiContainer.addView(createActionRow("${source.label}  ·  $badge") {
                    if (!engine.launcher.launchHdmi(source)) {
                        showToast("Could not open ${source.label}")
                    }
                })
            }
        }
        hdmiContainer.addView(createActionRow("Wireless Cast · AirPlay / Screen Mirror") {
            if (!engine.launcher.launchMirroring()) {
                showToast("No AirPlay/Mirroring app detected yet")
            }
        })
    }

    private fun createActionRow(text: String, onClick: () -> Unit): TextView {
        val density = resources.displayMetrics.density
        return TextView(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 14f
            setBackgroundResource(R.drawable.tv_focus_bg)
            isFocusable = true
            isClickable = true
            setPadding((20 * density).toInt(), (14 * density).toInt(), (20 * density).toInt(), (14 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (8 * density).toInt()
            }
            setOnClickListener { v ->
                FluidViewPhysics.kickEnergy(v, 0.6f)
                onClick()
            }
        }
    }

    private fun renderClockStyle(style: LockClockStyle) {
        adaptiveClockView.clockStyle = style
        btnClockDepthMode.text = "Mode: ${style.depthMode.label}"
        btnClockAnchor.text = "Anchor: ${style.anchor.label}"
        btnClockLayout.text = "Layout: ${style.layout.label}"
        btnClockFont.text = "Font: ${style.font.label}"
        btnClockColor.text = "Color: ${style.colorPreset.label}"
        btnToggleDate.text = if (style.showDate) "Date: On" else "Date: Off"

        val lockEnabled = engine.lockScreen.getConfig().depthEffectEnabled
        depthLockView.depthEffectEnabled = lockEnabled && style.depthMode == ClockDepthMode.BEHIND
    }

    private fun renderScene(scene: SceneBackdropState) {
        val activeOpt = engine.wallpapers.getActiveOption()
        val isAnimated = activeOpt.mediaType != WallpaperMediaType.STATIC_IMAGE
        animatedLockWallpaper.setWallpaper(if (isAnimated) activeOpt else null)
        animatedLockWallpaper.setActive(isAnimated && engine.lockScreen.state.value.stage == LockStage.CLOCK)

        depthLockView.setLayers(if (isAnimated) null else scene.wallpaper, scene.foregroundCutout)
        adaptiveClockView.depthMap = scene.depthMap
        adaptiveClockView.depthThreshold = scene.depthThreshold
        adaptiveClockView.adaptiveAccentColor = scene.adaptiveAccentColor
        updateThresholdLabel(scene.depthThreshold)

        val m = scene.metrics
        val modeTag = if (isAnimated) "LIVE ANIM" else "LIVE"
        txtLockPerf.text = if (m.depthMs > 0L || m.matteMs > 0L) {
            "$modeTag · Depth ${m.depthMs}ms · Matte ${m.matteMs}ms · Glass ${m.glassMs}ms"
        } else {
            "$modeTag · Computing…"
        }

        val baked = scene.glassBackdrop?.bitmap
        if (baked != null && !baked.isRecycled) {
            imgPinBackdrop.setImageBitmap(baked)
        } else if (scene.wallpaper != null && !scene.wallpaper.isRecycled) {
            imgPinBackdrop.setImageBitmap(scene.wallpaper)
        }

        val map = scene.depthMap
        if (map != null) {
            depthPreviewBitmap?.takeIf { !it.isRecycled }?.recycle()
            depthPreviewBitmap = DepthLayerCompositor.createDepthPreviewBitmap(map)
            if (engine.depthPreviewEnabled.value) {
                imgDepthPreview.setImageBitmap(depthPreviewBitmap)
            }
        }
    }

    private fun renderDepthPreviewToggle(enabled: Boolean) {
        btnLockDepthPreview.text = if (enabled) "Depth Map: On" else "Depth Map"
        btnModalDepthPreview.text = if (enabled) "Depth Map: On" else "Depth Map: Off"
        if (enabled && depthPreviewBitmap != null && !depthPreviewBitmap!!.isRecycled) {
            imgDepthPreview.setImageBitmap(depthPreviewBitmap)
            imgDepthPreview.visibility = View.VISIBLE
        } else {
            imgDepthPreview.visibility = View.GONE
        }
    }

    private fun renderSleepState(sleepState: SleepTimerState) {
        btnSleep.text = if (sleepState.isActive) {
            "Sleep ${sleepState.formattedRemaining}"
        } else {
            getString(R.string.action_sleep)
        }
    }

    private fun renderDimOverlay(alpha: Float) {
        val pct = (alpha * 100f).roundToInt()
        btnDimmer.text = if (pct == 0) getString(R.string.action_dimmer) else "Dim $pct%"
        dimOverlay.alpha = alpha
        dimOverlay.visibility = if (alpha > 0.01f) View.VISIBLE else View.GONE
    }

    private fun renderLockState(lockState: LockScreenState) {
        val style = engine.clockStyle.value
        depthLockView.depthEffectEnabled = lockState.config.depthEffectEnabled && style.depthMode == ClockDepthMode.BEHIND
        depthLockView.parallaxEnabled = lockState.config.parallaxEnabled
        btnToggleParallax.text = if (lockState.config.parallaxEnabled) "Parallax: On" else "Parallax: Off"
        btnTogglePin.text = if (lockState.config.hasPin) "PIN Lock: On (1111)" else "PIN Lock: Off"

        when (lockState.stage) {
            LockStage.CLOCK -> {
                engine.loadActiveWallpaper(forceReload = false)
                lockClockOverlay.visibility = View.VISIBLE
                lockPinOverlay.visibility = View.GONE
                val activeOpt = engine.wallpapers.getActiveOption()
                animatedLockWallpaper.setActive(activeOpt.mediaType != WallpaperMediaType.STATIC_IMAGE)
                if (wallpaperOverlay.visibility != View.VISIBLE) {
                    lockClockOverlay.requestFocus()
                }
            }
            LockStage.PIN_PAD -> {
                animatedLockWallpaper.setActive(false)
                lockClockOverlay.visibility = View.GONE
                lockPinOverlay.visibility = View.VISIBLE
                val total = lockState.requiredKeys.coerceAtLeast(4)
                val entered = lockState.enteredPin
                txtPinValue.text = buildString {
                    for (i in 0 until total) {
                        append(if (i < entered.length) entered[i] else '•')
                    }
                }
                txtPinHint.text = lockState.errorMessage ?: "Enter PIN (default 1111)"
                txtPinHint.setTextColor(
                    if (lockState.errorMessage != null) Color.rgb(252, 165, 165) else Color.rgb(203, 213, 225)
                )
                if (entered.isEmpty()) {
                    findViewById<View>(R.id.key1).requestFocus()
                }
            }
            LockStage.UNLOCKED -> {
                animatedLockWallpaper.setActive(false)
                lockClockOverlay.visibility = View.GONE
                lockPinOverlay.visibility = View.GONE
                parallaxX = 0f
                parallaxY = 0f
                depthLockView.setParallaxInput(0f, 0f)
                navTabs[currentTab]?.requestFocus()
            }
        }
    }

    private fun openSettingsOrToast(target: SettingsTarget, label: String) {
        if (!engine.launcher.openSettings(target)) {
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
        uiScope.cancel()
        animatedLockWallpaper.releaseAll()
        engine.shutdown()
        depthPreviewBitmap?.takeIf { !it.isRecycled }?.recycle()
        posterBitmaps.values.forEach { if (!it.isRecycled) it.recycle() }
        posterBitmaps.clear()
        popOutAnalyses.values.forEach { a ->
            a.personCutouts.forEach { if (!it.isRecycled) it.recycle() }
            a.darkenedBase?.takeIf { !it.isRecycled }?.recycle()
        }
        popOutAnalyses.clear()
        wallpaperThumbs.values.forEach { if (!it.isRecycled) it.recycle() }
        wallpaperThumbs.clear()
        super.onDestroy()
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
            private val imgThumb: ImageView = itemView.findViewById(R.id.imgThumb)
            private val txtLabel: TextView = itemView.findViewById(R.id.txtWallpaperLabel)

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
        private val items: List<ShowCardItem>,
        private val bindCard: (ShowCardItem, PopOutPosterCardView, TextView, TextView) -> Unit,
        private val onFocused: (ShowCardItem) -> Unit,
        private val onClick: (ShowCardItem) -> Unit
    ) : RecyclerView.Adapter<ShowRailAdapter.ShowViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ShowViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_show_card, parent, false)
            return ShowViewHolder(view)
        }

        override fun onBindViewHolder(holder: ShowViewHolder, position: Int) {
            holder.bind(items[position], bindCard, onFocused, onClick)
        }

        override fun getItemCount(): Int = items.size

        class ShowViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val txtRank: OutlinedRankView = itemView.findViewById(R.id.txtRank)
            private val cardPoster: View = itemView.findViewById(R.id.cardPoster)
            private val popOutPosterView: PopOutPosterCardView = itemView.findViewById(R.id.popOutPosterView)
            private val txtShowTitle: TextView = itemView.findViewById(R.id.txtShowTitle)
            private val txtShowMeta: TextView = itemView.findViewById(R.id.txtShowMeta)

            fun bind(
                item: ShowCardItem,
                bindCard: (ShowCardItem, PopOutPosterCardView, TextView, TextView) -> Unit,
                onFocused: (ShowCardItem) -> Unit,
                onClick: (ShowCardItem) -> Unit
            ) {
                txtRank.rankText = item.rank.toString()
                txtShowTitle.text = item.title
                txtShowMeta.text = item.meta
                bindCard(item, popOutPosterView, txtShowTitle, txtShowMeta)

                cardPoster.setOnFocusChangeListener { v, focused ->
                    FluidViewPhysics.springScale(v, if (focused) 1.07f else 1.0f, if (focused) 0.8f else 0f)
                    FluidViewPhysics.springTilt(v, if (focused) 3.5f else 0f, if (focused) -4.5f else 0f)
                    popOutPosterView.setFocusedPop(focused)
                    if (focused) {
                        popOutPosterView.setParallaxInput(0.32f, -0.22f)
                        onFocused(item)
                    }
                }
                cardPoster.setOnGenericMotionListener { v, event ->
                    if (event.action == MotionEvent.ACTION_HOVER_MOVE && v.width > 0 && v.height > 0) {
                        val nx = ((event.x / v.width) - 0.5f) * 2f
                        val ny = ((event.y / v.height) - 0.5f) * 2f
                        FluidViewPhysics.springTilt(v, -ny * 7f, nx * 8f)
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
    }

    private class AppGridAdapter(
        private val iconProvider: (String) -> Drawable?,
        private val onClick: (AppEntry) -> Unit,
        private val onLongClick: (AppEntry) -> Unit
    ) : RecyclerView.Adapter<AppGridAdapter.AppViewHolder>() {

        private var items: List<AppEntry> = emptyList()

        fun submitList(newItems: List<AppEntry>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_app_tile, parent, false)
            return AppViewHolder(view)
        }

        override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
            holder.bind(items[position], iconProvider, onClick, onLongClick)
        }

        override fun getItemCount(): Int = items.size

        class AppViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val imgIcon: ImageView = itemView.findViewById(R.id.imgAppIcon)
            private val txtLabel: TextView = itemView.findViewById(R.id.txtAppLabel)
            private val txtCategory: TextView = itemView.findViewById(R.id.txtAppCategory)

            fun bind(
                entry: AppEntry,
                iconProvider: (String) -> Drawable?,
                onClick: (AppEntry) -> Unit,
                onLongClick: (AppEntry) -> Unit
            ) {
                txtLabel.text = if (entry.isPinned) "★ ${entry.label}" else entry.label
                txtCategory.text = if (entry.isPinned) "PINNED · ${entry.category.name}" else entry.category.name
                val icon = iconProvider(entry.packageName)
                if (icon != null) {
                    imgIcon.setImageDrawable(icon)
                    imgIcon.visibility = View.VISIBLE
                } else {
                    imgIcon.setImageDrawable(null)
                    imgIcon.visibility = View.INVISIBLE
                }
                itemView.setOnFocusChangeListener { v, focused ->
                    FluidViewPhysics.springScale(v, if (focused) 1.06f else 1.0f)
                }
                itemView.setOnClickListener { v ->
                    FluidViewPhysics.kickEnergy(v, 0.8f)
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
    }
}
