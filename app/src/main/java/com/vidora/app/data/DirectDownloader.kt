package com.vidora.app.data

import android.webkit.CookieManager
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Downloads a single media file directly, sending the same headers the browser sent. */
object DirectDownloader {
    class Canceled : Exception("Canceled")

    fun download(
        url: String,
        referer: String?,
        userAgent: String?,
        dest: File,
        isCanceled: () -> Boolean,
        onProgress: (percent: Float, etaSec: Long) -> Unit,
    ) {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            userAgent?.let { conn.setRequestProperty("User-Agent", it) }
            referer?.let { conn.setRequestProperty("Referer", it) }
            conn.setRequestProperty("Accept", "*/*")
            runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()?.let { conn.setRequestProperty("Cookie", it) }
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("The site refused the download (HTTP $code)")
            val total = conn.contentLengthLong
            dest.parentFile?.mkdirs()
            val start = System.currentTimeMillis()
            var last = 0L
            var done = 0L
            conn.inputStream.use { input ->
                dest.outputStream().use { out ->
                    val buf = ByteArray(128 * 1024)
                    while (true) {
                        if (isCanceled()) throw Canceled()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (now - last > 400) {
                            last = now
                            val speed = done * 1000.0 / maxOf(1L, now - start)
                            val pct = if (total > 0) (done * 100f / total) else 0f
                            val eta = if (total > 0 && speed > 0) ((total - done) / speed).toLong() else -1
                            onProgress(pct, eta)
                        }
                    }
                }
            }
            if (total > 0 && done < total) throw IOException("The download stopped early (${done}/${total} bytes)")
        } finally {
            conn.disconnect()
        }
    }
}
