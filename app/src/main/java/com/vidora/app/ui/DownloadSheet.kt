package com.vidora.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.vidora.app.SheetState
import com.vidora.app.engine.Commands
import com.vidora.app.engine.MediaInfo
import com.vidora.app.engine.MediaKind
import com.vidora.app.engine.Parsers

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadSheet(
    state: SheetState,
    onDismiss: () -> Unit,
    onDownload: (MediaInfo, MediaKind, Int?) -> Unit,
    onRetry: (String) -> Unit,
    onWatch: (String) -> Unit,
) {
    if (state is SheetState.Hidden) return
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp)
        ) {
            when (state) {
                is SheetState.Loading -> {
                    Header(state.title ?: "Reading link…", state.thumbnail, null, null)
                    Row(Modifier.fillMaxWidth().padding(32.dp), horizontalArrangement = Arrangement.Center) {
                        CircularProgressIndicator()
                    }
                    Text(
                        "Finding available qualities…",
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                is SheetState.Error -> {
                    Text("Can't download this", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    Text(state.message, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    Text(state.url, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = { onRetry(state.url) }) { Text("Try again") }
                        OutlinedButton(onClick = { onWatch(state.url) }) { Text("Open in browser") }
                    }
                }
                is SheetState.Ready -> ReadyContent(state.info, onDownload, onWatch)
                SheetState.Hidden -> Unit
            }
        }
    }
}

@Composable
private fun Header(title: String, thumbnail: String?, subtitle: String?, duration: Long?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(128.dp).height(72.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF222222))) {
            if (!thumbnail.isNullOrEmpty()) AsyncImage(
                model = thumbnail, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(subtitle?.takeIf { it.isNotEmpty() }, duration?.let { formatDuration(it) }?.takeIf { it.isNotEmpty() })
            if (meta.isNotEmpty()) Text(
                meta.joinToString(" · "), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            )
        }
    }
}

@Composable
internal fun ReadyContent(
    info: MediaInfo,
    onDownload: (MediaInfo, MediaKind, Int?) -> Unit,
    onWatch: (String) -> Unit,
) {
    Header(info.title, info.thumbnail, listOf(info.uploader, info.site).filter { it.isNotEmpty() }.joinToString(" · "), info.durationSec)
    Spacer(Modifier.height(8.dp))
    if (info.isLive) {
        Text("This is a live stream; it can only be saved once the stream has ended.", color = MaterialTheme.colorScheme.error)
    }

    GroupTitle(Icons.Filled.Videocam, "Video · MP4")
    if (info.videoOptions.isEmpty()) {
        OptionRow("Best available", "", accent = true) { onDownload(info, MediaKind.VIDEO, null) }
    } else {
        info.videoOptions.forEachIndexed { i, opt ->
            OptionRow(
                label = "${opt.height}p" + qualityTag(opt.height),
                size = formatBytes(opt.approxBytes),
                accent = i == 0,
            ) { onDownload(info, MediaKind.VIDEO, opt.height) }
        }
    }

    GroupTitle(Icons.Filled.MusicNote, "Audio · MP3")
    Commands.AUDIO_BITRATES.forEachIndexed { i, kbps ->
        OptionRow(
            label = "$kbps kbps" + if (kbps == 320) "  (High)" else if (kbps == 128) "  (Small)" else "",
            size = formatBytes(Parsers.mp3Bytes(info.durationSec, kbps)),
            accent = i == 1,
        ) { onDownload(info, MediaKind.AUDIO, kbps) }
    }

    Spacer(Modifier.height(12.dp))
    OutlinedButton(onClick = { onWatch(info.url) }, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Filled.OpenInBrowser, null)
        Spacer(Modifier.width(8.dp))
        Text("Watch in browser")
    }
}

private fun qualityTag(h: Int) = when {
    h >= 2160 -> "  4K"
    h >= 1440 -> "  2K"
    h >= 720 -> "  HD"
    else -> ""
}

@Composable
private fun GroupTitle(icon: ImageVector, text: String) {
    Spacer(Modifier.height(16.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
    Spacer(Modifier.height(6.dp))
    HorizontalDivider()
}

@Composable
private fun OptionRow(label: String, size: String, accent: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (size.isNotEmpty()) Text(
            "≈ $size", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
        ) {
            Icon(
                Icons.Filled.Download, "Download $label",
                tint = if (accent) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp).size(20.dp),
            )
        }
    }
}
