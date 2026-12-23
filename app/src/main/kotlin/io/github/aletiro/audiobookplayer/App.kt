package io.github.aletiro.audiobookplayer

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import io.github.aletiro.audiobookplayer.data.AppDatabase
import io.github.aletiro.audiobookplayer.data.AppSettings
import io.github.aletiro.audiobookplayer.data.settingsStore
import io.github.aletiro.audiobookplayer.library.BackupFile
import io.github.aletiro.audiobookplayer.library.LibraryScanner
import io.github.aletiro.audiobookplayer.playback.AwakeSensors
import io.github.aletiro.audiobookplayer.playback.ExoDeck
import io.github.aletiro.audiobookplayer.playback.PhoneSurroundings
import io.github.aletiro.audiobookplayer.playback.PlaybackEngine
import io.github.aletiro.audiobookplayer.playback.RoomPlaybackStore
import io.github.aletiro.audiobookplayer.playback.SessionPlayer
import io.github.aletiro.audiobookplayer.update.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val db by lazy { AppDatabase.open(this) }
    val settings: Flow<AppSettings> by lazy { settingsStore.data }
    val deck by lazy { ExoDeck(this) }
    val engine by lazy { PlaybackEngine(deck, RoomPlaybackStore(db.books(), settingsStore), PhoneSurroundings(this), scope) }
    val sessionPlayer by lazy { SessionPlayer(deck.player, engine) }
    val scanner by lazy { LibraryScanner(this, db.books(), onChanged = { engine.reload(it) }) }
    val backup by lazy { BackupFile(this, db) }
    val updater by lazy { Updater(this) }

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            engine.ensureReady()
            AwakeSensors(this@App, engine).start(scope, settings)
            launch { db.books().forgetHistory(System.currentTimeMillis() - HISTORY_KEPT_MS) }
            settings.collect { engine.onSettings(it) }
        }
    }

    fun change(update: (AppSettings) -> AppSettings) {
        scope.launch { settingsStore.updateData(update) }
    }

    fun useFolder(uri: Uri) {
        contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        scope.launch {
            val old = settings.first().folder
            settingsStore.updateData { it.copy(folder = uri.toString()) }
            if (old != null && old != uri.toString()) {
                runCatching { contentResolver.releasePersistableUriPermission(Uri.parse(old), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            }
            scanner.scan(uri.toString())
        }
    }

    fun scan() {
        scope.launch { settings.first().folder?.let { scanner.scan(it) } }
    }

    private companion object {
        const val HISTORY_KEPT_MS = 90L * 24 * 60 * 60_000
    }
}

val Context.app: App get() = applicationContext as App
