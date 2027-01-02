package com.projector.launcher.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.projector.launcher.core.AppThemeMode
import com.projector.launcher.core.DisplayPrefsStore
import com.projector.launcher.core.InterfaceStyle
import com.projector.launcher.core.color.ColorManager
import com.projector.launcher.core.i18n.AppStrings
import com.projector.launcher.core.i18n.PicStrings
import com.projector.launcher.core.recs.Recommendation
import kotlinx.coroutines.delay
import com.projector.launcher.core.recs.RecommendationEngine
import com.projector.launcher.core.recs.SeenGuess
import com.projector.launcher.core.recs.StreamingService
import com.projector.launcher.core.recs.Title
import com.projector.launcher.core.recs.Verdict
import com.projector.launcher.core.recs.WatchLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Titles from the installed streaming apps, each with the chance that the viewer will like it. */
class RecommendationsActivity : Activity() {

    private enum class Mode { FOR_YOU, LISTS, SEARCH, RATED }

    private sealed interface Item
    private class Header(val text: String) : Item
    private object Guide : Item
    private object EmptyFiltered : Item
    private object EmptyList : Item
    private class Card(
        val title: Title,
        val badge: String,
        val note: String,
        val recommendation: Recommendation? = null,
        val seen: SeenGuess? = null,
        val badgeColor: Int? = null
    ) : Item
    private class Shelf(val id: String, val cards: List<Card>) : Item

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var engine: RecommendationEngine
    private lateinit var watchlistStore: WatchlistStore
    private lateinit var strings: PicStrings
    private lateinit var pal: RecsPalette
    private var isGlassStyle: Boolean = false
    private var isLightTheme: Boolean = false
    private lateinit var heading: TextView
    private lateinit var status: TextView
    private lateinit var search: EditText
    private lateinit var searchRow: View
    private lateinit var btnForYou: TextView
    private lateinit var btnLists: TextView
    private lateinit var btnLogWatched: TextView
    private lateinit var btnYourRatings: TextView
    private lateinit var btnToggleFilters: TextView
    private lateinit var filterScroll: HorizontalScrollView
    private lateinit var filterRow: LinearLayout
    private lateinit var grid: RecyclerView
    private val adapter = CardAdapter()
    private var mode = Mode.FOR_YOU
    private var filtersExpanded = false
    private var firstFocusableShelfId: String? = null
    private var activeFilters = RecsFilterState()
    private var selectedPlaylistId: String? = null
    private var results: List<Title> = emptyList()
    private var latestSeen: List<SeenGuess> = emptyList()
    private var latestMatches: List<Recommendation> = emptyList()
    private var loading: Job? = null
    private var searchDebounceJob: Job? = null
    private var dialog: RatingDialog? = null
    private var syncStarted = false
    private lateinit var impressions: SeenImpressionTracker
    private val shownSeenThisVisit = LinkedHashMap<String, Boolean>()
    private val reactedThisVisit = HashSet<String>()
    private var forYouEnteredAtMs = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = DisplayPrefsStore(this).load()
        strings = AppStrings.of(prefs.language)
        pal = RecsUi.palette(prefs.themeMode)
        isLightTheme = prefs.themeMode == AppThemeMode.LIGHT
        isGlassStyle = prefs.interfaceStyle == InterfaceStyle.LIQUID_GLASS
        engine = RecommendationEngine.get(this)
        watchlistStore = WatchlistStore.get(this)
        impressions = SeenImpressionTracker(this)
        val root = buildLayout()
        setContentView(root)
        ColorLayer.attach(root, uiScope, ColorManager.get(this))
        show(if (intent.getBooleanExtra(EXTRA_LOG, false)) Mode.SEARCH else Mode.FOR_YOU)
        uiScope.launch { engine.log.drop(1).collect { refresh() } }
        uiScope.launch {
            watchlistStore.data.drop(1).collect {
                if (mode == Mode.FOR_YOU || mode == Mode.LISTS) {
                    applyFiltersAndRender()
                }
            }
        }
    }

    private fun buildLayout(): View {
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        heading = RecsUi.text(this, "", 24f, pal.text, bold = true)
        status = RecsUi.text(this, "", 12.5f, pal.muted)
        search = EditText(this).apply {
            hint = strings.recsSearchHint
            setHintTextColor(pal.muted)
            setTextColor(pal.text)
            textSize = 15f
            isSingleLine = true
            background = RecsUi.rounded(
                if (isGlassStyle) {
                    if (isLightTheme) Color.argb(200, 255, 255, 255) else Color.argb(120, 24, 34, 52)
                } else pal.surface,
                12f * d
            )
            setPadding(dp(14), dp(9), dp(14), dp(9))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setOnEditorActionListener { _, actionId, event ->
                val isEnter = event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
                if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE || isEnter) {
                    searchDebounceJob?.cancel()
                    runSearch(text.toString())
                    true
                } else {
                    false
                }
            }
            setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN &&
                    (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)
                ) {
                    searchDebounceJob?.cancel()
                    runSearch(text.toString())
                    true
                } else {
                    false
                }
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    if (mode != Mode.SEARCH) return
                    val q = s?.toString().orEmpty().trim()
                    searchDebounceJob?.cancel()
                    if (q.length >= 2) {
                        searchDebounceJob = uiScope.launch {
                            delay(750L)
                            runSearch(q)
                        }
                    }
                }
            })
        }
        val btnSearchSubmit = RecsUi.button(this, strings.search, primary = true) {
            searchDebounceJob?.cancel()
            runSearch(search.text.toString())
        }
        searchRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            addView(search, LinearLayout.LayoutParams(dp(420), WRAP_CONTENT).apply { marginEnd = dp(8) })
            addView(btnSearchSubmit)
        }
        btnForYou = RecsUi.button(this, strings.recsForYou, primary = true) { show(Mode.FOR_YOU) }
        btnLists = RecsUi.button(this, strings.recsLists) { show(Mode.LISTS) }
        btnLogWatched = RecsUi.button(this, strings.recsLogWatched) { show(Mode.SEARCH) }
        btnYourRatings = RecsUi.button(this, strings.recsYourRatings) { show(Mode.RATED) }
        btnToggleFilters = RecsUi.button(this, strings.recsFilters) {
            filtersExpanded = !filtersExpanded
            updateFilterVisibility()
            if (filtersExpanded) {
                filterRow.post { filterRow.getChildAt(0)?.requestFocus() }
            }
        }
        val connect = RecsUi.button(this, strings.recsConnectApps) {
            setResult(RESULT_OPEN_SETTINGS)
            finish()
        }
        val barInner = LinearLayout(this).apply {
            addView(btnForYou, RecsUi.wrap(end = dp(8)))
            addView(btnLists, RecsUi.wrap(end = dp(8)))
            addView(btnLogWatched, RecsUi.wrap(end = dp(8)))
            addView(btnYourRatings, RecsUi.wrap(end = dp(8)))
            addView(btnToggleFilters, RecsUi.wrap(end = dp(8)))
            addView(connect)
        }
        val bar = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipChildren = false
            addView(barInner)
        }
        filterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        filterScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipChildren = false
            addView(filterRow)
        }
        grid = RecyclerView(this).apply {
            isFocusable = false
            layoutManager = FocusLockedGridLayoutManager(context, COLUMNS) { position ->
                this@RecommendationsActivity.adapter.isCard(position)
            }.apply {
                spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                    override fun getSpanSize(position: Int) =
                        if (this@RecommendationsActivity.adapter.isCard(position)) 1 else COLUMNS
                }
            }
            adapter = this@RecommendationsActivity.adapter
            clipToPadding = false
            setPadding(dp(8), dp(8), dp(8), dp(40))
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            if (isGlassStyle) {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    if (isLightTheme) {
                        intArrayOf(Color.rgb(228, 237, 250), Color.rgb(245, 248, 252))
                    } else {
                        intArrayOf(Color.rgb(16, 28, 46), Color.rgb(10, 14, 22))
                    }
                )
            } else {
                setBackgroundColor(pal.bg)
            }
            setPadding(dp(40), dp(24), dp(40), 0)
            addView(heading)
            addView(status, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(12) })
            addView(bar)
            addView(filterScroll, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) })
            addView(searchRow, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(10) })
            addView(grid, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply { topMargin = dp(6) })
        }
    }

    override fun onResume() {
        super.onResume()
        if (mode == Mode.FOR_YOU) {
            if (forYouEnteredAtMs == 0L) forYouEnteredAtMs = SystemClock.elapsedRealtime()
            engine.update { it.returned(System.currentTimeMillis()) }
        }
    }

    override fun onStop() {
        commitSeenImpressions()
        super.onStop()
    }

    private fun commitSeenImpressions() {
        if (forYouEnteredAtMs <= 0L) return
        val dwellMs = SystemClock.elapsedRealtime() - forYouEnteredAtMs
        forYouEnteredAtMs = 0L
        if (dwellMs < SeenImpressionPolicy.MIN_DWELL_MS || shownSeenThisVisit.isEmpty()) {
            shownSeenThisVisit.clear()
            reactedThisVisit.clear()
            return
        }
        val log = engine.log.value
        val alreadyResolved = HashSet<String>(log.ratings.size + log.notSeen.size).apply {
            log.ratings.forEach { add(it.title.id) }
            addAll(log.notSeen)
        }
        val toDeny = impressions.recordIgnoredVisit(
            shownInVisit = shownSeenThisVisit,
            reactedIds = reactedThisVisit,
            alreadyResolvedIds = alreadyResolved
        )
        shownSeenThisVisit.clear()
        reactedThisVisit.clear()
        if (toDeny.isNotEmpty()) {
            engine.update { current -> toDeny.fold(current) { acc, id -> acc.deny(id) } }
        }
    }

    private fun handleBack() {
        if (mode != Mode.FOR_YOU) {
            show(Mode.FOR_YOU)
        } else {
            finish()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            handleBack()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun updateTabHighlight() {
        val d = resources.displayMetrics.density
        val radius = 12 * d
        fun style(btn: TextView, active: Boolean) {
            btn.setTextColor(
                android.content.res.ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
                    intArrayOf(pal.onAccent, if (active) pal.accent else pal.text)
                )
            )
            btn.background = android.graphics.drawable.StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), RecsUi.rounded(pal.accent, radius))
                addState(intArrayOf(), RecsUi.rounded(if (active) pal.surfaceFocus else pal.surface, radius))
            }
        }
        style(btnForYou, mode == Mode.FOR_YOU)
        style(btnLists, mode == Mode.LISTS)
        style(btnLogWatched, mode == Mode.SEARCH)
        style(btnYourRatings, mode == Mode.RATED)
    }

    private fun updateFilterVisibility() {
        when (mode) {
            Mode.LISTS -> {
                btnToggleFilters.visibility = View.GONE
                filterScroll.visibility = View.VISIBLE
            }
            Mode.SEARCH -> {
                btnToggleFilters.visibility = View.GONE
                filterScroll.visibility = View.GONE
            }
            Mode.FOR_YOU, Mode.RATED -> {
                btnToggleFilters.visibility = View.VISIBLE
                btnToggleFilters.text = if (activeFilters.isAll) strings.recsFilters else "${strings.recsFilters} •"
                filterScroll.visibility = if (filtersExpanded) View.VISIBLE else View.GONE
            }
        }
    }

    private fun show(next: Mode) {
        mode = next
        searchDebounceJob?.cancel()
        updateTabHighlight()
        updateFilterVisibility()
        searchRow.visibility = if (next == Mode.SEARCH) View.VISIBLE else View.GONE
        if (next == Mode.SEARCH) {
            results = emptyList()
            search.setText("")
            search.requestFocus()
        } else if (next == Mode.FOR_YOU && forYouEnteredAtMs == 0L) {
            forYouEnteredAtMs = SystemClock.elapsedRealtime()
        }
        renderFilterBar()
        adapter.submit(emptyList())
        refresh()
    }

    private fun renderFilterBar() {
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val lang = strings.language
        val pool: List<Title> = when (mode) {
            Mode.FOR_YOU -> (latestMatches.map { it.title } + latestSeen.map { it.title }).distinctBy { it.id }
            Mode.RATED -> engine.log.value.ratings.map { it.title }
            Mode.LISTS, Mode.SEARCH -> emptyList()
        }
        filterRow.removeAllViews()

        fun makePill(text: String, active: Boolean, onClick: () -> Unit): TextView = TextView(this).apply {
            this.text = text
            textSize = 12f
            setTypeface(null, if (active) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
            setTextColor(
                android.content.res.ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
                    intArrayOf(pal.onAccent, if (active) pal.onAccent else pal.text)
                )
            )
            val radius = if (isGlassStyle) 999f * d else 12f * d
            val normalBg = when {
                active -> RecsUi.rounded(pal.accent, radius)
                isGlassStyle -> GradientDrawable().apply {
                    setColor(if (isLightTheme) Color.argb(185, 255, 255, 255) else Color.argb(115, 28, 38, 56))
                    setStroke(
                        (1f * d).toInt().coerceAtLeast(1),
                        if (isLightTheme) Color.argb(180, 203, 213, 225) else Color.argb(68, 255, 255, 255)
                    )
                    cornerRadius = radius
                }
                else -> RecsUi.rounded(pal.surface, radius)
            }
            background = android.graphics.drawable.StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), RecsUi.rounded(pal.accent, radius))
                addState(intArrayOf(), normalBg)
            }
            setPadding(dp(14), dp(7), dp(14), dp(7))
            isFocusable = true
            isClickable = true
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) }
            setOnFocusChangeListener { v, focused -> FluidViewPhysics.springScale(v, if (focused) 1.05f else 1f) }
            setOnClickListener {
                FluidViewPhysics.kickEnergy(it, 0.7f)
                onClick()
            }
        }

        if (mode == Mode.LISTS) {
            val wlData = watchlistStore.data.value
            filterRow.addView(makePill("${strings.watchlist} (${wlData.watchlist.size})", selectedPlaylistId == null) {
                selectedPlaylistId = null
                applyFiltersAndRender()
            })
            for (pl in wlData.playlists) {
                filterRow.addView(makePill("${pl.name} (${pl.items.size})", selectedPlaylistId == pl.id) {
                    selectedPlaylistId = pl.id
                    applyFiltersAndRender()
                })
            }
            filterRow.addView(makePill(strings.newPlaylist, false) {
                showCreatePlaylistDialog()
            })
            val activePl = wlData.playlists.firstOrNull { it.id == selectedPlaylistId }
            if (activePl != null) {
                filterRow.addView(makePill(strings.renamePlaylist, false) {
                    showRenamePlaylistDialog(activePl)
                })
                filterRow.addView(makePill(strings.deletePlaylist, false) {
                    confirmDeletePlaylist(activePl)
                })
            }
            return
        }

        val allLabel = if (pool.isEmpty()) strings.filterAll else "${strings.filterAll} (${pool.size})"
        filterRow.addView(makePill(allLabel, activeFilters.isAll) {
            activeFilters = activeFilters.clear()
            applyFiltersAndRender()
        })

        for (filter in RecsFilterHelper.visibleFilters(pool, activeFilters)) {
            val label = RecsFilterHelper.label(filter, lang)
            val pillText = if (pool.isEmpty()) {
                label
            } else {
                val count = pool.count { RecsFilterHelper.matchesSingle(it, filter) }
                "$label ($count)"
            }
            filterRow.addView(makePill(pillText, activeFilters.isActive(filter)) {
                activeFilters = activeFilters.toggle(filter)
                applyFiltersAndRender()
            })
        }
    }

    private fun applyFiltersAndRender() {
        renderFilterBar()
        val log = engine.log.value
        when (mode) {
            Mode.FOR_YOU -> adapter.submit(forYou(log, latestSeen, latestMatches))
            Mode.LISTS -> {
                val wlData = watchlistStore.data.value
                val activePl = wlData.playlists.firstOrNull { it.id == selectedPlaylistId }
                if (selectedPlaylistId != null && activePl == null) {
                    selectedPlaylistId = null
                    renderFilterBar()
                }
                val listTitles = activePl?.items ?: wlData.watchlist
                heading.text = activePl?.name ?: strings.watchlist
                status.text = "${listTitles.size}"
                val cards = listTitles.map { t ->
                    val v = log.ratings.firstOrNull { it.title.id == t.id }?.verdict
                    val badge = v?.let { AppStrings.verdictLabel(it.name, it.label, strings.language) }.orEmpty()
                    val color = v?.let { RecsColorHelper.verdictColor(it, isLightTheme) }
                    Card(t, badge, kindOf(t), badgeColor = color)
                }
                adapter.submit(cards.ifEmpty { listOf(EmptyList) })
            }
            Mode.RATED -> {
                updateFilterVisibility()
                val rated = log.ratings
                    .filter { RecsFilterHelper.matches(it.title, activeFilters) }
                    .asReversed()
                    .map {
                        Card(
                            it.title,
                            AppStrings.verdictLabel(it.verdict.name, it.verdict.label, strings.language),
                            kindOf(it.title),
                            badgeColor = RecsColorHelper.verdictColor(it.verdict, isLightTheme)
                        )
                    }
                adapter.submit(
                    when {
                        rated.isNotEmpty() -> rated
                        !activeFilters.isAll && log.ratings.isNotEmpty() -> listOf(EmptyFiltered)
                        else -> listOf(Guide)
                    }
                )
            }
            Mode.SEARCH -> Unit
        }
    }

    private fun refresh() {
        loading?.cancel()
        val log = engine.log.value
        when (mode) {
            Mode.FOR_YOU -> {
                heading.text = strings.recsHeading
                val apps = engine.installedServices().keys.joinToString { it.label }.ifEmpty { "popular services" }
                if (adapter.itemCount == 0) {
                    status.visibility = View.VISIBLE
                    status.text = String.format(strings.recsLoading, apps)
                } else {
                    status.visibility = View.GONE
                }
                loading = uiScope.launch {
                    val feed = engine.feed()
                    latestSeen = feed.seen
                    latestMatches = feed.matches
                    renderFilterBar()
                    updateFilterVisibility()
                    adapter.submit(forYou(log, latestSeen, latestMatches))
                    if (feed.matches.isEmpty()) {
                        status.visibility = View.VISIBLE
                        status.text = "No titles could be loaded. Check the internet connection."
                    } else {
                        status.visibility = View.GONE
                    }
                    syncHistories()
                }
            }
            Mode.SEARCH -> {
                heading.text = strings.recsLogWatched
                status.visibility = View.VISIBLE
                status.text = strings.recsSearchPrompt
                adapter.submit(results.map { t ->
                    val v = log.ratings.firstOrNull { it.title.id == t.id }?.verdict
                    val badgeText = v?.let { AppStrings.verdictLabel(it.name, it.label, strings.language) }.orEmpty()
                    Card(t, badgeText, kindOf(t), badgeColor = v?.let { RecsColorHelper.verdictColor(it, isLightTheme) })
                })
            }
            Mode.LISTS -> {
                status.visibility = View.VISIBLE
                applyFiltersAndRender()
            }
            Mode.RATED -> {
                heading.text = strings.recsYourRatings
                status.visibility = if (log.ratings.isEmpty()) View.VISIBLE else View.GONE
                status.text = if (log.ratings.isEmpty()) strings.recsNothingRated else strings.recsSearchPrompt
                applyFiltersAndRender()
            }
        }
    }

    private fun forYou(log: WatchLog, seen: List<SeenGuess>, matches: List<Recommendation>): List<Item> = buildList {
        firstFocusableShelfId = null
        if (log.isEmpty) add(Guide)

        val wlData = watchlistStore.data.value
        val adjusted = WatchlistRecommendationHelper.applyWatchlist(
            seen = seen,
            matches = matches,
            watchlist = wlData.watchlist,
            playlists = wlData.playlists
        )
        val savedIds = adjusted.savedIds

        // Combine adjusted.seen + extra unrated/unsaved titles from log.seen (>= 40% only) into a horizontal peeking rail
        val seenIds = HashSet<String>()
        val seenCards = mutableListOf<Card>()
        adjusted.seen.forEach { s ->
            if (seenCards.size < 12 &&
                s.percent >= WatchlistRecommendationHelper.MIN_SEEN_PERCENT &&
                RecsFilterHelper.matches(s.title, activeFilters) &&
                seenIds.add(s.title.id)
            ) {
                val source = log.seen.firstOrNull { it.title.id == s.title.id }?.source
                seenCards.add(
                    Card(
                        s.title,
                        "${s.percent}%",
                        source?.let { "From $it" } ?: kindOf(s.title),
                        seen = s,
                        badgeColor = RecsColorHelper.percentColor(s.percent, isLightTheme)
                    )
                )
            }
        }
        log.seen
            .sortedWith(compareByDescending<com.projector.launcher.core.recs.SeenTitle> { it.strength }.thenByDescending { it.at })
            .forEach { st ->
                val pct = (st.strength * 100f).toInt().coerceIn(1, 99)
                if (seenCards.size < 12 &&
                    pct >= WatchlistRecommendationHelper.MIN_SEEN_PERCENT &&
                    RecsFilterHelper.matches(st.title, activeFilters) &&
                    !log.isRated(st.title.id) &&
                    st.title.id !in log.notSeen &&
                    st.title.id !in savedIds &&
                    seenIds.add(st.title.id)
                ) {
                    seenCards.add(
                        Card(
                            st.title,
                            "$pct%",
                            "From ${st.source}",
                            seen = SeenGuess(st.title, pct, fromEvidence = true),
                            badgeColor = RecsColorHelper.percentColor(pct, isLightTheme)
                        )
                    )
                }
            }

        if (seenCards.isNotEmpty()) {
            val baseTitle = if (adjusted.seen.any { it.fromEvidence }) strings.recsProbablyWatched else strings.recsHaveYouWatched
            add(Header(baseTitle))
            if (firstFocusableShelfId == null) firstFocusableShelfId = "seen"
            add(Shelf("seen", seenCards))
        }

        val savedWatchlist = wlData.watchlist.filter { RecsFilterHelper.matches(it, activeFilters) }
        if (savedWatchlist.isNotEmpty()) {
            add(Header(strings.watchlist))
            if (firstFocusableShelfId == null) firstFocusableShelfId = "watchlist"
            add(
                Shelf(
                    id = "watchlist",
                    cards = savedWatchlist.take(15).map { t ->
                        val v = log.ratings.firstOrNull { it.title.id == t.id }?.verdict
                        val badge = v?.let { AppStrings.verdictLabel(it.name, it.label, strings.language) }.orEmpty()
                        Card(t, badge, kindOf(t), badgeColor = v?.let { RecsColorHelper.verdictColor(it, isLightTheme) })
                    }
                )
            )
        }

        val filteredMatches = adjusted.matches.filter { RecsFilterHelper.matches(it.title, activeFilters) }

        // "Because you liked <Title>" horizontal peeking shelves
        val likedShelves = RecsSimilarityHelper.buildBecauseYouLikedShelves(log.ratings, filteredMatches)
        likedShelves.forEach { shelf ->
            val shelfId = "liked_${shelf.anchor.title.id}"
            add(Header("${strings.recsBecauseYouLiked} ${shelf.anchor.title.name}"))
            if (firstFocusableShelfId == null) firstFocusableShelfId = shelfId
            add(
                Shelf(
                    id = shelfId,
                    cards = shelf.items.map { rec ->
                        Card(
                            rec.title,
                            "${rec.percent}%",
                            noteFor(rec.title),
                            rec,
                            badgeColor = RecsColorHelper.percentColor(rec.percent, isLightTheme)
                        )
                    }
                )
            )
        }

        if (filteredMatches.isNotEmpty()) {
            add(Header(strings.recsBestMatches))
            filteredMatches.forEach { rec ->
                val similar = RecsSimilarityHelper.findSimilarWatched(rec.title, log.ratings, max = 2)
                val reasonNote = if (similar.isNotEmpty()) {
                    "${strings.recsBecauseYouLiked} ${similar.first().title.name}"
                } else {
                    RecsSimilarityHelper.cardReasonNote(rec, emptyList(), noteFor(rec.title))
                }
                add(
                    Card(
                        rec.title,
                        "${rec.percent}%",
                        reasonNote,
                        rec,
                        badgeColor = RecsColorHelper.percentColor(rec.percent, isLightTheme)
                    )
                )
            }
        } else if (!activeFilters.isAll && seenCards.isEmpty()) {
            add(EmptyFiltered)
        }
    }

    /** Once a day, picks up what was watched since the last import, using the saved sign-in. */
    private fun syncHistories() {
        if (syncStarted) return
        syncStarted = true
        val now = System.currentTimeMillis()
        val due = engine.log.value.connections.filterValues { it in 1 until now - SYNC_EVERY_MS }.keys
            .mapNotNull(StreamingService::forCode)
        if (due.isEmpty()) return
        uiScope.launch {
            for (service in due) {
                val view = PicWebView.create(this@RecommendationsActivity)
                try {
                    view.webViewClient = PicWebView.Client()
                    view.measure(
                        View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY)
                    )
                    view.layout(0, 0, 1280, 720)
                    val entries = HistoryReader(view, service).read()
                    if (entries == null) engine.update { it.copy(connections = it.connections + (service.code to 0L)) }
                    else engine.importHistory(service, entries) { _, _ -> }
                } finally {
                    view.destroy()
                }
            }
        }
    }

    private fun kindOf(t: Title) = listOfNotNull(if (t.isSeries) "Series" else "Movie", t.year?.toString()).joinToString(" · ")

    private fun noteFor(t: Title): String {
        val service = engine.installedServices().keys.firstOrNull { it.code in t.services }
        return listOfNotNull(service?.label, t.year?.toString()).joinToString(" · ").ifEmpty { kindOf(t) }
    }

    private fun runSearch(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        status.text = if (strings.language.code == "fr") "Recherche…" else "Searching…"
        loading?.cancel()
        loading = uiScope.launch {
            results = withContext(Dispatchers.IO) { engine.catalog.search(clean) }
            val log = engine.log.value
            val cards = results.map { t ->
                val v = log.ratings.firstOrNull { it.title.id == t.id }?.verdict
                val badgeText = v?.let { AppStrings.verdictLabel(it.name, it.label, strings.language) }.orEmpty()
                Card(t, badgeText, kindOf(t), badgeColor = v?.let { RecsColorHelper.verdictColor(it, isLightTheme) })
            }
            adapter.submit(cards)
            if (results.isEmpty()) {
                status.text = "${strings.searchNoResults}: “$clean”"
            } else {
                status.text = "${results.size} · “$clean”"
            }
        }
    }

    private fun openCard(card: Card) {
        reactedThisVisit.add(card.title.id)
        impressions.clear(card.title.id)
        if (card.recommendation != null) {
            showDialog(card.title, card)
            return
        }
        uiScope.launch { showDialog(withContext(Dispatchers.IO) { engine.catalog.details(card.title) }, card) }
    }

    private fun showDialog(title: Title, card: Card) {
        if (isFinishing || dialog?.isShowing == true) return
        dialog = RatingDialog(
            activity = this,
            title = title,
            recommendation = card.recommendation,
            seenPercent = card.seen?.percent,
            allMatches = latestMatches
        ).also { it.show() }
    }

    override fun onDestroy() {
        dialog?.dismiss()
        uiScope.cancel()
        PosterLoader.clear()
        super.onDestroy()
    }

    private inner class CardAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private var items: List<Item> = emptyList()

        init {
            setHasStableIds(true)
        }

        fun submit(next: List<Item>) {
            items = next
            notifyDataSetChanged()
        }

        fun isCard(position: Int) = items.getOrNull(position) is Card

        // The same title can be in both rows, so each row has its own id range.
        override fun getItemId(position: Int) = when (val item = items[position]) {
            is Card -> item.title.id.drop(2).toLong() + if (item.seen != null) SEEN_IDS else 0L
            is Header -> -2L - item.text.hashCode().toLong().and(0xFFFFFFFFL)
            is Shelf -> -1_000_000L - item.id.hashCode().toLong().and(0xFFFFFL)
            EmptyFiltered -> -3L
            EmptyList -> -4L
            Guide -> -1L
        }

        override fun getItemCount() = items.size

        override fun getItemViewType(position: Int) = when (items[position]) {
            is Card -> 0
            is Header -> 1
            is Shelf -> 3
            EmptyFiltered -> 4
            EmptyList -> 5
            Guide -> 2
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder = when (viewType) {
            0 -> CardHolder(LinearLayout(parent.context))
            1 -> HeaderHolder(RecsUi.text(parent.context, "", 17f, pal.text, bold = true))
            3 -> ShelfHolder(RecyclerView(parent.context))
            4 -> object : RecyclerView.ViewHolder(buildEmptyFiltered()) {}
            5 -> object : RecyclerView.ViewHolder(buildEmptyList()) {}
            else -> object : RecyclerView.ViewHolder(buildGuide()) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val item = items[position]) {
                is Card -> (holder as CardHolder).bind(item)
                is Header -> (holder as HeaderHolder).label.text = item.text
                is Shelf -> (holder as ShelfHolder).bind(item.id, item.cards)
                EmptyFiltered, EmptyList, Guide -> Unit
            }
        }

        override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
            when (holder) {
                is CardHolder -> holder.recycle()
                is ShelfHolder -> holder.recycle()
            }
        }
    }

    private inner class ShelfHolder(private val rail: RecyclerView) : RecyclerView.ViewHolder(rail) {
        private val d = resources.displayMetrics.density
        private val cardWidthPx = ((resources.displayMetrics.widthPixels - (80 * d)) / 4.45f)
            .toInt()
            .coerceIn((140 * d).toInt(), (195 * d).toInt())
        private val shelfAdapter = ShelfAdapter(cardWidthPx)

        init {
            rail.layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            rail.layoutManager = FocusLockedHorizontalLayoutManager(rail.context)
            rail.adapter = shelfAdapter
            rail.isFocusable = false
            rail.setItemViewCacheSize(6)
            rail.itemAnimator = null
            rail.clipToPadding = false
            // Clean half-card peek on the right edge with NO vertical dark fading-edge cut!
            rail.isHorizontalFadingEdgeEnabled = false
            rail.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            rail.setPadding(0, (2 * d).toInt(), 0, (6 * d).toInt())
        }

        fun bind(shelfId: String, cards: List<Card>) {
            shelfAdapter.submit(shelfId, cards)
        }

        fun recycle() {
            shelfAdapter.submit("", emptyList())
        }
    }

    private inner class ShelfAdapter(private val cardWidthPx: Int) : RecyclerView.Adapter<CardHolder>() {
        private var shelfId: String = ""
        private var cards: List<Card> = emptyList()

        fun submit(shelfId: String, next: List<Card>) {
            this.shelfId = shelfId
            cards = next
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = cards.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CardHolder {
            return CardHolder(LinearLayout(parent.context), fixedWidthPx = cardWidthPx)
        }

        override fun onBindViewHolder(holder: CardHolder, position: Int) {
            val card = cards[position]
            if (shelfId == "seen") {
                shownSeenThisVisit[card.title.id] = card.seen?.fromEvidence == true
            }
            holder.bind(card)
            holder.itemView.setOnKeyListener { v, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN) {
                    when {
                        keyCode == KeyEvent.KEYCODE_DPAD_UP && shelfId == firstFocusableShelfId -> {
                            val target = (if (filterScroll.visibility == View.VISIBLE) filterRow.getChildAt(0) else null) ?: btnForYou
                            target.requestFocus()
                            true
                        }
                        keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && position == cards.lastIndex -> {
                            v.animate().cancel()
                            v.animate().translationX(-6f * resources.displayMetrics.density).setDuration(80L)
                                .withEndAction { v.animate().translationX(0f).setDuration(120L).start() }
                                .start()
                            true
                        }
                        keyCode == KeyEvent.KEYCODE_DPAD_LEFT && position == 0 -> {
                            v.animate().cancel()
                            v.animate().translationX(6f * resources.displayMetrics.density).setDuration(80L)
                                .withEndAction { v.animate().translationX(0f).setDuration(120L).start() }
                                .start()
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
        }

        override fun onViewRecycled(holder: CardHolder) {
            holder.recycle()
        }
    }

    private class HeaderHolder(val label: TextView) : RecyclerView.ViewHolder(label) {
        init {
            val d = label.resources.displayMetrics.density
            label.layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            label.setPadding((7 * d).toInt(), (14 * d).toInt(), 0, (4 * d).toInt())
        }
    }

    private fun showCreatePlaylistDialog() {
        val input = EditText(this).apply {
            hint = strings.playlistNameHint
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        }
        AlertDialog.Builder(this)
            .setTitle(strings.createPlaylistTitle)
            .setView(input)
            .setPositiveButton(strings.apply) { _, _ ->
                val created = watchlistStore.createPlaylist(input.text?.toString().orEmpty())
                if (created != null) {
                    selectedPlaylistId = created.id
                    applyFiltersAndRender()
                }
            }
            .setNegativeButton(strings.close, null)
            .show()
    }

    private fun showRenamePlaylistDialog(pl: TitlePlaylist) {
        val input = EditText(this).apply {
            setText(pl.name)
            selectAll()
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        }
        AlertDialog.Builder(this)
            .setTitle(strings.renamePlaylist)
            .setView(input)
            .setPositiveButton(strings.apply) { _, _ ->
                watchlistStore.renamePlaylist(pl.id, input.text?.toString().orEmpty())
                applyFiltersAndRender()
            }
            .setNegativeButton(strings.close, null)
            .show()
    }

    private fun confirmDeletePlaylist(pl: TitlePlaylist) {
        AlertDialog.Builder(this)
            .setTitle("${strings.deletePlaylist}: ${pl.name}?")
            .setPositiveButton(strings.deletePlaylist) { _, _ ->
                watchlistStore.deletePlaylist(pl.id)
                selectedPlaylistId = null
                applyFiltersAndRender()
            }
            .setNegativeButton(strings.close, null)
            .show()
    }

    private fun buildEmptyList(): View {
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val msg = if (selectedPlaylistId == null) strings.watchlistEmpty else strings.playlistEmpty
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = RecsUi.rounded(if (isGlassStyle && !isLightTheme) Color.argb(120, 24, 34, 52) else pal.surface, 16 * d)
            setPadding(dp(24), dp(24), dp(24), dp(24))
            layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(7), dp(14), dp(7), dp(6)) }
            addView(RecsUi.text(context, msg, 14.5f, pal.text, bold = true).apply { gravity = Gravity.CENTER })
            addView(
                RecsUi.button(context, strings.recsForYou, primary = true) { show(Mode.FOR_YOU) },
                RecsUi.wrap(top = dp(12))
            )
        }
    }

    private fun buildEmptyFiltered(): View {
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val msg = if (strings.language.code == "fr") "Aucun titre ne correspond à ces filtres." else "No titles match these filters."
        val btnText = if (strings.language.code == "fr") "Effacer les filtres" else "Clear filters"
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = RecsUi.rounded(if (isGlassStyle && !isLightTheme) Color.argb(120, 24, 34, 52) else pal.surface, 16 * d)
            setPadding(dp(24), dp(24), dp(24), dp(24))
            layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(7), dp(14), dp(7), dp(6)) }
            addView(RecsUi.text(context, msg, 15.5f, pal.text, bold = true))
            addView(
                RecsUi.button(context, btnText, primary = true) {
                    activeFilters = activeFilters.clear()
                    applyFiltersAndRender()
                },
                RecsUi.wrap(top = dp(12))
            )
        }
    }

    /** Shown while nothing is logged yet. */
    private fun buildGuide(): View {
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = RecsUi.rounded(Color.rgb(24, 30, 40), 16 * d)
            setPadding(dp(22), dp(18), dp(22), dp(18))
            layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(7), dp(6), dp(7), dp(6)) }
            addView(RecsUi.text(context, "Nothing logged yet. Here is how to start", 18f, Color.WHITE, bold = true))
            addView(
                RecsUi.text(
                    context,
                    "• Choose a title below that you've seen and say how it was.\n" +
                        "• Search for anything else you've watched.\n" +
                        "• Connect Netflix, Prime Video or Crunchyroll to import your history.",
                    13.5f, RecsUi.MUTED
                ).apply {
                    setLineSpacing(0f, 1.25f)
                    setPadding(0, dp(6), 0, dp(12))
                }
            )
            addView(LinearLayout(context).apply {
                addView(RecsUi.button(context, "Search a title", primary = true) { show(Mode.SEARCH) }, RecsUi.wrap(end = dp(8)))
                addView(RecsUi.button(context, "Connect apps") {
                    setResult(RESULT_OPEN_SETTINGS)
                    finish()
                })
            })
        }
    }

    private inner class CardHolder(
        private val box: LinearLayout,
        fixedWidthPx: Int = MATCH_PARENT
    ) : RecyclerView.ViewHolder(box) {
        private val d = resources.displayMetrics.density
        private val poster = ImageView(box.context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = RecsUi.rounded(pal.surface, 10 * d)
            clipToOutline = true
        }
        private val badge = RecsUi.text(box.context, "", 11.5f, pal.accent, bold = true).apply {
            maxLines = 1
        }
        private val name = oneLine(13.5f, pal.text).apply {
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        private val note = oneLine(11f, pal.muted)
        private var job: Job? = null

        init {
            val pad = (7 * d).toInt()
            box.orientation = LinearLayout.VERTICAL
            box.gravity = Gravity.START
            box.layoutParams = RecyclerView.LayoutParams(fixedWidthPx, WRAP_CONTENT).apply {
                if (fixedWidthPx != MATCH_PARENT) marginEnd = (6 * d).toInt()
            }
            box.setPadding(pad, pad, pad, pad)
            box.isFocusable = true
            box.isClickable = true
            val titleRow = LinearLayout(box.context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(name, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                addView(badge, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = (6 * d).toInt() })
            }
            box.addView(poster, LinearLayout.LayoutParams(MATCH_PARENT, (190 * d).toInt()).apply { bottomMargin = pad })
            box.addView(titleRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            box.addView(note)
            box.setOnFocusChangeListener { v, focused ->
                v.background = if (focused) RecsUi.rounded(pal.surfaceFocus, 14 * d) else null
                FluidViewPhysics.springScale(v, if (focused) 1.04f else 1f)
            }
        }

        private fun oneLine(size: Float, color: Int) = RecsUi.text(box.context, "", size, color).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        fun bind(card: Card) {
            badge.text = card.badge
            badge.visibility = if (card.badge.isBlank()) View.GONE else View.VISIBLE
            badge.setTextColor(card.badgeColor ?: pal.accent)
            name.text = card.title.name
            note.text = card.note
            box.contentDescription = "${card.title.name}, ${card.badge}, ${card.note}"
            box.setOnClickListener { openCard(card) }
            job?.cancel()
            poster.setImageBitmap(PosterLoader.cached(card.title.poster))
            job = uiScope.launch { PosterLoader.load(card.title.poster)?.let(poster::setImageBitmap) }
        }

        fun recycle() {
            job?.cancel()
            poster.setImageDrawable(null)
        }
    }

    companion object {
        /** Asks the home screen to open the Taste & Watching settings. */
        const val RESULT_OPEN_SETTINGS = RESULT_FIRST_USER
        const val EXTRA_LOG = "log"
        private const val SYNC_EVERY_MS = 24 * 3_600_000L
        private const val SEEN_IDS = 1L shl 40
        private const val COLUMNS = 6
        private const val PERSONAL_AFTER = 5
    }
}
