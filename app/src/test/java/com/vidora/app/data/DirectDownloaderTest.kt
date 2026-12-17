package com.vidora.app.data

import com.vidora.app.engine.Commands
import com.vidora.app.engine.MediaKind
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import kotlin.concurrent.thread
import kotlin.random.Random

/** Minimal HTTP/1.1 server for tests (one request per connection). */
private class TinyHttpServer(private val handler: (path: String, headers: Map<String, String>) -> Triple<Int, Map<String, String>, ByteArray?>) {
    private val socket = ServerSocket(0)
    val port get() = socket.localPort
    @Volatile private var running = true

    init {
        thread(isDaemon = true) {
            while (running) {
                val c = runCatching { socket.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { serve(c) }
            }
        }
    }

    private fun serve(c: Socket) = c.use {
        val input = c.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val requestLine = input.readLine() ?: return@use
        val headers = HashMap<String, String>()
        while (true) {
            val l = input.readLine() ?: break
            if (l.isEmpty()) break
            headers[l.substringBefore(':').trim().lowercase()] = l.substringAfter(':').trim()
        }
        val (code, respHeaders, body) = handler(requestLine.split(' ')[1], headers)
        val out = c.getOutputStream()
        val sb = StringBuilder("HTTP/1.1 $code X\r\nConnection: close\r\n")
        respHeaders.forEach { (k, v) -> sb.append("$k: $v\r\n") }
        sb.append("Content-Length: ${body?.size ?: 0}\r\n\r\n")
        runCatching {
            out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
            body?.let { b -> var i = 0; while (i < b.size) { val n = minOf(64 * 1024, b.size - i); out.write(b, i, n); i += n } }
            out.flush()
        }
    }

    fun stop() { running = false; socket.close() }
}

/** Runs the real downloader against a local HTTP server. */
class DirectDownloaderTest {
    @get:Rule val tmp = TemporaryFolder()

    private val data = Random(42).nextBytes(12 * 1024 * 1024 + 123) // 12 MB, odd size
    private val ranges = Collections.synchronizedList(mutableListOf<String>())
    private lateinit var server: TinyHttpServer
    private val base get() = "http://127.0.0.1:${server.port}"

    @Before fun start() {
        server = TinyHttpServer { path, h ->
            when (path) {
                // Supports ranges, like most video servers.
                "/ranged.mp4" -> {
                    val range = h["range"]
                    ranges += range ?: "none"
                    if (range != null) {
                        val (a, b) = range.removePrefix("bytes=").split("-")
                        val from = a.toInt(); val to = if (b.isEmpty()) data.size - 1 else b.toInt()
                        Triple(206, mapOf("Content-Range" to "bytes $from-$to/${data.size}", "Content-Type" to "video/mp4"), data.copyOfRange(from, to + 1))
                    } else Triple(200, mapOf("Content-Type" to "video/mp4"), data)
                }
                // Ignores ranges: always the whole file with 200.
                "/plain.mp4" -> { ranges += "plain"; Triple(200, mapOf("Content-Type" to "video/mp4"), data) }
                else -> Triple(403, emptyMap(), null)
            }
        }
    }

    @After fun stop() = server.stop()

    @Test fun splitsAcrossManyConnectionsWhenRangesAreSupported() {
        val out = tmp.newFile("a.mp4")
        var maxConns = 0
        DirectDownloader.download("$base/ranged.mp4", "https://page", "UA", out, connections = 8, isCanceled = { false }) { _, _, c ->
            maxConns = maxOf(maxConns, c)
        }
        assertArrayEquals(data, out.readBytes())
        val partRequests = ranges.count { it.startsWith("bytes=") && !it.endsWith("-") }
        assertEquals(8, partRequests)
        assertTrue(maxConns == 8 || maxConns == 0) // 0 if it finished before the first progress tick
    }

    @Test fun usesOneConnectionWhenServerIgnoresRanges() {
        val out = tmp.newFile("b.mp4")
        DirectDownloader.download("$base/plain.mp4", null, null, out, connections = 8, isCanceled = { false }) { _, _, _ -> }
        assertArrayEquals(data, out.readBytes())
        assertEquals(listOf("plain"), ranges)
    }

    @Test fun singleConnectionSettingIsRespected() {
        val out = tmp.newFile("c.mp4")
        DirectDownloader.download("$base/ranged.mp4", null, null, out, connections = 1, isCanceled = { false }) { _, _, _ -> }
        assertArrayEquals(data, out.readBytes())
        assertEquals(listOf("bytes=0-"), ranges)
    }

    @Test(expected = IOException::class)
    fun refusedDownloadsFail() {
        DirectDownloader.download("$base/denied.mp4", null, null, tmp.newFile("d.mp4"), isCanceled = { false }) { _, _, _ -> }
    }

    @Test(expected = DirectDownloader.Canceled::class)
    fun cancelStopsTheDownload() {
        DirectDownloader.download("$base/plain.mp4", null, null, tmp.newFile("e.mp4"), connections = 1, isCanceled = { true }) { _, _, _ -> }
    }

    @Test fun ytDlpGetsManyConnectionsOnlyWhenEnabled() {
        val on = Commands.downloadArgs(MediaKind.VIDEO, 720, "/o", multiConnection = true)
        assertTrue("--downloader" to "libaria2c.so" in on)
        assertTrue("--downloader" to "dash,m3u8:native" in on)
        assertTrue("--concurrent-fragments" to "8" in on)
        val off = Commands.downloadArgs(MediaKind.VIDEO, 720, "/o", multiConnection = false)
        assertTrue(off.none { it.first == "--downloader" || it.first == "--concurrent-fragments" })
    }
}
