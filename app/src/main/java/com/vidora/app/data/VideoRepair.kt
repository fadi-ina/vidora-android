package com.vidora.app.data

import android.content.Context
import android.net.Uri
import com.vidora.app.engine.Engine
import com.vidora.app.engine.MediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

/** Finds downloaded videos players can't skip through, and rewrites them in place. */
object VideoRepair {

    fun inspectFile(f: File): Mp4Check.Problem = java.io.RandomAccessFile(f, "r").use { raf ->
        Mp4Check.inspect(raf.length()) { off, len ->
            if (off >= raf.length()) ByteArray(0) else {
                raf.seek(off); val b = ByteArray(minOf(len.toLong(), raf.length() - off).toInt()); raf.readFully(b); b
            }
        }
    }

    /** Checks a saved file through Android's media store (reads only a few headers). */
    suspend fun inspect(context: Context, uri: String): Mp4Check.Problem? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openFileDescriptor(Uri.parse(uri), "r")!!.use { pfd ->
                FileInputStream(pfd.fileDescriptor).channel.use { ch ->
                    val size = ch.size()
                    Mp4Check.inspect(size) { off, len ->
                        if (off >= size) ByteArray(0) else {
                            val buf = java.nio.ByteBuffer.allocate(minOf(len.toLong(), size - off).toInt())
                            ch.read(buf, off); buf.array().copyOf(buf.position())
                        }
                    }
                }
            }
        }.getOrNull()
    }

    /** Rewrites the saved file as a normal MP4 and puts it back in the same place. */
    suspend fun repair(context: Context, task: DownloadTask): Long = withContext(Dispatchers.IO) {
        val uri = Uri.parse(task.contentUri ?: error("No file"))
        val work = File(context.cacheDir, "repair/${task.id}").apply { deleteRecursively(); mkdirs() }
        try {
            val name = (task.fileName ?: "${task.title}.mp4").substringBeforeLast('.')
            val src = File(work, "src/$name.${task.fileName?.substringAfterLast('.', "mp4") ?: "mp4"}")
            src.parentFile!!.mkdirs()
            context.contentResolver.openInputStream(uri)!!.use { i -> src.outputStream().use { i.copyTo(it) } }
            val fixed = Engine.makeSeekable(context, "repair-${task.id}", src, File(work, "out"), name)
            if (Mp4Check.needsRepair(inspectFile(fixed))) error("The file could not be repaired")
            context.contentResolver.openOutputStream(uri, "wt")!!.use { o -> fixed.inputStream().use { it.copyTo(o) } }
            fixed.length()
        } finally {
            work.deleteRecursively()
        }
    }

    fun isVideo(t: DownloadTask) = t.kind == MediaKind.VIDEO && t.status == Status.DONE && t.contentUri != null
}
