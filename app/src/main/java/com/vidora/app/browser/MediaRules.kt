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

enum class MediaType { VIDEO, AUDIO, HLS, DASH }

/** A candidate that was checked over the network and really is video/audio. */
data class FoundMedia(
    val url: String,
    val type: MediaType,
    val ext: String,
    val sizeBytes: Long,
    val height: Int,
    val durationSec: Long,
    val title: String,
    val pageUrl: String,
    val thumbnail: String?,
) {
    val isStream get() = type == MediaType.HLS || type == MediaType.DASH
    val host: String get() = url.substringAfter("://").substringBefore('/').substringBefore('?')
}

data class HlsInfo(val isMaster: Boolean, val maxHeight: Int, val durationSec: Long)

/** Pure rules deciding what a probed URL really is (unit-tested). */
object ProbeRules {
    /** Files smaller than this are almost always ads, previews or tracking clips. */
    const val MIN_FILE_BYTES = 300_000L
    /** Stream pieces shorter than this, next to a longer one, are usually ads. */
    const val MIN_STREAM_SEC = 20L

    private fun startsWith(b: ByteArray, s: String) =
        b.size >= s.length && s.indices.all { b[it] == s[it].code.toByte() }

    /** Returns the media type and file extension, or null if it is not media (HTML, PHP page, JSON...). */
    fun sniff(contentType: String?, head: ByteArray): Pair<MediaType, String>? {
        val ct = contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        val text = String(head, 0, minOf(head.size, 512), Charsets.ISO_8859_1).trimStart('\uFEFF', ' ', '\r', '\n', '\t')
        if (text.startsWith("#EXTM3U") || "mpegurl" in ct) return MediaType.HLS to "m3u8"
        if ("dash+xml" in ct || text.startsWith("<?xml") && "<MPD" in text || text.startsWith("<MPD")) return MediaType.DASH to "mpd"
        if (head.size >= 12 && startsWith(head.copyOfRange(4, 8), "ftyp")) {
            val brand = String(head, 8, 4, Charsets.ISO_8859_1)
            return if (brand.startsWith("M4A") || ct.startsWith("audio/")) MediaType.AUDIO to "m4a" else MediaType.VIDEO to "mp4"
        }
        if (head.size >= 4 && head[0] == 0x1A.toByte() && head[1] == 0x45.toByte() && head[2] == 0xDF.toByte() && head[3] == 0xA3.toByte())
            return if (ct.startsWith("audio/")) MediaType.AUDIO to "webm" else MediaType.VIDEO to "webm"
        if (startsWith(head, "ID3") || head.size >= 2 && head[0] == 0xFF.toByte() && (head[1].toInt() and 0xE0) == 0xE0 && !ct.startsWith("video/"))
            return if (ct.startsWith("text/")) null else MediaType.AUDIO to "mp3"
        if (head.size > 188 && head[0] == 0x47.toByte() && head[188] == 0x47.toByte()) return MediaType.VIDEO to "ts"
        if (ct.startsWith("text/") || "html" in ct || "json" in ct || "javascript" in ct || "xml" in ct) return null
        if (ct.startsWith("video/")) return MediaType.VIDEO to when {
            "webm" in ct -> "webm"; "quicktime" in ct -> "mov"; "matroska" in ct -> "mkv"; "mp2t" in ct -> "ts"; else -> "mp4"
        }
        if (ct.startsWith("audio/")) return MediaType.AUDIO to when {
            "mpeg" in ct -> "mp3"; "mp4" in ct || "m4a" in ct -> "m4a"; "aac" in ct -> "aac"; "ogg" in ct -> "ogg"; else -> "mp3"
        }
        return null
    }

    fun parseHls(text: String): HlsInfo {
        val master = "#EXT-X-STREAM-INF" in text
        val maxH = Regex("RESOLUTION=\\d+x(\\d+)").findAll(text).maxOfOrNull { it.groupValues[1].toInt() } ?: 0
        val dur = Regex("#EXTINF:([0-9.]+)").findAll(text).sumOf { it.groupValues[1].toDoubleOrNull() ?: 0.0 }
        return HlsInfo(master, maxH, dur.toLong())
    }

    /** Full file size from "bytes 0-65535/1234567", else the Content-Length of a full answer. */
    fun totalSize(contentRange: String?, contentLength: Long, status: Int): Long {
        contentRange?.substringAfter('/', "")?.trim()?.toLongOrNull()?.let { return it }
        return if (status == 200 && contentLength > 0) contentLength else 0L
    }

    /** Removes ads, tiny clips and duplicate stream parts; best candidates first. */
    fun filter(found: List<FoundMedia>): List<FoundMedia> {
        var list = found.distinctBy { it.url }
            .filterNot { !it.isStream && it.sizeBytes in 1 until MIN_FILE_BYTES }
        if (list.any { it.type == MediaType.HLS && it.height > 0 }) {
            // A master playlist exists: its parts (single-quality playlists) are duplicates.
            list = list.filterNot { it.type == MediaType.HLS && it.height == 0 && it.durationSec > 0 }
        }
        val longest = list.maxOfOrNull { it.durationSec } ?: 0
        if (longest >= MIN_STREAM_SEC) list = list.filterNot { it.durationSec in 1 until MIN_STREAM_SEC }
        return list.sortedWith(
            compareByDescending<FoundMedia> { it.type != MediaType.AUDIO }
                .thenByDescending { it.height }
                .thenByDescending { it.sizeBytes }
                .thenByDescending { it.durationSec }
        )
    }
}
