package com.vidora.app.data

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.vidora.app.engine.MediaKind
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume

/**
 * Publishes a finished file so it shows up in the Gallery / Music apps:
 * videos go to Movies/Vidora, MP3s to Music/Vidora.
 */
object MediaSaver {
    const val FOLDER = "Vidora"

    suspend fun publish(context: Context, src: File, kind: MediaKind): Uri {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) viaMediaStore(context, src, kind)
        else legacy(context, src, kind)
    }

    private fun viaMediaStore(context: Context, src: File, kind: MediaKind): Uri {
        val resolver = context.contentResolver
        val (collection, dir, mime) = when (kind) {
            MediaKind.VIDEO -> Triple(
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                "${Environment.DIRECTORY_MOVIES}/$FOLDER", "video/mp4",
            )
            MediaKind.AUDIO -> Triple(
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                "${Environment.DIRECTORY_MUSIC}/$FOLDER", "audio/mpeg",
            )
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, src.name)
            val byExt = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(src.extension.lowercase())
            put(MediaStore.MediaColumns.MIME_TYPE, byExt?.takeIf { it.startsWith(if (kind == MediaKind.AUDIO) "audio/" else "video/") } ?: mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, dir)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: error("Could not create the file in $dir")
        try {
            resolver.openOutputStream(uri)!!.use { out -> src.inputStream().use { it.copyTo(out) } }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            throw t
        }
        return uri
    }

    @Suppress("DEPRECATION")
    private suspend fun legacy(context: Context, src: File, kind: MediaKind): Uri {
        val base = Environment.getExternalStoragePublicDirectory(
            if (kind == MediaKind.VIDEO) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_MUSIC
        )
        val dir = File(base, FOLDER).apply { mkdirs() }
        var dest = File(dir, src.name)
        var n = 1
        while (dest.exists()) dest = File(dir, "${src.nameWithoutExtension} ($n).${src.extension}").also { n++ }
        src.copyTo(dest)
        return suspendCancellableCoroutine { cont ->
            MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), null) { _, uri ->
                cont.resume(uri ?: Uri.fromFile(dest))
            }
        }
    }

    fun delete(context: Context, uri: String) {
        runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) }
    }
}
