package com.vidora.app.data

import com.vidora.app.engine.MediaKind
import org.json.JSONObject

enum class Status { QUEUED, RUNNING, CONVERTING, DONE, FAILED, CANCELED }

data class DownloadTask(
    val id: String,
    val url: String,
    val title: String,
    val thumbnail: String,
    val kind: MediaKind,
    /** Max height for video, kbps for MP3. */
    val quality: Int?,
    val status: Status = Status.QUEUED,
    val progress: Float = 0f,
    val etaSec: Long = -1,
    /** Connections in use right now (in memory only). */
    val connections: Int = 0,
    val error: String? = null,
    val contentUri: String? = null,
    val fileName: String? = null,
    val sizeBytes: Long = 0,
    val createdAt: Long = System.currentTimeMillis(),
    /** Set for downloads started from the in-app browser. */
    val referer: String? = null,
    val userAgent: String? = null,
    val useCookies: Boolean = false,
    /** Fixed file name for files found on a page (their own names are meaningless). */
    val outName: String? = null,
    /** A plain media file found on a web page: fetched directly, not through yt-dlp. */
    val direct: Boolean = false,
    val ext: String? = null,
) {
    val isActive get() = status == Status.QUEUED || status == Status.RUNNING || status == Status.CONVERTING

    val qualityLabel: String
        get() = when (kind) {
            MediaKind.VIDEO -> if (quality == null) "MP4 · Best" else "MP4 · ${quality}p"
            MediaKind.AUDIO -> "MP3 · ${quality ?: 192} kbps"
        }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("url", url).put("title", title).put("thumbnail", thumbnail)
        .put("kind", kind.name).put("quality", quality ?: -1).put("status", status.name)
        .put("progress", progress.toDouble()).put("error", error ?: JSONObject.NULL)
        .put("contentUri", contentUri ?: JSONObject.NULL).put("fileName", fileName ?: JSONObject.NULL)
        .put("sizeBytes", sizeBytes).put("createdAt", createdAt)
        .put("referer", referer ?: JSONObject.NULL).put("userAgent", userAgent ?: JSONObject.NULL)
        .put("useCookies", useCookies).put("outName", outName ?: JSONObject.NULL)
        .put("direct", direct).put("ext", ext ?: JSONObject.NULL)

    companion object {
        fun fromJson(o: JSONObject): DownloadTask = DownloadTask(
            id = o.getString("id"),
            url = o.getString("url"),
            title = o.optString("title"),
            thumbnail = o.optString("thumbnail"),
            kind = runCatching { MediaKind.valueOf(o.getString("kind")) }.getOrDefault(MediaKind.VIDEO),
            quality = o.optInt("quality", -1).takeIf { it > 0 },
            status = runCatching { Status.valueOf(o.getString("status")) }.getOrDefault(Status.FAILED),
            progress = o.optDouble("progress", 0.0).toFloat(),
            error = o.optString("error").takeIf { !o.isNull("error") && it.isNotEmpty() },
            contentUri = o.optString("contentUri").takeIf { !o.isNull("contentUri") && it.isNotEmpty() },
            fileName = o.optString("fileName").takeIf { !o.isNull("fileName") && it.isNotEmpty() },
            sizeBytes = o.optLong("sizeBytes", 0),
            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
            referer = o.optString("referer").takeIf { !o.isNull("referer") && it.isNotEmpty() },
            userAgent = o.optString("userAgent").takeIf { !o.isNull("userAgent") && it.isNotEmpty() },
            useCookies = o.optBoolean("useCookies", false),
            outName = o.optString("outName").takeIf { !o.isNull("outName") && it.isNotEmpty() },
            direct = o.optBoolean("direct", false),
            ext = o.optString("ext").takeIf { !o.isNull("ext") && it.isNotEmpty() },
        )
    }
}
