package com.vidora.app

import android.app.Application
import android.webkit.URLUtil
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vidora.app.browser.AdBlocker
import com.vidora.app.browser.CookieExport
import com.vidora.app.browser.CookieFile
import com.vidora.app.browser.DetectedMedia
import com.vidora.app.browser.FoundMedia
import com.vidora.app.browser.MediaProbe
import com.vidora.app.browser.MediaType
import com.vidora.app.data.DownloadService
import com.vidora.app.data.DownloadTask
import com.vidora.app.data.MediaSaver
import com.vidora.app.data.Mp4Check
import com.vidora.app.data.VideoRepair
import com.vidora.app.data.PlaybackPositions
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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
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
    val durationSec: Long = 0,
    val fromBrowser: Boolean = false,
    val userAgent: String? = null,
    /** Files seen on the page (browser only): null while they are being checked. */
    val found: List<FoundMedia>? = emptyList(),
) {
    /** Quality buttons can be shown before the real list loads (sites the engine reads directly). */
    val quickAllowed get() = !fromBrowser || Commands.isKnownSite(url)
}

sealed interface SheetState {
    data object Hidden : SheetState
    data class Loading(val source: SheetSource) : SheetState
    data class Ready(val source: SheetSource, val info: MediaInfo) : SheetState
    data class Error(val source: SheetSource, val message: String, val detail: String?) : SheetState
    /** A browser page on a site the engine can't read: only the files found on the page. */
    data class PageOnly(val source: SheetSource) : SheetState
}

private fun SheetState.withSource(src: SheetSource): SheetState = when (this) {
    is SheetState.Loading -> copy(source = src)
    is SheetState.Ready -> copy(source = src)
    is SheetState.Error -> copy(source = src)
    is SheetState.PageOnly -> copy(source = src)
    SheetState.Hidden -> this
}

