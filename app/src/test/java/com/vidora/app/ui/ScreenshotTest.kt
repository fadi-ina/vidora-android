package com.vidora.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import app.cash.paparazzi.detectEnvironment
import com.vidora.app.SearchState
import com.vidora.app.browser.AdBlocker
import com.vidora.app.browser.FoundMedia
import com.vidora.app.browser.MediaType
import com.vidora.app.data.DownloadTask
import com.vidora.app.data.Status
import com.vidora.app.engine.Engine
import com.vidora.app.engine.MediaInfo
import com.vidora.app.engine.MediaKind
import com.vidora.app.engine.SearchItem
import com.vidora.app.engine.VideoOption
import com.vidora.app.ui.theme.VidoraTheme
import org.junit.Rule
import org.junit.Test

/** Renders the main screens with sample data (images are not loaded on the JVM). */
class ScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6,
        maxPercentDifference = 0.1,
        // Paparazzi 1.3.x renders with API 34; compileSdk 35 text APIs crash it.
        environment = detectEnvironment().run {
            copy(compileSdkVersion = 34)
        },
    )

    private fun shot(content: @Composable () -> Unit) = paparazzi.snapshot {
        VidoraTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() } }
    }

    private val results = listOf(
        SearchItem("a", "https://youtu.be/a", "Wild Iraq: the marshes of the south — full documentary", "Nature Channel", 2712, 1_250_000, ""),
        SearchItem("b", "https://youtu.be/b", "Top 10 football goals of the week", "Sports Today", 645, 89_300, ""),
        SearchItem("c", "https://youtu.be/c", "Relaxing oud music for studying", "Oud Masters", 3605, 4_100_000, ""),
    )

    @Test fun home() = shot {
        HomeScreen(SearchState.Idle, Engine.State.Ready("2026.12.12"), {}, {}, {}, {})
    }

    @Test fun searchResults() = shot {
        HomeScreen(SearchState.Results("documentary", results), Engine.State.Ready("2026.12.12"), {}, {}, {}, {})
    }

    @Test fun downloadOptions() = shot {
        Column(Modifier.padding(20.dp)) {
            ReadyContent(
                MediaInfo(
                    url = "https://youtu.be/a", title = "Wild Iraq: the marshes of the south — full documentary",
                    uploader = "Nature Channel", durationSec = 2712, thumbnail = "", site = "Youtube",
                    videoOptions = listOf(
                        VideoOption(1080, 412_000_000), VideoOption(720, 198_000_000),
                        VideoOption(480, 96_000_000), VideoOption(360, 61_000_000),
                    ),
                    isLive = false,
                ),
                onDownload = { _, _, _ -> }, onWatch = {},
            )
        }
    }

    @Test fun downloads() = shot {
        DownloadsScreen(
            tasks = listOf(
                DownloadTask("1", "u", "Wild Iraq: the marshes of the south", "", MediaKind.VIDEO, 720, Status.RUNNING, progress = 46f, etaSec = 83, connections = 16),
                DownloadTask("2", "u", "Relaxing oud music for studying", "", MediaKind.AUDIO, 192, Status.CONVERTING, progress = 100f),
                DownloadTask("3", "u", "Top 10 football goals of the week", "", MediaKind.VIDEO, 1080, Status.DONE, progress = 100f, sizeBytes = 84_000_000, contentUri = "content://x"),
                DownloadTask("4", "u", "Morning Quran recitation", "", MediaKind.AUDIO, 320, Status.DONE, progress = 100f, sizeBytes = 9_400_000, contentUri = "content://y"),
                DownloadTask("5", "u", "Private clip", "", MediaKind.VIDEO, 480, Status.FAILED, error = "This video is private"),
            ),
            onCancel = {}, onRetry = {}, onDelete = {}, onClearFinished = {},
            positions = mapOf("content://x" to com.vidora.app.data.PlaybackPositions.Pos(754_000, 2_100_000)),
            needsFix = setOf("3"),
        )
    }

    @Test fun settings() = shot {
        SettingsScreen(
            SettingsState(
                Engine.State.Ready("2026.12.12"), engineUpdating = false, adBlock = true,
                adList = AdBlocker.Info(90_754, 0), adListUpdating = false, browserLogin = true, clipboard = true,
            ),
            {}, {}, {}, {}, {},
        )
    }

    @Test fun foundOnPage() = shot {
        Column(Modifier.padding(20.dp)) {
            FoundSection(
                "Videos on this page",
                listOf(
                    FoundMedia("https://cdn.site.com/hls/master.m3u8", MediaType.HLS, "m3u8", 0, 1080, 0, "Babylon: the lost city — full documentary", "https://site.com/v/1", null),
                    FoundMedia("https://video.xx.fbcdn.net/v/t42/123_n.mp4", MediaType.VIDEO, "mp4", 24_300_000, 0, 0, "Babylon: the lost city — trailer", "https://site.com/v/1", null),
                ),
            ) { _, _, _, _ -> }
        }
    }

    @Test fun quickOptions() = shot {
        Column(Modifier.padding(20.dp)) { QuickOptions(durationSec = 2712) { _, _ -> } }
    }

    @Test fun homeWithCopiedLink() = shot {
        HomeScreen(
            SearchState.Idle, Engine.State.Ready("2026.12.12"), {}, {}, {}, {},
            clipLink = "https://www.instagram.com/reel/C9xYz12AbC/",
        )
    }
}
