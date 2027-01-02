package com.projector.launcher.core.i18n

import com.projector.launcher.core.AppCategory
import com.projector.launcher.core.AppIconStyle
import com.projector.launcher.core.AppLanguage
import com.projector.launcher.core.AppThemeMode
import com.projector.launcher.core.BuiltinApps
import com.projector.launcher.core.InterfaceStyle
import com.projector.launcher.core.ScreensaverMode
import com.projector.launcher.core.SeriesBackdropMode

/**
 * Pure JVM localization catalog for English & French across every PIC surface.
 */
data class PicStrings(
    val language: AppLanguage,
    // Navigation & Home
    val navHome: String,
    val navApps: String,
    val navHdmi: String,
    val navSettings: String,
    val recommendedShows: String,
    val mostUsedApps: String,
    val hdmiAndInputs: String,
    val allRecommendedShows: String,
    val seeAll: String,
    val airplayMirror: String,
    val airplaySub: String,
    val lockScreen: String,
    val lockScreenSub: String,
    val longPressToPin: String,
    val connected: String,
    val ready: String,
    val open: String,
    val close: String,
    val back: String,
    val done: String,
    val clear: String,
    val on: String,
    val off: String,
    val run: String,
    val preview: String,
    val reset: String,
    val apply: String,
    val check: String,
    val scan: String,
    val toggle: String,
    val pair: String,
    val trusted: String,
    val trust: String,
    val empty: String,
    val start: String,
    val redo: String,
    val up: String,
    val next: String,
    val prev: String,
    val pause: String,
    val play: String,
    val customize: String,
    val depthMap: String,
    val depthMapOn: String,
    // Search
    val search: String,
    val searchHint: String,
    val installedApps: String,
    val showsAndSeries: String,
    val noMatchingApps: String,
    val noShowsFound: String,
    val tryAnotherKeyword: String,
    val checkConnectionOrTitle: String,
    val searchingShows: String,
    val foundShowsFmt: String,
    // Built-in apps
    val appBrowser: String,
    val appGallery: String,
    val appFiles: String,
    val appStorage: String,
    val appRemote: String,
    val appRecs: String,
    val searchNoResults: String,
    val recsWatchInBrowser: String,
    val recsSearchWeb: String,
    val recsSimilarTitles: String,
    val lockTimeoutTitle: String,
    val lockTimeoutSubFmt: String,
    val lockUnlockedReady: String,
    // Filters
    val filterAll: String,
    val filterPinned: String,
    val filterStreaming: String,
    val filterMedia: String,
    val filterMirroring: String,
    val filterHdmi: String,
    val filterUtility: String,
    val filterOther: String,
    // Settings categories
    val settingsHeader: String,
    val catDisplayLock: String,
    val catPictureColor: String,
    val catTaste: String,
    val catSecurity: String,
    val catWifi: String,
    val catBluetooth: String,
    val catAudio: String,
    val catUpdates: String,
    val catDebug: String,
    // Settings Display & Lock
    val displayTitle: String,
    val displaySubtitle: String,
    val settingLanguage: String,
    val settingLanguageSub: String,
    val settingTheme: String,
    val settingThemeSub: String,
    val settingInterfaceStyle: String,
    val settingInterfaceStyleSub: String,
    val settingIconStyle: String,
    val settingIconStyleSub: String,
    val settingConvertIcons: String,
    val settingConvertIconsSub: String,
    val settingConvertBtn: String,
    val settingEditIcons: String,
    val settingEditIconsSub: String,
    val settingSeriesEffect: String,
    val settingSeriesEffectSub: String,
    val settingPreRender: String,
    val settingWeather: String,
    val settingWeatherSub: String,
    val settingScreensaver: String,
    val settingScreensaverSub: String,
    val settingScreensaverPreview: String,
    val settingScreensaverPreviewSub: String,
    val settingDefaultLauncher: String,
    val settingDefaultLauncherSub: String,
    val settingDefaultActive: String,
    val settingDefaultSet: String,
    val settingLockNow: String,
    val settingLockNowSub: String,
    val settingLockEditor: String,
    val settingLockEditorSub: String,
    val settingLockMedia: String,
    val settingLockMediaSub: String,
    val settingLockDepth: String,
    val settingLockDepthSub: String,
    val settingNightDim: String,
    val settingNightDimSub: String,
    val settingSleepTimer: String,
    val settingSleepTimerSub: String,
    val settingKeystone: String,
    val settingKeystoneSub: String,
    // Settings Audio / Network / Updates / Debug / Security
    val audioTitle: String,
    val audioVolSubPrefix: String,
    val audioVolUp: String,
    val audioVolUpSub: String,
    val audioVolDown: String,
    val audioVolDownSub: String,
    val audioMute: String,
    val audioMuteSub: String,
    val audioMuted: String,
    val audioSounds: String,
    val audioSoundsSub: String,
    val securityTitle: String,
    val securitySub: String,
    val wifiTitle: String,
    val wifiScan: String,
    val wifiScanSub: String,
    val wifiNone: String,
    val btTitle: String,
    val btToggle: String,
    val btScan: String,
    val btNone: String,
    val updatesTitle: String,
    val updatesSub: String,
    val updatesVersion: String,
    val updatesCheck: String,
    val updatesCheckSub: String,
    val updatesSystem: String,
    val updatesSystemSub: String,
    val debugTitle: String,
    val debugSub: String,
    val debugRam: String,
    val debugCpu: String,
    val debugDynFps: String,
    val debugFastMode: String,
    val debugFastModeSub: String,
    val debugClearCache: String,
    val debugFpsCap: String,
    val debugGlassBend: String,
    val debugGlassTier: String,
    val debugGaimooPreset: String,
    val debugReset: String,
    // Lock & HUD & Screensaver
    val hudVolume: String,
    val hudMuted: String,
    val hudBrightness: String,
    val hudNightDim: String,
    val screensaverWakeHint: String,
    val switchToDots: String,
    val usePinFallback: String,
    val lockTooManyAttemptsFmt: String,
    val lockWrongPin: String,
    val lockAttemptsLeftFmt: String,
    val lockAttemptLeftOne: String,
    val lockEditorTitle: String,
    val edTabImage: String,
    val edTabDepth: String,
    val edTabPosition: String,
    val edTabStyle: String,
    // Overlays (Gallery, Files, Storage, Remote, Icon Editor)
    val galleryTitle: String,
    val galleryPhotos: String,
    val galleryVideos: String,
    val galleryScanning: String,
    val galleryEmpty: String,
    val gallerySetWallpaper: String,
    val filesTitle: String,
    val filesEmpty: String,
    val storageTitle: String,
    val storageAnalyzing: String,
    val storageClearCache: String,
    val storageLargestApps: String,
    val remoteTitle: String,
    val remoteWaiting: String,
    val remoteConnected: String,
    val remoteConnectedToast: String,
    val remotePinLabel: String,
    val remoteStarting: String,
    val remoteFailed: String,
    val remoteStoppedToast: String,
    val iconEditorTitle: String,
    val iconEditorSub: String,
    // Recommendations & Rating Dialog
    val recsHeading: String,
    val recsForYou: String,
    val recsLogWatched: String,
    val recsYourRatings: String,
    val recsConnectApps: String,
    val recsSearchHint: String,
    val recsHaveYouWatched: String,
    val recsProbablyWatched: String,
    val recsBestMatches: String,
    val recsBecauseYouLiked: String,
    val recsSimilarToWatched: String,
    val recsScrollHint: String,
    val recsMatchPct: String,
    val recsLikelySeen: String,
    val recsRateMore: String,
    val recsBasedOn: String,
    val recsLoading: String,
    val recsNothingRated: String,
    val recsSearchPrompt: String,
    val recsNotFinished: String,
    val recsDidntWatch: String,
    val recsHaventSeen: String,
    val recsRemoveRating: String,
    val recsHowWasIt: String,
    val recsSeenItPrompt: String,
    val recsWatchOn: String,
    // Browser
    val browserHint: String,
    val browserReload: String,
    val browserNoBookmarks: String
) {
    // v2.01 strings kept outside primary constructor to stay under the JVM 255-arg limit.
    private val fr: Boolean get() = language == AppLanguage.FRENCH
    val addWebsite: String get() = if (fr) "+ Site web" else "+ Website"
    val addWebsiteTitle: String get() = if (fr) "Ajouter un site en appli" else "Add Website as App"
    val websiteNameHint: String get() = if (fr) "Nom (optionnel, ex. YouTube)" else "Name (optional, e.g. YouTube)"
    val websiteUrlHint: String get() = if (fr) "URL (ex. youtube.com)" else "URL (e.g. youtube.com)"
    val websiteAddedFmt: String get() = if (fr) "%s ajouté aux Applis" else "Added %s to Apps"
    val websiteRemovedFmt: String get() = if (fr) "%s supprimé" else "Removed %s"
    val websiteInvalidUrl: String get() = if (fr) "Entrez une adresse web valide" else "Enter a valid website address"
    val browserSaveAsApp: String get() = if (fr) "+ Appli" else "+ App"
    val appOptPin: String get() = if (fr) "Épingler" else "Pin to Top"
    val appOptUnpin: String get() = if (fr) "Désépingler" else "Unpin"
    val appOptEditIcon: String get() = if (fr) "Modifier l'icône" else "Edit Icon"
    val appOptAppInfo: String get() = if (fr) "Infos de l'appli" else "App Info"
    val appOptUninstall: String get() = if (fr) "Désinstaller" else "Uninstall"
    val appOptRemoveWebsite: String get() = if (fr) "Supprimer le site" else "Remove Website App"
    val apkReceivedInstallingFmt: String get() = if (fr) "Installation de %s…" else "Installing %s…"
    val apkInstallFailed: String get() = if (fr) "Impossible de lancer l'installeur APK (autorisez les sources inconnues)" else "Could not launch APK installer (allow Unknown Sources if prompted)"
    val wifiAutoScanning: String get() = if (fr) "Scan Wi-Fi automatique…" else "Auto-scanning nearby Wi-Fi…"
    val btAutoScanning: String get() = if (fr) "Scan Bluetooth automatique…" else "Auto-scanning nearby Bluetooth…"
    val continueWatching: String get() = if (fr) "Reprendre la lecture" else "Continue Watching"
    val heroResume: String get() = if (fr) "▶ Reprendre" else "▶ Resume"
    val heroScrollDownHint: String get() = if (fr) "↓ Séries recommandées" else "↓ Recommended Shows"
    val unavailableForSubscriptions: String get() = if (fr) "Indisponible avec vos abonnements actuels" else "Unavailable for your current subscriptions"
    val playTrailer: String get() = if (fr) "▶ Bande-annonce" else "▶ Trailer"
    val closeTrailer: String get() = if (fr) "✕ Fermer la bande-annonce" else "✕ Close Trailer"
    val noTrailerAvailable: String get() = if (fr) "Aucune bande-annonce disponible" else "No trailer available"
    val recsLists: String get() = if (fr) "Listes" else "Lists"
    val watchlist: String get() = if (fr) "Ma liste" else "Watchlist"
    val addToWatchlist: String get() = if (fr) "+ Ma liste" else "+ Watchlist"
    val inWatchlist: String get() = if (fr) "✓ Dans ma liste" else "✓ In Watchlist"
    val addToPlaylist: String get() = "+ Playlist"
    val newPlaylist: String get() = if (fr) "+ Nouvelle playlist" else "+ New Playlist"
    val createPlaylistTitle: String get() = if (fr) "Créer une playlist" else "Create Playlist"
    val playlistNameHint: String get() = if (fr) "Nom (ex. Week-end)" else "Playlist name (e.g. Weekend)"
    val renamePlaylist: String get() = if (fr) "Renommer" else "Rename"
    val deletePlaylist: String get() = if (fr) "Supprimer" else "Delete"
    val watchlistEmpty: String get() = if (fr) "Aucun titre enregistré. Ouvrez un film ou une série et cliquez sur + Ma liste." else "No titles saved yet. Open any movie or series and tap + Watchlist."
    val playlistEmpty: String get() = if (fr) "Cette playlist est vide. Ouvrez un titre et cliquez sur + Playlist pour l'ajouter." else "This playlist is empty. Open any title and tap + Playlist to add it."
    val recommendedApps: String get() = if (fr) "Applis recommandées" else "Recommended Apps"
    val hdmiNoSignal: String get() = if (fr) "Aucun signal HDMI détecté — branchez un câble pour basculer automatiquement" else "No HDMI signal detected — plug in a cable to auto-switch"
    val catConnections: String get() = if (fr) "Connexions" else "Connections"
    val catDisplay: String get() = if (fr) "Affichage" else "Display"
    val catAppSettings: String get() = if (fr) "Réglages" else "App Settings"
    val catAudioClean: String get() = "Audio"
    val connectionsSub: String get() = if (fr) "Wi-Fi, Bluetooth et télécommande" else "Wi-Fi, Bluetooth & Phone Remote"
    val displayCleanSub: String get() = if (fr) "Thème, écran de verrouillage, veille et calibration couleur" else "Theme, lock screen, screensaver & color calibration"
    val appSettingsSub: String get() = if (fr) "Sécurité, langue, icônes, goûts et mises à jour" else "Unlock security, language, app icons, taste & updates"
    val settingAppIcons: String get() = if (fr) "Icônes" else "App Icons"
    val settingAppIconsSub: String get() = if (fr) "Style, conversion N&B pur et icônes personnalisées" else "Style, pure B&W conversion & custom per-app icons"
    val filterRecommended: String get() = if (fr) "Recommandées" else "Recommended"
    val scanToConnectPhone: String get() = if (fr) "Scannez pour connecter votre téléphone" else "Scan to connect your phone"
    val recsFilters: String get() = if (fr) "Filtres" else "Filters"
    val quickOpen: String get() = if (fr) "Accès rapide" else "Quick Open"
    val openAppFmt: String get() = if (fr) "▶ Ouvrir %s" else "▶ Open %s"
    val recommendedRightNow: String get() = if (fr) "Recommandée pour vous en ce moment" else "Recommended for you right now"
    val hdmiNoSignalShort: String get() = if (fr) "Aucun signal" else "No signal"
    val hdmiWirelessCastShort: String get() = if (fr) "Diffusion sans fil" else "Wireless cast"
}

