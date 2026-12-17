package com.vidora.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.vidora.app.data.DownloadTask
import com.vidora.app.data.PlaybackPositions
import com.vidora.app.data.Status
import com.vidora.app.engine.MediaKind

enum class FixState { OK, NEEDED, FIXING }

private enum class Filter(val label: String) { ALL("All"), VIDEO("Videos"), MUSIC("Music") }

@Composable
fun DownloadsScreen(
    tasks: List<DownloadTask>,
    onCancel: (DownloadTask) -> Unit,
    onRetry: (DownloadTask) -> Unit,
    onDelete: (DownloadTask) -> Unit,
    onClearFinished: () -> Unit,
    positions: Map<String, PlaybackPositions.Pos> = emptyMap(),
    needsFix: Set<String> = emptySet(),
    fixing: Set<String> = emptySet(),
    onFix: (DownloadTask) -> Unit = {},
) {
    val context = LocalContext.current
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var toRemove by remember { mutableStateOf<DownloadTask?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val shown = tasks.filter {
        when (filter) {
            Filter.ALL -> true
            Filter.VIDEO -> it.kind == MediaKind.VIDEO
            Filter.MUSIC -> it.kind == MediaKind.AUDIO
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Downloads", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (tasks.any { !it.isActive }) TextButton(onClick = { confirmClear = true }) { Text("Clear list") }
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Filter.entries.forEach { f ->
                FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) })
            }
        }
        if (shown.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(Icons.Filled.DownloadForOffline, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.outline)
                Spacer(Modifier.height(12.dp))
                Text("No downloads yet", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Videos are saved to Movies/Vidora and MP3s to Music/Vidora.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                )
            }
        } else LazyColumn(Modifier.fillMaxSize()) {
            items(shown, key = { it.id }) { t ->
                TaskRow(
                    t, t.contentUri?.let { positions[it] },
                    fixState = when (t.id) { in fixing -> FixState.FIXING; in needsFix -> FixState.NEEDED; else -> FixState.OK },
                    onFix = { onFix(t) },
                    onOpen = { open(context, t) },
                    onShare = { share(context, t) },
                    onCancel = { onCancel(t) },
                    onRetry = { onRetry(t) },
                    onRemove = { toRemove = t },
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    toRemove?.let { t ->
        val done = t.status == Status.DONE
        AlertDialog(
            onDismissRequest = { toRemove = null },
            title = { Text(if (done) "Delete this ${if (t.kind == MediaKind.AUDIO) "song" else "video"}?" else "Remove from the list?") },
            text = {
                Column {
                    Text(t.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    if (done) {
                        Spacer(Modifier.height(6.dp))
                        Text("The file will be deleted from your phone's storage.")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { onDelete(t); toRemove = null }) { Text(if (done) "Delete" else "Remove") } },
            dismissButton = { TextButton(onClick = { toRemove = null }) { Text("Cancel") } },
        )
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear the list?") },
        text = { Text("Finished, failed and canceled items are removed from this list. Your downloaded files stay on the phone. To delete a file, use its delete button.") },
        confirmButton = { TextButton(onClick = { onClearFinished(); confirmClear = false }) { Text("Clear list") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
    )
}

@Composable
private fun TaskRow(
    t: DownloadTask,
    watched: PlaybackPositions.Pos?,
    fixState: FixState = FixState.OK,
    onFix: () -> Unit = {},
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = t.status == Status.DONE, onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(112.dp).height(63.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF222222))) {
            if (t.thumbnail.isNotEmpty()) AsyncImage(
                model = t.thumbnail, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
            if (watched != null && t.status == Status.DONE) LinearProgressIndicator(
                progress = { watched.fraction },
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                color = MaterialTheme.colorScheme.secondary, trackColor = Color.Black.copy(alpha = 0.5f),
                drawStopIndicator = {},
            )
            if (t.kind == MediaKind.AUDIO) Icon(
                Icons.Filled.MusicNote, null, tint = Color.White,
                modifier = Modifier.align(Alignment.BottomStart).padding(4.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp)).padding(2.dp).size(16.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            val (line0, color) = statusLine(t)
            val line = buildString {
                append(line0)
                if (watched != null && t.status == Status.DONE) append(" · stopped at ${formatDuration(watched.positionMs / 1000)}")
                if (fixState == FixState.NEEDED) append(" · can't skip through")
            }
            Text(line, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (fixState != FixState.OK) {
                Spacer(Modifier.height(4.dp))
                if (fixState == FixState.FIXING) Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("Fixing the file…", style = MaterialTheme.typography.labelSmall)
                } else AssistChip(
                    onClick = onFix,
                    label = { Text("Fix", maxLines = 1) },
                    leadingIcon = { Icon(Icons.Filled.Build, null, Modifier.size(16.dp)) },
                )
            }
            if (t.status == Status.RUNNING) {
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(progress = { t.progress / 100f }, modifier = Modifier.fillMaxWidth())
            } else if (t.status == Status.CONVERTING || t.status == Status.QUEUED) {
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
        when (t.status) {
            Status.QUEUED, Status.RUNNING, Status.CONVERTING ->
                IconButton(onClick = onCancel) { Icon(Icons.Filled.Close, "Cancel") }
            Status.DONE -> {
                IconButton(onClick = onOpen) { Icon(Icons.Filled.PlayArrow, "Play") }
                IconButton(onClick = onShare) { Icon(Icons.Filled.Share, "Share") }
            }
            Status.FAILED, Status.CANCELED ->
                IconButton(onClick = onRetry) { Icon(Icons.Filled.Refresh, "Retry") }
        }
        if (!t.isActive) IconButton(onClick = onRemove) { Icon(Icons.Filled.Delete, if (t.status == Status.DONE) "Delete file" else "Remove") }
    }
}

@Composable
private fun statusLine(t: DownloadTask): Pair<String, Color> {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    return when (t.status) {
        Status.QUEUED -> "${t.qualityLabel} · Waiting…" to muted
        Status.RUNNING -> listOf(
            t.qualityLabel, "${t.progress.toInt()}%", formatEta(t.etaSec),
            if (t.connections > 1) "${t.connections} connections" else "",
        )
            .filter { it.isNotEmpty() }.joinToString(" · ") to MaterialTheme.colorScheme.primary
        Status.CONVERTING -> "${t.qualityLabel} · " +
            (if (t.kind == MediaKind.AUDIO) "Converting to MP3…" else "Finishing…") to MaterialTheme.colorScheme.primary
        Status.DONE -> listOf(t.qualityLabel, formatBytes(t.sizeBytes)).filter { it.isNotEmpty() }.joinToString(" · ") to MaterialTheme.colorScheme.tertiary
        Status.FAILED -> (t.error ?: "Failed") to MaterialTheme.colorScheme.error
        Status.CANCELED -> "Canceled" to muted
    }
}

private fun mime(t: DownloadTask) = if (t.kind == MediaKind.AUDIO) "audio/mpeg" else "video/mp4"

private fun open(context: Context, t: DownloadTask) {
    val uri = t.contentUri ?: return
    // Built-in player: seeking, and it continues where you stopped.
    com.vidora.app.PlayerActivity.start(context, uri, t.title, mime(t))
}

private fun share(context: Context, t: DownloadTask) {
    val uri = t.contentUri?.let(Uri::parse) ?: return
    val i = Intent(Intent.ACTION_SEND).setType(mime(t)).putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(i, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
