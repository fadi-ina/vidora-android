package com.vidora.app.ui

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.vidora.app.BuildConfigInfo
import com.vidora.app.browser.AdBlocker
import com.vidora.app.engine.Engine
import java.text.DateFormat
import java.util.Date
import java.util.Locale

data class SettingsState(
    val engine: Engine.State,
    val engineUpdating: Boolean,
    val adBlock: Boolean,
    val adList: AdBlocker.Info,
    val adListUpdating: Boolean,
    val browserLogin: Boolean,
    val clipboard: Boolean,
    val fastDownload: Boolean = true,
)

@Composable
fun SettingsScreen(
    s: SettingsState,
    onUpdateEngine: () -> Unit,
    onAdBlock: (Boolean) -> Unit,
    onUpdateAdList: () -> Unit,
    onBrowserLogin: (Boolean) -> Unit,
    onClipboard: (Boolean) -> Unit,
    onFastDownload: (Boolean) -> Unit = {},
) {
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Settings", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(16.dp))

        SettingCard {
            ToggleItem(
                Icons.Filled.Shield, "Block ads in the browser",
                "Blocks ad and tracker sites quietly, so most pages can't tell. " +
                    "Also skips video ads on YouTube in the browser. " +
                    "You can also tap the shield in the browser's address bar.",
                s.adBlock, onAdBlock,
            )
            Row(Modifier.padding(start = 56.dp, end = 16.dp, bottom = 14.dp)) {
                Column(Modifier.weight(1f)) {
                    val date = if (s.adList.updatedAt > 0)
                        DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault()).format(Date(s.adList.updatedAt))
                    else "built-in list"
                    Text(
                        "%,d ad & tracker sites · %s".format(s.adList.domains, date),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = onUpdateAdList, enabled = !s.adListUpdating) {
                    Text(if (s.adListUpdating) "Updating…" else "Update list")
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        SettingCard {
            ToggleItem(
                Icons.Filled.Speed, "Fast downloads (many connections)",
                "Downloads each file over up to 16 connections at once when the website allows it, " +
                    "and stream pieces 8 at a time. Websites that allow only one connection still work.",
                s.fastDownload, onFastDownload,
            )
        }
        Spacer(Modifier.height(12.dp))
        SettingCard {
            ToggleItem(
                Icons.AutoMirrored.Filled.Login, "Use my browser sign-in for downloads",
                "When you are signed in to a site (Instagram, Facebook, …) in Vidora's browser, " +
                    "downloads from that site use your sign-in. Your sign-in stays on this phone.",
                s.browserLogin, onBrowserLogin,
            )
        }
        Spacer(Modifier.height(12.dp))
        SettingCard {
            ToggleItem(
                Icons.Filled.ContentPaste, "Offer to download copied links",
                "When you open Vidora after copying a video link, it offers to download it.",
                s.clipboard, onClipboard,
            )
        }
        Spacer(Modifier.height(12.dp))
        SettingCard {
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                leadingContent = { Icon(Icons.Filled.SystemUpdate, null) },
                headlineContent = { Text("Download engine") },
                supportingContent = {
                    Text(
                        when (val e = s.engine) {
                            Engine.State.Starting -> "Starting…"
                            is Engine.State.Ready -> "yt-dlp ${e.version}. Updated automatically every 2 days; update now if a site stops working."
                            is Engine.State.Failed -> "Failed to start: ${e.message}"
                        }
                    )
                },
            )
            Button(
                onClick = onUpdateEngine, enabled = !s.engineUpdating && s.engine is Engine.State.Ready,
                modifier = Modifier.padding(start = 16.dp, bottom = 16.dp),
            ) {
                if (s.engineUpdating) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Updating…")
                } else Text("Update engine now")
            }
        }
        Spacer(Modifier.height(12.dp))
        SettingCard {
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                leadingContent = { Icon(Icons.Filled.Folder, null) },
                headlineContent = { Text("Where files are saved") },
                supportingContent = { Text("Videos (MP4): Movies/Vidora\nMusic (MP3): Music/Vidora") },
            )
        }
        Spacer(Modifier.height(12.dp))
        SettingCard {
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                leadingContent = { Icon(Icons.Filled.Info, null) },
                headlineContent = { Text("About Vidora ${BuildConfigInfo.VERSION}") },
                supportingContent = {
                    Text(
                        "Works with YouTube, Facebook, Instagram, TikTok, X, Vimeo and 1,000+ other sites " +
                            "through the open-source yt-dlp and FFmpeg projects. Ad list: StevenBlack/hosts (MIT).\n\n" +
                            "Respect copyright: download only content you own, content that is free to " +
                            "share, or content you have permission to save. Some sites forbid downloading in their terms."
                    )
                },
            )
        }
    }
}

@Composable
private fun SettingCard(content: @Composable () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) { content() }
}

@Composable
private fun ToggleItem(icon: ImageVector, title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = { Icon(icon, null) },
        headlineContent = { Text(title) },
        supportingContent = { Text(body) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
    )
}
