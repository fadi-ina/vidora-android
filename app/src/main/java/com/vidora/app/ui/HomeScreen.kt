package com.vidora.app.ui

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.vidora.app.SearchState
import com.vidora.app.engine.Engine
import com.vidora.app.engine.SearchItem
import com.vidora.app.ui.theme.BrandGradient

data class Site(val name: String, val url: String, val color: Color)

val SITES = listOf(
    Site("YouTube", "https://m.youtube.com", Color(0xFFE53935)),
    Site("Facebook", "https://m.facebook.com", Color(0xFF1877F2)),
    Site("Instagram", "https://www.instagram.com", Color(0xFFD62976)),
    Site("TikTok", "https://www.tiktok.com", Color(0xFF111111)),
    Site("X", "https://x.com", Color(0xFF14171A)),
    Site("Vimeo", "https://vimeo.com", Color(0xFF1AB7EA)),
    Site("Dailymotion", "https://www.dailymotion.com", Color(0xFF0066DC)),
    Site("SoundCloud", "https://m.soundcloud.com", Color(0xFFFF5500)),
)

private val POPULAR = listOf(
    "Trending music", "Football highlights", "Quran recitation", "Cartoons for kids",
    "Cooking recipes", "Comedy", "Documentary", "Podcast",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    state: SearchState,
    engine: Engine.State,
    onSubmit: (String) -> Unit,
    onClear: () -> Unit,
    onOpenSite: (String) -> Unit,
    onDownload: (SearchItem) -> Unit,
    clipLink: String? = null,
    onUseClip: () -> Unit = {},
    onDismissClip: () -> Unit = {},
    onResultVisible: (SearchItem) -> Unit = {},
) {
    var text by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val clipboard = LocalClipboardManager.current
    fun go() { focus.clearFocus(); onSubmit(text) }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Box(
                Modifier.fillMaxWidth().background(BrandGradient)
                    .statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 22.dp)
            ) {
                Column {
                    Text("Vidora", style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Text(
                        "Search, paste a link, or browse — save as MP4 or MP3",
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(14.dp))
                    TextField(
                        value = text,
                        onValueChange = { text = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(28.dp),
                        placeholder = { Text("Search videos or paste a link") },
                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                        trailingIcon = {
                            if (text.isNotEmpty()) IconButton(onClick = { text = ""; onClear() }) {
                                Icon(Icons.Filled.Close, "Clear")
                            } else IconButton(onClick = {
                                clipboard.getText()?.text?.let { text = it.trim(); go() }
                            }) { Icon(Icons.Filled.ContentPaste, "Paste link") }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { go() }),
                        colors = TextFieldDefaults.colors(
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            focusedContainerColor = Color.White,
                            unfocusedContainerColor = Color.White,
                            focusedTextColor = Color(0xFF1B1822),
                            unfocusedTextColor = Color(0xFF1B1822),
                        ),
                    )
                }
            }
        }

        if (clipLink != null) item { ClipBanner(clipLink, onUseClip, onDismissClip) }

        if (engine is Engine.State.Starting) item {
            EngineBanner("Preparing the download engine… (first start takes a few seconds)")
        }
        if (engine is Engine.State.Failed) item {
            EngineBanner("Download engine failed to start: ${engine.message}")
        }

        when (state) {
            SearchState.Idle -> {
                item { SectionTitle("Download from") }
                item {
                    FlowRow(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        maxItemsInEachRow = 4,
                    ) { SITES.forEach { SiteTile(it) { onOpenSite(it.url) } } }
                }
                item { SectionTitle("Popular searches") }
                item {
                    FlowRow(
                        Modifier.padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        POPULAR.forEach { q ->
                            AssistChip(
                                onClick = { text = q; onSubmit(q) },
                                label = { Text(q) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.TrendingUp, null, Modifier.size(18.dp)) },
                            )
                        }
                    }
                }
                item { HowTo() }
            }
            SearchState.Loading -> item {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            is SearchState.Error -> item {
                Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(state.message, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { go() }) { Text("Try again") }
                }
            }
            is SearchState.Results -> {
                item { SectionTitle("Results for \"${state.query}\"") }
                items(state.items, key = { it.id }) {
                    // Pre-load qualities as results come into view (one lookup at a time).
                    LaunchedEffect(it.id) { onResultVisible(it) }
                    ResultCard(it) { onDownload(it) }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun EngineBanner(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(16.dp),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(12.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ClipBanner(url: String, onUse: () -> Unit, onDismiss: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Row(Modifier.padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.ContentPaste, null)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Download the link you copied?", style = MaterialTheme.typography.titleMedium)
                Text(url, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Button(onClick = onUse) { Text("Download") }
            IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "Dismiss") }
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 10.dp),
    )
}

@Composable
private fun SiteTile(site: Site, onClick: () -> Unit) {
    Column(
        Modifier.width(80.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(site.color),
            contentAlignment = Alignment.Center,
        ) {
            Text(site.name.take(1), color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
        }
        Spacer(Modifier.height(6.dp))
        Text(site.name, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
private fun HowTo() {
    Card(
        Modifier.fillMaxWidth().padding(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Three ways to download", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text("1. Search above and tap the download button on a result.", style = MaterialTheme.typography.bodyMedium)
            Text("2. Paste a video link into the search box.", style = MaterialTheme.typography.bodyMedium)
            Text("3. In any app, tap Share → Vidora, or open a site above and tap Download.", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                "Only download videos you own or have permission to save.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ResultCard(item: SearchItem, onDownload: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clickable(onClick = onDownload),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(1.dp),
    ) {
        Box {
            AsyncImage(
                model = item.thumbnail, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFF222222)),
            )
            val d = formatDuration(item.durationSec)
            if (d.isNotEmpty()) Text(
                d, color = Color.White, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
                    .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(
                    listOf(item.channel, formatViews(item.viewCount)).filter { it.isNotEmpty() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            FilledTonalIconButton(onClick = onDownload) { Icon(Icons.Filled.Download, "Download") }
        }
    }
}
