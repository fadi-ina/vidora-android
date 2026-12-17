package com.vidora.app

import android.app.Application
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.URLUtil
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vidora.app.browser.AdBlocker
import com.vidora.app.browser.CookieExport
import com.vidora.app.browser.CookieFile
import com.vidora.app.browser.DetectedMedia
import com.vidora.app.data.DownloadService
import com.vidora.app.data.DownloadTask
import com.vidora.app.data.MediaSaver
import com.vidora.app.data.Status
import com.vidora.app.engine.Commands
import com.vidora.app.engine.Engine
import com.vidora.app.engine.MediaInfo
import com.vidora.app.engine.MediaKind
import com.vidora.app.engine.Parsers
import com.vidora.app.engine.SearchItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.net.URL

sealed interface SearchState {
    data object Idle : SearchState
    data object Loading : SearchState
    data class Results(val query: String, val items: List<SearchItem>) : SearchState
    data class Error(val message: String) : SearchState
}

/** What the download sheet is about. Browser downloads carry the page context. */
data class SheetSource(
    val url: String,
    val title: String? = null,
    val thumbnail: String? = null,
    val fromBrowser: Boolean = false,
    val userAgent: String? = null,
    val detected: List<DetectedMedia> = emptyList(),
)

sealed interface SheetState {
    data object Hidden : SheetState
    data class Loading(val source: SheetSource) : SheetState
    data class Ready(val source: SheetSource, val info: MediaInfo) : SheetState
    data class Error(val source: SheetSource, val message: String, val detail: String?) : SheetState
}

