package com.vidora.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vidora.app.ui.BrowserFullscreen
import com.vidora.app.ui.BrowserScreen
import com.vidora.app.ui.SettingsState
import com.vidora.app.ui.DownloadSheet
import com.vidora.app.ui.DownloadsScreen
import com.vidora.app.ui.HomeScreen
import com.vidora.app.ui.SettingsScreen
import com.vidora.app.ui.rememberBrowser
import com.vidora.app.ui.theme.VidoraTheme

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_OPEN_DOWNLOADS = "open_downloads"
    }

    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent)
        setContent { VidoraTheme { AppRoot(vm) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        when {
            intent == null -> Unit
            intent.action == Intent.ACTION_SEND -> vm.handleShared(intent.getStringExtra(Intent.EXTRA_TEXT))
            intent.getBooleanExtra(EXTRA_OPEN_DOWNLOADS, false) -> vm.selectTab(Tab.DOWNLOADS)
        }
    }
}

@Composable
private fun AppRoot(vm: MainViewModel) {
    val tab by vm.tab.collectAsStateWithLifecycle()
    val search by vm.search.collectAsStateWithLifecycle()
    val sheet by vm.sheet.collectAsStateWithLifecycle()
    val engine by vm.engineState.collectAsStateWithLifecycle()
    val updating by vm.engineUpdating.collectAsStateWithLifecycle()
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val browserUrl by vm.browserUrl.collectAsStateWithLifecycle()
    val adBlock by vm.adBlock.collectAsStateWithLifecycle()
    val adList by vm.adListInfo.collectAsStateWithLifecycle()
    val adListUpdating by vm.adListUpdating.collectAsStateWithLifecycle()
    val browserLogin by vm.browserLogin.collectAsStateWithLifecycle()
    val clipboardDetect by vm.clipboardDetect.collectAsStateWithLifecycle()
    val clipLink by vm.clipLink.collectAsStateWithLifecycle()
    val fastDownload by vm.fastDownload.collectAsStateWithLifecycle()
    val positions by vm.positions.collectAsStateWithLifecycle()
    val needsFix by vm.needsFix.collectAsStateWithLifecycle()
    val fixing by vm.fixing.collectAsStateWithLifecycle()
    LaunchedEffect(tab, downloads.size) { if (tab == Tab.DOWNLOADS) vm.checkFiles() }
    val deleteConsent by vm.deleteConsent.collectAsStateWithLifecycle()
    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.onDeleteConsent(it.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(deleteConsent) {
        deleteConsent?.let { consentLauncher.launch(IntentSenderRequest.Builder(it.request).build()) }
    }
    val snackbar = remember { SnackbarHostState() }
    val browser = rememberBrowser(onFileDownload = vm::fileDownload)
    val clipboard = LocalClipboardManager.current
    val focused = LocalWindowInfo.current.isWindowFocused

    AskPermissions()
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    // Clipboard can only be read while the window has focus (Android 10+).
    LaunchedEffect(focused) {
        if (focused) vm.onClipboard(runCatching { clipboard.getText()?.text }.getOrNull())
    }
    FullscreenSystemBars(browser.customView != null)

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = tab == Tab.HOME, onClick = { vm.selectTab(Tab.HOME) },
                        icon = { Icon(Icons.Filled.Home, null) }, label = { Text("Home") },
                    )
                    NavigationBarItem(
                        selected = tab == Tab.BROWSER, onClick = { vm.selectTab(Tab.BROWSER) },
                        icon = { Icon(Icons.Filled.Language, null) }, label = { Text("Browser") },
                    )
                    NavigationBarItem(
                        selected = tab == Tab.DOWNLOADS, onClick = { vm.selectTab(Tab.DOWNLOADS) },
                        icon = {
                            val active = downloads.count { it.isActive }
                            BadgedBox(badge = { if (active > 0) Badge { Text("$active") } }) {
                                Icon(Icons.Filled.Download, null)
                            }
                        },
                        label = { Text("Downloads") },
                    )
                    NavigationBarItem(
                        selected = tab == Tab.SETTINGS, onClick = { vm.selectTab(Tab.SETTINGS) },
                        icon = { Icon(Icons.Filled.Settings, null) }, label = { Text("Settings") },
                    )
                }
            },
            containerColor = MaterialTheme.colorScheme.background,
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when (tab) {
                    Tab.HOME -> HomeScreen(
                        state = search, engine = engine,
                        onSubmit = vm::submit, onClear = vm::clearSearch,
                        onOpenSite = vm::openInBrowser,
                        onDownload = { vm.openSheet(it.url, it.title, it.thumbnail, it.durationSec) },
                        clipLink = clipLink, onUseClip = vm::useClip, onDismissClip = vm::dismissClip,
                        onResultVisible = { vm.prefetch(it.url) },
                    )
                    Tab.BROWSER -> BrowserScreen(
                        holder = browser, adBlock = adBlock, requestedUrl = browserUrl,
                        onRequestConsumed = vm::browserUrlConsumed,
                        onToggleAdBlock = vm::setAdBlock,
                        onDownload = { url, title, ua, media, thumb -> vm.openSheetFromBrowser(url, title, ua, media, thumb) },
                        onVideoPage = vm::onBrowserVideoPage,
                    )
                    Tab.DOWNLOADS -> DownloadsScreen(
                        tasks = downloads, onCancel = vm::cancel, onRetry = vm::retry,
                        onDelete = vm::delete, onClearFinished = vm::clearFinished,
                        positions = positions,
                        needsFix = needsFix, fixing = fixing, onFix = vm::fixFile,
                    )
                    Tab.SETTINGS -> SettingsScreen(
                        s = SettingsState(engine, updating, adBlock, adList, adListUpdating, browserLogin, clipboardDetect, fastDownload),
                        onUpdateEngine = vm::updateEngine,
                        onAdBlock = vm::setAdBlock,
                        onUpdateAdList = vm::updateAdList,
                        onBrowserLogin = vm::setBrowserLogin,
                        onClipboard = vm::setClipboardDetect,
                        onFastDownload = vm::setFastDownload,
                    )
                }
            }
        }
        if (browser.customView != null) {
            Box(Modifier.fillMaxSize().background(Color.Black)) { BrowserFullscreen(browser) }
        }
    }

    DownloadSheet(
        state = sheet,
        onDismiss = vm::closeSheet,
        onDownload = vm::download,
        onDownloadFound = vm::downloadFound,
        onQuick = vm::downloadQuick,
        onRetry = vm::retrySheet,
        onWatch = vm::openInBrowser,
    )
}

/** Hides the status and navigation bars while a browser video is full screen. */
@Composable
private fun FullscreenSystemBars(fullscreen: Boolean) {
    val view = LocalView.current
    DisposableEffect(fullscreen) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (fullscreen) {
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        } else controller?.show(WindowInsetsCompat.Type.systemBars())
        onDispose { }
    }
}

@Composable
private fun AskPermissions() {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    LaunchedEffect(Unit) {
        val wanted = buildList {
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT <= 28) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty()) launcher.launch(wanted.toTypedArray())
    }
}
