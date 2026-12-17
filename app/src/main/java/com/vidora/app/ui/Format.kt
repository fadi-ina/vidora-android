package com.vidora.app.ui

import java.util.Locale

fun formatDuration(sec: Long): String {
    if (sec <= 0) return ""
    val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}

fun formatBytes(b: Long): String = when {
    b <= 0 -> ""
    b >= 1L shl 30 -> String.format(Locale.US, "%.2f GB", b / (1L shl 30).toDouble())
    b >= 1L shl 20 -> String.format(Locale.US, "%.1f MB", b / (1L shl 20).toDouble())
    else -> String.format(Locale.US, "%d KB", b / 1024)
}

fun formatViews(v: Long): String = when {
    v <= 0 -> ""
    v >= 1_000_000_000 -> String.format(Locale.US, "%.1fB views", v / 1e9)
    v >= 1_000_000 -> String.format(Locale.US, "%.1fM views", v / 1e6)
    v >= 1_000 -> String.format(Locale.US, "%.1fK views", v / 1e3)
    else -> "$v views"
}

fun formatEta(sec: Long): String = when {
    sec <= 0 -> ""
    sec >= 3600 -> "${sec / 3600}h ${(sec % 3600) / 60}m left"
    sec >= 60 -> "${sec / 60}m ${sec % 60}s left"
    else -> "${sec}s left"
}
