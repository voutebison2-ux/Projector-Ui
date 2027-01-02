package com.projector.launcher.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.projector.launcher.core.AppThemeMode
import com.projector.launcher.core.DisplayPrefsStore
import com.projector.launcher.core.InterfaceStyle
import com.projector.launcher.core.browser.BrowserAddress
import com.projector.launcher.core.color.ColorManager
import com.projector.launcher.core.i18n.AppStrings
import com.projector.launcher.core.recs.Recommendation
import com.projector.launcher.core.recs.RecommendationEngine
import com.projector.launcher.core.recs.StreamingService
import com.projector.launcher.core.recs.Title
import com.projector.launcher.core.recs.Verdict
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Asks for an opinion. With [recommendation] it shows a suggestion's details, otherwise it asks
 * about something that was just watched.
 */
class RatingDialog(
    private val activity: Activity,
    private val title: Title,
    private val recommendation: Recommendation? = null,
    private val askedAfterWatching: Boolean = false,
    private val seenPercent: Int? = null,
    private val allMatches: List<Recommendation> = emptyList()
) : Dialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine = RecommendationEngine.get(activity)
    private var trailerYoutubeId: String? = null
    private var trailerHost: FrameLayout? = null
    private var trailerWebView: WebView? = null
    private var bannerCardRef: View? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        val prefs = DisplayPrefsStore(activity).load()
        val pal = RecsUi.palette(prefs.themeMode)
        val s = AppStrings.of(prefs.language)
        val isLight = prefs.themeMode == AppThemeMode.LIGHT
        val isGlass = prefs.interfaceStyle == InterfaceStyle.LIQUID_GLASS
        window?.setBackgroundDrawable(
            if (isGlass) {
                GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    if (isLight) {
                        intArrayOf(Color.argb(242, 226, 236, 249), Color.argb(248, 245, 248, 252))
                    } else {
                        intArrayOf(Color.argb(242, 16, 26, 44), Color.argb(248, 8, 12, 20))
                    }
                )
            } else {
                ColorDrawable(if (isLight) Color.argb(248, 243, 245, 249) else Color.argb(250, 8, 11, 17))
            }
        )
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val bannerImage = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        val playCircle = TextView(context).apply {
            text = "▶"
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(190, 12, 18, 28))
                setStroke((1.5f * d).toInt().coerceAtLeast(1), Color.argb(220, 255, 255, 255))
            }
        }
        val playOverlay = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.argb(65, 0, 0, 0))
            visibility = View.GONE
            addView(playCircle, LinearLayout.LayoutParams(dp(56), dp(56)))
        }
        val bannerCard = FrameLayout(context).apply {
            isFocusable = true
            isClickable = true
            background = RecsUi.rounded(pal.surface, 14 * d)
            clipToOutline = true
            addView(bannerImage, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(playOverlay, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            setOnFocusChangeListener { v, focused ->
                foreground = if (focused) {
                    GradientDrawable().apply {
                        setColor(Color.TRANSPARENT)
                        cornerRadius = 14 * d
                        setStroke((2.5f * d).toInt().coerceAtLeast(2), pal.accent)
                    }
                } else null
                FluidViewPhysics.springScale(v, if (focused) 1.04f else 1f)
            }
            setOnClickListener {
                val ytId = trailerYoutubeId
                if (ytId != null) {
                    openInlineTrailer(ytId, s.closeTrailer)
                } else {
                    RecsUi.toast(activity, s.noTrailerAvailable)
                }
            }
        }
        bannerCardRef = bannerCard
        scope.launch {
            PosterLoader.load(title.poster)?.let(bannerImage::setImageBitmap)
        }
        scope.launch {
            val meta = TrailerFetcher.fetch(title)
            if (!isShowing) return@launch
            meta.backgroundUrl?.let { bgUrl ->
                PosterLoader.load(bgUrl)?.let(bannerImage::setImageBitmap)
            }
            trailerYoutubeId = meta.youtubeId
            playOverlay.visibility = if (meta.youtubeId != null) View.VISIBLE else View.GONE
        }

        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val kind = if (title.isSeries) {
            if (s.language.code == "fr") "Série" else "Series"
        } else {
            if (s.language.code == "fr") "Film" else "Movie"
        }
        if (askedAfterWatching) column.addView(RecsUi.text(context, s.recsHowWasIt, 15f, pal.accent, bold = true))
        column.addView(RecsUi.text(context, title.name, 27f, pal.text, bold = true).apply { maxLines = 2 })
        column.addView(
            RecsUi.text(
                context,
                (listOfNotNull(kind, title.year?.toString()) + title.genres.take(3)).joinToString(" · "),
                13f, pal.muted
            )
        )
        recommendation?.let { r ->
            val whyPrefix = if (s.language.code == "fr") "Parce que vous aimez" else "Because you like"
            val andWord = if (s.language.code == "fr") " et " else " and "
            val why = if (r.reasons.isEmpty()) "" else "  $whyPrefix ${r.reasons.joinToString(andWord)}"
            column.addView(
                RecsUi.text(context, "${r.percent}% ${s.recsMatchPct}.$why", 15f, RecsColorHelper.percentColor(r.percent, isLight), bold = true).apply { setPadding(0, dp(10), 0, 0) }
            )
        }
        seenPercent?.let {
            val txt = if (s.language.code == "fr") "$it% de chance que vous l'ayez vu" else "$it% chance you've seen this"
            column.addView(
                RecsUi.text(context, txt, 15f, RecsColorHelper.percentColor(it, isLight), bold = true).apply { setPadding(0, dp(10), 0, 0) }
            )
        }
        if (!askedAfterWatching) {
            val similarWatched = RecsSimilarityHelper.findSimilarWatched(title, engine.log.value.ratings, max = 3)
            if (similarWatched.isNotEmpty()) {
                column.addView(
                    RecsUi.text(
                        context,
                        "${s.recsSimilarToWatched} ${similarWatched.joinToString(", ") { it.title.name }}",
                        12.5f,
                        pal.text,
                        bold = true
                    ).apply { setPadding(0, dp(6), 0, 0) }
                )
            }
        }
        if (!askedAfterWatching && title.description.isNotBlank()) {
            column.addView(RecsUi.text(context, title.description, 13f, pal.muted).apply {
                maxLines = 4
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(10), 0, 0)
            })
        }

        // Where to watch: ONLY installed apps (including Prime Video variants) or connected subscriptions
        val installedMap = InstalledAppResolver.resolveInstalledServices(activity, engine)
        val matchingInstalled = installedMap.keys.filter { it.code in title.services }
        val connectedCodes = engine.log.value.connections.keys
        val matchingConnectedWeb = StreamingService.entries
            .filter { it.code in title.services && it.code in connectedCodes }
            .filterNot { it in matchingInstalled }
            .take(3)

        var first: TextView? = null
        val watchRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        matchingInstalled.take(3).forEachIndexed { idx, svc ->
            val pkg = installedMap[svc].orEmpty()
            val b = RecsUi.button(context, "${s.recsWatchOn} ${svc.label}", primary = idx == 0) {
                dismiss()
                if (!InstalledAppResolver.openTitleInInstalledApp(activity, engine, svc, pkg, title)) {
                    RecsUi.toast(activity, "Could not open ${svc.label}")
                }
            }
            if (first == null) first = b
            watchRow.addView(b, RecsUi.wrap(end = dp(8)))
        }
        matchingConnectedWeb.forEach { svc ->
            val b = RecsUi.button(context, String.format(s.recsWatchInBrowser, svc.label), primary = first == null) {
                dismiss()
                activity.startActivity(BrowserActivity.intent(activity, svc.web))
            }
            if (first == null) first = b
            watchRow.addView(b, RecsUi.wrap(end = dp(8)))
        }
        if (watchRow.childCount > 0) {
            val watchScroll = HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                addView(watchRow)
            }
            column.addView(watchScroll, RecsUi.wrap(top = dp(14)))
        } else if (!askedAfterWatching) {
            column.addView(
                RecsUi.text(context, s.unavailableForSubscriptions, 13f, pal.muted, bold = false).apply {
                    background = RecsUi.rounded(
                        if (isLight) Color.argb(40, 15, 23, 42) else Color.argb(55, 255, 255, 255),
                        10 * d
                    )
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                },
                RecsUi.wrap(top = dp(14))
            )
        }
        val existingVerdict = engine.log.value.ratings.firstOrNull { it.title.id == title.id }?.verdict
        val showScoredOnly = existingVerdict != null && !askedAfterWatching

        if (!askedAfterWatching) {
            val wlStore = WatchlistStore.get(activity)
            val listRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val btnWatchlist = ImageView(context).apply {
                val savedInit = WatchlistCodec.isInWatchlist(wlStore.data.value, title.id)
                setImageResource(
                    if (savedInit) com.projector.launcher.R.drawable.ic_bookmark_filled
                    else com.projector.launcher.R.drawable.ic_bookmark_outline
                )
                setColorFilter(if (savedInit) pal.accent else pal.text)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                contentDescription = if (savedInit) s.inWatchlist else s.addToWatchlist
                isFocusable = true
                isClickable = true
                setPadding(dp(10), dp(10), dp(10), dp(10))
                background = StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_focused), RecsUi.rounded(pal.surfaceFocus, 12 * d))
                    addState(intArrayOf(), RecsUi.rounded(pal.surface, 12 * d))
                }
                setOnFocusChangeListener { v, focused ->
                    FluidViewPhysics.springScale(v, if (focused) 1.08f else 1f)
                }
                setOnClickListener {
                    val saved = wlStore.toggleWatchlist(title)
                    setImageResource(
                        if (saved) com.projector.launcher.R.drawable.ic_bookmark_filled
                        else com.projector.launcher.R.drawable.ic_bookmark_outline
                    )
                    setColorFilter(if (saved) pal.accent else pal.text)
                    contentDescription = if (saved) s.inWatchlist else s.addToWatchlist
                    RecsUi.toast(activity, if (saved) s.inWatchlist else s.addToWatchlist)
                }
            }
            val initialPlCount = WatchlistCodec.playlistsContaining(wlStore.data.value, title.id).size
            val btnPlaylist = RecsUi.button(
                context,
                if (initialPlCount > 0) "${s.addToPlaylist} ($initialPlCount)" else s.addToPlaylist
            ) {}
            btnPlaylist.setOnClickListener {
                showPlaylistPickerDialog(wlStore, s, btnPlaylist)
            }
            listRow.addView(btnWatchlist, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(8) })
            listRow.addView(btnPlaylist)
            column.addView(listRow, RecsUi.wrap(top = dp(10)))

            if (!showScoredOnly) {
                column.addView(RecsUi.text(context, s.recsSeenItPrompt, 12f, pal.muted)
                    .apply { setPadding(0, dp(14), 0, 0) })
            }
        }

        fun coloredVerdictButton(verdict: Verdict, label: String, onClick: () -> Unit): TextView {
            val vColor = RecsColorHelper.verdictColor(verdict, isLight)
            return RecsUi.button(context, label, onClick = onClick).apply {
                setTextColor(
                    android.content.res.ColorStateList(
                        arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
                        intArrayOf(Color.WHITE, vColor)
                    )
                )
                background = StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_focused), RecsUi.rounded(vColor, 12 * d))
                    addState(intArrayOf(), GradientDrawable().apply {
                        setColor(pal.surface)
                        setStroke((1.2f * d).toInt().coerceAtLeast(1), Color.argb(120, Color.red(vColor), Color.green(vColor), Color.blue(vColor)))
                        cornerRadius = 12 * d
                    })
                }
            }
        }

        fun filledVerdictButton(verdict: Verdict, label: String, onClick: () -> Unit): TextView {
            val vColor = RecsColorHelper.verdictColor(verdict, isLight)
            return RecsUi.button(context, label, onClick = onClick).apply {
                setTextColor(Color.WHITE)
                background = StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_focused), GradientDrawable().apply {
                        setColor(vColor)
                        setStroke((2.2f * d).toInt().coerceAtLeast(2), Color.WHITE)
                        cornerRadius = 12 * d
                    })
                    addState(intArrayOf(), RecsUi.rounded(vColor, 12 * d))
                }
            }
        }

        val rates = LinearLayout(context)
        var firstRateBtn: TextView? = null
        Verdict.entries.filter { it != Verdict.NOT_INTERESTED }.forEach { v ->
            val vLabel = AppStrings.verdictLabel(v.name, v.label, prefs.language)
            val b = coloredVerdictButton(v, vLabel) {
                SeenImpressionTracker(activity).clear(title.id)
                engine.update { it.rate(title, v, System.currentTimeMillis()) }
                dismiss()
            }
            if (firstRateBtn == null) firstRateBtn = b
            rates.addView(b, RecsUi.wrap(end = dp(8)))
        }

        val others = LinearLayout(context)
        if (askedAfterWatching) {
            others.addView(RecsUi.button(context, s.recsNotFinished) { later() }, RecsUi.wrap(end = dp(8)))
            others.addView(RecsUi.button(context, s.recsDidntWatch) {
                SeenImpressionTracker(activity).clear(title.id)
                engine.update { it.deny(title.id) }
                dismiss()
            })
        } else {
            if (seenPercent != null) {
                others.addView(RecsUi.button(context, s.recsHaventSeen) {
                    SeenImpressionTracker(activity).clear(title.id)
                    engine.update { it.deny(title.id) }
                    dismiss()
                }, RecsUi.wrap(end = dp(8)))
            }
            val notIntLabel = AppStrings.verdictLabel(Verdict.NOT_INTERESTED.name, Verdict.NOT_INTERESTED.label, prefs.language)
            others.addView(coloredVerdictButton(Verdict.NOT_INTERESTED, notIntLabel) {
                SeenImpressionTracker(activity).clear(title.id)
                engine.update { it.rate(title, Verdict.NOT_INTERESTED, System.currentTimeMillis()) }
                dismiss()
            }, RecsUi.wrap(end = dp(8)))
        }

        if (showScoredOnly && existingVerdict != null) {
            val editRatingContainer = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                visibility = View.GONE
                addView(rates)
                if (others.childCount > 0) addView(others, RecsUi.wrap(top = dp(8)))
            }
            val scoredLabel = AppStrings.verdictLabel(existingVerdict.name, existingVerdict.label, prefs.language)
            val scoredBtn = filledVerdictButton(existingVerdict, scoredLabel) {
                val showNow = editRatingContainer.visibility != View.VISIBLE
                editRatingContainer.visibility = if (showNow) View.VISIBLE else View.GONE
                if (showNow) firstRateBtn?.requestFocus()
            }
            val removeBtn = RecsUi.button(context, s.recsRemoveRating) {
                engine.update { it.removeRating(title.id) }
                dismiss()
            }
            val scoredRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(scoredBtn, RecsUi.wrap(end = dp(8)))
                addView(removeBtn)
            }
            if (first == null) first = scoredBtn
            column.addView(scoredRow, RecsUi.wrap(top = dp(14)))
            column.addView(editRatingContainer, RecsUi.wrap(top = dp(10)))
        } else {
            if (first == null) first = firstRateBtn
            column.addView(rates, RecsUi.wrap(top = dp(if (askedAfterWatching) 22 else 8)))
            if (others.childCount > 0) column.addView(others, RecsUi.wrap(top = dp(8)))
        }

        val heroRow = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(bannerCard, LinearLayout.LayoutParams(dp(340), dp(192)).apply { marginEnd = dp(28) })
            addView(column, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }

        val page = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(56), dp(28), dp(56), dp(28))
            addView(heroRow)
        }

        // Similar titles horizontal strip right underneath
        val similarItems = if (!askedAfterWatching && allMatches.isNotEmpty()) {
            allMatches
                .filter { it.title.id != title.id }
                .mapNotNull { rec ->
                    val score = RecsSimilarityHelper.similarityScore(rec.title, title)
                    if (score > 0.0) rec to (score * 10.0 + rec.percent * 0.1) else null
                }
                .sortedByDescending { it.second }
                .take(6)
                .map { it.first }
        } else emptyList()

        if (similarItems.isNotEmpty()) {
            page.addView(
                RecsUi.text(context, s.recsSimilarTitles, 16f, pal.text, bold = true).apply {
                    setPadding(0, dp(22), 0, dp(10))
                }
            )
            val strip = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            similarItems.forEach { simRec ->
                val card = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    isFocusable = true
                    isClickable = true
                    setPadding(dp(6), dp(6), dp(6), dp(6))
                    setOnFocusChangeListener { v, focused ->
                        v.background = if (focused) RecsUi.rounded(pal.surfaceFocus, 12 * d) else null
                        FluidViewPhysics.springScale(v, if (focused) 1.05f else 1f)
                    }
                    setOnClickListener {
                        dismiss()
                        RatingDialog(activity, simRec.title, simRec, allMatches = allMatches).show()
                    }
                }
                val simPoster = ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    background = RecsUi.rounded(pal.surface, 10 * d)
                    clipToOutline = true
                }
                scope.launch { PosterLoader.load(simRec.title.poster)?.let(simPoster::setImageBitmap) }
                card.addView(simPoster, LinearLayout.LayoutParams(dp(110), dp(164)).apply { bottomMargin = dp(5) })
                val simRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(
                        RecsUi.text(context, simRec.title.name, 12f, pal.text, bold = true).apply {
                            maxLines = 1
                            ellipsize = android.text.TextUtils.TruncateAt.END
                        },
                        LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
                    )
                    addView(
                        RecsUi.text(
                            context,
                            "${simRec.percent}%",
                            10.5f,
                            RecsColorHelper.percentColor(simRec.percent, isLight),
                            bold = true
                        ),
                        LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(4) }
                    )
                }
                card.addView(simRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
                strip.addView(card, LinearLayout.LayoutParams(dp(122), WRAP_CONTENT).apply { marginEnd = dp(10) })
            }
            page.addView(HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                clipChildren = false
                addView(strip)
            })
        }

        val scrollRoot = ScrollView(context).apply {
            isFillViewport = true
            addView(page)
        }
        val overlayContainer = FrameLayout(context).apply {
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
        }
        trailerHost = overlayContainer
        val rootFrame = FrameLayout(context).apply {
            addView(scrollRoot, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(overlayContainer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
        setContentView(rootFrame, ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        ColorLayer.attach(rootFrame, scope, ColorManager.get(activity))
        if (askedAfterWatching) setOnCancelListener { later() }
        setOnDismissListener {
            closeInlineTrailer()
            scope.cancel()
        }
        (first ?: bannerCard).requestFocus()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun openInlineTrailer(youtubeId: String, closeLabel: String) {
        val host = trailerHost ?: return
        closeInlineTrailer()
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val wv = WebView(activity).apply {
            setBackgroundColor(Color.BLACK)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                mediaPlaybackRequiresUserGesture = false
                useWideViewPort = true
                loadWithOverviewMode = true
            }
            webChromeClient = object : WebChromeClient() {
                override fun getDefaultVideoPoster(): Bitmap =
                    Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
            }
            // Strictly keep playback inside this dialog — never launch YouTube app or external browser!
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val u = request.url.toString()
                    return !(u.startsWith("https://www.youtube-nocookie.com/embed/") ||
                        u.startsWith("https://www.youtube.com/embed/"))
                }
            }
        }
        val closeBtn = RecsUi.button(context, closeLabel, primary = true) {
            closeInlineTrailer()
        }
        trailerWebView = wv
        host.removeAllViews()
        host.addView(wv, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        host.addView(
            closeBtn,
            FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
                setMargins(dp(20), dp(20), dp(24), dp(20))
            }
        )
        host.visibility = View.VISIBLE
        wv.loadDataWithBaseURL(
            "https://www.youtube-nocookie.com",
            TrailerMetaParser.buildEmbedHtml(youtubeId),
            "text/html",
            "UTF-8",
            null
        )
        closeBtn.requestFocus()
    }

    private fun closeInlineTrailer(): Boolean {
        val host = trailerHost
        val wv = trailerWebView
        val wasOpen = host?.visibility == View.VISIBLE || wv != null
        trailerWebView = null
        if (wv != null) {
            try {
                wv.onPause()
                wv.stopLoading()
                wv.loadUrl("about:blank")
                (wv.parent as? ViewGroup)?.removeView(wv)
                wv.destroy()
            } catch (_: Exception) {
            }
        }
        if (host != null) {
            host.removeAllViews()
            host.visibility = View.GONE
        }
        if (wasOpen) bannerCardRef?.requestFocus()
        return wasOpen
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && trailerHost?.visibility == View.VISIBLE) {
            if (event.action == KeyEvent.ACTION_UP) {
                closeInlineTrailer()
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun showPlaylistPickerDialog(
        wlStore: WatchlistStore,
        s: com.projector.launcher.core.i18n.PicStrings,
        btnPlaylist: TextView
    ) {
        fun refreshLabel() {
            val count = WatchlistCodec.playlistsContaining(wlStore.data.value, title.id).size
            btnPlaylist.text = if (count > 0) "${s.addToPlaylist} ($count)" else s.addToPlaylist
        }
        val current = wlStore.data.value
        val containing = WatchlistCodec.playlistsContaining(current, title.id)
        val labels = (current.playlists.map { pl ->
            val prefix = if (pl.id in containing) "✓ " else ""
            "$prefix${pl.name} (${pl.items.size})"
        } + s.newPlaylist).toTypedArray()

        AlertDialog.Builder(activity)
            .setTitle(title.name)
            .setItems(labels) { _, which ->
                if (which < current.playlists.size) {
                    val pl = current.playlists[which]
                    val added = wlStore.toggleInPlaylist(pl.id, title)
                    refreshLabel()
                    RecsUi.toast(activity, if (added) "✓ ${pl.name}" else "${pl.name}")
                } else {
                    val input = EditText(activity).apply {
                        hint = s.playlistNameHint
                        isSingleLine = true
                        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
                    }
                    AlertDialog.Builder(activity)
                        .setTitle(s.createPlaylistTitle)
                        .setView(input)
                        .setPositiveButton(s.apply) { _, _ ->
                            val created = wlStore.createPlaylist(input.text?.toString().orEmpty())
                            if (created != null) {
                                wlStore.toggleInPlaylist(created.id, title)
                                refreshLabel()
                                RecsUi.toast(activity, "✓ ${created.name}")
                            }
                        }
                        .setNegativeButton(s.close, null)
                        .show()
                }
            }
            .setNegativeButton(s.close, null)
            .show()
    }

    private fun later() {
        val autoDeny = SeenImpressionTracker(activity).recordIgnoredPrompt(title.id)
        if (autoDeny) {
            engine.update { it.deny(title.id) }
        } else {
            engine.update { it.snooze(title.id, System.currentTimeMillis()) }
        }
        dismiss()
    }
}

/** Shared look of the recommendation screens, automatically adapting to Dark / Light theme. */
data class RecsPalette(
    val bg: Int,
    val panel: Int,
    val surface: Int,
    val surfaceFocus: Int,
    val text: Int,
    val muted: Int,
    val accent: Int,
    val onAccent: Int
)

internal object RecsUi {
    val ACCENT = Color.rgb(142, 225, 198)
    val MUTED = Color.rgb(184, 192, 208)
    private val SURFACE = Color.rgb(35, 41, 54)

    fun palette(mode: AppThemeMode): RecsPalette = if (mode == AppThemeMode.LIGHT) {
        RecsPalette(
            bg = Color.rgb(243, 245, 249),
            panel = Color.WHITE,
            surface = Color.rgb(226, 232, 240),
            surfaceFocus = Color.rgb(203, 235, 224),
            text = Color.rgb(15, 23, 42),
            muted = Color.rgb(71, 85, 105),
            accent = Color.rgb(13, 148, 136),
            onAccent = Color.WHITE
        )
    } else {
        RecsPalette(
            bg = Color.rgb(13, 16, 22),
            panel = Color.rgb(24, 30, 40),
            surface = SURFACE,
            surfaceFocus = Color.rgb(46, 58, 72),
            text = Color.WHITE,
            muted = MUTED,
            accent = ACCENT,
            onAccent = Color.rgb(8, 17, 14)
        )
    }

    fun palette(context: android.content.Context): RecsPalette =
        palette(DisplayPrefsStore(context).load().themeMode)

    fun rounded(color: Int, radius: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
    }

    fun text(c: android.content.Context, value: String, size: Float, color: Int, bold: Boolean = false) = TextView(c).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = android.graphics.Typeface.DEFAULT_BOLD
    }

    fun button(c: android.content.Context, label: String, primary: Boolean = false, onClick: () -> Unit): TextView {
        val prefs = DisplayPrefsStore(c).load()
        val p = palette(prefs.themeMode)
        val isGlass = prefs.interfaceStyle == InterfaceStyle.LIQUID_GLASS
        return text(c, label, 13f, p.text, bold = true).apply {
            val d = resources.displayMetrics.density
            val radius = if (isGlass) 999f * d else 12 * d
            setTextColor(
                android.content.res.ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
                    intArrayOf(p.onAccent, if (primary) p.accent else p.text)
                )
            )
            val normalBg = if (isGlass) {
                GradientDrawable().apply {
                    val fill = if (prefs.themeMode == AppThemeMode.LIGHT) {
                        Color.argb(190, 255, 255, 255)
                    } else {
                        Color.argb(120, 28, 38, 56)
                    }
                    setColor(fill)
                    setStroke((1f * d).toInt().coerceAtLeast(1), if (prefs.themeMode == AppThemeMode.LIGHT) Color.argb(180, 203, 213, 225) else Color.argb(72, 255, 255, 255))
                    cornerRadius = radius
                }
            } else {
                rounded(p.surface, radius)
            }
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), rounded(p.accent, radius))
                addState(intArrayOf(), normalBg)
            }
            setPadding((16 * d).toInt(), (11 * d).toInt(), (16 * d).toInt(), (11 * d).toInt())
            isFocusable = true
            isClickable = true
            setOnClickListener { onClick() }
        }
    }

    fun focusable(normal: Int, focused: Int, radius: Float) = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), rounded(focused, radius))
        addState(intArrayOf(), rounded(normal, radius))
    }

    fun wrap(top: Int = 0, end: Int = 0) = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
        topMargin = top
        marginEnd = end
    }

    fun toast(activity: Activity, message: String) =
        android.widget.Toast.makeText(activity, message, android.widget.Toast.LENGTH_LONG).show()
}
