package com.vidora.app.browser

/**
 * Builds a Netscape cookies.txt (the format yt-dlp reads) from the browser's
 * cookies, so sites you signed into in Vidora's browser also work for downloads.
 */
object CookieFile {
    /** Sites where yt-dlp works best without account cookies. */
    private val NO_COOKIES = setOf("youtube.com", "youtu.be", "google.com", "googlevideo.com")

    fun wanted(host: String): Boolean = AdRules.baseDomain(host) !in NO_COOKIES

    /** [cookies] maps a host to its "a=1; b=2" Cookie header as the browser would send it. */
    fun build(cookies: Map<String, String?>, nowSec: Long): String {
        val expiry = nowSec + 365L * 24 * 3600
        val sb = StringBuilder("# Netscape HTTP Cookie File\n")
        val seen = HashSet<String>()
        for ((host, header) in cookies) {
            if (header.isNullOrBlank() || !wanted(host)) continue
            val domain = "." + AdRules.baseDomain(host)
            for (part in header.split(';')) {
                val p = part.trim()
                val eq = p.indexOf('=')
                if (eq <= 0) continue
                val name = p.substring(0, eq).trim()
                val value = p.substring(eq + 1).trim()
                if (!seen.add("$domain|$name")) continue
                sb.append(domain).append("\tTRUE\t/\tTRUE\t").append(expiry).append('\t')
                    .append(name).append('\t').append(value).append('\n')
            }
        }
        return sb.toString()
    }
}