enum class Tab { HOME, BROWSER, DOWNLOADS, SETTINGS }

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()
    private val repo = VidoraApp.repo(app)
    private val prefs = VidoraApp.prefs(app)

    val engineState = Engine.state
    val engineUpdating = Engine.updating
    val downloads: StateFlow<List<DownloadTask>> = repo.tasks
    val adBlock = prefs.adBlock
    val browserLogin = prefs.browserLogin
    val clipboardDetect = prefs.clipboard
    val adListInfo = AdBlocker.info

    private val _tab = MutableStateFlow(Tab.HOME)
    val tab = _tab.asStateFlow()

    private val _search = MutableStateFlow<SearchState>(SearchState.Idle)
    val search = _search.asStateFlow()

    private val _sheet = MutableStateFlow<SheetState>(SheetState.Hidden)
    val sheet = _sheet.asStateFlow()

    private val _browserUrl = MutableStateFlow<String?>(null)
    val browserUrl = _browserUrl.asStateFlow()

    private val _clipLink = MutableStateFlow<String?>(null)
    val clipLink = _clipLink.asStateFlow()

    private val _adListUpdating = MutableStateFlow(false)
    val adListUpdating = _adListUpdating.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    private var searchJob: Job? = null
    private var sheetJob: Job? = null

    fun selectTab(t: Tab) { _tab.value = t }

    // ---------------- search ----------------

    fun submit(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        if (Commands.looksLikeUrl(t)) openSheet(Commands.normalizeUrl(t)) else search(t)
    }

    fun search(query: String) {
        searchJob?.cancel()
        _search.value = SearchState.Loading
        searchJob = viewModelScope.launch {
            _search.value = try {
                val items = Engine.search(ctx, query)
                if (items.isEmpty()) SearchState.Error("No results for \"$query\"")
                else SearchState.Results(query, items)
            } catch (t: Throwable) {
                SearchState.Error("Search failed: ${Engine.shortError(t)}")
            }
        }
    }

    fun clearSearch() { searchJob?.cancel(); _search.value = SearchState.Idle }

    // ---------------- download sheet ----------------

    fun openSheet(url: String, title: String? = null, thumbnail: String? = null) =
        loadSheet(SheetSource(url, title, thumbnail))

    /** The browser's Download button: read the page, and offer any files the page played. */
    fun openSheetFromBrowser(pageUrl: String, pageTitle: String?, userAgent: String?, detected: List<DetectedMedia>) =
        loadSheet(SheetSource(pageUrl, pageTitle, null, fromBrowser = true, userAgent = userAgent, detected = detected))

    fun retrySheet(source: SheetSource) = loadSheet(source)

    private fun loadSheet(src: SheetSource) {
        sheetJob?.cancel()
        _sheet.value = SheetState.Loading(src)
        sheetJob = viewModelScope.launch {
            val cookies = if (src.fromBrowser && prefs.browserLogin.value)
                CookieExport.write(ctx, "info", listOf(src.url)) else null
            _sheet.value = try {
                SheetState.Ready(src, Engine.info(ctx, src.url, Commands.Extras(cookiesPath = cookies?.absolutePath)))
            } catch (t: Throwable) {
                val detail = Engine.shortError(t)
                val message = when {
                    t is Parsers.NotSingleVideo ->
                        "This page shows a list of videos. Open one video, then tap Download."
                    detail.contains("Unsupported URL", true) ->
                        "No downloadable video was found at this address."
                    detail.contains("login", true) || detail.contains("log in", true) || detail.contains("Sign in", true) ->
                        "This site needs you to be signed in. Sign in on the site in Vidora's Browser tab, then try again."
                    detail.contains("Private", true) -> "This video is private."
                    detail.contains("resolve host", true) || detail.contains("network", true) ->
                        "No internet connection."
                    else -> "Could not read this link."
                }
                SheetState.Error(src, message, if (t is Parsers.NotSingleVideo) null else detail)
            } finally {
                cookies?.delete()
            }
        }
    }

    fun closeSheet() { sheetJob?.cancel(); _sheet.value = SheetState.Hidden }

    private fun useCookiesFor(src: SheetSource) = src.fromBrowser &&
        runCatching { CookieFile.wanted(URL(src.url).host) }.getOrDefault(false)

    fun download(src: SheetSource, info: MediaInfo, kind: MediaKind, quality: Int?) {
        repo.enqueue(
            info.url, info.title, info.thumbnail, kind, quality,
            referer = if (src.fromBrowser) src.url else null,
            useCookies = useCookiesFor(src),
        )
        started(kind)
    }

    /** Download a file the page itself played (for sites the engine cannot read). */
    fun downloadDetected(src: SheetSource, media: DetectedMedia, index: Int, kind: MediaKind, quality: Int?) {
        val base = media.pageTitle.ifBlank { runCatching { URL(media.pageUrl).host }.getOrDefault("Video") }
        val name = if (index > 0) "$base ($index)" else base
        repo.enqueue(
            media.url, name, src.thumbnail.orEmpty(), kind, quality,
            referer = media.pageUrl, userAgent = src.userAgent, useCookies = true, outName = name,
        )
        started(kind)
    }

    private fun started(kind: MediaKind) {
        DownloadService.start(ctx)
        closeSheet()
        _messages.tryEmit(if (kind == MediaKind.AUDIO) "MP3 download started" else "Video download started")
    }

    /** A normal file download link on a web page (PDF, ZIP, APK, video...). */
    fun fileDownload(url: String, userAgent: String?, contentDisposition: String?, mime: String?, pageUrl: String?, pageTitle: String?) {
        if (!url.startsWith("http")) {
            _messages.tryEmit("This file is created inside the page and can't be saved. Try the Download button instead.")
            return
        }
        val isMedia = mime?.startsWith("video/") == true || mime?.startsWith("audio/") == true
        if (isMedia) {
            val kind = if (mime!!.startsWith("audio/")) MediaKind.AUDIO else MediaKind.VIDEO
            val name = URLUtil.guessFileName(url, contentDisposition, mime).substringBeforeLast('.')
            repo.enqueue(
                url, name, "", kind, if (kind == MediaKind.AUDIO) 192 else null,
                referer = pageUrl, userAgent = userAgent, useCookies = true, outName = name,
            )
            started(kind)
            return
        }
        try {
            val name = URLUtil.guessFileName(url, contentDisposition, mime)
            val req = DownloadManager.Request(Uri.parse(url))
                .setTitle(name)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Vidora/$name")
            mime?.let { req.setMimeType(it) }
            userAgent?.let { req.addRequestHeader("User-Agent", it) }
            pageUrl?.let { req.addRequestHeader("Referer", it) }
            runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()?.let { req.addRequestHeader("Cookie", it) }
            (ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
            _messages.tryEmit("Saving $name to Download/Vidora")
        } catch (t: Throwable) {
            _messages.tryEmit("Could not save this file: ${t.message}")
        }
    }

    // ---------------- browser ----------------

    fun openInBrowser(url: String) {
        _browserUrl.value = url
        _tab.value = Tab.BROWSER
        closeSheet()
    }

    fun browserUrlConsumed() { _browserUrl.value = null }

    // ---------------- downloads list ----------------

    fun cancel(task: DownloadTask) = DownloadService.cancel(ctx, task.id)

    fun retry(task: DownloadTask) { repo.retry(task.id); DownloadService.start(ctx) }

    fun remove(task: DownloadTask, deleteFile: Boolean) {
        if (task.isActive) DownloadService.cancel(ctx, task.id)
        if (deleteFile && task.status == Status.DONE) task.contentUri?.let { MediaSaver.delete(ctx, it) }
        repo.remove(task.id)
    }

    fun clearFinished() = repo.clearFinished()

    // ---------------- settings ----------------

    fun updateEngine() {
        viewModelScope.launch { _messages.emit(Engine.updateIfDue(ctx, force = true)) }
    }

    fun setAdBlock(on: Boolean) {
        prefs.setAdBlock(on)
        _messages.tryEmit(if (on) "Ad blocker on" else "Ad blocker off")
    }

    fun setBrowserLogin(on: Boolean) = prefs.setBrowserLogin(on)
    fun setClipboardDetect(on: Boolean) { prefs.setClipboard(on); if (!on) _clipLink.value = null }

    fun updateAdList() {
        if (_adListUpdating.value) return
        _adListUpdating.value = true
        viewModelScope.launch {
            _messages.emit(AdBlocker.update(ctx))
            _adListUpdating.value = false
        }
    }

    // ---------------- share & clipboard ----------------

    fun handleShared(text: String?) {
        val url = Commands.extractUrl(text) ?: return
        _tab.value = Tab.HOME
        openSheet(url)
    }

    /** Called when the app comes to the front; offers a newly copied link once. */
    fun onClipboard(text: String?) {
        if (!prefs.clipboard.value) return
        val url = Commands.extractUrl(text) ?: return
        if (url == prefs.lastClipboardUrl) return
        prefs.lastClipboardUrl = url
        _clipLink.value = url
    }

    fun dismissClip() { _clipLink.value = null }

    fun useClip() {
        val url = _clipLink.value ?: return
        _clipLink.value = null
        _tab.value = Tab.HOME
        openSheet(url)
    }
}
