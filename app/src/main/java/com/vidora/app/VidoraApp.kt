package com.vidora.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.vidora.app.browser.AdBlocker
import com.vidora.app.data.DownloadRepository
import com.vidora.app.data.PlaybackPositions
import com.vidora.app.data.Prefs
import com.vidora.app.data.DownloadService
import com.vidora.app.engine.Engine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class VidoraApp : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lateinit var repository: DownloadRepository
        private set
    lateinit var settings: Prefs
        private set
    lateinit var positions: PlaybackPositions
        private set

    override fun onCreate() {
        super.onCreate()
        repository = DownloadRepository(this)
        settings = Prefs(this)
        positions = PlaybackPositions(this)
        createChannels()
        appScope.launch(Dispatchers.IO) { AdBlocker.load(this@VidoraApp) }
        appScope.launch {
            Engine.init(this@VidoraApp)
            // Keep yt-dlp fresh: video sites change their pages often.
            Engine.updateIfDue(this@VidoraApp)
        }
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(DownloadService.CHANNEL_PROGRESS, "Download progress", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(DownloadService.CHANNEL_DONE, "Finished downloads", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    companion object {
        fun repo(context: Context): DownloadRepository =
            (context.applicationContext as VidoraApp).repository

        fun prefs(context: Context): Prefs =
            (context.applicationContext as VidoraApp).settings

        fun positions(context: Context): PlaybackPositions =
            (context.applicationContext as VidoraApp).positions
    }
}
