package com.vidora.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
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
import com.vidora.app.SheetSource
import com.vidora.app.SheetState
import com.vidora.app.browser.DetectedMedia
import com.vidora.app.engine.Commands
import com.vidora.app.engine.MediaInfo
import com.vidora.app.engine.MediaKind
import com.vidora.app.engine.Parsers

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadSheet(
    state: SheetState,
    onDismiss: () -> Unit,
    onDownload: (SheetSource, MediaInfo, MediaKind, Int?) -> Unit,
    onDownloadDetected: (SheetSource, DetectedMedia, Int, MediaKind, Int?) -> Unit,
    onRetry: (SheetSource) -> Unit,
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
                    val src = state.source
                    Header(src.title ?: "Reading link…", src.thumbnail, null, null)
                    Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) {
                        CircularProgressIndicator()
                    }
                    Text(
                        "Finding available qualities…",
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (src.detected.isNotEmpty()) DetectedSection(
                        "Found on this page", src.detected,
                    ) { m, i, k, q -> onDownloadDetected(src, m, i, k, q) }
                }
                is SheetState.Error -> {
                    val src = state.source
                    if (src.detected.isNotEmpty()) {
                        Text("Videos found on this page", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "The page's main video could not be read (${state.message.trimEnd('.')}), " +
                                "but the page played these files:",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        DetectedSection(null, src.detected) { m, i, k, q -> onDownloadDetected(src, m, i, k, q) }
                    } else {
                        Text("Can't download this", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        Text(state.message, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (src.fromBrowser) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Tip: start playing the video in the browser, then tap Download again — " +
                                    "Vidora will offer the file the page plays.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                    if (!state.detail.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Details: ${state.detail}", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = { onRetry(src) }) { Text("Try again") }
                        if (!src.fromBrowser) OutlinedButton(onClick = { onWatch(src.url) }) { Text("Open in browser") }
                    }
                }
                is SheetState.Ready -> {
                    val src = state.source
                    ReadyContent(state.info, { i, k, q -> onDownload(src, i, k, q) }, onWatch, showWatch = !src.fromBrowser)
                    if (src.detected.isNotEmpty()) DetectedSection(
                        "Other videos on this page", src.detected,
                    ) { m, i, k, q -> onDownloadDetected(src, m, i, k, q) }
                }
                SheetState.Hidden -> Unit
            }
        }
    }
}

/** Files the browser saw the page play, each downloadable as MP4 or MP3. */
@Composable
internal fun DetectedSection(
    title: String?,
    items: List<DetectedMedia>,
    onPick: (DetectedMedia, Int, MediaKind, Int?) -> Unit,
) {
    if (title != null) GroupTitle(Icons.Filled.TravelExplore, title)
    else Spacer(Modifier.height(8.dp))
    items.forEachIndexed { i, m ->
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("${i + 1}. ${m.label}", style = MaterialTheme.typography.titleMedium)
                Text(
                    m.url.substringAfter("://").substringBefore('?'), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(onClick = { onPick(m, i, MediaKind.VIDEO, null) }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                Text("MP4")
            }
            Spacer(Modifier.width(6.dp))
            OutlinedButton(onClick = { onPick(m, i, MediaKind.AUDIO, 192) }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                Text("MP3")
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
    showWatch: Boolean = true,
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
    if (showWatch) OutlinedButton(onClick = { onWatch(info.url) }, modifier = Modifier.fillMaxWidth()) {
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
