package com.vidora.app.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.vidora.app.engine.Commands

/** State that must survive switching tabs: the WebView itself and its address. */
class BrowserHolder(val webView: WebView) {
    var url by mutableStateOf("")
    var progress by mutableFloatStateOf(1f)
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)
    var started = false
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun rememberBrowser(): BrowserHolder {
    val context = LocalContext.current
    return remember {
        val wv = WebView(context)
        val holder = BrowserHolder(wv)
        wv.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        wv.settings.loadWithOverviewMode = true
        wv.settings.useWideViewPort = true
        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                // Stay in the browser; ignore "open in app" links (intent://, market://, ...).
                val scheme = request.url.scheme ?: return true
                return scheme != "http" && scheme != "https"
            }
            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                url?.let { holder.url = it }
            }
            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                url?.let { holder.url = it }
                holder.canGoBack = view.canGoBack()
                holder.canGoForward = view.canGoForward()
            }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                holder.progress = newProgress / 100f
            }
        }
        holder
    }
}

@Composable
fun BrowserScreen(
    holder: BrowserHolder,
    requestedUrl: String?,
    onRequestConsumed: () -> Unit,
    onDownload: (String) -> Unit,
) {
    val focus = LocalFocusManager.current
    var address by remember { mutableStateOf(holder.url) }

    LaunchedEffect(requestedUrl) {
        if (requestedUrl != null) {
            holder.webView.loadUrl(requestedUrl)
            holder.started = true
            onRequestConsumed()
        } else if (!holder.started) {
            holder.webView.loadUrl(SITES.first().url)
            holder.started = true
        }
    }
    LaunchedEffect(holder.url) { address = holder.url }

    BackHandler(enabled = holder.canGoBack) { holder.webView.goBack() }

    Column(Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp) {
            Column(Modifier.statusBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { holder.webView.goBack() }, enabled = holder.canGoBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                    IconButton(onClick = { holder.webView.goForward() }, enabled = holder.canGoForward) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, "Forward")
                    }
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        textStyle = MaterialTheme.typography.bodyMedium,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = {
                            focus.clearFocus()
                            val t = address.trim()
                            val target = if (Commands.looksLikeUrl(t)) Commands.normalizeUrl(t)
                            else "https://www.google.com/search?q=" + java.net.URLEncoder.encode(t, "UTF-8")
                            holder.webView.loadUrl(target)
                        }),
                    )
                    IconButton(onClick = { holder.webView.reload() }) { Icon(Icons.Filled.Refresh, "Reload") }
                    IconButton(onClick = { holder.webView.loadUrl(SITES.first().url) }) { Icon(Icons.Filled.Home, "Home") }
                }
                if (holder.progress < 1f) LinearProgressIndicator(progress = { holder.progress }, modifier = Modifier.fillMaxWidth())
            }
        }
        Box(Modifier.fillMaxSize()) {
            AndroidView(factory = { holder.webView }, modifier = Modifier.fillMaxSize())
            ExtendedFloatingActionButton(
                onClick = { if (holder.url.startsWith("http")) onDownload(holder.url) },
                icon = { Icon(Icons.Filled.Download, null) },
                text = { Text("Download") },
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
            )
        }
    }
}
