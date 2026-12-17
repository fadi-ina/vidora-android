package com.vidora.app.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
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
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.vidora.app.browser.AdBlocker
import com.vidora.app.browser.AdRules
import com.vidora.app.browser.DetectedMedia
import com.vidora.app.browser.MediaRules
import com.vidora.app.engine.Commands
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/** Browser state that must survive switching tabs: the WebView and what it found. */
class BrowserHolder(val webView: WebView) {
    var url by mutableStateOf("")
    var title by mutableStateOf("")
    var progress by mutableFloatStateOf(1f)
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)
    var blocked by mutableIntStateOf(0)
    val media = mutableStateListOf<DetectedMedia>()
    var customView by mutableStateOf<View?>(null)
    var customCallback: WebChromeClient.CustomViewCallback? = null
    var started = false

    /** Read from WebView background threads. */
    @Volatile var pageHost: String? = null
    @Volatile var adBlockOn: Boolean = true

    fun exitFullscreen() {
        customCallback?.onCustomViewHidden()
        customCallback = null
        customView = null
    }

    fun addMedia(rawUrl: String, label: String) {
        val u = MediaRules.normalize(rawUrl)
        if (media.any { it.url == u }) return
        media.add(0, DetectedMedia(u, label, url, title))
        if (media.size > 40) media.removeAt(media.lastIndex)
    }
}

/** Reads the video's real name and picture from the page, plus the sources of its players. */
private const val COLLECT_VIDEOS_JS =
    "(function(){function m(n){var e=document.querySelector('meta[property=\"'+n+'\"],meta[name=\"'+n+'\"]');" +
        "return e?(e.getAttribute('content')||''):''}" +
        "var o=[];document.querySelectorAll('video,audio,video source,audio source')" +
        ".forEach(function(v){var s=v.currentSrc||v.src;if(s&&s.indexOf('http')===0)o.push(s)});" +
        "return JSON.stringify({t:m('og:title')||m('twitter:title')||document.title||'',i:m('og:image')||m('twitter:image')||'',s:o});})()"

private fun isYouTube(host: String?) = host != null && AdRules.baseDomain(host) == "youtube.com"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun rememberBrowser(
    onFileDownload: (url: String, userAgent: String?, contentDisposition: String?, mime: String?, pageUrl: String, pageTitle: String) -> Unit,
): BrowserHolder {
    val context = LocalContext.current
    val fileDownload by rememberUpdatedState(onFileDownload)
    return remember {
        val wv = WebView(context)
        val holder = BrowserHolder(wv)
        wv.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        with(wv.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            // Look like the normal Chrome browser (sites treat the in-app "wv" marker differently).
            userAgentString = userAgentString.replace("; wv", "")
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val scheme = request.url.scheme ?: return true
                if (scheme != "http" && scheme != "https") return true // "open in app" links
                val host = request.url.host
                // Pop-under / redirect ads: stop navigation to ad servers.
                if (holder.adBlockOn && !AdRules.sameSite(host, holder.pageHost) && AdBlocker.isAdHost(host)) {
                    view.post { holder.blocked++ }
                    return true
                }
                return false
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                if (request.isForMainFrame) return null
                val url = request.url.toString()
                val host = request.url.host
                if (holder.adBlockOn) {
                    val stub = AdBlocker.intercept(url, host, holder.pageHost, request.requestHeaders["Accept"])
                    if (stub != null) {
                        view.post { holder.blocked++ }
                        return stub
                    }
                }
                // Never offer files from ad servers, even with the ad blocker off.
                if (!AdBlocker.isAdHost(host)) {
                    MediaRules.classify(url, host)?.let { label -> view.post { holder.addMedia(url, label) } }
                }
                return null
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                url?.let { holder.url = it; holder.pageHost = android.net.Uri.parse(it).host }
                holder.media.clear()
                holder.blocked = 0
            }

            override fun onPageFinished(view: WebView, url: String?) {
                if (holder.adBlockOn && isYouTube(holder.pageHost)) view.evaluateJavascript(AdRules.YOUTUBE_AD_SKIP, null)
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                url?.let {
                    holder.url = it
                    holder.pageHost = android.net.Uri.parse(it).host
                }
                holder.canGoBack = view.canGoBack()
                holder.canGoForward = view.canGoForward()
                if (holder.adBlockOn && isYouTube(holder.pageHost)) view.evaluateJavascript(AdRules.YOUTUBE_AD_SKIP, null)
            }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                holder.progress = newProgress / 100f
            }
            override fun onReceivedTitle(view: WebView, title: String?) {
                holder.title = title.orEmpty()
            }
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                holder.customView = view
                holder.customCallback = callback
            }
            override fun onHideCustomView() {
                holder.customView = null
                holder.customCallback = null
            }
        }
        wv.setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
            fileDownload(url, userAgent, contentDisposition, mimetype, holder.url, holder.title)
        }
        holder
    }
}

