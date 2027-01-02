package com.projector.launcher.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.projector.launcher.core.DisplayPrefsStore
import com.projector.launcher.core.browser.BrowserAddress
import com.projector.launcher.core.browser.WebAppStore
import com.projector.launcher.core.browser.WebAppUrl
import com.projector.launcher.core.color.ColorManager
import com.projector.launcher.core.i18n.AppStrings
import com.projector.launcher.core.i18n.PicStrings
import com.projector.launcher.core.recs.RecommendationEngine
import com.projector.launcher.core.recs.StreamingService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * The launcher's own browser. The web engine starts with the first page and is destroyed on exit,
 * so the start page opens at once and nothing stays in memory.
 */
class BrowserActivity : Activity() {

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var engine: RecommendationEngine
    private lateinit var strings: PicStrings
    private lateinit var pal: RecsPalette
    private lateinit var root: FrameLayout
    private lateinit var bar: LinearLayout
    private lateinit var address: EditText
    private lateinit var progress: View
    private lateinit var content: FrameLayout
    private lateinit var startPage: View
    private lateinit var firstTile: View
    private lateinit var cursor: BrowserCursor
    private lateinit var importBar: LinearLayout
    private lateinit var importText: TextView
    private lateinit var importButton: TextView

    private var web: WebView? = null
    private var fullscreen: View? = null
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null
    private var connecting: StreamingService? = null
    private var importing: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = DisplayPrefsStore(this).load()
        strings = AppStrings.of(prefs.language)
        pal = RecsUi.palette(prefs.themeMode)
        engine = RecommendationEngine.get(this)
        connecting = StreamingService.forCode(intent.getStringExtra(EXTRA_CONNECT).orEmpty())
        buildLayout()
        setContentView(root)
        ColorLayer.attach(root, uiScope, ColorManager.get(this))
        val first = connecting?.history ?: intent.getStringExtra(EXTRA_URL)
        if (first != null) open(first) else showStart()
        showImportBar()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildLayout() {
        address = EditText(this).apply {
            hint = strings.browserHint
            setHintTextColor(pal.muted)
            setTextColor(pal.text)
            textSize = 14f
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            background = RecsUi.focusable(pal.surface, pal.surfaceFocus, dp(20).toFloat())
            setPadding(dp(18), dp(8), dp(18), dp(8))
            setOnEditorActionListener { _, actionId, event ->
                val isEnter = event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
                if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_SEARCH ||
                    actionId == EditorInfo.IME_ACTION_DONE || isEnter
                ) {
                    submitAddress()
                    true
                } else {
                    false
                }
            }
            setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN &&
                    (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)
                ) {
                    submitAddress()
                    true
                } else {
                    false
                }
            }
            setOnFocusChangeListener { _, focused ->
                if (focused) selectAll() else web?.url?.let { setText(it) }
            }
        }
        val goBtn = RecsUi.button(this, if (strings.language.code == "fr") "Aller" else "Go", primary = true) {
            submitAddress()
        }.apply {
            setPadding(dp(14), dp(8), dp(14), dp(8))
        }
        bar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(pal.panel)
            setPadding(dp(20), dp(7), dp(20), dp(7))
            addView(icon("←", strings.back) { if (!goBack()) finish() }, RecsUi.wrap(end = dp(6)))
            addView(icon("↻", strings.browserReload) { web?.reload() }, RecsUi.wrap(end = dp(10)))
            addView(address, LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(6) })
            addView(goBtn, RecsUi.wrap(end = dp(10)))
            addView(icon(strings.navHome, strings.navHome) { showStart() }, RecsUi.wrap(end = dp(6)))
            addView(icon(strings.browserSaveAsApp, strings.addWebsiteTitle) { saveCurrentPageAsApp() }, RecsUi.wrap(end = dp(6)))
            addView(icon(strings.close, strings.close) { finish() })
        }
        progress = View(this).apply {
            setBackgroundColor(pal.accent)
            pivotX = 0f
            scaleX = 0f
        }
        startPage = buildStartPage()
        cursor = BrowserCursor(this, { address.requestFocus() }, { importBar.visibility == View.VISIBLE && importButton.requestFocus() }).apply { visibility = View.GONE }
        content = FrameLayout(this).apply {
            addView(startPage, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(cursor, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
        importText = RecsUi.text(this, "", 13f, pal.text)
        importButton = RecsUi.button(this, if (strings.language.code == "fr") "Importer" else "Import history", primary = true) { startImport() }
        importBar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(pal.panel)
            setPadding(dp(24), dp(10), dp(24), dp(10))
            addView(importText, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(16) })
            addView(importButton)
            visibility = View.GONE
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(bar)
            addView(progress, LinearLayout.LayoutParams(MATCH_PARENT, dp(2)))
            addView(content, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(importBar)
        }
        root = FrameLayout(this).apply {
            setBackgroundColor(pal.bg)
            addView(column, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
    }

    private fun icon(label: String, description: String, onClick: () -> Unit) =
        RecsUi.button(this, label) { onClick() }.apply {
            contentDescription = description
            setPadding(dp(13), dp(9), dp(13), dp(9))
        }

    private fun buildStartPage(): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(48), dp(34), dp(48), dp(34))
            addView(RecsUi.text(context, if (strings.language.code == "fr") "Où aller ?" else "Where to?", 26f, pal.text, bold = true))
            val note = when {
                !PicWebView.canDetect() -> "This projector's web engine is too old to notice what you watch here."
                engine.browserDetection -> if (strings.language.code == "fr") {
                    "Les films et séries regardés ici enrichissent vos recommandations."
                } else {
                    "Movies and series you watch here are added to your taste profile."
                }
                else -> if (strings.language.code == "fr") {
                    "La détection est désactivée dans Paramètres → Goûts & Visionnage."
                } else {
                    "Watch detection is off. Turn it on in Settings, Taste & Watching."
                }
            }
            addView(RecsUi.text(context, note, 13f, pal.muted).apply { setPadding(0, dp(4), 0, dp(18)) })
        }
        val installed = engine.installedServices().keys
        val sites = StreamingService.entries.sortedByDescending { it in installed }.take(SERVICE_TILES).map { it.label to it.web } +
            listOf("YouTube" to "https://www.youtube.com/", "Internet Archive" to "https://archive.org/details/feature_films")
        val grid = GridLayout(this).apply { columnCount = 4 }
        sites.forEachIndexed { i, (label, url) ->
            val tile = RecsUi.button(this, label) { open(url) }.apply {
                textSize = 16f
                gravity = Gravity.CENTER
                setOnFocusChangeListener { v, focused -> FluidViewPhysics.springScale(v, if (focused) 1.05f else 1f) }
            }
            if (i == 0) firstTile = tile
            grid.addView(tile, GridLayout.LayoutParams().apply {
                width = dp(200)
                height = dp(84)
                setMargins(0, 0, dp(14), dp(14))
            })
        }
        column.addView(grid)
        return ScrollView(this).apply {
            clipChildren = false
            addView(column)
        }
    }

    private fun showStart() {
        web?.apply {
            stopLoading()
            onPause()
            visibility = View.GONE
        }
        cursor.visibility = View.GONE
        startPage.visibility = View.VISIBLE
        address.setText("")
        progress.scaleX = 0f
        firstTile.requestFocus()
    }

    private fun submitAddress() {
        val raw = address.text?.toString().orEmpty()
        BrowserAddress.resolve(raw)?.let(::open)
    }

    private fun saveCurrentPageAsApp() {
        val raw = web?.url?.takeIf { it.isNotBlank() } ?: address.text?.toString().orEmpty()
        val url = WebAppUrl.normalizeUrl(raw)
        if (url == null) {
            RecsUi.toast(this, strings.websiteInvalidUrl)
            return
        }
        val title = web?.title?.trim()?.takeIf { it.isNotEmpty() && it.length <= 28 }
            ?: WebAppUrl.defaultNameFromUrl(url)
        val entry = WebAppStore(this).add(title, url)
        if (entry != null) {
            RecsUi.toast(this, String.format(strings.websiteAddedFmt, entry.name))
        } else {
            RecsUi.toast(this, strings.websiteInvalidUrl)
        }
    }

    private fun open(url: String) {
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(address.windowToken, 0)
        val view = web ?: createWeb()
        startPage.visibility = View.GONE
        view.visibility = View.VISIBLE
        cursor.visibility = View.VISIBLE
        view.onResume()
        view.loadUrl(url)
        address.setText(url)
        view.requestFocus()
    }

    private fun createWeb(): WebView {
        val view = PicWebView.create(this)
        PicWebView.detectVideos(view, engine)
        view.webViewClient = PageClient()
        view.webChromeClient = PageChrome()
        content.addView(view, 0, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        cursor.target = view
        web = view
        return view
    }

    private fun destroyWeb() {
        val view = web ?: return
        web = null
        cursor.target = null
        (view.parent as? ViewGroup)?.removeView(view)
        view.destroy()
    }

    private fun goBack(): Boolean {
        if (fullscreen != null) {
            leaveFullscreen()
            return true
        }
        if (startPage.visibility == View.VISIBLE) return false
        val view = web
        if (view != null && view.canGoBack()) view.goBack() else if (connecting != null) return false else showStart()
        return true
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled && !goBack()) finish()
            return true
        }
        if (address.hasFocus()) {
            return super.dispatchKeyEvent(event)
        }
        val view = web
        if (view != null && fullscreen != null) {
            // Players understand arrows for seeking and space for play and pause.
            val ok = event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER
            return view.dispatchKeyEvent(if (ok) KeyEvent(event.action, KeyEvent.KEYCODE_SPACE) else event)
        }
        if (view != null && view.visibility == View.VISIBLE && view.hasFocus()) {
            if (cursor.onKey(event)) return true
        } else if (view != null && view.visibility == View.VISIBLE) {
            val intoPage = event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN && bar.hasFocus() ||
                event.keyCode == KeyEvent.KEYCODE_DPAD_UP && importBar.hasFocus()
            if (intoPage) {
                if (event.action == KeyEvent.ACTION_DOWN) view.requestFocus()
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun leaveFullscreen() {
        val view = fullscreen ?: return
        fullscreen = null
        root.removeView(view)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        fullscreenCallback?.onCustomViewHidden()
        fullscreenCallback = null
        web?.requestFocus()
    }

    // Connecting a service

    private fun showImportBar() {
        val service = connecting ?: return
        importBar.visibility = View.VISIBLE
        importText.text = "Sign in to ${service.label} above, then press Import history. Your password goes only to ${service.label}."
        importButton.post { importButton.requestFocus() }
    }

    private fun startImport() {
        val service = connecting ?: return
        val view = web ?: return
        if (importing?.isActive == true) return
        importing = uiScope.launch {
            importText.text = "Opening your ${service.label} history…"
            val entries = HistoryReader(view, service).read { importText.text = "Found $it entries…" }
            if (entries == null) {
                importText.text = "No history found. Sign in to ${service.label} and pick your profile, then try again."
                return@launch
            }
            CookieManager.getInstance().flush()
            val result = engine.importHistory(service, entries) { done, total ->
                importText.text = "Looking up titles: $done of $total"
            }
            importText.text = "Done. Recognised ${result.recognised} of ${result.titles} titles. New ones are added once a day."
            importButton.text = "Import again"
        }
    }

    override fun onResume() {
        super.onResume()
        if (startPage.visibility != View.VISIBLE) web?.onResume()
    }

    override fun onPause() {
        cursor.stop()
        web?.onPause()
        CookieManager.getInstance().flush()
        super.onPause()
    }

    override fun onDestroy() {
        uiScope.cancel()
        destroyWeb()
        super.onDestroy()
    }

    private inner class PageClient : PicWebView.Client() {
        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            if (!address.hasFocus()) address.setText(url)
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            if (!address.hasFocus()) address.setText(url)
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) RecsUi.toast(this@BrowserActivity, "Could not open the page: ${error.description}")
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            // Low memory ended the page, not the launcher. Start again from the same address.
            val url = view.url
            importing?.cancel()
            leaveFullscreen()
            destroyWeb()
            if (url != null && !isFinishing) {
                RecsUi.toast(this@BrowserActivity, "The page ran out of memory and was reloaded.")
                open(url)
            }
            return true
        }
    }

    private inner class PageChrome : WebChromeClient() {
        override fun onProgressChanged(view: WebView, value: Int) {
            progress.scaleX = if (value >= 100) 0f else value / 100f
        }

        override fun onPermissionRequest(request: PermissionRequest) = PicWebView.answer(request)

        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            if (fullscreen != null) {
                callback.onCustomViewHidden()
                return
            }
            fullscreen = view
            fullscreenCallback = callback
            view.setBackgroundColor(Color.BLACK)
            root.addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        override fun onHideCustomView() = leaveFullscreen()

        /** Without this, Android shows a grey play icon before each video. */
        override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }

    companion object {
        private const val EXTRA_URL = "url"
        private const val EXTRA_CONNECT = "connect"
        private const val SERVICE_TILES = 10

        fun intent(context: Context, url: String? = null) =
            Intent(context, BrowserActivity::class.java).putExtra(EXTRA_URL, url)

        fun connect(context: Context, service: StreamingService) =
            Intent(context, BrowserActivity::class.java).putExtra(EXTRA_CONNECT, service.code)
    }
}