object AppStrings {

    val english = PicStrings(
        language = AppLanguage.ENGLISH,
        navHome = "Home",
        navApps = "Apps",
        navHdmi = "HDMI",
        navSettings = "Settings",
        recommendedShows = "Recommended Shows",
        mostUsedApps = "Most Used Apps",
        hdmiAndInputs = "HDMI & Inputs",
        allRecommendedShows = "All Recommended Shows",
        seeAll = "See All",
        airplayMirror = "AirPlay / Mirror",
        airplaySub = "Wireless phone screen cast",
        lockScreen = "Lock Screen",
        lockScreenSub = "Depth clock & media controls",
        longPressToPin = "long-press for options",
        connected = "Connected",
        ready = "Ready",
        open = "Open",
        close = "Close",
        back = "Back",
        done = "Done",
        clear = "Clear",
        on = "On",
        off = "Off",
        run = "Run",
        preview = "Preview",
        reset = "Reset",
        apply = "Apply",
        check = "Check",
        scan = "Scan",
        toggle = "Toggle",
        pair = "Pair",
        trusted = "Trusted",
        trust = "Trust",
        empty = "Empty",
        start = "Start",
        redo = "Redo",
        up = "↑ Up",
        next = "Next",
        prev = "Prev",
        pause = "Pause",
        play = "Play",
        customize = "Customize",
        depthMap = "Depth Map",
        depthMapOn = "Depth Map: On",
        search = "Search",
        searchHint = "Search apps or TV shows…",
        installedApps = "Installed Apps",
        showsAndSeries = "Shows & Series",
        noMatchingApps = "No matching apps",
        noShowsFound = "No shows found",
        tryAnotherKeyword = "Try a different keyword",
        checkConnectionOrTitle = "Check connection or try another title",
        searchingShows = "Searching TVMaze…",
        foundShowsFmt = "Found %d shows",
        appBrowser = "Browser",
        appGallery = "Gallery",
        appFiles = "File Explorer",
        appStorage = "Storage",
        appRemote = "Phone Remote",
        appRecs = "Recommendations",
        searchNoResults = "No results",
        recsWatchInBrowser = "Watch on %s (Web)",
        recsSearchWeb = "Search in Browser",
        recsSimilarTitles = "Similar titles",
        lockTimeoutTitle = "Too many attempts",
        lockTimeoutSubFmt = "Try again in %s",
        lockUnlockedReady = "Unlocked — try again",
        filterAll = "All",
        filterPinned = "Pinned",
        filterStreaming = "Streaming",
        filterMedia = "Media",
        filterMirroring = "Mirroring",
        filterHdmi = "HDMI",
        filterUtility = "Utility",
        filterOther = "Other",
        settingsHeader = "SETTINGS",
        catDisplayLock = "Display & Lock",
        catPictureColor = "Color",
        catTaste = "Watching",
        catSecurity = "Security & Proximity",
        catWifi = "Wi-Fi",
        catBluetooth = "Bluetooth",
        catAudio = "Audio",
        catUpdates = "Updates",
        catDebug = "Debug & Limits",
        displayTitle = "Display & Lock",
        displaySubtitle = "Language, theme, lock screen, weather, screensaver & keystone",
        settingLanguage = "Language",
        settingLanguageSub = "Switch interface language between English and Français",
        settingTheme = "Theme",
        settingThemeSub = "Switch PIC and all built-in apps between Dark and Light mode",
        settingInterfaceStyle = "Style",
        settingInterfaceStyleSub = "Liquid Glass refraction vs clean flat Matte style (same as Recommendations)",
        settingIconStyle = "App Icon Style",
        settingIconStyleSub = "Original banners/icons or one-time Pure Black & White (no grey)",
        settingConvertIcons = "Convert All Icons to Pure B&W",
        settingConvertIconsSub = "Converts every installed app once to strict black & white and saves it",
        settingConvertBtn = "Convert",
        settingEditIcons = "Edit Individual App Icons",
        settingEditIconsSub = "Assign custom images, force pure B&W, invert, or reset any app",
        settingSeriesEffect = "Backdrop Effect",
        settingSeriesEffectSub = "3D Detached inpaints background · Liquid Ripple keeps image intact",
        settingPreRender = "Pre-Render & Cache All",
        settingWeather = "Weather",
        settingWeatherSub = "Optional Open-Meteo weather (0 network calls when Off · 30m cache)",
        settingScreensaver = "Screensaver",
        settingScreensaverSub = "Low-CPU idle screen (Floating Clock / Liquid Ripples / Photo Slideshow)",
        settingScreensaverPreview = "Test Screensaver",
        settingScreensaverPreviewSub = "Launch the active screensaver right now (press any key to exit)",
        settingDefaultLauncher = "Home App",
        settingDefaultLauncherSub = "Make PIC open automatically when pressing Home",
        settingDefaultActive = "Active",
        settingDefaultSet = "Set Default",
        settingLockNow = "Lock Screen Now",
        settingLockNowSub = "Return to real-time depth lock screen",
        settingLockEditor = "Lock Screen",
        settingLockEditorSub = "Wallpaper, clock layout, font, anchor & depth cut",
        settingLockMedia = "Media Player",
        settingLockMediaSub = "Compact prev/play/next card on lock screen",
        settingLockDepth = "Lock Depth Effect",
        settingLockDepthSub = "Place clock behind real-time foreground cutout",
        settingNightDim = "Night Dimmer",
        settingNightDimSub = "Software brightness overlay for dark rooms",
        settingSleepTimer = "Sleep Timer",
        settingSleepTimerSub = "Auto-dim and lock projector when countdown finishes",
        settingKeystone = "Keystone",
        settingKeystoneSub = "Open projector firmware display settings",
        audioTitle = "Audio",
        audioVolSubPrefix = "Master media volume",
        audioVolUp = "Volume Up",
        audioVolUpSub = "Increase media volume by 1 step",
        audioVolDown = "Volume Down",
        audioVolDownSub = "Decrease media volume by 1 step",
        audioMute = "Mute",
        audioMuteSub = "Toggle audio output mute",
        audioMuted = "Muted",
        audioSounds = "UI Sounds",
        audioSoundsSub = "Synthesized water/glass chimes on focus, click, back & unlock",
        securityTitle = "Security & Proximity",
        securitySub = "Choose PIN, Pattern Dots, or None — plus Bluetooth phone auto-unlock",
        wifiTitle = "Wi-Fi",
        wifiScan = "Scan Wi-Fi",
        wifiScanSub = "Refresh Wi-Fi list directly inside PIC",
        wifiNone = "No Networks",
        btTitle = "Bluetooth",
        btToggle = "Bluetooth",
        btScan = "Scan Devices",
        btNone = "No Devices",
        updatesTitle = "Updates",
        updatesSub = "voutebison2-ux/Projector-Ui · Keeps current + last 2 rollback versions",
        updatesVersion = "Version",
        updatesCheck = "Check Update",
        updatesCheckSub = "Fetch latest release from GitHub",
        updatesSystem = "Android Settings",
        updatesSystemSub = "Fallback to system settings app if needed",
        debugTitle = "Debug & Limits",
        debugSub = "Simulate tight hardware budgets & tune Liquid Glass light refraction",
        debugRam = "RAM Budget Limit",
        debugCpu = "CPU / Processor Budget",
        debugDynFps = "Dynamic FPS Governor",
        debugFastMode = "Pre-Render Fast Mode",
        debugFastModeSub = "Uses 3× glass downsample + disk-cached wallpapers & all 12 shows",
        debugClearCache = "Clear Cache",
        debugFpsCap = "Animation & Shader FPS Cap",
        debugGlassBend = "Liquid Glass Bend Strength",
        debugGlassTier = "Glass Pipeline Tier",
        debugGaimooPreset = "Simulate Gaimoo 1 GB Projector",
        debugReset = "Reset Debug Limits",
        hudVolume = "Volume",
        hudMuted = "Muted",
        hudBrightness = "Brightness",
        hudNightDim = "Night Dim",
        screensaverWakeHint = "Press any key to wake",
        switchToDots = "Switch to Pattern Dots",
        usePinFallback = "Use PIN Fallback",
        lockTooManyAttemptsFmt = "Too many attempts — try again in %s",
        lockWrongPin = "Wrong PIN — try again",
        lockAttemptsLeftFmt = "%d attempts left",
        lockAttemptLeftOne = "1 attempt left",
        lockEditorTitle = "Lock Screen Editor",
        edTabImage = "Image",
        edTabDepth = "Depth",
        edTabPosition = "Position",
        edTabStyle = "Style",
        galleryTitle = "Gallery",
        galleryPhotos = "Photos",
        galleryVideos = "Videos",
        galleryScanning = "Scanning media…",
        galleryEmpty = "No media found. Add photos or videos to Pictures / Movies / Wallpapers.",
        gallerySetWallpaper = "Set as Lock Wallpaper",
        filesTitle = "File Explorer",
        filesEmpty = "Empty folder",
        storageTitle = "Storage Manager",
        storageAnalyzing = "Analyzing storage…",
        storageClearCache = "Clear All PIC Cache",
        storageLargestApps = "Largest Apps (tap to open App Info / Uninstall)",
        remoteTitle = "Phone Web Remote",
        remoteWaiting = "Scan the QR code with your phone to connect",
        remoteConnected = "Phone connected!",
        remoteConnectedToast = "Phone connected — closing QR code",
        remotePinLabel = "Pairing PIN",
        remoteStarting = "Starting server…",
        remoteFailed = "Could not start Web Remote server",
        remoteStoppedToast = "Web Remote stopped (no phone connected)",
        iconEditorTitle = "Icon Editor",
        iconEditorSub = "Pick any app to assign a custom image or convert once to pure Black & White",
        recsHeading = "Recommended for you",
        recsForYou = "For you",
        recsLogWatched = "Log something you watched",
        recsYourRatings = "Your ratings",
        recsConnectApps = "Connect apps",
        recsSearchHint = "Movie or series you watched",
        recsHaveYouWatched = "Have you watched?",
        recsProbablyWatched = "Probably watched. How were they?",
        recsBestMatches = "Best matches",
        recsBecauseYouLiked = "Because you liked",
        recsSimilarToWatched = "Similar to what you watched:",
        recsScrollHint = "Scroll →",
        recsMatchPct = "match",
        recsLikelySeen = "likely seen",
        recsRateMore = "Rate %d more you've seen for personal matches.",
        recsBasedOn = "Based on your %d ratings.",
        recsLoading = "Finding titles on %s…",
        recsNothingRated = "Nothing rated yet.",
        recsSearchPrompt = "Search, then choose the title to rate it.",
        recsNotFinished = "Not finished yet",
        recsDidntWatch = "Didn't watch it",
        recsHaventSeen = "Haven't seen it",
        recsRemoveRating = "Remove rating",
        recsHowWasIt = "How was it?",
        recsSeenItPrompt = "Seen it? Rate it to sharpen your matches.",
        recsWatchOn = "Watch on",
        browserHint = "Search or type an address",
        browserReload = "Reload",
        browserNoBookmarks = "No bookmarks yet"
    )

