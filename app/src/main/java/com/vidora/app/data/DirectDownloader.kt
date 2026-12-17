package com.vidora.app.data

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Downloads a single media file directly, sending the same headers the browser sent.
 * If the server accepts byte ranges, the file is split and fetched over several
 * connections at once; otherwise one connection is used.
 */
object DirectDownloader {
    class Canceled : Exception("Canceled")

    private const val MIN_SPLIT_BYTES = 4L * 1024 * 1024
    private const val PART_RETRIES = 3

    fun download(
        url: String,
        referer: String?,
        userAgent: String?,
        dest: File,
        connections: Int = 8,
        isCanceled: () -> Boolean,
        onProgress: (percent: Float, etaSec: Long, connections: Int) -> Unit,
    ) {
        dest.parentFile?.mkdirs()
        // First request asks for the whole file as a range: a 206 answer means ranges are supported.
        val first = open(url, referer, userAgent, "bytes=0-")
        val code = first.responseCode
        if (code !in 200..299) { first.disconnect(); throw IOException("The site refused the download (HTTP $code)") }
        val total = first.getHeaderField("Content-Range")?.substringAfter('/')?.trim()?.toLongOrNull()
            ?: first.contentLengthLong
        val finalUrl = first.url.toString()
        if (code == 206 && total >= MIN_SPLIT_BYTES && connections > 1) {
            first.disconnect()
            try {
                splitDownload(finalUrl, referer, userAgent, dest, total, connections, isCanceled, onProgress)
                return
            } catch (c: Canceled) {
                throw c
            } catch (t: Throwable) {
                // Some servers misbehave with many connections: fall back to one.
                dest.delete()
            }
            val again = open(finalUrl, referer, userAgent, null)
            if (again.responseCode !in 200..299) { again.disconnect(); throw IOException("The site refused the download (HTTP ${again.responseCode})") }
            single(again, dest, again.contentLengthLong, isCanceled, onProgress)
        } else {
            single(first, dest, if (total > 0) total else -1, isCanceled, onProgress)
        }
    }

    private fun open(url: String, referer: String?, userAgent: String?, range: String?): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = true
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        userAgent?.let { conn.setRequestProperty("User-Agent", it) }
        referer?.let { conn.setRequestProperty("Referer", it) }
        conn.setRequestProperty("Accept", "*/*")
        range?.let { conn.setRequestProperty("Range", it) }
        runCatching { android.webkit.CookieManager.getInstance().getCookie(url) }.getOrNull()
            ?.let { conn.setRequestProperty("Cookie", it) }
        return conn
    }

    private fun single(
        conn: HttpURLConnection, dest: File, total: Long,
        isCanceled: () -> Boolean, onProgress: (Float, Long, Int) -> Unit,
    ) {
        try {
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
                            report(done, total, start, now, 1, onProgress)
                        }
                    }
                }
            }
            if (total > 0 && done < total) throw IOException("The download stopped early ($done/$total bytes)")
        } finally {
            conn.disconnect()
        }
    }

    private fun report(done: Long, total: Long, start: Long, now: Long, conns: Int, onProgress: (Float, Long, Int) -> Unit) {
        val speed = done * 1000.0 / maxOf(1L, now - start)
        val pct = if (total > 0) (done * 100f / total) else 0f
        val eta = if (total > 0 && speed > 0) ((total - done) / speed).toLong() else -1
        onProgress(pct, eta, conns)
    }

    private fun splitDownload(
        url: String, referer: String?, userAgent: String?, dest: File, total: Long, connections: Int,
        isCanceled: () -> Boolean, onProgress: (Float, Long, Int) -> Unit,
    ) {
        RandomAccessFile(dest, "rw").use { it.setLength(total) }
        val parts = minOf(connections.toLong(), maxOf(1L, total / (1024 * 1024))).toInt()
        val size = total / parts
        val done = AtomicLong(0)
        val stop = AtomicBoolean(false)
        val pool = Executors.newFixedThreadPool(parts)
        val futures: List<Future<*>> = (0 until parts).map { i ->
            val from = i * size
            val to = if (i == parts - 1) total - 1 else (i + 1) * size - 1
            pool.submit {
                var pos = from
                var tries = 0
                while (pos <= to && !stop.get()) {
                    try {
                        val c = open(url, referer, userAgent, "bytes=$pos-$to")
                        try {
                            if (c.responseCode != 206) throw IOException("Range not honoured (HTTP ${c.responseCode})")
                            RandomAccessFile(dest, "rw").use { raf ->
                                raf.seek(pos)
                                c.inputStream.use { input ->
                                    val buf = ByteArray(64 * 1024)
                                    while (pos <= to && !stop.get()) {
                                        val n = input.read(buf, 0, minOf(buf.size.toLong(), to - pos + 1).toInt())
                                        if (n < 0) break
                                        raf.write(buf, 0, n)
                                        pos += n
                                        done.addAndGet(n.toLong())
                                    }
                                }
                            }
                        } finally {
                            c.disconnect()
                        }
                        if (pos <= to && !stop.get()) throw IOException("Connection closed early")
                    } catch (e: IOException) {
                        if (++tries > PART_RETRIES || stop.get()) throw e
                    }
                }
            }
        }
        pool.shutdown()
        val start = System.currentTimeMillis()
        try {
            while (!pool.awaitTermination(400, TimeUnit.MILLISECONDS)) {
                if (isCanceled()) { stop.set(true); throw Canceled() }
                if (futures.any { it.isDone && runCatching { it.get() }.isFailure }) { stop.set(true); break }
                report(done.get(), total, start, System.currentTimeMillis(), parts, onProgress)
            }
            futures.forEach { it.get() } // rethrows a part's failure
            if (done.get() < total) throw IOException("The download stopped early (${done.get()}/$total bytes)")
        } finally {
            stop.set(true)
            pool.shutdownNow()
        }
    }
}
