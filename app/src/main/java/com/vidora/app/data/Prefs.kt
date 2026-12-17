package com.vidora.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** User settings, readable from any thread and observable from the UI. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _adBlock = MutableStateFlow(sp.getBoolean(KEY_ADBLOCK, true))
    val adBlock: StateFlow<Boolean> = _adBlock.asStateFlow()

    private val _browserLogin = MutableStateFlow(sp.getBoolean(KEY_LOGIN, true))
    val browserLogin: StateFlow<Boolean> = _browserLogin.asStateFlow()

    private val _clipboard = MutableStateFlow(sp.getBoolean(KEY_CLIP, true))
    val clipboard: StateFlow<Boolean> = _clipboard.asStateFlow()

    private val _fast = MutableStateFlow(sp.getBoolean(KEY_FAST, true))
    val fastDownload: StateFlow<Boolean> = _fast.asStateFlow()
    fun setFastDownload(on: Boolean) { sp.edit().putBoolean(KEY_FAST, on).apply(); _fast.value = on }

    fun setAdBlock(on: Boolean) { sp.edit().putBoolean(KEY_ADBLOCK, on).apply(); _adBlock.value = on }
    fun setBrowserLogin(on: Boolean) { sp.edit().putBoolean(KEY_LOGIN, on).apply(); _browserLogin.value = on }
    fun setClipboard(on: Boolean) { sp.edit().putBoolean(KEY_CLIP, on).apply(); _clipboard.value = on }

    var lastClipboardUrl: String?
        get() = sp.getString(KEY_LAST_CLIP, null)
        set(v) { sp.edit().putString(KEY_LAST_CLIP, v).apply() }

    private companion object {
        const val KEY_ADBLOCK = "adblock"
        const val KEY_LOGIN = "browser_login"
        const val KEY_CLIP = "clipboard_detect"
        const val KEY_LAST_CLIP = "last_clip"
        const val KEY_FAST = "fast_download"
    }
}
