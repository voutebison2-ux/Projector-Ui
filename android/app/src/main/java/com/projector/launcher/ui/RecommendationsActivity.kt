package com.projector.launcher.ui

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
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
import androidx.recyclerview.widget.RecyclerView
import com.projector.launcher.core.color.ColorManager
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

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var engine: RecommendationEngine
    private lateinit var heading: TextView
    private lateinit var status: TextView
    private lateinit var search: EditText
    private lateinit var grid: RecyclerView
    private val adapter = CardAdapter()
    private var mode = Mode.FOR_YOU
    private var results: List<Title> = emptyList()
    private var loading: Job? = null
    private var dialog: RatingDialog? = null
    private var syncStarted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
        heading = RecsUi.text(this, "", 24f, Color.WHITE, bold = true)
        status = RecsUi.text(this, "", 12.5f, RecsUi.MUTED)
        search = EditText(this).apply {
            hint = "Movie or series you watched"
            setHintTextColor(RecsUi.MUTED)
            setTextColor(Color.WHITE)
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
        val connect = RecsUi.button(this, "Connect apps") {
            setResult(RESULT_OPEN_SETTINGS)
            finish()
        }
        val bar = LinearLayout(this).apply {
            addView(RecsUi.button(context, "For you") { show(Mode.FOR_YOU) }, RecsUi.wrap(end = dp(8)))
            addView(RecsUi.button(context, "Log something you watched") { show(Mode.SEARCH) }, RecsUi.wrap(end = dp(8)))
            addView(RecsUi.button(context, "Your ratings") { show(Mode.RATED) }, RecsUi.wrap(end = dp(8)))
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
            setBackgroundColor(Color.rgb(13, 16, 22))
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

    private fun show(next: Mode) {
        mode = next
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
                heading.text = "Recommended for you"
                val count = log.ratings.count { it.verdict != Verdict.NOT_INTERESTED }
                val apps = engine.installedServices().keys.joinToString { it.label }.ifEmpty { "popular services" }
                val stage = if (count < PERSONAL_AFTER) {
                    "Rate ${PERSONAL_AFTER - count} more you've seen for personal matches."
                } else {
                    "Based on your $count ratings."
                }
                if (adapter.itemCount == 0) status.text = "Finding titles on $apps…"
                loading = uiScope.launch {
                    val feed = engine.feed()
                    adapter.submit(forYou(log, feed.seen, feed.matches))
                    status.text = if (feed.matches.isEmpty()) "No titles could be loaded. Check the internet connection." else "From $apps. $stage"
                    syncHistories()
                }
            }
            Mode.SEARCH -> {
                heading.text = "Log something you watched"
                status.text = "Search, then choose the title to rate it."
                adapter.submit(results.map { t ->
                    val verdict = log.ratings.firstOrNull { it.title.id == t.id }?.verdict
                    Card(t, verdict?.label ?: "Rate", kindOf(t))
                })
            }
            Mode.RATED -> {
                heading.text = "Your ratings"
                status.text = if (log.ratings.isEmpty()) "Nothing rated yet." else "Choose a title to change its rating."
                val rated = log.ratings.asReversed().map { Card(it.title, it.verdict.label, kindOf(it.title)) }
                adapter.submit(rated.ifEmpty { listOf(Guide) })
            }
        }
    }

    private fun forYou(log: WatchLog, seen: List<SeenGuess>, matches: List<Recommendation>): List<Item> = buildList {
        if (log.isEmpty) add(Guide)
        if (seen.isNotEmpty()) {
            add(Header(if (seen.any { it.fromEvidence }) "Probably watched. How were they?" else "Have you seen these?"))
            seen.forEach { s ->
                val source = log.seen.firstOrNull { it.title.id == s.title.id }?.source
                add(Card(s.title, "${s.percent}% likely seen", source?.let { "From $it" } ?: kindOf(s.title), seen = s))
            }
        }
        if (matches.isNotEmpty()) {
            add(Header("Best matches"))
            matches.forEach { add(Card(it.title, "${it.percent}% match", noteFor(it.title), it)) }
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
            Guide -> -1L
        }

        override fun getItemCount() = items.size

        override fun getItemViewType(position: Int) = when (items[position]) {
            is Card -> 0
            is Header -> 1
            Guide -> 2
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder = when (viewType) {
            0 -> CardHolder(LinearLayout(parent.context))
            1 -> HeaderHolder(RecsUi.text(parent.context, "", 17f, Color.WHITE, bold = true))
            else -> object : RecyclerView.ViewHolder(buildGuide()) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val item = items[position]) {
                is Card -> (holder as CardHolder).bind(item)
                is Header -> (holder as HeaderHolder).label.text = item.text
                Guide -> Unit
            }
        }

        override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
            (holder as? CardHolder)?.recycle()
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

    private inner class CardHolder(private val box: LinearLayout) : RecyclerView.ViewHolder(box) {
        private val d = resources.displayMetrics.density
        private val poster = ImageView(box.context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = RecsUi.rounded(Color.rgb(35, 41, 54), 10 * d)
            clipToOutline = true
        }
        private val badge = RecsUi.text(box.context, "", 13.5f, RecsUi.ACCENT, bold = true)
        private val name = oneLine(13f, Color.WHITE)
        private val note = oneLine(11f, RecsUi.MUTED)
        private var job: Job? = null

        init {
            val pad = (7 * d).toInt()
            box.orientation = LinearLayout.VERTICAL
            box.gravity = Gravity.START
            box.layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            box.setPadding(pad, pad, pad, pad)
            box.isFocusable = true
            box.isClickable = true
            box.addView(poster, LinearLayout.LayoutParams(MATCH_PARENT, (190 * d).toInt()).apply { bottomMargin = pad })
            box.addView(badge)
            box.addView(name)
            box.addView(note)
            box.setOnFocusChangeListener { v, focused ->
                v.background = if (focused) RecsUi.rounded(Color.rgb(46, 58, 72), 14 * d) else null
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
