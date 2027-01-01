package com.projector.launcher.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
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
import com.projector.launcher.core.recs.Title
import com.projector.launcher.core.recs.Verdict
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

    private class Card(val title: Title, val badge: String, val note: String, val recommendation: Recommendation?)

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var engine: RecommendationEngine
    private lateinit var heading: TextView
    private lateinit var status: TextView
    private lateinit var search: EditText
    private lateinit var tracking: TextView
    private lateinit var grid: RecyclerView
    private val adapter = CardAdapter()
    private var mode = Mode.FOR_YOU
    private var results: List<Title> = emptyList()
    private var loading: Job? = null
    private var dialog: RatingDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = RecommendationEngine.get(this)
        val root = buildLayout()
        setContentView(root)
        ColorLayer.attach(root, uiScope, ColorManager.get(this))
        show(Mode.FOR_YOU)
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
        tracking = RecsUi.button(this, "") { openTrackingSettings() }
        val bar = LinearLayout(this).apply {
            addView(RecsUi.button(context, "For you") { show(Mode.FOR_YOU) }, RecsUi.wrap(end = dp(8)))
            addView(RecsUi.button(context, "Log something you watched") { show(Mode.SEARCH) }, RecsUi.wrap(end = dp(8)))
            addView(RecsUi.button(context, "Your ratings") { show(Mode.RATED) }, RecsUi.wrap(end = dp(8)))
            addView(tracking)
        }
        grid = RecyclerView(this).apply {
            layoutManager = GridLayoutManager(context, COLUMNS)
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
        tracking.text = if (engine.canDetectPlayback()) "Auto-detect: on" else "Auto-detect: off"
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
                    val list = engine.recommend()
                    adapter.submit(list.map { r ->
                        Card(r.title, "${r.percent}% match", noteFor(r.title), r)
                    })
                    status.text = if (list.isEmpty()) "No titles could be loaded. Check the internet connection." else "From $apps. $stage"
                }
            }
            Mode.SEARCH -> {
                heading.text = "Log something you watched"
                status.text = "Search, then choose the title to rate it."
                adapter.submit(results.map { t ->
                    val verdict = log.ratings.firstOrNull { it.title.id == t.id }?.verdict
                    Card(t, verdict?.label ?: "Rate", kindOf(t), null)
                })
            }
            Mode.RATED -> {
                heading.text = "Your ratings"
                status.text = if (log.ratings.isEmpty()) "Nothing rated yet." else "Choose a title to change its rating."
                adapter.submit(log.ratings.asReversed().map { Card(it.title, it.verdict.label, kindOf(it.title), null) })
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
            showDialog(card.title, card.recommendation)
            return
        }
        uiScope.launch { showDialog(withContext(Dispatchers.IO) { engine.catalog.details(card.title) }, null) }
    }

    private fun showDialog(title: Title, recommendation: Recommendation?) {
        if (isFinishing || dialog?.isShowing == true) return
        dialog = RatingDialog(this, title, recommendation).also { it.show() }
    }

    private fun openTrackingSettings() {
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            RecsUi.toast(this, "Allow Projector Launcher so it can see when a movie or episode ends.")
        } catch (_: ActivityNotFoundException) {
            RecsUi.toast(this, "This projector hides that setting. Run tools/enable-watch-detection.ps1 on a PC.")
        }
    }

    override fun onDestroy() {
        dialog?.dismiss()
        uiScope.cancel()
        PosterLoader.clear()
        super.onDestroy()
    }

    private inner class CardAdapter : RecyclerView.Adapter<CardHolder>() {
        private var cards: List<Card> = emptyList()

        init {
            setHasStableIds(true)
        }

        fun submit(next: List<Card>) {
            cards = next
            notifyDataSetChanged()
        }

        override fun getItemId(position: Int) = cards[position].title.id.drop(2).toLong()
        override fun getItemCount() = cards.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = CardHolder(LinearLayout(parent.context))
        override fun onBindViewHolder(holder: CardHolder, position: Int) = holder.bind(cards[position])
        override fun onViewRecycled(holder: CardHolder) = holder.recycle()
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
        private const val COLUMNS = 6
        private const val PERSONAL_AFTER = 5
    }
}