    val french = PicStrings(
        language = AppLanguage.FRENCH,
        navHome = "Accueil",
        navApps = "Applis",
        navHdmi = "HDMI",
        navSettings = "Paramètres",
        recommendedShows = "Séries recommandées",
        mostUsedApps = "Applis les plus utilisées",
        hdmiAndInputs = "HDMI & Entrées",
        allRecommendedShows = "Toutes les séries recommandées",
        seeAll = "Voir tout",
        airplayMirror = "AirPlay / Miroir",
        airplaySub = "Diffusion d'écran sans fil",
        lockScreen = "Écran verrouillé",
        lockScreenSub = "Horloge profondeur & média",
        longPressToPin = "appui long pour options",
        connected = "Connecté",
        ready = "Prêt",
        open = "Ouvrir",
        close = "Fermer",
        back = "Retour",
        done = "Terminé",
        clear = "Effacer",
        on = "Activé",
        off = "Désactivé",
        run = "Lancer",
        preview = "Aperçu",
        reset = "Réinit.",
        apply = "Appliquer",
        check = "Vérifier",
        scan = "Scanner",
        toggle = "Basculer",
        pair = "Associer",
        trusted = "De confiance",
        trust = "Approuver",
        empty = "Vide",
        start = "Démarrer",
        redo = "Refaire",
        up = "↑ Haut",
        next = "Suiv.",
        prev = "Préc.",
        pause = "Pause",
        play = "Lire",
        customize = "Personnaliser",
        depthMap = "Profondeur",
        depthMapOn = "Profondeur : Activée",
        search = "Rechercher",
        searchHint = "Rechercher une appli ou série…",
        installedApps = "Applis installées",
        showsAndSeries = "Séries & Films",
        noMatchingApps = "Aucune appli trouvée",
        noShowsFound = "Aucune série trouvée",
        tryAnotherKeyword = "Essayez un autre mot-clé",
        checkConnectionOrTitle = "Vérifiez la connexion ou le titre",
        searchingShows = "Recherche TVMaze…",
        foundShowsFmt = "%d séries trouvées",
        appBrowser = "Navigateur",
        appGallery = "Galerie",
        appFiles = "Explorateur",
        appStorage = "Stockage",
        appRemote = "Télécommande",
        appRecs = "Recommandations",
        searchNoResults = "Aucun résultat",
        recsWatchInBrowser = "Regarder sur %s (Web)",
        recsSearchWeb = "Chercher sur le web",
        recsSimilarTitles = "Titres similaires",
        lockTimeoutTitle = "Trop d'essais",
        lockTimeoutSubFmt = "Réessayez dans %s",
        lockUnlockedReady = "Déverrouillé — réessayez",
        filterAll = "Tout",
        filterPinned = "Épinglées",
        filterStreaming = "Streaming",
        filterMedia = "Média",
        filterMirroring = "Miroir",
        filterHdmi = "HDMI",
        filterUtility = "Utilitaires",
        filterOther = "Autres",
        settingsHeader = "PARAMÈTRES",
        catDisplayLock = "Écran & Verrouillage",
        catPictureColor = "Couleurs",
        catTaste = "Visionnage",
        catSecurity = "Sécurité & Proximité",
        catWifi = "Wi-Fi",
        catBluetooth = "Bluetooth",
        catAudio = "Audio",
        catUpdates = "Mises à jour",
        catDebug = "Debug & Limites",
        displayTitle = "Écran & Verrouillage",
        displaySubtitle = "Langue, thème, verrouillage, météo, veille & trapèze",
        settingLanguage = "Langue",
        settingLanguageSub = "Changer la langue entre Français et English",
        settingTheme = "Thème",
        settingThemeSub = "Passer PIC et toutes les applis intégrées en mode Sombre ou Clair",
        settingInterfaceStyle = "Style",
        settingInterfaceStyleSub = "Refraction Liquid Glass ou style Mat épuré (comme Recommandations)",
        settingIconStyle = "Style des icônes",
        settingIconStyleSub = "Bannières originales ou Noir & Blanc pur (sans gris)",
        settingConvertIcons = "Convertir toutes les icônes en N&B pur",
        settingConvertIconsSub = "Convertit chaque appli une seule fois en noir et blanc strict",
        settingConvertBtn = "Convertir",
        settingEditIcons = "Modifier les icônes d'applis",
        settingEditIconsSub = "Image personnalisée, N&B pur, inverser ou réinitialiser",
        settingSeriesEffect = "Effet fond",
        settingSeriesEffectSub = "3D Détaché recrée le fond · Ondulation garde l'image intacte",
        settingPreRender = "Pré-rendu & Cache complet",
        settingWeather = "Météo",
        settingWeatherSub = "Open-Meteo optionnel (0 requête si désactivé · cache 30 min)",
        settingScreensaver = "Veille",
        settingScreensaverSub = "Mode basse consommation (Horloge / Ondulations / Diaporama)",
        settingScreensaverPreview = "Aperçu veille",
        settingScreensaverPreviewSub = "Lancer l'écran de veille maintenant (appuyez pour quitter)",
        settingDefaultLauncher = "Lanceur",
        settingDefaultLauncherSub = "Ouvrir PIC automatiquement avec la touche Accueil",
        settingDefaultActive = "Actif",
        settingDefaultSet = "Définir",
        settingLockNow = "Verrouiller maintenant",
        settingLockNowSub = "Revenir à l'écran de verrouillage avec profondeur",
        settingLockEditor = "Verrouillage",
        settingLockEditorSub = "Fond d'écran, position, police, couleur & découpe",
        settingLockMedia = "Lecteur média",
        settingLockMediaSub = "Carte compacte préc./lecture/suiv. sur l'écran verrouillé",
        settingLockDepth = "Effet de profondeur",
        settingLockDepthSub = "Placer l'horloge derrière le premier plan en direct",
        settingNightDim = "Mode nuit / Gradateur",
        settingNightDimSub = "Voile d'assombrissement pour pièces sombres",
        settingSleepTimer = "Minuteur",
        settingSleepTimerSub = "Assombrit et verrouille automatiquement à la fin",
        settingKeystone = "Trapèze",
        settingKeystoneSub = "Ouvrir les réglages d'affichage du projecteur",
        audioTitle = "Audio",
        audioVolSubPrefix = "Volume média principal",
        audioVolUp = "Volume +",
        audioVolUpSub = "Augmenter le volume d'un cran",
        audioVolDown = "Volume -",
        audioVolDownSub = "Diminuer le volume d'un cran",
        audioMute = "Muet",
        audioMuteSub = "Couper ou rétablir le son",
        audioMuted = "Muet",
        audioSounds = "Sons UI",
        audioSoundsSub = "Sons synthétiques eau/verre (focus, clic, retour, déverrouillage)",
        securityTitle = "Sécurité & Proximité",
        securitySub = "Code PIN, schéma de points ou aucun — et déverrouillage Bluetooth",
        wifiTitle = "Wi-Fi",
        wifiScan = "Scanner Wi-Fi",
        wifiScanSub = "Actualiser la liste Wi-Fi dans PIC",
        wifiNone = "Aucun réseau",
        btTitle = "Bluetooth",
        btToggle = "Bluetooth",
        btScan = "Scanner",
        btNone = "Aucun appareil",
        updatesTitle = "Mises à jour",
        updatesSub = "voutebison2-ux/Projector-Ui · Garde les 2 dernières versions",
        updatesVersion = "Version",
        updatesCheck = "Mise à jour",
        updatesCheckSub = "Chercher la dernière version sur GitHub",
        updatesSystem = "Système Android",
        updatesSystemSub = "Ouvrir les paramètres système si nécessaire",
        debugTitle = "Debug & Limites",
        debugSub = "Simuler des limites matérielles et régler Liquid Glass",
        debugRam = "Limite mémoire RAM",
        debugCpu = "Limite CPU / Processeur",
        debugDynFps = "FPS Dynamique",
        debugFastMode = "Mode rapide pré-rendu",
        debugFastModeSub = "Verre 3× plus rapide + fonds et 12 séries en cache",
        debugClearCache = "Vider cache",
        debugFpsCap = "Limite FPS animations",
        debugGlassBend = "Courbure Liquid Glass",
        debugGlassTier = "Moteur de rendu verre",
        debugGaimooPreset = "Simuler projecteur Gaimoo 1 Go",
        debugReset = "Réinitialiser les limites",
        hudVolume = "Volume",
        hudMuted = "Muet",
        hudBrightness = "Luminosité",
        hudNightDim = "Mode nuit",
        screensaverWakeHint = "Appuyez sur une touche pour réveiller",
        switchToDots = "Passer aux points",
        usePinFallback = "Utiliser le code PIN",
        lockTooManyAttemptsFmt = "Trop d'essais — réessayez dans %s",
        lockWrongPin = "Code PIN incorrect — réessayez",
        lockAttemptsLeftFmt = "%d essais restants",
        lockAttemptLeftOne = "1 dernier essai",
        lockEditorTitle = "Éditeur d'écran verrouillé",
        edTabImage = "Image",
        edTabDepth = "Profondeur",
        edTabPosition = "Position",
        edTabStyle = "Style",
        galleryTitle = "Galerie",
        galleryPhotos = "Photos",
        galleryVideos = "Vidéos",
        galleryScanning = "Analyse des médias…",
        galleryEmpty = "Aucun média trouvé. Ajoutez des photos/vidéos dans Images / Films.",
        gallerySetWallpaper = "Définir en fond verrouillé",
        filesTitle = "Explorateur de fichiers",
        filesEmpty = "Dossier vide",
        storageTitle = "Gestion du stockage",
        storageAnalyzing = "Analyse du stockage…",
        storageClearCache = "Vider tout le cache PIC",
        storageLargestApps = "Applis les plus lourdes (Infos / Désinstaller)",
        remoteTitle = "Télécommande Web",
        remoteWaiting = "Scannez le QR code avec votre téléphone",
        remoteConnected = "Téléphone connecté !",
        remoteConnectedToast = "Téléphone connecté — fermeture du QR code",
        remotePinLabel = "Code PIN",
        remoteStarting = "Démarrage du serveur…",
        remoteFailed = "Impossible de démarrer la télécommande",
        remoteStoppedToast = "Télécommande arrêtée (aucun téléphone connecté)",
        iconEditorTitle = "Éditeur d'icônes",
        iconEditorSub = "Choisissez une appli pour personnaliser son icône ou la passer en N&B pur",
        recsHeading = "Recommandé pour vous",
        recsForYou = "Pour vous",
        recsLogWatched = "Noter un titre vu",
        recsYourRatings = "Vos notes",
        recsConnectApps = "Connecter applis",
        recsSearchHint = "Film ou série que vous avez vu",
        recsHaveYouWatched = "Avez-vous vu ?",
        recsProbablyWatched = "Probablement vu. C'était comment ?",
        recsBestMatches = "Meilleurs choix",
        recsBecauseYouLiked = "Parce que vous avez aimé",
        recsSimilarToWatched = "Similaire à ce que vous avez vu :",
        recsScrollHint = "Défiler →",
        recsMatchPct = "affinité",
        recsLikelySeen = "déjà vu ?",
        recsRateMore = "Notez %d titres de plus pour des recommandations perso.",
        recsBasedOn = "Basé sur vos %d notes.",
        recsLoading = "Chargement des titres sur %s…",
        recsNothingRated = "Aucune note pour le moment.",
        recsSearchPrompt = "Recherchez puis sélectionnez un titre pour le noter.",
        recsNotFinished = "Pas fini",
        recsDidntWatch = "Pas vu",
        recsHaventSeen = "Jamais vu",
        recsRemoveRating = "Supprimer la note",
        recsHowWasIt = "C'était comment ?",
        recsSeenItPrompt = "Déjà vu ? Notez-le pour affiner vos choix.",
        recsWatchOn = "Regarder sur",
        browserHint = "Rechercher ou saisir une adresse",
        browserReload = "Actualiser",
        browserNoBookmarks = "Aucun favori"
    )

