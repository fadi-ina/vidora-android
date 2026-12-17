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
    ): List<Pair<String, String?>> {
        val name = extras.outName?.let { safeFileName(it) } ?: "%(title).100B"
        val common = listOf(
            "--no-playlist" to null,
            "--no-mtime" to null,
            "--windows-filenames" to null,
            "--no-part" to null,
            "-o" to "$outDir/$name.%(ext)s",
        ) + extraArgs(extras)
        val specific = when (kind) {
            MediaKind.VIDEO -> listOf(
                "-f" to videoFormat(quality),
                "--merge-output-format" to "mp4",
            )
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
