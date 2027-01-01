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

data class Recommendation(val title: Title, val percent: Int, val reasons: List<String>)

/** Taste profile, title data and watch history in one place. Ratings never leave the projector. */
class RecommendationEngine private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val file = AtomicFile(File(appContext.filesDir, "watch_log.json"))
    private val saveLock = Mutex()
    val catalog = TitleCatalog(appContext.cacheDir)

    private val _log = MutableStateFlow(load())
    val log: StateFlow<WatchLog> = _log.asStateFlow()

    fun update(change: (WatchLog) -> WatchLog) {
        val next = change(_log.value)
        if (next == _log.value) return
        _log.value = next
        scope.launch { saveLock.withLock { withContext(Dispatchers.IO) { save(_log.value) } } }
    }

    fun installedServices(): Map<StreamingService, String> {
        val packages = appContext.packageManager.getInstalledApplications(0).map { it.packageName }
        return StreamingService.entries.mapNotNull { s -> packages.firstOrNull(s::matches)?.let { s to it } }.toMap()
    }

    /** Best matches first. Without a known streaming app, every service is used. */
    suspend fun recommend(): List<Recommendation> = withContext(Dispatchers.IO) {
        val services = installedServices().keys.ifEmpty { DEFAULT_SERVICES }
        val log = _log.value
        val model = TasteModel.train(log.ratings)
        catalog.popular(services)
            .filterNot { log.isRated(it.id) }
            .map { Triple(it, model.chance(it), model) }
            .sortedByDescending { it.second }
            .take(MAX_SHOWN)
            .map { (t, _, m) -> Recommendation(t, m.percent(t), m.reasons(t)) }
    }

    /** Called with names seen in a player; asks about the title only when it is clearly identified. */
    fun onFinished(names: List<String>) {
        scope.launch {
            val title = withContext(Dispatchers.IO) {
                names.firstNotNullOfOrNull { n -> TitleMatcher.pick(n, catalog.search(n)) }?.let(catalog::details)
            } ?: return@launch
            update { it.copy(opened = null).watched(title, System.currentTimeMillis()) }
        }
    }

    /** For titles opened from the home row, where only the name is known. */
    fun onOpened(name: String) {
        val at = System.currentTimeMillis()
        scope.launch {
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
        private const val MAX_SHOWN = 120
        private val DEFAULT_SERVICES =
            setOf(StreamingService.NETFLIX, StreamingService.PRIME, StreamingService.DISNEY, StreamingService.MAX)

        @Volatile
        private var instance: RecommendationEngine? = null

        fun get(context: Context): RecommendationEngine = instance ?: synchronized(this) {
            instance ?: RecommendationEngine(context).also { instance = it }
        }
    }
}
