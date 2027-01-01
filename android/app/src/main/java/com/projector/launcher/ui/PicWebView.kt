package com.projector.launcher.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.projector.launcher.core.browser.AdHosts
import com.projector.launcher.core.browser.BrowserAddress
import com.projector.launcher.core.recs.PlaybackTracker
import com.projector.launcher.core.recs.RecommendationEngine
import com.projector.launcher.core.recs.StreamingService
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayInputStream
import kotlin.coroutines.resume

/** The one place that configures web views: lean, locked down and aware of long videos. */
internal object PicWebView {

    @SuppressLint("SetJavaScriptEnabled")
    fun create(activity: Activity): WebView = WebView(activity).apply {
        setBackgroundColor(Color.rgb(13, 16, 22))
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        // Keep the page alive while it is visible, give its memory up first when it is not.
        setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            mediaPlaybackRequiresUserGesture = true
            useWideViewPort = true
            loadWithOverviewMode = true
            // Streaming sites answer phones with "get the app"; a TV needs their normal pages.
            userAgentString = desktopAgent(userAgentString)
        }
    }

    private fun desktopAgent(agent: String): String {
        val version = Regex("Chrome/(\\d+)").find(agent)?.groupValues?.get(1) ?: "120"
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$version.0.0.0 Safari/537.36"
    }

    fun canDetect() = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) &&
        WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)

    /** Watches every frame, because many sites put their player in one of its own. */
    fun detectVideos(view: WebView, engine: RecommendationEngine) {
        if (!canDetect() || !engine.browserDetection) return
        val tracker = PlaybackTracker()
        val script = view.context.assets.open("watch_detect.js").bufferedReader().use { it.readText() }
        WebViewCompat.addWebMessageListener(view, "picWatch", setOf("*")) { v: WebView, message: WebMessageCompat, _: Uri, _: Boolean, _: JavaScriptReplyProxy ->
            onVideo(v, message.data.orEmpty(), tracker, engine)
        }
        WebViewCompat.addDocumentStartJavaScript(view, script, setOf("*"))
    }

    private fun onVideo(view: WebView, data: String, tracker: PlaybackTracker, engine: RecommendationEngine) {
        if (data.length > MAX_MESSAGE) return
        val page = Uri.parse(view.url.orEmpty())
        val host = page.host
        try {
            val o = JSONObject(data)
            val duration = o.getDouble("d")
            // Long YouTube videos are rarely films, and their names often match one by chance.
            if (BrowserAddress.isOn(host, "youtube.com") && duration < YOUTUBE_MIN_SECONDS) return
            val list = o.getJSONArray("names")
            val names = (0 until minOf(list.length(), 8)).map { list.getString(it) } + view.title +
                // A bare video file has no title, only its name in the address.
                page.lastPathSegment?.takeIf { VIDEO_FILE.containsMatchIn(it) }
            val service = StreamingService.entries.firstOrNull { BrowserAddress.isOn(host, siteOf(it.web)) }
            tracker.update(names, (o.getDouble("t") * 1000).toLong(), (duration * 1000).toLong())
                ?.let { engine.onMilestone(it, service?.label ?: "Browser") }
        } catch (_: JSONException) {
            // Any page can send messages; only well-formed ones count.
        }
    }

    private fun siteOf(url: String) = Uri.parse(url).host.orEmpty().split('.').takeLast(2).joinToString(".")

    fun deleteAllData(activity: Activity) {
        CookieManager.getInstance().apply {
            removeAllCookies(null)
            flush()
        }
        WebStorage.getInstance().deleteAllData()
        WebView(activity).apply {
            clearCache(true)
            clearFormData()
            destroy()
        }
    }

    /** Shared blocking rules: no ads, no jumps out of the web. */
    open class Client : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
            if (!request.isForMainFrame && AdHosts.blocks(request.url.host)) {
                WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
            } else {
                null
            }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url.toString()
            if (!BrowserAddress.isWebPage(url)) return true
            if (request.isForMainFrame && request.url.scheme == "http") {
                view.loadUrl(BrowserAddress.secure(url))
                return true
            }
            return false
        }
    }

    /** Films need the copy-protection permission; camera, microphone and the rest stay off. */
    fun answer(request: PermissionRequest) {
        val drm = PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
        if (drm in request.resources && request.origin.scheme == "https") request.grant(arrayOf(drm)) else request.deny()
    }

    private val VIDEO_FILE = Regex("(?i)\\.(mp4|mkv|webm|avi|mov|m4v|ogv)$")
    private const val MAX_MESSAGE = 4_096
    private const val YOUTUBE_MIN_SECONDS = 3_600
}

/** Reads a service's own history page with the viewer's sign-in. */
internal class HistoryReader(private val view: WebView, private val service: StreamingService) {

    /** Entries newest first, or null when the page needs a sign-in. */
    suspend fun read(onProgress: (Int) -> Unit = {}): List<String>? {
        val page = service.history ?: return null
        val script = view.context.assets.open("history_read.js").bufferedReader().use { it.readText() }
        view.loadUrl(page)
        var entries = emptyList<String>()
        var idle = 0
        var rounds = 0
        while (rounds < MAX_ROUNDS && idle < (if (entries.isEmpty()) EMPTY_ROUNDS else STEADY_ROUNDS)) {
            delay(ROUND_MS)
            rounds++
            if (!onHistoryPage(page)) {
                idle++
                continue
            }
            val next = parse(evaluate(script))
            if (next.size > entries.size) {
                entries = next
                idle = 0
                onProgress(entries.size)
            } else {
                idle++
            }
        }
        return entries.ifEmpty { null }
    }

    private fun onHistoryPage(page: String): Boolean {
        val now = Uri.parse(view.url.orEmpty())
        val wanted = Uri.parse(page)
        // Sites add a language or region in front or send the page to a twin address.
        return now.host?.removePrefix("www.") == wanted.host?.removePrefix("www.") &&
            listOf("history", "viewed", "viewingactivity").any { now.path.orEmpty().contains(it, ignoreCase = true) }
    }

    private suspend fun evaluate(script: String): String = suspendCancellableCoroutine { c ->
        view.evaluateJavascript(script) { if (c.isActive) c.resume(it.orEmpty()) }
    }

    private fun parse(result: String): List<String> = try {
        // The result is a JSON string that itself holds a JSON list.
        val list = JSONArray(JSONArray("[$result]").getString(0))
        (0 until list.length()).map(list::getString)
    } catch (_: JSONException) {
        emptyList()
    }

    companion object {
        private const val ROUND_MS = 1_200L
        private const val MAX_ROUNDS = 60
        private const val EMPTY_ROUNDS = 12
        private const val STEADY_ROUNDS = 4
    }
}
