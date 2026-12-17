package com.vidora.app.engine

import android.content.Context
import android.util.Log
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Download engine: yt-dlp + Python + ffmpeg, bundled by youtubedl-android. */
object Engine {
    private const val TAG = "VidoraEngine"
    private const val PREFS = "engine"
    private const val KEY_LAST_UPDATE = "last_update"
    private const val UPDATE_EVERY_MS = 2L * 24 * 60 * 60 * 1000 // sites change often

    sealed interface State {
        data object Starting : State
        data class Ready(val version: String) : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Starting)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _updating = MutableStateFlow(false)
    val updating: StateFlow<Boolean> = _updating.asStateFlow()

    private val initLock = Mutex()
    @Volatile private var cacheDir: String? = null
    @Volatile private var aria2Ready = false

    /** Recently read links, so opening the same video again is instant. */
    private val infoCache = object : LinkedHashMap<String, Pair<Long, MediaInfo>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, MediaInfo>>?) = size > 40
    }

    /** Without --cache-dir the library adds --no-cache-dir, and YouTube's player code is fetched every time. */
    private fun YoutubeDLRequest.withCache(): YoutubeDLRequest {
        cacheDir?.let { addOption("--cache-dir", it) }
        return this
    }
    @Volatile private var initialized = false

    suspend fun init(context: Context) = initLock.withLock {
        if (initialized) return@withLock
        withContext(Dispatchers.IO) {
            try {
                YoutubeDL.getInstance().init(context.applicationContext)
                FFmpeg.getInstance().init(context.applicationContext)
                runCatching { Aria2c.getInstance().init(context.applicationContext) }
                    .onSuccess { aria2Ready = true }
                    .onFailure { Log.w(TAG, "aria2c unavailable, using single-connection downloads", it) }
                cacheDir = File(context.filesDir, "ytdlp-cache").apply { mkdirs() }.absolutePath
                initialized = true
                _state.value = State.Ready(version(context))
            } catch (t: Throwable) {
                Log.e(TAG, "engine init failed", t)
                _state.value = State.Failed(t.message ?: t.javaClass.simpleName)
            }
        }
    }

    suspend fun awaitReady(context: Context) {
        if (!initialized) init(context)
        val s = _state.value
        if (s is State.Failed) throw IllegalStateException("Engine failed to start: ${s.message}")
    }

    fun version(context: Context): String =
        runCatching { YoutubeDL.getInstance().version(context.applicationContext) }.getOrNull() ?: "unknown"

    /** Update yt-dlp if it has not been updated recently (or when forced). */
    suspend fun updateIfDue(context: Context, force: Boolean = false): String = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val due = System.currentTimeMillis() - prefs.getLong(KEY_LAST_UPDATE, 0L) > UPDATE_EVERY_MS
        if (!force && !due) return@withContext "Engine is up to date"
        awaitReady(context)
        _updating.value = true
        try {
            val status = YoutubeDL.getInstance()
                .updateYoutubeDL(context.applicationContext, YoutubeDL.UpdateChannel.STABLE)
            prefs.edit().putLong(KEY_LAST_UPDATE, System.currentTimeMillis()).apply()
            _state.value = State.Ready(version(context))
            when (status) {
                YoutubeDL.UpdateStatus.DONE -> "Engine updated to ${version(context)}"
                else -> "Engine is up to date (${version(context)})"
            }
        } catch (t: Throwable) {
            Log.w(TAG, "update failed", t)
            "Update failed: ${t.message ?: "network error"}"
        } finally {
            _updating.value = false
        }
    }

    suspend fun search(context: Context, query: String): List<SearchItem> = withContext(Dispatchers.IO) {
        awaitReady(context)
        val req = YoutubeDLRequest(Commands.searchUrl(query))
            .addOption("--flat-playlist")
            .addOption("-J")
            .addOption("--no-warnings")
            .withCache()
        val resp = YoutubeDL.getInstance().execute(req, null, null)
        Parsers.parseSearch(resp.out)
    }

    fun cachedInfo(url: String): MediaInfo? = synchronized(infoCache) {
        infoCache[url]?.takeIf { System.currentTimeMillis() - it.first < 30 * 60_000 }?.second
    }

    suspend fun info(
        context: Context,
        url: String,
        extras: Commands.Extras = Commands.Extras(),
        noGeneric: Boolean = false,
    ): MediaInfo = withContext(Dispatchers.IO) {
        cachedInfo(url)?.let { return@withContext it }
        awaitReady(context)
        fun run(fast: Boolean): MediaInfo {
            val req = YoutubeDLRequest(url)
                .addOption("-J")
                .addOption("--no-playlist")
                .addOption("--no-warnings")
                .addOption("--flat-playlist")
                .withCache()
            if (noGeneric) req.addOption("--use-extractors", "default,-generic")
            if (fast && Commands.isYouTube(url)) req.addOption("--extractor-args", Commands.YOUTUBE_FAST_INFO)
            Commands.extraArgs(extras).forEach { (k, v) -> if (v == null) req.addOption(k) else req.addOption(k, v) }
            return Parsers.parseInfo(YoutubeDL.getInstance().execute(req, null, null).out, url)
        }
        val info = try {
            run(fast = true)
        } catch (e: Parsers.NotSingleVideo) {
            throw e
        } catch (t: Throwable) {
            if (t is YoutubeDL.CanceledException || !Commands.isYouTube(url)) throw t
            run(fast = false) // the quick settings failed: try the normal way once
        }
        synchronized(infoCache) { infoCache[url] = System.currentTimeMillis() to info }
        info
    }

    /** Converts an already-downloaded media file to MP3 with yt-dlp + FFmpeg. */
    suspend fun convertToMp3(context: Context, processId: String, src: File, outDir: File, kbps: Int, name: String): File =
        withContext(Dispatchers.IO) {
            awaitReady(context)
            outDir.mkdirs()
            val req = YoutubeDLRequest("file://" + src.absolutePath)
                .addOption("--enable-file-urls")
                .addOption("--no-part")
                .addOption("-o", "${outDir.absolutePath}/${Commands.safeFileName(name)}.%(ext)s")
                .addOption("-f", "ba/b")
                .addOption("-x")
                .addOption("--audio-format", "mp3")
                .addOption("--audio-quality", "${kbps}K")
                .withCache()
            YoutubeDL.getInstance().execute(req, processId, null)
            outDir.listFiles()?.firstOrNull { it.extension.equals("mp3", true) }
                ?: throw IllegalStateException("MP3 conversion produced no file")
        }

    /**
     * Downloads into [workDir] and returns the finished file. [onProgress]
     * receives percent (0-100), ETA in seconds and yt-dlp's status line.
     */
    suspend fun download(
        context: Context,
        processId: String,
        url: String,
        kind: MediaKind,
        quality: Int?,
        workDir: File,
        extras: Commands.Extras = Commands.Extras(),
        multiConnection: Boolean = true,
        onProgress: (Float, Long, String) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        awaitReady(context)
        fun attempt(multi: Boolean): File {
            workDir.deleteRecursively()
            workDir.mkdirs()
            val req = YoutubeDLRequest(url).withCache()
            Commands.downloadArgs(kind, quality, workDir.absolutePath, extras, multi).forEach { (k, v) ->
                if (v == null) req.addOption(k) else req.addOption(k, v)
            }
            YoutubeDL.getInstance().execute(req, processId) { p, eta, line -> onProgress(p, eta, line) }
            val wanted = if (kind == MediaKind.AUDIO) "mp3" else null
            return workDir.listFiles()
                ?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") && !it.name.endsWith(".aria2") }
                ?.filter { wanted == null || it.extension.equals(wanted, true) }
                ?.maxByOrNull { it.length() }
                ?: throw IllegalStateException("Download finished but no file was produced")
        }
        val multi = multiConnection && aria2Ready
        try {
            attempt(multi)
        } catch (t: Throwable) {
            if (!multi || t is YoutubeDL.CanceledException) throw t
            Log.w(TAG, "multi-connection download failed, retrying with one connection", t)
            attempt(false)
        }
    }

    /** First "ERROR:" line of a yt-dlp failure, shortened for display. */
    fun shortError(t: Throwable): String {
        val msg = t.message ?: return t.javaClass.simpleName
        val line = msg.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("ERROR:") }
            ?: msg.lineSequence().firstOrNull { it.isNotBlank() } ?: msg
        return line.removePrefix("ERROR:").trim().take(200)
    }

    fun cancel(processId: String) {
        runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
    }
}
