package com.vidora.app.browser

/** A video or audio file the browser saw the page load. */
data class DetectedMedia(
    val url: String,
    val label: String,
    val pageUrl: String,
    val pageTitle: String,
)

/** Pure rules for spotting media requests (unit-tested). */
object MediaRules {
    private val EXT = mapOf(
        "mp4" to "MP4 video", "m4v" to "MP4 video", "webm" to "WebM video", "mov" to "MOV video",
        "m3u8" to "Stream (HLS)", "mpd" to "Stream (DASH)", "mp3" to "MP3 audio", "m4a" to "M4A audio",
        "aac" to "AAC audio",
    )

    /** Hosts whose pages the engine reads directly; their raw stream pieces are not useful. */
    private val SKIP_HOSTS = listOf("googlevideo.com", "youtube.com", "ytimg.com", "doubleclick.net")

    /** Returns a label if [url] looks like a media file, else null. */
    fun classify(url: String, host: String?): String? {
        val h = host?.lowercase().orEmpty()
        if (SKIP_HOSTS.any { h == it || h.endsWith(".$it") }) return null
        val lower = url.lowercase()
        if (!lower.startsWith("http")) return null
        val path = lower.substringBefore('?').substringBefore('#')
        val ext = path.substringAfterLast('/').substringAfterLast('.', "")
        EXT[ext]?.let { return it }
        val query = lower.substringAfter('?', "")
        if ("mime_type=video" in query || "mime=video" in query) return "MP4 video"
        if ("mime_type=audio" in query || "mime=audio" in query) return "Audio"
        return null
    }

    private val RANGE_PARAMS = setOf("bytestart", "byteend", "range", "rn", "rbuf")

    /** Drops byte-range parameters so the full file is downloaded and duplicates merge. */
    fun normalize(url: String): String {
        val q = url.indexOf('?')
        if (q < 0) return url
        val kept = url.substring(q + 1).split('&').filter {
            it.isNotEmpty() && it.substringBefore('=').lowercase() !in RANGE_PARAMS
        }
        return url.substring(0, q) + if (kept.isEmpty()) "" else "?" + kept.joinToString("&")
    }
}
