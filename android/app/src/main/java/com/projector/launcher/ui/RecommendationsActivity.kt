package com.projector.launcher.ui

import android.app.Activity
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
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.projector.launcher.core.DisplayPrefsStore
import com.projector.launcher.core.color.ColorManager
import com.projector.launcher.core.i18n.AppStrings
import com.projector.launcher.core.i18n.PicStrings
import com.projector.launcher.core.recs.Recommendation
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

    private enum class Mode { FOR_YOU, SEARCH, RATED }

    private sealed interface Item
    private class Header(val text: String) : Item
    private object Guide : Item
    private class Card(
        val title: Title,
        val badge: String,
        val note: String,
        val recommendation: Recommendation? = null,
        val seen: SeenGuess? = null
    ) : Item
    private class Shelf(val id: String, val cards: List<Card>) : Item

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var engine: RecommendationEngine
    private lateinit var strings: PicStrings
    private lateinit var pal: RecsPalette
    private lateinit var heading: TextView
    private lateinit var status: TextView
    private lateinit var search: EditText
    private lateinit var btnForYou: TextView
    private lateinit var btnLogWatched: TextView
    private lateinit var btnYourRatings: TextView
    private lateinit var grid: RecyclerView
    private val adapter = CardAdapter()
    private var mode = Mode.FOR_YOU
    private var results: List<Title> = emptyList()
    private var loading: Job? = null
    private var dialog: RatingDialog? = null
    private var syncStarted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = DisplayPrefsStore(this).load()
        strings = AppStrings.of(prefs.language)
        pal = RecsUi.palette(prefs.themeMode)
        engine = RecommendationEngine.get(this)
        val root = buildLayout()
        setContentView(root)
        ColorLayer.attach(root, uiScope, ColorManager.get(this))
        show(if (intent.getBooleanExtra(EXTRA_LOG, false)) Mode.SEARCH else Mode.FOR_YOU)
        uiScope.launch { engine.log.drop(1).collect { refresh() } }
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
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            visibility = View.GONE
            setOnEditorActionListener { _, _, _ ->
                runSearch(text.toString())
                true
            }
        }
        val back = RecsUi.button(this, "← ${strings.back}") { handleBack() }
        btnForYou = RecsUi.button(this, strings.recsForYou, primary = true) { show(Mode.FOR_YOU) }
        btnLogWatched = RecsUi.button(this, strings.recsLogWatched) { show(Mode.SEARCH) }
        btnYourRatings = RecsUi.button(this, strings.recsYourRatings) { show(Mode.RATED) }
        val connect = RecsUi.button(this, strings.recsConnectApps) {
            setResult(RESULT_OPEN_SETTINGS)
            finish()
        }
        val bar = LinearLayout(this).apply {
            addView(back, RecsUi.wrap(end = dp(10)))
            addView(btnForYou, RecsUi.wrap(end = dp(8)))
            addView(btnLogWatched, RecsUi.wrap(end = dp(8)))
            addView(btnYourRatings, RecsUi.wrap(end = dp(8)))
            addView(connect)
        }
        grid = RecyclerView(this).apply {
            layoutManager = GridLayoutManager(context, COLUMNS).apply {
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
            setBackgroundColor(pal.bg)
            setPadding(dp(40), dp(24), dp(40), 0)
            addView(heading)
            addView(status, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(12) })
            addView(bar)
            addView(search, LinearLayout.LayoutParams(dp(420), WRAP_CONTENT).apply { topMargin = dp(8) })
            addView(grid, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply { topMargin = dp(6) })
        }
    }

    override fun onResume() {
        super.onResume()
        if (mode == Mode.FOR_YOU) engine.update { it.returned(System.currentTimeMillis()) }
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
        style(btnLogWatched, mode == Mode.SEARCH)
        style(btnYourRatings, mode == Mode.RATED)
    }

    private fun show(next: Mode) {
        mode = next
        updateTabHighlight()
        search.visibility = if (next == Mode.SEARCH) View.VISIBLE else View.GONE
        if (next == Mode.SEARCH) {
            results = emptyList()
            search.setText("")
            search.requestFocus()
        }
        adapter.submit(emptyList())
        refresh()
    }

    private fun refresh() {
        loading?.cancel()
        val log = engine.log.value
        when (mode) {
            Mode.FOR_YOU -> {
                heading.text = strings.recsHeading
                val count = log.ratings.count { it.verdict != Verdict.NOT_INTERESTED }
                val apps = engine.installedServices().keys.joinToString { it.label }.ifEmpty { "popular services" }
                val stage = if (count < PERSONAL_AFTER) {
                    String.format(strings.recsRateMore, PERSONAL_AFTER - count)
                } else {
                    String.format(strings.recsBasedOn, count)
                }
                if (adapter.itemCount == 0) status.text = String.format(strings.recsLoading, apps)
                loading = uiScope.launch {
                    val feed = engine.feed()
                    adapter.submit(forYou(log, feed.seen, feed.matches))
                    status.text = if (feed.matches.isEmpty()) "No titles could be loaded. Check the internet connection." else "$apps · $stage"
                    syncHistories()
                }
            }
            Mode.SEARCH -> {
                heading.text = strings.recsLogWatched
                status.text = strings.recsSearchPrompt
                adapter.submit(results.map { t ->
                    val v = log.ratings.firstOrNull { it.title.id == t.id }?.verdict
                    val badgeText = v?.let { AppStrings.verdictLabel(it.name, it.label, strings.language) }
                        ?: if (strings.language.code == "fr") "Noter" else "Rate"
                    Card(t, badgeText, kindOf(t))
                })
            }
            Mode.RATED -> {
                heading.text = strings.recsYourRatings
                status.text = if (log.ratings.isEmpty()) strings.recsNothingRated else strings.recsSearchPrompt
                val rated = log.ratings.asReversed().map {
                    Card(it.title, AppStrings.verdictLabel(it.verdict.name, it.verdict.label, strings.language), kindOf(it.title))
                }
                adapter.submit(rated.ifEmpty { listOf(Guide) })
            }
        }
    }

    private fun forYou(log: WatchLog, seen: List<SeenGuess>, matches: List<Recommendation>): List<Item> = buildList {
        if (log.isEmpty) add(Guide)

        // Combine feed.seen + extra unrated titles from log.seen into a horizontal peeking rail
        val seenIds = HashSet<String>()
        val seenCards = mutableListOf<Card>()
        seen.forEach { s ->
            if (seenCards.size < 12 && seenIds.add(s.title.id)) {
                val source = log.seen.firstOrNull { it.title.id == s.title.id }?.source
                seenCards.add(
                    Card(
                        s.title,
                        "${s.percent}% likely seen",
                        source?.let { "From $it" } ?: kindOf(s.title),
                        seen = s
                    )
                )
            }
        }
        log.seen
            .sortedWith(compareByDescending<com.projector.launcher.core.recs.SeenTitle> { it.strength }.thenByDescending { it.at })
            .forEach { st ->
                if (seenCards.size < 12 && !log.isRated(st.title.id) && st.title.id !in log.notSeen && seenIds.add(st.title.id)) {
                    val pct = (st.strength * 100f).toInt().coerceIn(1, 99)
                    seenCards.add(
                        Card(
                            st.title,
                            "$pct% likely seen",
                            "From ${st.source}",
                            seen = SeenGuess(st.title, pct, fromEvidence = true)
                        )
                    )
                }
            }

        if (seenCards.isNotEmpty()) {
            val baseTitle = if (seen.any { it.fromEvidence }) strings.recsProbablyWatched else strings.recsHaveYouWatched
            val scrollHint = if (seenCards.size > 4) "  ·  ${strings.recsScrollHint}" else ""
            add(Header("$baseTitle$scrollHint"))
            add(Shelf("seen", seenCards))
        }

        // "Because you liked <Title>" horizontal peeking shelves
        val likedShelves = RecsSimilarityHelper.buildBecauseYouLikedShelves(log.ratings, matches)
        likedShelves.forEach { shelf ->
            val scrollHint = if (shelf.items.size > 4) "  ·  ${strings.recsScrollHint}" else ""
            add(Header("${strings.recsBecauseYouLiked} ${shelf.anchor.title.name}$scrollHint"))
            add(
                Shelf(
                    id = "liked_${shelf.anchor.title.id}",
                    cards = shelf.items.map { rec ->
                        Card(rec.title, "${rec.percent}% ${strings.recsMatchPct}", noteFor(rec.title), rec)
                    }
                )
            )
        }

        if (matches.isNotEmpty()) {
            add(Header(strings.recsBestMatches))
            matches.forEach { rec ->
                val similar = RecsSimilarityHelper.findSimilarWatched(rec.title, log.ratings, max = 2)
                val reasonNote = if (similar.isNotEmpty()) {
                    "${strings.recsBecauseYouLiked} ${similar.first().title.name}"
                } else {
                    RecsSimilarityHelper.cardReasonNote(rec, emptyList(), noteFor(rec.title))
                }
                add(Card(rec.title, "${rec.percent}% ${strings.recsMatchPct}", reasonNote, rec))
            }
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
        if (query.isBlank()) return
        status.text = "Searching…"
        loading?.cancel()
        loading = uiScope.launch {
            results = withContext(Dispatchers.IO) { engine.catalog.search(query) }
            refresh()
            if (results.isEmpty()) status.text = "Nothing found for “$query”." else grid.post { grid.getChildAt(0)?.requestFocus() }
        }
    }

    private fun openCard(card: Card) {
        if (card.recommendation != null) {
            showDialog(card.title, card)
            return
        }
        uiScope.launch { showDialog(withContext(Dispatchers.IO) { engine.catalog.details(card.title) }, card) }
    }

    private fun showDialog(title: Title, card: Card) {
        if (isFinishing || dialog?.isShowing == true) return
        dialog = RatingDialog(this, title, card.recommendation, seenPercent = card.seen?.percent).also { it.show() }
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
            Guide -> -1L
        }

        override fun getItemCount() = items.size

        override fun getItemViewType(position: Int) = when (items[position]) {
            is Card -> 0
            is Header -> 1
            is Shelf -> 3
            Guide -> 2
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder = when (viewType) {
            0 -> CardHolder(LinearLayout(parent.context))
            1 -> HeaderHolder(RecsUi.text(parent.context, "", 17f, pal.text, bold = true))
            3 -> ShelfHolder(RecyclerView(parent.context))
            else -> object : RecyclerView.ViewHolder(buildGuide()) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val item = items[position]) {
                is Card -> (holder as CardHolder).bind(item)
                is Header -> (holder as HeaderHolder).label.text = item.text
                is Shelf -> (holder as ShelfHolder).bind(item.cards)
                Guide -> Unit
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
            rail.layoutManager = LinearLayoutManager(rail.context, LinearLayoutManager.HORIZONTAL, false)
            rail.adapter = shelfAdapter
            rail.clipToPadding = false
            rail.isHorizontalFadingEdgeEnabled = true
            rail.setFadingEdgeLength((36 * d).toInt())
            rail.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            rail.setPadding(0, (2 * d).toInt(), (28 * d).toInt(), (6 * d).toInt())
        }

        fun bind(cards: List<Card>) {
            shelfAdapter.submit(cards)
        }

        fun recycle() {
            shelfAdapter.submit(emptyList())
        }
    }

    private inner class ShelfAdapter(private val cardWidthPx: Int) : RecyclerView.Adapter<CardHolder>() {
        private var cards: List<Card> = emptyList()

        fun submit(next: List<Card>) {
            cards = next
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = cards.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CardHolder {
            return CardHolder(LinearLayout(parent.context), fixedWidthPx = cardWidthPx)
        }

        override fun onBindViewHolder(holder: CardHolder, position: Int) {
            holder.bind(cards[position])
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
        private val badge = RecsUi.text(box.context, "", 13.5f, pal.accent, bold = true)
        private val name = oneLine(13f, pal.text)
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
            box.addView(poster, LinearLayout.LayoutParams(MATCH_PARENT, (190 * d).toInt()).apply { bottomMargin = pad })
            box.addView(badge)
            box.addView(name)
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