    fun of(language: AppLanguage): PicStrings = when (language) {
        AppLanguage.ENGLISH -> english
        AppLanguage.FRENCH -> french
    }

    fun themeLabel(mode: AppThemeMode, lang: AppLanguage): String = when (lang) {
        AppLanguage.ENGLISH -> mode.label
        AppLanguage.FRENCH -> if (mode == AppThemeMode.DARK) "Sombre" else "Clair"
    }

    fun interfaceStyleLabel(style: InterfaceStyle, lang: AppLanguage): String = when (lang) {
        AppLanguage.ENGLISH -> style.label
        AppLanguage.FRENCH -> if (style == InterfaceStyle.LIQUID_GLASS) "Liquid Glass" else "Mat épuré"
    }

    fun seriesModeLabel(mode: SeriesBackdropMode, lang: AppLanguage): String = when (lang) {
        AppLanguage.ENGLISH -> mode.label
        AppLanguage.FRENCH -> when (mode) {
            SeriesBackdropMode.DEPTH_DETACHED -> "3D Détaché"
            SeriesBackdropMode.WATER_RIPPLE -> "Ondulation"
            SeriesBackdropMode.STATIC -> "Statique"
        }
    }

    fun iconStyleLabel(style: AppIconStyle, lang: AppLanguage): String = when (lang) {
        AppLanguage.ENGLISH -> style.label
        AppLanguage.FRENCH -> when (style) {
            AppIconStyle.ORIGINAL -> "Original"
            AppIconStyle.AUTO_BW -> "N&B pur auto"
            AppIconStyle.WHITE_BW -> "N&B blanc"
            AppIconStyle.BLACK_BW -> "N&B noir"
        }
    }