@Composable
fun BrowserScreen(
    holder: BrowserHolder,
    adBlock: Boolean,
    requestedUrl: String?,
    onRequestConsumed: () -> Unit,
    onToggleAdBlock: (Boolean) -> Unit,
    onDownload: (pageUrl: String, pageTitle: String, userAgent: String, media: List<DetectedMedia>, thumbnail: String?) -> Unit,
    onVideoPage: (String) -> Unit = {},
) {
    val focus = LocalFocusManager.current
    var address by remember { mutableStateOf(holder.url) }

    LaunchedEffect(adBlock) { holder.adBlockOn = adBlock }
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
    LaunchedEffect(holder.url) {
        address = holder.url
        // Wait until the page settles, then pre-load its qualities in the background.
        kotlinx.coroutines.delay(1500)
        if (holder.url.startsWith("http")) onVideoPage(holder.url)
    }

    BackHandler(enabled = holder.canGoBack) { holder.webView.goBack() }

    Column(Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp) {
            Column(Modifier.statusBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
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
                    IconButton(onClick = {
                        onToggleAdBlock(!adBlock)
                        holder.adBlockOn = !adBlock
                        holder.webView.reload()
                    }) {
                        BadgedBox(badge = { if (adBlock && holder.blocked > 0) Badge { Text(if (holder.blocked > 99) "99+" else "${holder.blocked}") } }) {
                            Icon(
                                if (adBlock) Icons.Filled.Shield else Icons.Outlined.Shield,
                                if (adBlock) "Ad blocker on (tap to turn off)" else "Ad blocker off (tap to turn on)",
                                tint = if (adBlock) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                    IconButton(onClick = { holder.webView.reload() }) { Icon(Icons.Filled.Refresh, "Reload") }
                    IconButton(onClick = { holder.webView.loadUrl(SITES.first().url) }) { Icon(Icons.Filled.Home, "Home") }
                }
                if (holder.progress < 1f) LinearProgressIndicator(progress = { holder.progress }, modifier = Modifier.fillMaxWidth())
            }
        }
        Box(Modifier.fillMaxSize()) {
            AndroidView(factory = { holder.webView }, modifier = Modifier.fillMaxSize())
            ExtendedFloatingActionButton(
                onClick = {
                    if (!holder.url.startsWith("http")) return@ExtendedFloatingActionButton
                    val pageUrl = holder.url
                    val title = holder.title
                    val ua = holder.webView.settings.userAgentString
                    holder.webView.evaluateJavascript(COLLECT_VIDEOS_JS) { result ->
                        var name = title
                        var thumb: String? = null
                        runCatching {
                            val o = JSONObject(JSONTokener(result).nextValue() as String)
                            o.optString("t").trim().takeIf { it.isNotEmpty() }?.let { name = it }
                            thumb = o.optString("i").takeIf { it.startsWith("http") }
                            val arr = o.optJSONArray("s") ?: JSONArray()
                            for (i in 0 until arr.length()) {
                                val u = arr.getString(i)
                                val host = runCatching { android.net.Uri.parse(u).host }.getOrNull()
                                // <video> sources are checked over the network before being offered.
                                if (!AdBlocker.isAdHost(host)) holder.addMedia(u, MediaRules.classify(u, host) ?: "Video")
                            }
                        }
                        onDownload(pageUrl, name, ua, holder.media.toList(), thumb)
                    }
                },
                icon = { Icon(Icons.Filled.Download, null) },
                text = { Text("Download") },
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
            )
        }
    }
}

/** Full-screen video from the browser (the player's fullscreen button). */
@Composable
fun BrowserFullscreen(holder: BrowserHolder) {
    val view = holder.customView ?: return
    BackHandler { holder.exitFullscreen() }
    androidx.compose.runtime.key(view) {
        AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
    }
}
