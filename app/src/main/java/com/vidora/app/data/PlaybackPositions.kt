package com.vidora.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** Remembers where you stopped in each downloaded file, so it can continue from there. */
class PlaybackPositions(context: Context) {
    data class Pos(val positionMs: Long, val durationMs: Long) {
        val fraction get() = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f
    }

    private val sp = context.getSharedPreferences("playback", Context.MODE_PRIVATE)
    private val _all = MutableStateFlow(load())
    val all: StateFlow<Map<String, Pos>> = _all.asStateFlow()

    private fun load(): Map<String, Pos> = sp.all.mapNotNull { (k, v) ->
        runCatching { JSONObject(v as String).let { k to Pos(it.getLong("p"), it.getLong("d")) } }.getOrNull()
    }.toMap()

    fun get(key: String): Pos? = _all.value[key]

    /** Saves the position; a finished (or barely started) video is forgotten. */
    fun save(key: String, positionMs: Long, durationMs: Long) {
        if (durationMs <= 0) return
        if (shouldForget(positionMs, durationMs)) { clear(key); return }
        sp.edit().putString(key, JSONObject().put("p", positionMs).put("d", durationMs).toString()).apply()
        _all.value = _all.value + (key to Pos(positionMs, durationMs))
    }

    fun clear(key: String) {
        sp.edit().remove(key).apply()
        _all.value = _all.value - key
    }

    companion object {
        /** Under 5 s in, or within the last 3 % (credits): start from the beginning next time. */
        fun shouldForget(positionMs: Long, durationMs: Long) =
            positionMs < 5_000 || positionMs > durationMs * 0.97
    }
}
