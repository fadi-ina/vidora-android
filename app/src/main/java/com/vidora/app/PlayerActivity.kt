package com.vidora.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.vidora.app.ui.formatDuration
import com.vidora.app.ui.theme.VidoraTheme
import kotlinx.coroutines.delay

/**
 * Built-in player: full seek bar, 10 s back / forward, and it continues from where you
 * stopped last time (with a "Start over" button).
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
class PlayerActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_URI = "uri"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_MIME = "mime"

        fun start(context: Context, uri: String, title: String, mime: String) {
            context.startActivity(
                Intent(context, PlayerActivity::class.java)
                    .putExtra(EXTRA_URI, uri).putExtra(EXTRA_TITLE, title).putExtra(EXTRA_MIME, mime)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    private var player: ExoPlayer? = null
    private lateinit var key: String
    private val positions by lazy { VidoraApp.positions(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val uri = intent.getStringExtra(EXTRA_URI) ?: return finish()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val mime = intent.getStringExtra(EXTRA_MIME).orEmpty()
        key = uri
        val isAudio = mime.startsWith("audio/")
        if (!isAudio) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR

        val saved = positions.get(key)
        val exo = ExoPlayer.Builder(this)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
        exo.setMediaItem(MediaItem.fromUri(Uri.parse(uri)))
        if (saved != null) exo.seekTo(saved.positionMs)
        exo.prepare()
        exo.playWhenReady = true
        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) positions.clear(key)
            }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                Toast.makeText(this@PlayerActivity, "Can't play this file here: ${error.errorCodeName}. Opening it in another app.", Toast.LENGTH_LONG).show()
                openElsewhere(uri, mime)
                finish()
            }
        })
        player = exo

        setContent {
            VidoraTheme {
                PlayerScreen(exo, title, isAudio, resumedAt = saved?.positionMs,
                    onBack = { finish() }, onOpenElsewhere = { openElsewhere(uri, mime) })
            }
        }
        if (!isAudio) WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun savePosition() {
        val p = player ?: return
        positions.save(key, p.currentPosition, p.duration)
    }

    override fun onPause() {
        super.onPause()
        savePosition()
        player?.pause()
    }

    override fun onDestroy() {
        savePosition()
        player?.release()
        player = null
        super.onDestroy()
    }

    private fun openElsewhere(uri: String, mime: String) {
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try { startActivity(Intent.createChooser(i, "Open with")) } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "No other app can open this file", Toast.LENGTH_SHORT).show()
        }
    }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
@Composable
private fun PlayerScreen(
    exo: ExoPlayer,
    title: String,
    isAudio: Boolean,
    resumedAt: Long?,
    onBack: () -> Unit,
    onOpenElsewhere: () -> Unit,
) {
    var showResume by remember { mutableStateOf(resumedAt != null) }
    var controlsVisible by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(6000); showResume = false }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exo
                    setShowNextButton(false)
                    setShowPreviousButton(false)
                    if (isAudio) { controllerShowTimeoutMs = 0; controllerHideOnTouch = false }
                    setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v ->
                        controlsVisible = v == android.view.View.VISIBLE
                    })
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
        if (controlsVisible) Row(
            Modifier.fillMaxWidth().statusBarsPadding().background(Color.Black.copy(alpha = 0.4f)).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text(title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            IconButton(onClick = onOpenElsewhere) { Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open in another app", tint = Color.White) }
        }
        if (showResume && resumedAt != null) Surface(
            color = Color(0xE6222222), shape = RoundedCornerShape(24.dp),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp),
        ) {
            Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Continuing from ${formatDuration(resumedAt / 1000)}", color = Color.White)
                TextButton(onClick = { exo.seekTo(0); showResume = false }) {
                    Text("Start over", color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}
