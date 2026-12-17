package com.vidora.app.browser

/**
 * Pure ad-blocking rules (no Android types, unit-tested).
 *
 * "Quiet" blocking, so pages find it hard to notice:
 *  - a blocked request still gets a normal 200 answer (never an error), so
 *    "did the ad script fail to load?" checks see a success;
 *  - the common ad libraries get small stand-in scripts that behave as if
 *    they loaded (adsbygoogle, googletag, analytics);
 *  - requests to the page's own site are never blocked (anti-adblock "bait"
 *    files are usually served from the site itself);
 *  - nothing on the page is hidden with CSS, so "bait element" size checks pass.
 */
object AdRules {

    class Stub(val mime: String, val body: ByteArray)

    /** Parses hosts files ("0.0.0.0 ads.example.com"), plain lists and "||domain^" rules. */
    fun parse(lines: Sequence<String>): HashSet<String> {
        val out = HashSet<String>(100_000)
        for (raw in lines) {
            var l = raw.substringBefore('#').trim()
            if (l.isEmpty() || l.startsWith("!")) continue
            if (l.startsWith("||")) l = l.removePrefix("||").substringBefore('^').substringBefore('/')
            val parts = l.split(Regex("\\s+"))
            val host = (if (parts.size >= 2) parts[1] else parts[0]).lowercase()
            if (host.isEmpty() || host == "localhost" || host == "0.0.0.0" || host.contains('/') ||
                host == "broadcasthost" || host.startsWith("ip6-") || !host.contains('.')
            ) continue
            out += host
        }
        return out
    }

    /** True if [host] or any parent domain of it is on the list. */
    fun isBlocked(host: String, list: Set<String>): Boolean {
        var h = host.lowercase().trimEnd('.')
        while (true) {
            if (h in list) return true
            val dot = h.indexOf('.')
            if (dot < 0 || h.indexOf('.', dot + 1) < 0) return false
            h = h.substring(dot + 1)
        }
    }

    private val TWO_LEVEL = Regex("^(com|co|net|org|gov|edu|ac|or|ne|go)\\.[a-z]{2}$")

    /** "m.youtube.com" -> "youtube.com", "news.bbc.co.uk" -> "bbc.co.uk". */
    fun baseDomain(host: String): String {
        val labels = host.lowercase().trimEnd('.').split('.')
        if (labels.size <= 2) return labels.joinToString(".")
        val lastTwo = labels.takeLast(2).joinToString(".")
        return if (TWO_LEVEL.matches(lastTwo)) labels.takeLast(3).joinToString(".") else lastTwo
    }

    fun sameSite(a: String?, b: String?): Boolean =
        a != null && b != null && baseDomain(a) == baseDomain(b)

    /** Decide whether a sub-resource request should be blocked. */
    fun shouldBlock(requestHost: String?, pageHost: String?, list: Set<String>): Boolean {
        if (requestHost.isNullOrEmpty()) return false
        if (sameSite(requestHost, pageHost)) return false
        return isBlocked(requestHost, list)
    }

    private val GIF_1PX = byteArrayOf(
        0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0x01, 0x00, 0x01, 0x00, 0x80.toByte(), 0x00, 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x21, 0xF9.toByte(), 0x04, 0x01, 0x00, 0x00, 0x00,
        0x00, 0x2C, 0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00, 0x02, 0x02, 0x44,
        0x01, 0x00, 0x3B,
    )

    private const val ADSBYGOOGLE =
        "(function(){var a=window.adsbygoogle=window.adsbygoogle||[];a.loaded=true;" +
            "a.push=function(){return 0};})();"

    private const val GOOGLETAG =
        "(function(){var p;var n=function(){return p};" +
            "p=new Proxy(function(){},{get:function(t,k){if(k==='then')return undefined;return n},apply:function(){return p}});" +
            "var g=window.googletag=window.googletag||{};var q=Array.isArray(g.cmd)?g.cmd:[];" +
            "g.apiReady=true;g.pubadsReady=true;" +
            "['pubads','defineSlot','defineOutOfPageSlot','enableServices','display','destroySlots'," +
            "'companionAds','content','sizeMapping','setAdIframeTitle','openConsole','disablePublisherConsole'," +
            "'getVersion','setConfig'].forEach(function(k){g[k]=n});" +
            "g.cmd={push:function(f){try{f()}catch(e){}return 1}};" +
            "q.forEach(function(f){try{f()}catch(e){}});})();"

    private const val ANALYTICS =
        "(function(){var f=function(){var a=arguments[arguments.length-1];" +
            "if(a&&typeof a.hitCallback==='function'){try{a.hitCallback()}catch(e){}}};" +
            "if(typeof window.ga!=='function')window.ga=f;" +
            "window.dataLayer=window.dataLayer||[];" +
            "if(typeof window.gtag!=='function')window.gtag=function(){window.dataLayer.push(arguments)};})();"

    /** The harmless answer for a blocked URL, chosen by what the page asked for. */
    fun stubFor(url: String, accept: String?): Stub {
        val u = url.lowercase()
        val path = u.substringBefore('?').substringBefore('#')
        val acc = accept?.lowercase().orEmpty()
        return when {
            "adsbygoogle" in path -> Stub("application/javascript", ADSBYGOOGLE.toByteArray())
            "gpt.js" in path || "pubads_impl" in path || "gpt/pubads" in path ->
                Stub("application/javascript", GOOGLETAG.toByteArray())
            "analytics.js" in path || "gtag/js" in path || "ga.js" in path ->
                Stub("application/javascript", ANALYTICS.toByteArray())
            path.endsWith(".js") || "javascript" in acc -> Stub("application/javascript", ByteArray(0))
            path.endsWith(".css") || "text/css" in acc -> Stub("text/css", ByteArray(0))
            path.matches(Regex(".*\\.(gif|png|jpe?g|webp|svg|ico|bmp)$")) || acc.startsWith("image/") ->
                Stub("image/gif", GIF_1PX)
            path.endsWith(".json") || "application/json" in acc -> Stub("application/json", "{}".toByteArray())
            else -> Stub("text/plain", ByteArray(0))
        }
    }

    /** Skips video ads in YouTube's own player inside the in-app browser. */
    const val YOUTUBE_AD_SKIP =
        "(function(){if(window.__vdrSkip)return;window.__vdrSkip=1;setInterval(function(){try{" +
            "var p=document.querySelector('.ad-showing');if(p){var v=p.querySelector('video');" +
            "if(v&&isFinite(v.duration)&&v.duration>0){v.muted=true;v.currentTime=v.duration;}}" +
            "var b=document.querySelector('.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-skip-ad-button');" +
            "if(b)b.click();}catch(e){}},400);})();"
}
