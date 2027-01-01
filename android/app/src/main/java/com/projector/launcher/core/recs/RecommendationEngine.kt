package com.projector.launcher.core.recs

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.AtomicFile
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.File
import java.io.IOException

/** Titles the viewer probably knows already, and the best new matches. */
data class Feed(val seen: List<SeenGuess>, val matches: List<Recommendation>)

data class ImportResult(val entries: Int, val titles: Int, val recognised: Int)

data class Recommendation(val title: Title, val percent: Int, val reasons: List<String>)

/** Taste profile, title data and watch history in one place. Ratings never leave the projector. */
class RecommendationEngine private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val file = AtomicFile(File(appContext.filesDir, "watch_log.json"))
    private val saveLock = Mutex()
    private val lookups = SupervisorJob()
    private val prefs = appContext.getSharedPreferences("recommendations", Context.MODE_PRIVATE)
    val catalog = TitleCatalog(appContext.cacheDir)

    private val _log = MutableStateFlow(load())
    val log: StateFlow<WatchLog> = _log.asStateFlow()

    fun update(change: (WatchLog) -> WatchLog) {
        val next = change(_log.value)
        if (next == _log.value) return
        _log.value = next
        scope.launch { saveLock.withLock { withContext(Dispatchers.IO) { save(_log.value) } } }
    }

    /** Whether the built-in browser reports long videos. */
    var browserDetection: Boolean
        get() = prefs.getBoolean(KEY_BROWSER, true)
        set(value) = prefs.edit().putBoolean(KEY_BROWSER, value).apply()

    /** Forgets ratings, history and connections, including lookups that are still running. */
    fun deleteAll() {
        lookups.cancelChildren()
        update { WatchLog() }
    }

    fun installedServices(): Map<StreamingService, String> {
        val packages = appContext.packageManager.getInstalledApplications(0).map { it.packageName }
        return StreamingService.entries.mapNotNull { s -> packages.firstOrNull(s::matches)?.let { s to it } }.toMap()
    }

    /** Best matches first. Without a known streaming app, every service is used. */
    suspend fun feed(): Feed = withContext(Dispatchers.IO) {
        val services = installedServices().keys.ifEmpty { DEFAULT_SERVICES }
        val log = _log.value
        val model = TasteModel.train(log.ratings)
        val popular = catalog.popular(services)
        val watched = log.seen.filter { it.strength >= LIKELY_SEEN }.mapTo(HashSet()) { it.title.id }
        val matches = popular
            .filterNot { log.isRated(it.id) || it.id in watched }
            .map { Triple(it, model.chance(it), model) }
            .sortedByDescending { it.second }
            .take(MAX_SHOWN)
            .map { (t, _, m) -> Recommendation(t, m.percent(t), m.reasons(t)) }
        Feed(SeenModel.rank(log, popular, model, SEEN_SHOWN), matches)
    }

    /** Called for players in other apps and the browser. Unclear names are dropped, not guessed. */
    fun onMilestone(milestone: Milestone, source: String) {
        scope.launch(lookups) {
            val title = withContext(Dispatchers.IO) { identify(milestone.names, milestone.isSeries) } ?: return@launch
            val now = System.currentTimeMillis()
            update { log ->
                if (milestone.finished) log.copy(opened = null).saw(title, WatchLog.FINISHED, source, now).watched(title, now)
                else log.saw(title, STARTED, source, now)
            }
        }
    }

    /** Turns the entries of a service's own history page into watched titles. */
    suspend fun importHistory(service: StreamingService, entries: List<String>, onProgress: (Int, Int) -> Unit): ImportResult {
        val plan = HistoryPlan.of(entries, MAX_IMPORT)
        val known = _log.value.let { log -> (log.seen.map { it.title } + log.ratings.map { it.title }) }
            .associateBy { TitleMatcher.normalize(it.name) }
        var recognised = 0
        var done = 0
        for (batch in plan.chunked(PARALLEL_LOOKUPS)) {
            val found = coroutineScope {
                batch.map { item ->
                    async(Dispatchers.IO) {
                        val title = item.names.firstNotNullOfOrNull { known[TitleMatcher.normalize(it)] }
                            ?: identify(item.names, item.isSeries)
                        title?.let { it to item.count }
                    }
                }.awaitAll().filterNotNull()
            }
            recognised += found.size
            done += batch.size
            val now = System.currentTimeMillis()
            update { log ->
                found.fold(log) { l, (t, count) ->
                    l.saw(t, if (t.isSeries && count < 3) HISTORY_BRIEF else HISTORY, service.label, now)
                }
            }
            onProgress(done, plan.size)
        }
        update { it.copy(connections = it.connections + (service.code to System.currentTimeMillis())) }
        return ImportResult(entries.size, plan.size, recognised)
    }

    private fun identify(names: List<String>, series: Boolean?): Title? = names.take(MAX_NAMES)
        .firstNotNullOfOrNull { n -> TitleMatcher.pick(n, catalog.search(n), series) }
        ?.let(catalog::details)

    /** For titles opened from the home row, where only the name is known. */
    fun onOpened(name: String) {
        val at = System.currentTimeMillis()
        scope.launch(lookups) {
            val title = withContext(Dispatchers.IO) { TitleMatcher.pick(name, catalog.search(name))?.let(catalog::details) }
                ?: return@launch
            update { it.copy(opened = OpenedTitle(title, at)) }
        }
    }

    /** Opens the title's search in its app, or the app itself when it has no search entry. */
    fun open(title: Title): Boolean {
        val target = installedServices().entries.firstOrNull { it.key.code in title.services }?.value ?: return false
        val pm = appContext.packageManager
        val search = Intent(Intent.ACTION_SEARCH).setPackage(target).putExtra(SearchManager.QUERY, title.name)
        val intents = listOfNotNull(
            search.takeIf { it.resolveActivity(pm) != null },
            pm.getLeanbackLaunchIntentForPackage(target),
            pm.getLaunchIntentForPackage(target)
        )
        for (intent in intents) {
            try {
                appContext.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                update { it.copy(opened = OpenedTitle(title, System.currentTimeMillis())) }
                return true
            } catch (_: ActivityNotFoundException) {
                // Try the next way in.
            } catch (_: SecurityException) {
                // The app keeps this entry private.
            }
        }
        return false
    }

    fun canDetectPlayback(): Boolean {
        val enabled = Settings.Secure.getString(appContext.contentResolver, "enabled_notification_listeners").orEmpty()
        val own = ComponentName(appContext, WatchListenerService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == own }
    }

    private fun load(): WatchLog = try {
        WatchLog.fromJson(String(file.readFully()))
    } catch (_: IOException) {
        WatchLog()
    } catch (e: JSONException) {
        Log.w("Recommendations", "Watch log is damaged, starting a new one", e)
        WatchLog()
    }

    private fun save(log: WatchLog) {
        try {
            val out = file.startWrite()
            try {
                out.write(log.toJson().toByteArray())
                file.finishWrite(out)
            } catch (e: IOException) {
                file.failWrite(out)
                throw e
            }
        } catch (e: IOException) {
            Log.w("Recommendations", "Could not save the watch log", e)
        }
    }

    companion object {
        private const val KEY_BROWSER = "browser_detection"
        private const val MAX_SHOWN = 120
        private const val SEEN_SHOWN = 6
        private const val LIKELY_SEEN = 0.5f
        private const val STARTED = 0.55f
        private const val HISTORY = 0.95f
        private const val HISTORY_BRIEF = 0.75f
        private const val MAX_IMPORT = 200
        private const val PARALLEL_LOOKUPS = 4
        private const val MAX_NAMES = 4
        private val DEFAULT_SERVICES =
            setOf(StreamingService.NETFLIX, StreamingService.PRIME, StreamingService.DISNEY, StreamingService.MAX)

        @Volatile
        private var instance: RecommendationEngine? = null

        fun get(context: Context): RecommendationEngine = instance ?: synchronized(this) {
            instance ?: RecommendationEngine(context).also { instance = it }
        }
    }
}
