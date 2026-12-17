package com.vidora.app.data

import android.content.Context
import com.vidora.app.engine.MediaKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import java.io.File
import java.util.UUID

/** The download list: in memory as a StateFlow, saved to a JSON file. */
class DownloadRepository(private val context: Context) {

    private val file = File(context.filesDir, "downloads.json")
    private val _tasks = MutableStateFlow(load())
    val tasks: StateFlow<List<DownloadTask>> = _tasks.asStateFlow()

    private fun load(): List<DownloadTask> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { DownloadTask.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList()).map {
            // A download that was running when the app was killed cannot resume mid-way.
            if (it.status == Status.RUNNING || it.status == Status.CONVERTING)
                it.copy(status = Status.FAILED, error = "Interrupted. Tap retry.")
            else it
        }
    }

    @Synchronized
    private fun save(list: List<DownloadTask>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(file)
    }

    private fun mutate(block: (List<DownloadTask>) -> List<DownloadTask>) {
        _tasks.update(block)
        save(_tasks.value)
    }

    fun enqueue(
        url: String, title: String, thumbnail: String, kind: MediaKind, quality: Int?,
        referer: String? = null, userAgent: String? = null, useCookies: Boolean = false, outName: String? = null,
        direct: Boolean = false, ext: String? = null,
    ): DownloadTask {
        val task = DownloadTask(
            id = UUID.randomUUID().toString(), url = url, title = title,
            thumbnail = thumbnail, kind = kind, quality = quality,
            referer = referer, userAgent = userAgent, useCookies = useCookies, outName = outName,
            direct = direct, ext = ext,
        )
        mutate { listOf(task) + it }
        return task
    }

    fun get(id: String): DownloadTask? = _tasks.value.firstOrNull { it.id == id }

    fun nextQueued(): DownloadTask? = _tasks.value.lastOrNull { it.status == Status.QUEUED }

    fun update(id: String, block: (DownloadTask) -> DownloadTask) =
        mutate { list -> list.map { if (it.id == id) block(it) else it } }

    /** Progress updates are frequent: keep them in memory only. */
    fun updateProgress(id: String, progress: Float, eta: Long, converting: Boolean, connections: Int = 0) {
        _tasks.update { list ->
            list.map {
                if (it.id == id && it.isActive) it.copy(
                    progress = progress, etaSec = eta,
                    connections = if (connections > 0) connections else it.connections,
                    status = if (converting) Status.CONVERTING else Status.RUNNING,
                ) else it
            }
        }
    }

    fun retry(id: String) = update(id) { it.copy(status = Status.QUEUED, progress = 0f, error = null) }

    fun remove(id: String) = mutate { list -> list.filterNot { it.id == id } }

    fun clearFinished() = mutate { list -> list.filter { it.isActive } }
}
