package com.vidora.app.engine

import org.json.JSONArray
import org.json.JSONObject

/** Turns yt-dlp's JSON output (-J) into app models. */
object Parsers {

    fun parseSearch(json: String): List<SearchItem> {
        val root = JSONObject(json)
        val entries = root.optJSONArray("entries") ?: return emptyList()
        val out = ArrayList<SearchItem>(entries.length())
        for (i in 0 until entries.length()) {
            val e = entries.optJSONObject(i) ?: continue
            val id = e.optString("id")
            if (id.isEmpty()) continue
            val url = e.optString("url").ifEmpty { "https://www.youtube.com/watch?v=$id" }
            out += SearchItem(
                id = id,
                url = if (url.startsWith("http")) url else "https://www.youtube.com/watch?v=$id",
                title = e.optString("title", "Untitled"),
                channel = e.optString("channel").ifEmpty { e.optString("uploader") },
                durationSec = e.optDouble("duration", 0.0).toLong(),
                viewCount = e.optLong("view_count", 0L),
                thumbnail = bestThumbnail(e.optJSONArray("thumbnails"))
                    ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg",
            )
        }
        return out
    }

    /** The link is a feed, channel or playlist page rather than one video. */
    class NotSingleVideo : Exception("This page is a list of videos, not one video")

    fun parseInfo(json: String, requestedUrl: String): MediaInfo {
        val j = JSONObject(json)
        val type = j.optString("_type")
        if (type == "playlist" || type == "multi_video" ||
            (j.has("entries") && !j.has("formats") && !j.has("url"))
        ) throw NotSingleVideo()
        val duration = j.optDouble("duration", 0.0).toLong()
        val formats = j.optJSONArray("formats") ?: JSONArray()

        fun sizeOf(f: JSONObject): Long =
            f.optLong("filesize", 0L).takeIf { it > 0 } ?: f.optLong("filesize_approx", 0L)
        fun isNone(c: String) = c.isEmpty() || c == "none"

        // Pass 1: the audio stream that gets merged with video-only streams
        // (largest M4A, else largest audio of any type).
        var bestM4a = 0L
        var bestAnyAudio = 0L
        for (i in 0 until formats.length()) {
            val f = formats.optJSONObject(i) ?: continue
            if (!isNone(f.optString("vcodec", "none")) || isNone(f.optString("acodec", "none"))) continue
            val s = sizeOf(f)
            if (f.optString("ext") == "m4a" && s > bestM4a) bestM4a = s
            if (s > bestAnyAudio) bestAnyAudio = s
        }
        val audioSize = if (bestM4a > 0) bestM4a else bestAnyAudio

        // Pass 2: one estimate per height, preferring the MP4 stream we download first.
        val est = HashMap<Int, Long>()
        val isMp4 = HashMap<Int, Boolean>()
        for (i in 0 until formats.length()) {
            val f = formats.optJSONObject(i) ?: continue
            val h = f.optInt("height", 0)
            if (h !in 144..4320 || isNone(f.optString("vcodec", "none"))) continue
            val s = sizeOf(f)
            val total = if (s <= 0) 0L else s + (if (isNone(f.optString("acodec", "none"))) audioSize else 0L)
            val mp4 = f.optString("ext") == "mp4"
            val have = est[h]
            val better = have == null ||
                (mp4 && isMp4[h] != true) ||
                (mp4 == (isMp4[h] == true) && total > have)
            if (better) { est[h] = total; isMp4[h] = mp4 }
        }
        val options = est.entries
            .map { (h, s) -> VideoOption(h, s) }
            .sortedByDescending { it.height }

        val thumb = j.optString("thumbnail").ifEmpty { bestThumbnail(j.optJSONArray("thumbnails")) ?: "" }
        return MediaInfo(
            url = j.optString("webpage_url").ifEmpty { requestedUrl },
            title = j.optString("title", "Untitled"),
            uploader = j.optString("uploader").ifEmpty { j.optString("channel") },
            durationSec = duration,
            thumbnail = thumb,
            site = j.optString("extractor_key").ifEmpty { j.optString("extractor") },
            videoOptions = options,
            isLive = j.optBoolean("is_live", false),
        )
    }

    private fun bestThumbnail(arr: JSONArray?): String? {
        if (arr == null || arr.length() == 0) return null
        var best: JSONObject? = null
        var bestW = -1
        for (i in 0 until arr.length()) {
            val t = arr.optJSONObject(i) ?: continue
            val w = t.optInt("width", 0)
            if (w in (bestW + 1)..1280) { best = t; bestW = w }
            if (best == null) best = t
        }
        return best?.optString("url")?.takeIf { it.isNotEmpty() }
    }

    /** Estimated MP3 size: bitrate x duration. */
    fun mp3Bytes(durationSec: Long, kbps: Int): Long = durationSec * kbps * 1000L / 8L
}
