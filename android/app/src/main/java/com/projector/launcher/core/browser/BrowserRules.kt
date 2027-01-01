package com.projector.launcher.core.browser

import java.net.URLEncoder

object BrowserAddress {
    private val scheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")
    private val domain = Regex("^[\\p{L}\\p{N}-]+(\\.[\\p{L}\\p{N}-]+)*\\.\\p{L}{2,}(:\\d+)?([/?#].*)?$")

    /** What the address field opens: an address, or a web search for everything else. */
    fun resolve(input: String): String? {
        val text = input.trim()
        return when {
            text.isEmpty() -> null
            text.startsWith("https://", ignoreCase = true) -> text
            text.startsWith("http://", ignoreCase = true) -> secure(text)
            domain.matches(text) && ' ' !in text -> "https://$text"
            else -> "https://duckduckgo.com/?q=" + URLEncoder.encode(text, "UTF-8")
        }
    }

    fun secure(url: String): String =
        if (url.startsWith("http://", ignoreCase = true)) "https://" + url.substring(7) else url

    /** Pages may only lead to other web pages, never to apps, files or scripts. */
    fun isWebPage(url: String) = scheme.find(url)?.value?.lowercase().let { it == "https:" || it == "http:" }

    fun isOn(host: String?, site: String) = host != null && (host == site || host.endsWith(".$site"))
}

/** Hosts that only serve ads and trackers. Skipping them saves memory, data and processor time. */
object AdHosts {
    private val hosts = hashSetOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com",
        "googletagservices.com", "adservice.google.com", "amazon-adsystem.com", "adnxs.com", "adsrvr.org",
        "criteo.com", "criteo.net", "taboola.com", "outbrain.com", "rubiconproject.com", "pubmatic.com",
        "openx.net", "casalemedia.com", "indexww.com", "smartadserver.com", "adform.net", "bidswitch.net",
        "3lift.com", "sharethrough.com", "teads.tv", "media.net", "moatads.com", "scorecardresearch.com",
        "quantserve.com", "quantcount.com", "chartbeat.com", "chartbeat.net", "hotjar.com", "mouseflow.com",
        "fullstory.com", "clarity.ms", "mixpanel.com", "connect.facebook.net", "ads-twitter.com",
        "analytics.twitter.com", "analytics.tiktok.com", "bat.bing.com", "popads.net", "popcash.net",
        "propellerads.com", "exoclick.com", "juicyads.com", "adsterra.com", "revcontent.com", "mgid.com",
        "zedo.com", "yieldmo.com", "gumgum.com", "adroll.com", "demdex.net", "everesttech.net", "krxd.net",
        "bluekai.com", "rlcdn.com", "lijit.com", "sonobi.com", "contextweb.com", "serving-sys.com"
    )

    fun blocks(host: String?): Boolean {
        var part = host?.lowercase() ?: return false
        while (true) {
            if (part in hosts) return true
            val dot = part.indexOf('.')
            if (dot < 0) return false
            part = part.substring(dot + 1)
        }
    }
}
