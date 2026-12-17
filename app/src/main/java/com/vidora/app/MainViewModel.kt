package com.vidora.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vidora.app.data.DownloadService
import com.vidora.app.data.DownloadTask
import com.vidora.app.data.MediaSaver
import com.vidora.app.data.Status
import com.vidora.app.engine.Commands
import com.vidora.app.engine.Engine
import com.vidora.app.engine.MediaInfo
import com.vidora.app.engine.MediaKind
import com.vidora.app.engine.SearchItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface SearchState {
    data object Idle : SearchState
    data object Loading : SearchState
    data class Results(val query: String, val items: List<SearchItem>) : SearchState
    data class Error(val message: String) : SearchState
}

sealed interface SheetState {
    data object Hidden : SheetState
    data class Loading(val url: String, val title: String?, val thumbnail: String?) : SheetState
    data class Ready(val info: MediaInfo) : SheetState
    data class Error(val url: String, val message: String) : SheetState
}

enum class Tab { HOME, BROWSER, DOWNLOADS, SETTINGS }

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()
    private val repo = VidoraApp.repo(app)

    val engineState = Engine.state
    val engineUpdating = Engine.updating
    val downloads: StateFlow<List<DownloadTask>> = repo.tasks

    private val _tab = MutableStateFlow(Tab.HOME)
    val tab = _tab.asStateFlow()

    private val _search = MutableStateFlow<SearchState>(SearchState.Idle)
    val search = _search.asStateFlow()

    private val _sheet = MutableStateFlow<SheetState>(SheetState.Hidden)
    val sheet = _sheet.asStateFlow()

    /** URL the in-app browser should load next. */
    private val _browserUrl = MutableStateFlow<String?>(null)
    val browserUrl = _browserUrl.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    private var searchJob: Job? = null
    private var sheetJob: Job? = null

    fun selectTab(t: Tab) { _tab.value = t }

    /** Search box submit: a link opens the download sheet, words run a search. */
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
                SearchState.Error("Search failed. Check your connection and try again.")
            }
        }
    }

    fun clearSearch() { searchJob?.cancel(); _search.value = SearchState.Idle }

    fun openSheet(url: String, title: String? = null, thumbnail: String? = null) {
        sheetJob?.cancel()
        _sheet.value = SheetState.Loading(url, title, thumbnail)
        sheetJob = viewModelScope.launch {
            _sheet.value = try {
                SheetState.Ready(Engine.info(ctx, url))
            } catch (t: Throwable) {
                val raw = t.message.orEmpty()
                SheetState.Error(
                    url,
                    when {
                        raw.contains("Unsupported URL", true) -> "No video found on this page. Open the video itself, then tap Download."
                        raw.contains("Private", true) -> "This video is private."
                        raw.contains("Sign in", true) -> "This video needs sign-in (age or region limited)."
                        else -> "Could not read this link. Check the link or your connection."
                    },
                )
            }
        }
    }

    fun closeSheet() { sheetJob?.cancel(); _sheet.value = SheetState.Hidden }

    fun download(info: MediaInfo, kind: MediaKind, quality: Int?) {
        repo.enqueue(info.url, info.title, info.thumbnail, kind, quality)
        DownloadService.start(ctx)
        closeSheet()
        _messages.tryEmit(if (kind == MediaKind.AUDIO) "MP3 download started" else "Video download started")
    }

    fun openInBrowser(url: String) {
        _browserUrl.value = url
        _tab.value = Tab.BROWSER
        closeSheet()
    }

    fun browserUrlConsumed() { _browserUrl.value = null }

    fun cancel(task: DownloadTask) = DownloadService.cancel(ctx, task.id)

    fun retry(task: DownloadTask) { repo.retry(task.id); DownloadService.start(ctx) }

    fun remove(task: DownloadTask, deleteFile: Boolean) {
        if (task.isActive) DownloadService.cancel(ctx, task.id)
        if (deleteFile && task.status == Status.DONE) task.contentUri?.let { MediaSaver.delete(ctx, it) }
        repo.remove(task.id)
    }

    fun clearFinished() = repo.clearFinished()

    fun updateEngine() {
        viewModelScope.launch { _messages.emit(Engine.updateIfDue(ctx, force = true)) }
    }

    fun handleShared(text: String?) {
        val url = Commands.extractUrl(text) ?: return
        _tab.value = Tab.HOME
        openSheet(url)
    }
}
