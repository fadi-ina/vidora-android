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
import com.vidora.app.browser.FoundMedia
import com.vidora.app.browser.MediaType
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
    onDownloadFound: (SheetSource, FoundMedia, Int, MediaKind, Int?) -> Unit,
    onQuick: (SheetSource, MediaKind, Int?) -> Unit,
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
                    Header(src.title ?: src.url, src.thumbnail, null, src.durationSec.takeIf { it > 0 })
                    FoundOnPage(src) { m, i, k, q -> onDownloadFound(src, m, i, k, q) }
                    if (src.quickAllowed) QuickOptions(src.durationSec) { k, q -> onQuick(src, k, q) }
                }
                is SheetState.Error -> {
                    val src = state.source
                    val hasFound = !src.found.isNullOrEmpty()
                    if (!hasFound) {
                        Text("Can't download this", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        Text(state.message, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!state.detail.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Details: ${state.detail}", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (src.fromBrowser) PlayFirstTip()
                    } else {
                        Header(src.title ?: "This page", src.thumbnail, null, null)
                    }
                    FoundOnPage(src) { m, i, k, q -> onDownloadFound(src, m, i, k, q) }
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (!hasFound) Button(onClick = { onRetry(src) }) { Text("Try again") }
                        if (!src.fromBrowser) OutlinedButton(onClick = { onWatch(src.url) }) { Text("Open in browser") }
                    }
                }
                is SheetState.PageOnly -> {
                    val src = state.source
                    Header(src.title ?: "This page", src.thumbnail, null, null)
                    FoundOnPage(src) { m, i, k, q -> onDownloadFound(src, m, i, k, q) }
                    if (src.found?.isEmpty() == true) {
                        Spacer(Modifier.height(12.dp))
                        Text("No video found on this page yet", style = MaterialTheme.typography.titleMedium)
                        PlayFirstTip()
                    }
                }
                is SheetState.Ready -> {
                    val src = state.source
                    ReadyContent(state.info, { i, k, q -> onDownload(src, i, k, q) }, onWatch, showWatch = !src.fromBrowser)
                    FoundOnPage(src, title = "Other videos on this page") { m, i, k, q -> onDownloadFound(src, m, i, k, q) }
                }
                SheetState.Hidden -> Unit
            }
        }
    }
}

@Composable
private fun PlayFirstTip() {
    Spacer(Modifier.height(6.dp))
    Text(
        "Tip: start playing the video in the browser, wait a few seconds, then tap Download again.",
        style = MaterialTheme.typography.bodyMedium,
    )
}

/** Quality buttons shown at once, while the real list (with sizes) loads. */
@Composable
internal fun QuickOptions(durationSec: Long, onPick: (MediaKind, Int?) -> Unit) {
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            "Checking exact qualities and sizes… you can choose now.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    GroupTitle(Icons.Filled.Videocam, "Video · MP4")
    OptionRow("Best quality", "", accent = true) { onPick(MediaKind.VIDEO, null) }
    Commands.QUICK_HEIGHTS.forEach { h ->
        OptionRow("${h}p" + qualityTag(h), "", accent = false) { onPick(MediaKind.VIDEO, h) }
    }
    GroupTitle(Icons.Filled.MusicNote, "Audio · MP3")
    Commands.AUDIO_BITRATES.forEachIndexed { i, kbps ->
        OptionRow(
            "$kbps kbps", if (durationSec > 0) formatBytes(Parsers.mp3Bytes(durationSec, kbps)) else "",
            accent = i == 1,
        ) { onPick(MediaKind.AUDIO, kbps) }
    }
}

/** Real video/audio files the page played (checked; ads, pages and tiny clips removed). */
@Composable
private fun FoundOnPage(
    src: SheetSource,
    title: String = "Videos on this page",
    onPick: (FoundMedia, Int, MediaKind, Int?) -> Unit,
) {
    if (!src.fromBrowser) return
    val found = src.found
    when {
        found == null -> {
            GroupTitle(Icons.Filled.TravelExplore, title)
            Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("Checking which files are real videos…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        found.isNotEmpty() -> FoundSection(title, found, onPick)
    }
}

@Composable
internal fun FoundSection(
    title: String?,
    items: List<FoundMedia>,
    onPick: (FoundMedia, Int, MediaKind, Int?) -> Unit,
) {
    if (title != null) GroupTitle(Icons.Filled.TravelExplore, title)
    items.forEachIndexed { i, m ->
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (i == 0 && items.size > 1) {
                        Surface(color = MaterialTheme.colorScheme.tertiary, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                "Main", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(m.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    describe(m), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (m.type != MediaType.AUDIO) {
                FilledTonalButton(onClick = { onPick(m, i, MediaKind.VIDEO, null) }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                    Text("MP4")
                }
                Spacer(Modifier.width(6.dp))
            }
            OutlinedButton(onClick = { onPick(m, i, MediaKind.AUDIO, 192) }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                Text("MP3")
            }
        }
    }
}

private fun describe(m: FoundMedia): String = listOfNotNull(
    when (m.type) {
        MediaType.HLS -> "Stream"
        MediaType.DASH -> "Stream"
        MediaType.AUDIO -> m.ext.uppercase() + " audio"
        MediaType.VIDEO -> m.ext.uppercase()
    },
    m.height.takeIf { it > 0 }?.let { "up to ${it}p" },
    formatBytes(m.sizeBytes).takeIf { it.isNotEmpty() },
    formatDuration(m.durationSec).takeIf { it.isNotEmpty() },
    m.host.removePrefix("www."),
).joinToString(" · ")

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
