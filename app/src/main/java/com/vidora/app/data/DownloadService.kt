package com.vidora.app.data

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.vidora.app.MainActivity
import com.vidora.app.R
import com.vidora.app.VidoraApp
import com.vidora.app.browser.CookieExport
import com.vidora.app.engine.Commands
import com.vidora.app.engine.Engine
import com.vidora.app.engine.MediaKind
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Runs queued downloads in the background (up to [MAX_PARALLEL] at once). */
class DownloadService : Service() {

    companion object {
        const val CHANNEL_PROGRESS = "downloads"
        const val CHANNEL_DONE = "downloads_done"
        private const val NOTIF_ID = 1001
        private const val MAX_PARALLEL = 2
        private const val ACTION_CANCEL = "com.vidora.app.CANCEL"
        private const val EXTRA_ID = "id"
        /** aria2c progress lines report open connections as "CN:16". */
        private val CONNECTIONS = Regex("""CN:(\d+)""")

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
        }

        fun cancel(context: Context, id: String) {
            val repo = VidoraApp.repo(context)
            val t = repo.get(id) ?: return
            if (!t.isActive) return
            // Mark first: a task whose process has not started yet is stopped
            // by the progress callback / finish check in runTask.
            repo.update(id) { it.copy(status = Status.CANCELED) }
            Engine.cancel(id)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val running = ConcurrentHashMap<String, Job>()
    private val pumpLock = Mutex()
    private val repo by lazy { VidoraApp.repo(this) }
    private var notifier: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, NOTIF_ID, progressNotification(), type)
        if (intent?.action == ACTION_CANCEL) intent.getStringExtra(EXTRA_ID)?.let { cancel(this, it) }
        if (notifier == null) notifier = scope.launch {
            while (isActive) {
                notificationManager().notify(NOTIF_ID, progressNotification())
                delay(1000)
            }
        }
        pump()
        return START_NOT_STICKY
    }

    private fun pump() {
        scope.launch {
            pumpLock.withLock {
                while (running.size < MAX_PARALLEL) {
                    val next = repo.tasks.value.lastOrNull { it.status == Status.QUEUED && !running.containsKey(it.id) }
                        ?: break
                    repo.update(next.id) {
                        if (it.status == Status.QUEUED) it.copy(status = Status.RUNNING, progress = 0f, error = null) else it
                    }
                    if (repo.get(next.id)?.status != Status.RUNNING) continue
                    val job = scope.launch { runTask(next) }
                    running[next.id] = job
                    job.invokeOnCompletion {
                        running.remove(next.id)
                        pump()
                    }
                }
                if (running.isEmpty() && repo.tasks.value.none { it.status == Status.QUEUED }) {
                    stopSelfSafely()
                }
            }
        }
    }

    private suspend fun runTask(task: DownloadTask) {
        val workDir = File(cacheDir, "dl/${task.id}")
        val cookies = if (task.useCookies && VidoraApp.prefs(this).browserLogin.value)
            CookieExport.write(this, task.id, listOfNotNull(task.referer, task.url)) else null
        try {
            val file = if (task.direct) runDirect(task, workDir) else {
                val extras = Commands.Extras(
                    cookiesPath = cookies?.absolutePath, referer = task.referer,
                    userAgent = task.userAgent, outName = task.outName,
                )
                Engine.download(
                    context = this, processId = task.id, url = task.url,
                    kind = task.kind, quality = task.quality, workDir = workDir, extras = extras,
                    multiConnection = VidoraApp.prefs(this).fastDownload.value,
                ) { p, eta, line ->
                    if (repo.get(task.id)?.status == Status.CANCELED) Engine.cancel(task.id)
                    val converting = line.contains("[ExtractAudio]") || line.contains("[Merger]") ||
                        line.contains("[VideoConvertor]") || line.contains("[Metadata]")
                    val conns = CONNECTIONS.find(line)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    repo.updateProgress(task.id, p.coerceIn(0f, 100f), eta, converting, conns)
                }
            }
            if (repo.get(task.id)?.status == Status.CANCELED) return
            // Last check: a video players can't skip through is rewritten before saving.
            val finalFile = if (task.kind == MediaKind.VIDEO &&
                Mp4Check.needsRepair(runCatching { VideoRepair.inspectFile(file) }.getOrDefault(Mp4Check.Problem.NONE))
            ) {
                repo.updateProgress(task.id, 100f, -1, converting = true)
                runCatching { Engine.makeSeekable(this, task.id, file, File(workDir, "fixed2"), file.nameWithoutExtension) }.getOrElse { file }
            } else file
            repo.update(task.id) { it.copy(status = Status.CONVERTING, progress = 100f) }
            val uri = MediaSaver.publish(this, finalFile, task.kind)
            repo.update(task.id) {
                it.copy(
                    status = Status.DONE, progress = 100f, contentUri = uri.toString(),
                    fileName = finalFile.name, sizeBytes = finalFile.length(), error = null,
                    // Quick downloads start before the title is known: use the real one now.
                    title = if (it.title.isBlank() || it.title.startsWith("http")) finalFile.nameWithoutExtension else it.title,
                )
            }
            notifyDone(task.copy(fileName = finalFile.name), ok = true)
        } catch (e: DirectDownloader.Canceled) {
            repo.update(task.id) { it.copy(status = Status.CANCELED, progress = 0f) }
        } catch (e: YoutubeDL.CanceledException) {
            repo.update(task.id) { it.copy(status = Status.CANCELED, progress = 0f) }
        } catch (e: CancellationException) {
            repo.update(task.id) { it.copy(status = Status.CANCELED) }
            throw e
        } catch (t: Throwable) {
            val wasCanceled = repo.get(task.id)?.status == Status.CANCELED
            if (!wasCanceled) {
                repo.update(task.id) { it.copy(status = Status.FAILED, error = friendlyError(t)) }
                notifyDone(task, ok = false)
            }
        } finally {
            workDir.deleteRecursively()
            cookies?.delete()
        }
    }

    /** Plain media file from a web page: fetch it like the browser did, convert to MP3 if asked. */
    private suspend fun runDirect(task: DownloadTask, workDir: File): File {
        val name = Commands.safeFileName(task.outName ?: task.title).replace("%%", "%")
        val raw = File(workDir, "src/$name.${task.ext ?: "mp4"}")
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            DirectDownloader.download(
                task.url, task.referer, task.userAgent, raw,
                connections = if (VidoraApp.prefs(this@DownloadService).fastDownload.value) 8 else 1,
                isCanceled = { repo.get(task.id)?.status == Status.CANCELED },
            ) { p, eta, conns -> repo.updateProgress(task.id, p, eta, converting = false, connections = conns) }
        }
        repo.updateProgress(task.id, 100f, -1, converting = true)
        if (task.kind == MediaKind.VIDEO) {
            // Files from web pages are often "fragmented" and can't be skipped through: fix them.
            return runCatching { Engine.makeSeekable(this, task.id, raw, File(workDir, "fixed"), name) }.getOrElse { raw }
        }
        return Engine.convertToMp3(this, task.id, raw, File(workDir, "mp3"), task.quality ?: 192, name)
    }

    private fun friendlyError(t: Throwable): String {
        val clean = Engine.shortError(t)
        return when {
            clean.contains("login", true) || clean.contains("log in", true) ->
                "This site needs you to be signed in. Sign in using Vidora's Browser tab, then retry."
            clean.contains("Unsupported URL", true) -> "This site or link is not supported"
            clean.contains("Private video", true) -> "This video is private"
            clean.contains("Sign in", true) -> "This video needs sign-in (age or region limited)"
            clean.contains("Unable to resolve host", true) || clean.contains("Network", true) ->
                "No internet connection"
            else -> clean.take(180)
        }
    }

    private fun notificationManager() =
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0,
        Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_DOWNLOADS, true)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun progressNotification(): Notification {
        val active = repo.tasks.value.filter { it.isActive }
        val runningTasks = active.filter { it.status != Status.QUEUED }
        val title = when {
            runningTasks.size == 1 -> runningTasks[0].title
            runningTasks.size > 1 -> "Downloading ${runningTasks.size} files"
            active.isNotEmpty() -> "Waiting to download"
            else -> "Vidora"
        }
        val avg = if (runningTasks.isEmpty()) 0 else runningTasks.map { it.progress }.average().toInt()
        val queued = active.count { it.status == Status.QUEUED }
        val text = buildString {
            append("$avg%")
            if (runningTasks.any { it.status == Status.CONVERTING }) append(" · converting")
            if (queued > 0) append(" · $queued waiting")
        }
        return NotificationCompat.Builder(this, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(100, avg, runningTasks.isEmpty())
            .setContentIntent(openAppIntent())
            .build()
    }

    private fun notifyDone(task: DownloadTask, ok: Boolean) {
        val n = NotificationCompat.Builder(this, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(if (ok) "Download complete" else "Download failed")
            .setContentText(task.title)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent())
            .build()
        notificationManager().notify(task.id.hashCode(), n)
    }

    private fun stopSelfSafely() {
        notifier?.cancel()
        notifier = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
