package com.vidora.app.engine

/** One entry in a search result list. */
data class SearchItem(
    val id: String,
    val url: String,
    val title: String,
    val channel: String,
    val durationSec: Long,
    val viewCount: Long,
    val thumbnail: String,
)

/** A video quality the source actually offers. */
data class VideoOption(
    val height: Int,
    /** Best-effort size estimate in bytes (video + audio), 0 if unknown. */
    val approxBytes: Long,
)

/** Details of one link, used to fill the download sheet. */
data class MediaInfo(
    val url: String,
    val title: String,
    val uploader: String,
    val durationSec: Long,
    val thumbnail: String,
    val site: String,
    val videoOptions: List<VideoOption>,
    val isLive: Boolean,
)

enum class MediaKind { VIDEO, AUDIO }
