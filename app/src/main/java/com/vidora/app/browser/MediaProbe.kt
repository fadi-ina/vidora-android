package com.vidora.app.browser

import android.webkit.CookieManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.net.HttpURLConnection
import java.net.URL

/** Checks candidate URLs over the network, like the browser would, and keeps real media only. */
object MediaProbe {
    private const val HEAD_BYTES = 64 * 1024

    suspend fun probe(
        candidates: List<DetectedMedia>,
        userAgent: String?,
        title: String,
        thumbnail: String?,
    ): List<FoundMedia> = coroutineScope {
        candidates.take(20).map { c ->
            async(Dispatchers.IO) { runCatching { probeOne(c.url, c.pageUrl, userAgent, title, thumbnail) }.getOrNull() }
        }.awaitAll().filterNotNull().let(ProbeRules::filter)
    }

    fun probeOne(url: String, pageUrl: String, userAgent: String?, title: String, thumbnail: String?): FoundMedia? {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 6_000
            conn.readTimeout = 6_000
            userAgent?.let { conn.setRequestProperty("User-Agent", it) }
            conn.setRequestProperty("Referer", pageUrl)
            conn.setRequestProperty("Accept", "*/*")
            conn.setRequestProperty("Range", "bytes=0-${HEAD_BYTES - 1}")
            runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()?.let { conn.setRequestProperty("Cookie", it) }
            val status = conn.responseCode
            if (status !in 200..299) return null
            val head = conn.inputStream.use { input ->
                val buf = ByteArray(HEAD_BYTES); var n = 0
                while (n < buf.size) { val r = input.read(buf, n, buf.size - n); if (r < 0) break; n += r }
                buf.copyOf(n)
            }
            val (type, ext) = ProbeRules.sniff(conn.contentType, head) ?: return null
            val size = if (type == MediaType.HLS || type == MediaType.DASH) 0L
            else ProbeRules.totalSize(conn.getHeaderField("Content-Range"), conn.contentLengthLong, status)
            val hls = if (type == MediaType.HLS) ProbeRules.parseHls(String(head, Charsets.UTF_8)) else null
            return FoundMedia(
                url = conn.url.toString(), type = type, ext = ext, sizeBytes = size,
                height = hls?.maxHeight ?: 0, durationSec = if (hls?.isMaster == false) hls.durationSec else 0,
                title = title, pageUrl = pageUrl, thumbnail = thumbnail,
            )
        } finally {
            conn.disconnect()
        }
    }
}
