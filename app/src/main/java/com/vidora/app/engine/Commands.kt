package com.vidora.app.engine

/**
 * yt-dlp arguments for each kind of download. Kept free of Android types so
 * they can be unit-tested; the same strings were verified with desktop yt-dlp.
 */
object Commands {

    /** MP3 bit rates offered in the UI (kbps). */
    val AUDIO_BITRATES = listOf(320, 192, 128)

    /** Video format selector, preferring MP4/M4A so no re-encoding is needed. */
    fun videoFormat(maxHeight: Int?): String {
        val h = if (maxHeight != null && maxHeight > 0) "[height<=$maxHeight]" else ""
        return listOf(
            "bv*$h[ext=mp4]+ba[ext=m4a]",
            "b$h[ext=mp4]",
            "bv*$h+ba",
            "b$h",
            "b",
        ).joinToString("/")
    }

    /** Extra request settings, used for downloads started from the in-app browser. */
    data class Extras(
        val cookiesPath: String? = null,
        val referer: String? = null,
        val userAgent: String? = null,
        /** Fixed file name (no extension); default is the video's title. */
        val outName: String? = null,
    )

    fun extraArgs(e: Extras): List<Pair<String, String?>> = buildList {
        e.cookiesPath?.let { add("--cookies" to it) }
        e.referer?.let { add("--add-header" to "Referer:$it") }
        e.userAgent?.let { add("--user-agent" to it) }
    }

    /**
     * Rewrites the finished MP4 as a normal (not fragmented) file with its index at the
     * front, so every player can jump forward/back. Verified with ffmpeg on a fragmented file.
     */
    val SEEKABLE_MP4: List<Pair<String, String?>> = listOf(
        "--embed-metadata" to null,
        "--postprocessor-args" to "Metadata:-movflags +faststart",
    )

    /** Number of stream pieces fetched at the same time (HLS/DASH). */
    const val PARALLEL_FRAGMENTS = 8

    /**
     * Many connections at once: aria2c (16 connections, as yt-dlp sets it) for plain
     * files, yt-dlp's own parallel fragments for HLS/DASH streams. Sites that allow only
     * one connection simply get one.
     */
    fun multiConnectionArgs(): List<Pair<String, String?>> = listOf(
        "--downloader" to "libaria2c.so",
        "--downloader" to "dash,m3u8:native",
        "--concurrent-fragments" to PARALLEL_FRAGMENTS.toString(),
    )

    /** A file name that is valid on Android and safe inside a yt-dlp template. */
    fun safeFileName(name: String): String {
        val cleaned = name.replace(Regex("""[\\/:*?"<>|\u0000-\u001f]"""), " ")
            .replace(Regex("\\s+"), " ").trim().take(100).trim()
        return cleaned.ifEmpty { "video" }.replace("%", "%%")
    }

    /** Full option list (without the URL) for a download into [outDir]. */
    fun downloadArgs(
        kind: MediaKind,
        quality: Int?,
        outDir: String,
        extras: Extras = Extras(),
        multiConnection: Boolean = false,
    ): List<Pair<String, String?>> {
        val name = extras.outName?.let { safeFileName(it) } ?: "%(title).100B"
        val common = listOf(
            "--no-playlist" to null,
            "--no-mtime" to null,
            "--windows-filenames" to null,
            "--no-part" to null,
            "-o" to "$outDir/$name.%(ext)s",
        ) + extraArgs(extras) + if (multiConnection) multiConnectionArgs() else emptyList()
        val specific = when (kind) {
            MediaKind.VIDEO -> listOf(
                "-f" to videoFormat(quality),
                "--merge-output-format" to "mp4",
            ) + SEEKABLE_MP4
            MediaKind.AUDIO -> listOf(
                "-f" to "ba/b",
                "-x" to null,
                "--audio-format" to "mp3",
                "--audio-quality" to "${quality ?: 192}K",
                "--embed-metadata" to null,
            )
        }
        return common + specific
    }

    /**
     * Fastest YouTube lookup, used with JavaScript switched off: yt-dlp then uses only its
     * clients that need no JavaScript, and skips the watch-page and config requests.
     * Desktop test (yt-dlp 2026.12.12): all 8 heights 144p-2160p with sizes in 2.8 s.
     * (1.4.0 named the client "android_sdkless", which this yt-dlp ignores as unsupported.)
     */
    const val YOUTUBE_NOJS_INFO = "youtube:skip=hls,dash,translated_subs;player_skip=webpage,configs"

    /** Quicker YouTube lookup with the same quality list (measured: ~5.3 s -> ~3.7 s on desktop). */
    const val YOUTUBE_FAST_INFO = "youtube:skip=hls,dash,translated_subs;player_skip=configs"

    private fun hostOf(url: String) = url.substringAfter("://", "").substringBefore('/').substringBefore('?')
        .substringAfter('@').substringBefore(':').lowercase()

    fun isYouTube(url: String): Boolean {
        val h = hostOf(url)
        return h == "youtu.be" || h == "youtube.com" || h.endsWith(".youtube.com")
    }

    /** Big sites the engine reads directly, so quick quality buttons are safe to show at once. */
    private val KNOWN_SITES = listOf(
        "youtube.com", "youtu.be", "facebook.com", "fb.watch", "instagram.com", "tiktok.com", "x.com",
        "twitter.com", "vimeo.com", "dailymotion.com", "soundcloud.com", "reddit.com", "twitch.tv",
        "bilibili.com", "ok.ru", "vk.com", "streamable.com",
    )

    fun isKnownSite(url: String): Boolean {
        val h = hostOf(url)
        return KNOWN_SITES.any { h == it || h.endsWith(".$it") }
    }

    /** Video pages (not feeds), for pre-loading while the user watches in the browser. */
    fun looksLikeSingleVideo(url: String): Boolean {
        val u = url.lowercase()
        return listOf(
            "/watch?", "/shorts/", "youtu.be/", "/reel/", "/reels/", "/video/", "/videos/", "/status/",
            "/p/", "fb.watch/", "/clip/", "/tracks/",
        ).any { it in u } || Regex("""vimeo\.com/\d+""").containsMatchIn(u)
    }

    /** Qualities offered before the real list has loaded (the best one up to each height is picked). */
    val QUICK_HEIGHTS = listOf(1080, 720, 480, 360)

    /** yt-dlp "search URL" for a free-text query. */
    fun searchUrl(query: String, limit: Int = 25): String = "ytsearch$limit:${query.trim()}"

    private val urlRegex = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

    /** First http(s) link in a piece of shared text, or null. */
    fun extractUrl(text: String?): String? =
        text?.let { urlRegex.find(it)?.value?.trimEnd('.', ',', ')', ']') }

    /** True when the user typed a link rather than search words. */
    fun looksLikeUrl(text: String): Boolean {
        val t = text.trim()
        if (t.contains(' ')) return false
        return t.startsWith("http://", true) || t.startsWith("https://", true) ||
            Regex("""^(www\.)?[a-z0-9-]+(\.[a-z0-9-]+)+(/.*)?$""", RegexOption.IGNORE_CASE).matches(t)
    }

    fun normalizeUrl(text: String): String {
        val t = text.trim()
        return if (t.startsWith("http://", true) || t.startsWith("https://", true)) t else "https://$t"
    }
}
