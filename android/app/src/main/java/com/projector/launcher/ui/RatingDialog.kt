package com.projector.launcher.ui

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.projector.launcher.core.color.ColorManager
import com.projector.launcher.core.recs.Recommendation
import com.projector.launcher.core.recs.RecommendationEngine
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
    private val seenPercent: Int? = null
) : Dialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine = RecommendationEngine.get(activity)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window?.setBackgroundDrawable(ColorDrawable(Color.argb(250, 8, 11, 17)))
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val poster = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = RecsUi.rounded(Color.rgb(35, 41, 54), 12 * d)
            clipToOutline = true
        }
        scope.launch { PosterLoader.load(title.poster)?.let(poster::setImageBitmap) }

        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val kind = if (title.isSeries) "Series" else "Movie"
        if (askedAfterWatching) column.addView(RecsUi.text(context, "How was it?", 15f, RecsUi.ACCENT, bold = true))
        column.addView(RecsUi.text(context, title.name, 27f, Color.WHITE, bold = true).apply { maxLines = 2 })
        column.addView(
            RecsUi.text(
                context,
                (listOfNotNull(kind, title.year?.toString()) + title.genres.take(3)).joinToString(" · "),
                13f, RecsUi.MUTED
            )
        )
        recommendation?.let { r ->
            val why = if (r.reasons.isEmpty()) "" else "  Because you like ${r.reasons.joinToString(" and ")}"
            column.addView(
                RecsUi.text(context, "${r.percent}% match.$why", 15f, RecsUi.ACCENT, bold = true).apply { setPadding(0, dp(10), 0, 0) }
            )
        }
        seenPercent?.let {
            column.addView(
                RecsUi.text(context, "$it% chance you've seen this", 15f, RecsUi.ACCENT, bold = true).apply { setPadding(0, dp(10), 0, 0) }
            )
        }
        if (!askedAfterWatching) {
            val similarWatched = RecsSimilarityHelper.findSimilarWatched(title, engine.log.value.ratings, max = 3)
            if (similarWatched.isNotEmpty()) {
                column.addView(
                    RecsUi.text(
                        context,
                        "Similar to what you watched: ${similarWatched.joinToString(", ") { it.title.name }}",
                        12.5f,
                        Color.rgb(220, 232, 238),
                        bold = true
                    ).apply { setPadding(0, dp(6), 0, 0) }
                )
            }
        }
        if (!askedAfterWatching && title.description.isNotBlank()) {
            column.addView(RecsUi.text(context, title.description, 13f, RecsUi.MUTED).apply {
                maxLines = 4
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(10), 0, 0)
            })
        }

        val service = engine.installedServices().keys.firstOrNull { it.code in title.services }
        var first: TextView? = null
        if (recommendation != null && service != null) {
            first = RecsUi.button(context, "Watch on ${service.label}", primary = true) {
                dismiss()
                if (!engine.open(title)) RecsUi.toast(activity, "Could not open ${service.label}")
            }
            column.addView(first, RecsUi.wrap(top = dp(16)))
        }
        if (!askedAfterWatching) {
            column.addView(RecsUi.text(context, "Seen it? Rate it to sharpen your matches.", 12f, RecsUi.MUTED)
                .apply { setPadding(0, dp(16), 0, 0) })
        }

        val rates = LinearLayout(context)
        Verdict.entries.filter { it != Verdict.NOT_INTERESTED }.forEach { v ->
            val b = RecsUi.button(context, v.label) {
                engine.update { it.rate(title, v, System.currentTimeMillis()) }
                dismiss()
            }
            if (first == null) first = b
            rates.addView(b, RecsUi.wrap(end = dp(8)))
        }
        column.addView(rates, RecsUi.wrap(top = dp(if (askedAfterWatching) 22 else 8)))

        val others = LinearLayout(context)
        if (askedAfterWatching) {
            others.addView(RecsUi.button(context, "Not finished yet") { later() }, RecsUi.wrap(end = dp(8)))
            others.addView(RecsUi.button(context, "Didn't watch it") {
                engine.update { it.deny(title.id) }
                dismiss()
            })
        } else {
            if (seenPercent != null) {
                others.addView(RecsUi.button(context, "Haven't seen it") {
                    engine.update { it.deny(title.id) }
                    dismiss()
                }, RecsUi.wrap(end = dp(8)))
            }
            others.addView(RecsUi.button(context, Verdict.NOT_INTERESTED.label) {
                engine.update { it.rate(title, Verdict.NOT_INTERESTED, System.currentTimeMillis()) }
                dismiss()
            }, RecsUi.wrap(end = dp(8)))
            if (engine.log.value.isRated(title.id)) {
                others.addView(RecsUi.button(context, "Remove rating") {
                    engine.update { it.removeRating(title.id) }
                    dismiss()
                }, RecsUi.wrap(end = dp(8)))
            }
        }
        others.addView(RecsUi.button(context, "← Back") {
            if (askedAfterWatching) later() else dismiss()
        })
        column.addView(others, RecsUi.wrap(top = dp(8)))

        val root = LinearLayout(context).apply {
            gravity = Gravity.CENTER
            setPadding(dp(56), dp(32), dp(56), dp(32))
            addView(poster, LinearLayout.LayoutParams(dp(200), dp(300)).apply { marginEnd = dp(32) })
            addView(column, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        setContentView(root, ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        ColorLayer.attach(root, scope, ColorManager.get(activity))
        if (askedAfterWatching) setOnCancelListener { later() }
        setOnDismissListener { scope.cancel() }
        first?.requestFocus()
    }

    private fun later() {
        engine.update { it.snooze(title.id, System.currentTimeMillis()) }
        dismiss()
    }
}

/** Shared look of the recommendation screens. */
internal object RecsUi {
    val ACCENT = Color.rgb(142, 225, 198)
    val MUTED = Color.rgb(184, 192, 208)
    private val SURFACE = Color.rgb(35, 41, 54)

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

    fun button(c: android.content.Context, label: String, primary: Boolean = false, onClick: () -> Unit) =
        text(c, label, 13f, Color.WHITE, bold = true).apply {
            val d = resources.displayMetrics.density
            val radius = 12 * d
            setTextColor(
                android.content.res.ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
                    intArrayOf(Color.rgb(8, 17, 14), if (primary) ACCENT else Color.WHITE)
                )
            )
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), rounded(ACCENT, radius))
                addState(intArrayOf(), rounded(SURFACE, radius))
            }
            setPadding((16 * d).toInt(), (11 * d).toInt(), (16 * d).toInt(), (11 * d).toInt())
            isFocusable = true
            isClickable = true
            setOnClickListener { onClick() }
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