private val SheetState.source: SheetSource?
    get() = when (this) {
        is SheetState.Loading -> source
        is SheetState.Ready -> source
        is SheetState.Error -> source
        is SheetState.PageOnly -> source
        SheetState.Hidden -> null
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
                // Pre-load qualities for the top results, one at a time, in the background.
                items.take(3).forEach { Engine.prefetch(ctx, it.url) }
                if (items.isEmpty()) SearchState.Error("No results for \"$query\"")
                else SearchState.Results(query, items)
            } catch (t: Throwable) {
                SearchState.Error("Search failed: ${Engine.shortError(t)}")
            }
        }
    }

    fun clearSearch() { searchJob?.cancel(); _search.value = SearchState.Idle }

    // ---------------- download sheet ----------------

    fun openSheet(url: String, title: String? = null, thumbnail: String? = null, durationSec: Long = 0) =
        loadSheet(SheetSource(url, title, thumbnail, durationSec))

    /** The browser's Download button: read the page and check the files the page played. */
    fun openSheetFromBrowser(
        pageUrl: String, pageTitle: String?, userAgent: String?, candidates: List<DetectedMedia>, thumbnail: String?,
    ) {
        val src = SheetSource(
            pageUrl, pageTitle, thumbnail, fromBrowser = true, userAgent = userAgent,
            found = if (candidates.isEmpty()) emptyList() else null,
        )
        loadSheet(src)
        if (candidates.isNotEmpty()) probeJob = viewModelScope.launch {
            val found = MediaProbe.probe(candidates, userAgent, pageTitle.orEmpty().ifBlank { "Video" }, thumbnail)
            _sheet.update { st -> st.source?.let { st.withSource(it.copy(found = found)) } ?: st }
        }
    }

    fun retrySheet(source: SheetSource) = loadSheet(source)

    private var probeJob: Job? = null

    private fun loadSheet(src: SheetSource) {
        sheetJob?.cancel()
        probeJob?.cancel()
        if (src.fromBrowser && !Commands.isKnownSite(src.url)) {
            // Unknown site: the engine's generic page reader is slow and fails on most such
            // pages ("Unable to download webpage"); rely on the files the page actually played.
            _sheet.value = SheetState.PageOnly(src)
            return
        }
        Engine.cachedInfo(src.url)?.let { _sheet.value = SheetState.Ready(src, it); return }
        _sheet.value = SheetState.Loading(src)
        sheetJob = viewModelScope.launch {
            val cookies = if (src.fromBrowser && prefs.browserLogin.value)
                CookieExport.write(ctx, "info", listOf(src.url)) else null
            val result = try {
                val info = Engine.info(ctx, src.url, Commands.Extras(cookiesPath = cookies?.absolutePath), noGeneric = src.fromBrowser);
                { s: SheetSource -> SheetState.Ready(s, info) }
            } catch (t: Throwable) {
                val detail = Engine.shortError(t)
                val message = when {
                    t is Parsers.NotSingleVideo ->
                        "This page shows a list of videos. Open one video, then tap Download."
                    detail.contains("Unsupported URL", true) || detail.contains("No suitable extractor", true) ->
                        "No downloadable video was found at this address."
                    detail.contains("login", true) || detail.contains("log in", true) || detail.contains("Sign in", true) ->
                        "This site needs you to be signed in. Sign in on the site in Vidora's Browser tab, then try again."
                    detail.contains("Private", true) -> "This video is private."
                    detail.contains("resolve host", true) || detail.contains("network", true) ->
                        "No internet connection."
                    else -> "Could not read this link."
                };
                { s: SheetSource -> SheetState.Error(s, message, if (t is Parsers.NotSingleVideo) null else detail) }
            } finally {
                cookies?.delete()
            }
            // Keep any page files found meanwhile.
            _sheet.update { st -> st.source?.let { result(it) } ?: st }
        }
    }

    fun closeSheet() { sheetJob?.cancel(); probeJob?.cancel(); _sheet.value = SheetState.Hidden }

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

    /** A quality button pressed before the real list loaded: the best version up to that height is fetched. */
    fun downloadQuick(src: SheetSource, kind: MediaKind, quality: Int?) {
        repo.enqueue(
            src.url, src.title ?: src.url, src.thumbnail.orEmpty(), kind, quality,
            referer = if (src.fromBrowser) src.url else null,
            useCookies = useCookiesFor(src),
        )
        started(kind)
    }

    /** A video/audio file the page played (checked to be real media). */
    fun downloadFound(src: SheetSource, media: FoundMedia, index: Int, kind: MediaKind, quality: Int?) {
        val sameTitle = src.found.orEmpty().count { it.title == media.title } > 1
        val name = if (sameTitle && index > 0) "${media.title} (${index + 1})" else media.title
        repo.enqueue(
            media.url, name, media.thumbnail ?: src.thumbnail.orEmpty(), kind, quality,
            referer = media.pageUrl, userAgent = src.userAgent, useCookies = true, outName = name,
            direct = !media.isStream, ext = media.ext,
        )
        started(kind)
    }

    private fun started(kind: MediaKind) {
        DownloadService.start(ctx)
        closeSheet()
        _messages.tryEmit(if (kind == MediaKind.AUDIO) "MP3 download started" else "Video download started")
    }

    /** A download link on a web page: only real video/audio is saved; pages and other files are ignored. */
    fun fileDownload(url: String, userAgent: String?, contentDisposition: String?, mime: String?, pageUrl: String?, pageTitle: String?) {
        if (!url.startsWith("http")) {
            _messages.tryEmit("This file is created inside the page and can't be saved. Play the video and use the Download button instead.")
            return
        }
        viewModelScope.launch {
            val title = pageTitle?.takeIf { it.isNotBlank() }
                ?: URLUtil.guessFileName(url, contentDisposition, mime).substringBeforeLast('.')
            val media = withContext(Dispatchers.IO) {
                runCatching { MediaProbe.probeOne(url, pageUrl ?: url, userAgent, title, null) }.getOrNull()
            }
            if (media == null) {
                _messages.emit("That link is not a video or audio file, so it was not downloaded.")
                return@launch
            }
            val kind = if (media.type == MediaType.AUDIO) MediaKind.AUDIO else MediaKind.VIDEO
            repo.enqueue(
                media.url, title, "", kind, if (kind == MediaKind.AUDIO) 192 else null,
                referer = pageUrl, userAgent = userAgent, useCookies = true, outName = title,
                direct = !media.isStream, ext = media.ext,
            )
            started(kind)
        }
    }

    // ---------------- browser ----------------

    fun openInBrowser(url: String) {
        _browserUrl.value = url
        _tab.value = Tab.BROWSER
        closeSheet()
    }

    fun browserUrlConsumed() { _browserUrl.value = null }

    /** The browser opened a video page on a big site: pre-load its qualities while you watch. */
    fun onBrowserVideoPage(url: String) {
        if (Commands.isKnownSite(url) && Commands.looksLikeSingleVideo(url)) Engine.prefetch(ctx, url)
    }

    // ---------------- downloads list ----------------

    fun cancel(task: DownloadTask) = DownloadService.cancel(ctx, task.id)

    fun retry(task: DownloadTask) { repo.retry(task.id); DownloadService.start(ctx) }

    /** Android's "allow Vidora to delete this file?" prompt, shown by the activity. */
    data class DeleteConsent(val taskId: String, val request: android.content.IntentSender)
    private val _deleteConsent = MutableStateFlow<DeleteConsent?>(null)
    val deleteConsent = _deleteConsent.asStateFlow()

    /** Removes the download from the list and deletes its file from the phone. */
    fun delete(task: DownloadTask) {
        if (task.isActive) DownloadService.cancel(ctx, task.id)
        val uri = task.contentUri
        if (task.status != Status.DONE || uri == null) { repo.remove(task.id); return }
        try {
            when (val r = MediaSaver.delete(ctx, uri)) {
                MediaSaver.DeleteResult.Deleted -> { playback.clear(uri); repo.remove(task.id); _messages.tryEmit("Deleted from your phone") }
                MediaSaver.DeleteResult.AlreadyGone -> { repo.remove(task.id); _messages.tryEmit("The file was already gone; removed from the list") }
                is MediaSaver.DeleteResult.NeedsConsent -> _deleteConsent.value = DeleteConsent(task.id, r.request)
            }
        } catch (t: Throwable) {
            _messages.tryEmit("Could not delete the file: ${t.message}")
        }
    }

    fun onDeleteConsent(granted: Boolean) {
        val c = _deleteConsent.value ?: return
        _deleteConsent.value = null
        if (granted) { repo.remove(c.taskId); _messages.tryEmit("Deleted from your phone") }
        else _messages.tryEmit("The file was kept")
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
    val fastDownload = prefs.fastDownload
    private val playback: PlaybackPositions = VidoraApp.positions(app)
    val positions: StateFlow<Map<String, PlaybackPositions.Pos>> = playback.all

    /** Downloaded videos that players can't skip through, and ones being fixed right now. */
    private val _needsFix = MutableStateFlow<Set<String>>(emptySet())
    val needsFix = _needsFix.asStateFlow()
    private val _fixing = MutableStateFlow<Set<String>>(emptySet())
    val fixing = _fixing.asStateFlow()
    private val checked = HashSet<String>()

    /** Checks finished videos (a few header bytes each) for the "jump restarts the video" problem. */
    fun checkFiles() {
        viewModelScope.launch {
            for (t in downloads.value.filter { VideoRepair.isVideo(it) && it.id !in checked }) {
                checked += t.id
                val p = VideoRepair.inspect(ctx, t.contentUri!!) ?: continue
                if (Mp4Check.needsRepair(p)) _needsFix.update { it + t.id }
            }
        }
    }

    fun fixFile(task: DownloadTask) {
        if (task.id in _fixing.value) return
        _fixing.update { it + task.id }
        viewModelScope.launch {
            try {
                val size = VideoRepair.repair(ctx, task)
                repo.update(task.id) { it.copy(sizeBytes = size) }
                _needsFix.update { it - task.id }
                _messages.emit("Fixed: you can now jump anywhere in \"${task.title.take(40)}\"")
            } catch (t: Throwable) {
                _messages.emit("Could not fix this file: ${Engine.shortError(t)}")
            } finally {
                _fixing.update { it - task.id }
            }
        }
    }

    /** Pre-loads qualities for a search result that scrolled into view. */
    fun prefetch(url: String) = Engine.prefetch(ctx, url)
    fun setFastDownload(on: Boolean) = prefs.setFastDownload(on)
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
        Engine.prefetch(ctx, url)
    }

    fun dismissClip() { _clipLink.value = null }

    fun useClip() {
        val url = _clipLink.value ?: return
        _clipLink.value = null
        _tab.value = Tab.HOME
        openSheet(url)
    }
}
