package com.projector.launcher.ui

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import com.projector.launcher.core.recs.OpenedTitle
import com.projector.launcher.core.recs.RecommendationEngine
import com.projector.launcher.core.recs.StreamingService
import com.projector.launcher.core.recs.Title
import java.util.Locale

/**
 * Pure JVM matcher covering real-world Android TV / Fire TV / sideloaded streaming package
 * variants (e.g., Prime Video's `amazonvideo`, `avod`, `firebat`, `primevideo` builds) and labels.
 */
object StreamingAppMatcher {

    fun matchService(packageName: String, appLabel: String = ""): StreamingService? {
        StreamingService.forPackage(packageName)?.let { return it }
        val pkg = packageName.lowercase(Locale.ROOT)
        val lbl = appLabel.trim().lowercase(Locale.ROOT)

        return when {
            pkg.contains("amazonvideo") ||
                pkg.contains("amazon.avod") ||
                pkg.contains("amazon.firebat") ||
                pkg.contains("amazon.prime") ||
                pkg.contains("primevideo") ||
                pkg.contains("amazon.video") ||
                lbl.contains("prime video") ||
                lbl.contains("amazon video") -> StreamingService.PRIME

            pkg.contains("netflix") || lbl == "netflix" -> StreamingService.NETFLIX

            pkg.contains("disneyplus") || pkg.contains("disney.disney") ||
                lbl.contains("disney+") -> StreamingService.DISNEY

            pkg.contains("wbd.stream") || pkg.contains("hbomax") || pkg.contains("hbo") ||
                pkg.contains("max.android") || lbl == "max" || lbl == "hbo max" -> StreamingService.MAX

            pkg.contains("apple.atve") || pkg.contains("appletv") ||
                lbl.contains("apple tv") -> StreamingService.APPLE

            pkg.contains("crunchyroll") || lbl.contains("crunchyroll") -> StreamingService.CRUNCHYROLL

            pkg.contains("paramountplus") || pkg.contains("cbs.ott") || pkg.contains("cbs.app") ||
                lbl.contains("paramount+") -> StreamingService.PARAMOUNT

            pkg.contains("peacocktv") || lbl.contains("peacock") -> StreamingService.PEACOCK

            pkg.contains("hulu") || lbl == "hulu" -> StreamingService.HULU

            pkg.contains("canalplus") || pkg.contains("mycanal") || pkg.contains("com.canal.") ||
                lbl.contains("canal+") -> StreamingService.CANAL

            else -> null
        }
    }
}

object InstalledAppResolver {

    fun resolveInstalledServices(
        context: Context,
        engine: RecommendationEngine
    ): Map<StreamingService, String> {
        val result = engine.installedServices().toMutableMap()
        val pm = context.packageManager

        try {
            for (app in pm.getInstalledApplications(0)) {
                val pkg = app.packageName ?: continue
                val label = try {
                    pm.getApplicationLabel(app)?.toString().orEmpty()
                } catch (_: Exception) {
                    ""
                }
                val svc = StreamingAppMatcher.matchService(pkg, label) ?: continue
                result.putIfAbsent(svc, pkg)
            }
        } catch (_: Exception) {
            // Keep whatever engine returned
        }

        for (category in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            try {
                val infos = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0)
                for (info in infos) {
                    val pkg = info.activityInfo?.packageName ?: continue
                    val label = info.loadLabel(pm)?.toString().orEmpty()
                    val svc = StreamingAppMatcher.matchService(pkg, label) ?: continue
                    result.putIfAbsent(svc, pkg)
                }
            } catch (_: Exception) {
                // ignore
            }
        }
        return result
    }

    fun openTitleInInstalledApp(
        context: Context,
        engine: RecommendationEngine,
        service: StreamingService,
        packageName: String,
        title: Title
    ): Boolean {
        if (engine.installedServices()[service] == packageName && engine.open(title)) {
            return true
        }
        val pm = context.packageManager
        val search = Intent(Intent.ACTION_SEARCH)
            .setPackage(packageName)
            .putExtra(SearchManager.QUERY, title.name)
        val intents = listOfNotNull(
            search.takeIf { it.resolveActivity(pm) != null },
            pm.getLeanbackLaunchIntentForPackage(packageName),
            pm.getLaunchIntentForPackage(packageName)
        )
        for (intent in intents) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                engine.update { it.copy(opened = OpenedTitle(title, System.currentTimeMillis())) }
                return true
            } catch (_: ActivityNotFoundException) {
                // try next
            } catch (_: SecurityException) {
                // try next
            }
        }
        return false
    }
}