    fun screensaverLabel(mode: ScreensaverMode, lang: AppLanguage): String = when (lang) {
        AppLanguage.ENGLISH -> mode.label
        AppLanguage.FRENCH -> when (mode) {
            ScreensaverMode.OFF -> "Désactivé"
            ScreensaverMode.FLOATING_CLOCK -> "Horloge flottante"
            ScreensaverMode.AMBIENT_DROPLETS -> "Ondulations"
            ScreensaverMode.PHOTO_FRAME -> "Diaporama"
        }
    }

    fun builtinLabel(packageName: String, fallback: String, lang: AppLanguage): String {
        val s = of(lang)
        return when (packageName) {
            BuiltinApps.PKG_RECS -> s.appRecs
            BuiltinApps.PKG_BROWSER -> s.appBrowser
            BuiltinApps.PKG_GALLERY -> s.appGallery
            BuiltinApps.PKG_FILES -> s.appFiles
            BuiltinApps.PKG_STORAGE -> s.appStorage
            BuiltinApps.PKG_REMOTE -> s.appRemote
            else -> fallback
        }
    }

    fun categoryLabel(category: AppCategory, lang: AppLanguage): String {
        val s = of(lang)
        return when (category) {
            AppCategory.STREAMING -> s.filterStreaming
            AppCategory.MEDIA -> s.filterMedia
            AppCategory.MIRRORING -> s.filterMirroring
            AppCategory.HDMI -> s.filterHdmi
            AppCategory.UTILITY -> s.filterUtility
            AppCategory.OTHER -> s.filterOther
        }
    }

    fun verdictLabel(verdictName: String, fallback: String, lang: AppLanguage): String = when (lang) {
        AppLanguage.ENGLISH -> fallback
        AppLanguage.FRENCH -> when (verdictName) {
            "LOVED" -> "Adoré"
            "LIKED" -> "Aimé"
            "OKAY" -> "Correct"
            "DISLIKED" -> "Pas aimé"
            "NOT_INTERESTED" -> "Pas intéressé"
            else -> fallback
        }
    }
}
