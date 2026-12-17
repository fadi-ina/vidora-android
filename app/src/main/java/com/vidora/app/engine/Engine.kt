package com.vidora.app.engine

import android.content.Context
import android.util.Log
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
    @Volatile private var initialized = false

    suspend fun init(context: Context) = initLock.withLock {
        if (initialized) return@withLock
        withContext(Dispatchers.IO) {
            try {
                YoutubeDL.getInstance().init(context.applicationContext)
                FFmpeg.getInstance().init(context.applicationContext)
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
        val resp = YoutubeDL.getInstance().execute(req, null, null)
        Parsers.parseSearch(resp.out)
    }

    suspend fun info(
        context: Context,
        url: String,
        extras: Commands.Extras = Commands.Extras(),
    ): MediaInfo = withContext(Dispatchers.IO) {
        awaitReady(context)
        val req = YoutubeDLRequest(url)
            .addOption("-J")
            .addOption("--no-playlist")
            .addOption("--no-warnings")
            .addOption("--flat-playlist")
        Commands.extraArgs(extras).forEach { (k, v) -> if (v == null) req.addOption(k) else req.addOption(k, v) }
        val resp = YoutubeDL.getInstance().execute(req, null, null)
        Parsers.parseInfo(resp.out, url)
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
        onProgress: (Float, Long, String) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        awaitReady(context)
        workDir.mkdirs()
        val req = YoutubeDLRequest(url)
        Commands.downloadArgs(kind, quality, workDir.absolutePath, extras).forEach { (k, v) ->
            if (v == null) req.addOption(k) else req.addOption(k, v)
        }
        YoutubeDL.getInstance().execute(req, processId) { p, eta, line -> onProgress(p, eta, line) }
        val wanted = if (kind == MediaKind.AUDIO) "mp3" else null
        workDir.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
            ?.filter { wanted == null || it.extension.equals(wanted, true) }
            ?.maxByOrNull { it.length() }
            ?: throw IllegalStateException("Download finished but no file was produced")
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
