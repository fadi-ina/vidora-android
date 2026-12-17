package com.vidora.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vidora.app.BuildConfigInfo
import com.vidora.app.engine.Engine

@Composable
fun SettingsScreen(engine: Engine.State, updating: Boolean, onUpdate: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Settings", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(16.dp))

        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                leadingContent = { Icon(Icons.Filled.SystemUpdate, null) },
                headlineContent = { Text("Download engine") },
                supportingContent = {
                    Text(
                        when (engine) {
                            Engine.State.Starting -> "Starting…"
                            is Engine.State.Ready -> "yt-dlp ${engine.version}. Updated automatically every 2 days; update now if a site stops working."
                            is Engine.State.Failed -> "Failed to start: ${engine.message}"
                        }
                    )
                },
            )
            Button(
                onClick = onUpdate, enabled = !updating && engine is Engine.State.Ready,
                modifier = Modifier.padding(start = 16.dp, bottom = 16.dp),
            ) {
                if (updating) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Updating…")
                } else Text("Update engine now")
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                leadingContent = { Icon(Icons.Filled.Folder, null) },
                headlineContent = { Text("Where files are saved") },
                supportingContent = { Text("Videos (MP4): Movies/Vidora\nMusic (MP3): Music/Vidora\nThey also appear in your Gallery and music player.") },
            )
        }
        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                leadingContent = { Icon(Icons.Filled.Info, null) },
                headlineContent = { Text("About Vidora ${BuildConfigInfo.VERSION}") },
                supportingContent = {
                    Text(
                        "Works with YouTube, Facebook, Instagram, TikTok, X, Vimeo and 1,000+ other sites " +
                            "through the open-source yt-dlp and FFmpeg projects.\n\n" +
                            "Respect copyright: download only content you own, content that is free to " +
                            "share, or content you have permission to save. Some sites forbid downloading in their terms."
                    )
                },
            )
        }
    }
}
