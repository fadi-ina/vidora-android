package com.vidora.app.browser

import android.content.Context
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebResourceResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Android side of the ad blocker: loads/updates the list and answers blocked requests. */
object AdBlocker {
    private const val TAG = "VidoraAdBlock"
    private const val ASSET = "adblock/hosts.txt"
    private const val LOCAL = "adblock_hosts.txt"
    private const val SOURCE = "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts"

    @Volatile private var list: Set<String> = emptySet()

    data class Info(val domains: Int, val updatedAt: Long)
    private val _info = MutableStateFlow(Info(0, 0))
    val info: StateFlow<Info> = _info.asStateFlow()

    fun load(context: Context) {
        val f = File(context.filesDir, LOCAL)
        list = try {
            if (f.exists() && f.length() > 1000) f.bufferedReader().useLines { AdRules.parse(it) }
            else context.assets.open(ASSET).bufferedReader().useLines { AdRules.parse(it) }
        } catch (t: Throwable) {
            Log.w(TAG, "could not load block list", t); emptySet()
        }
        _info.value = Info(list.size, if (f.exists()) f.lastModified() else 0L)
    }

    /** Downloads the newest list. Returns a message for the user. */
    suspend fun update(context: Context): String = withContext(Dispatchers.IO) {
        try {
            val conn = URL(SOURCE).openConnection() as HttpURLConnection
            conn.connectTimeout = 15_000; conn.readTimeout = 30_000
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            val parsed = AdRules.parse(text.lineSequence())
            if (parsed.size < 1000) return@withContext "Update failed: the list looked empty"
            File(context.filesDir, LOCAL).writeText(parsed.joinToString("\n"))
            list = parsed
            _info.value = Info(parsed.size, System.currentTimeMillis())
            "Ad-block list updated: ${"%,d".format(parsed.size)} ad and tracker sites"
        } catch (t: Throwable) {
            "Update failed: ${t.message ?: "no connection"}"
        }
    }

    fun isAdHost(host: String?): Boolean = host != null && AdRules.isBlocked(host, list)

    /** Returns a quiet stand-in response if this request should be blocked, else null. */
    fun intercept(url: String, host: String?, pageHost: String?, accept: String?): WebResourceResponse? {
        if (!AdRules.shouldBlock(host, pageHost, list)) return null
        val stub = AdRules.stubFor(url, accept)
        return WebResourceResponse(
            stub.mime, "utf-8", 200, "OK",
            mapOf("Access-Control-Allow-Origin" to "*", "Cache-Control" to "max-age=3600"),
            ByteArrayInputStream(stub.body),
        )
    }
}

/** Writes the browser's cookies for the given URLs into a cookies.txt for yt-dlp. */
object CookieExport {
    fun write(context: Context, id: String, urls: List<String>): File? {
        val cm = runCatching { CookieManager.getInstance() }.getOrNull() ?: return null
        val map = LinkedHashMap<String, String?>()
        for (u in urls) {
            val host = runCatching { URL(u).host }.getOrNull() ?: continue
            if (!CookieFile.wanted(host)) continue
            map[host] = runCatching { cm.getCookie(u) }.getOrNull()
        }
        val text = CookieFile.build(map, System.currentTimeMillis() / 1000)
        if (text.lines().size <= 2) return null
        val dir = File(context.cacheDir, "cookies").apply { mkdirs() }
        return File(dir, "$id.txt").apply { writeText(text) }
    }
}
