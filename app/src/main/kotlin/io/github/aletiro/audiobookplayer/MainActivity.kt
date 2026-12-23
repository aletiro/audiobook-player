package io.github.aletiro.audiobookplayer

import android.Manifest
import android.content.ComponentName
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import com.google.common.util.concurrent.ListenableFuture
import io.github.aletiro.audiobookplayer.data.AppSettings
import io.github.aletiro.audiobookplayer.data.BookEntity
import io.github.aletiro.audiobookplayer.data.BookmarkEntity
import io.github.aletiro.audiobookplayer.playback.AwakeSensors
import io.github.aletiro.audiobookplayer.playback.PlaybackService
import io.github.aletiro.audiobookplayer.playback.SleepChoice
import io.github.aletiro.audiobookplayer.ui.AppTheme
import io.github.aletiro.audiobookplayer.ui.BookLogActions
import io.github.aletiro.audiobookplayer.ui.BookLogScreen
import io.github.aletiro.audiobookplayer.ui.LibraryActions
import io.github.aletiro.audiobookplayer.ui.LibraryScreen
import io.github.aletiro.audiobookplayer.ui.MorningActions
import io.github.aletiro.audiobookplayer.ui.MorningScreen
import io.github.aletiro.audiobookplayer.ui.Night
import io.github.aletiro.audiobookplayer.ui.NightScreen
import io.github.aletiro.audiobookplayer.ui.PlayerActions
import io.github.aletiro.audiobookplayer.ui.PlayerScreen
import io.github.aletiro.audiobookplayer.ui.SettingsActions
import io.github.aletiro.audiobookplayer.ui.SettingsScreen
import io.github.aletiro.audiobookplayer.ui.UpdateActions
import io.github.aletiro.audiobookplayer.ui.UpdateBanner
import io.github.aletiro.audiobookplayer.ui.dayAndTime
import io.github.aletiro.audiobookplayer.ui.paletteFor
import io.github.aletiro.audiobookplayer.ui.timeOfDay
import io.github.aletiro.audiobookplayer.update.Release
import io.github.aletiro.audiobookplayer.update.UpdateState
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private enum class Screen { LIBRARY, PLAYER, LOG, SETTINGS }

class MainActivity : ComponentActivity() {
    private var controller: ListenableFuture<MediaController>? = null
    private var message by mutableStateOf<String?>(null)

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) app.useFolder(uri)
    }
    private val askWalking = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        app.change { it.copy(walking = granted) }
        if (!granted) message = "Android didn't give permission to notice steps. You can allow it in the phone's app settings."
    }
    private val saveBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) report("Couldn't save the backup.") { "Saved ${books(app.backup.write(uri))}." }
    }
    private val openBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) report("Couldn't read this file.") {
            app.engine.pause()
            val count = app.backup.read(uri)
            app.engine.state.value.book?.let { app.engine.reload(it.id) }
            "Restored ${books(count)}."
        }
    }

    private fun books(n: Int) = if (n == 1) "1 book" else "$n books"

    private fun report(failed: String, work: suspend () -> String) {
        app.scope.launch {
            message = try {
                work()
            } catch (e: IllegalArgumentException) {
                e.message ?: failed
            } catch (e: Exception) {
                failed
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Starts the service, which shows the media controls once something plays.
        controller = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java))).buildAsync()
    }

    override fun onStop() {
        controller?.let(MediaController::releaseFuture)
        controller = null
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = app
        val engine = app.engine
        if (savedInstanceState == null || app.scanner.state.value.running) app.scan()
        if (savedInstanceState == null) {
            app.scope.launch { if (app.settings.first().checkUpdates) app.updater.check(automatic = true) }
        }

        setContent {
            val state by engine.state.collectAsStateWithLifecycle()
            val loaded by app.settings.collectAsStateWithLifecycle(null)
            // NavDisplay builds each screen once and keeps it, so what the screens show has to be read from
            // state. A plain value would stay as it was when the screen opened.
            val settings by rememberUpdatedState(loaded ?: return@setContent)
            val screens = rememberSaveable(saver = androidx.compose.runtime.saveable.listSaver(
                save = { it.map(Screen::name) }, restore = { names -> mutableStateListOf<Screen>().apply { addAll(names.map(Screen::valueOf)) } },
            )) { mutableStateListOf(Screen.LIBRARY).also { if (settings.lastBookId != null) it.add(Screen.PLAYER) } }
            val pop: () -> Unit = { if (screens.size > 1) screens.removeAt(screens.lastIndex) }
            val push: (Screen) -> Unit = { if (screens.last() != it) screens.add(it) }

            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { engine.refresh() }
            var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
            LaunchedEffect(Unit) {
                while (true) {
                    now = System.currentTimeMillis()
                    engine.refresh()
                    delay(5_000)
                }
            }
            // The clip search plays and pauses, so the list must not depend on that.
            val morning by rememberUpdatedState(remember(state, now) { engine.morning() })
            val atNight by rememberUpdatedState(state.nightMode && screens.last() == Screen.PLAYER && state.book != null)
            // At night, the two big buttons also work on the lock screen.
            SideEffect { setShowWhenLocked(atNight) }

            val base = paletteFor(settings.theme)
            val palette = if (atNight) Night else base
            SideEffect {
                val clear = android.graphics.Color.TRANSPARENT
                val style = if (palette.dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
                enableEdgeToEdge(style, style)
            }

            val player = remember {
                object : PlayerActions {
                    override fun back() = pop()
                    override fun toggle() = engine.toggle()
                    override fun skip(ms: Long) = engine.skip(ms)
                    override fun scrubTo(ms: Long) = engine.scrubTo(ms)
                    override fun toChapter(ms: Long) = engine.toChapter(ms)
                    override fun speed(percent: Int) = engine.setSpeed(percent)
                    override fun sleep(choice: SleepChoice) = engine.setSleep(choice)
                    override fun night() = engine.toggleNight()
                    override fun heard() = engine.heard()
                    override fun lock(locked: Boolean) = app.change { it.copy(barLocked = locked) }
                    override fun openBookmarks() = push(Screen.LOG)
                    override fun openSettings() = push(Screen.SETTINGS)
                    override fun bookmark() {
                        val s = engine.state.value
                        val book = s.book ?: return
                        app.scope.launch {
                            app.db.books().addBookmark(BookmarkEntity(bookId = book.id, positionMs = s.positionMs, note = "", createdAt = System.currentTimeMillis()))
                        }
                    }
                }
            }

            AppTheme(palette) {
                NavDisplay(backStack = screens, onBack = pop, entryProvider = { screen ->
                    NavEntry(screen) {
                        when (screen) {
                            Screen.LIBRARY -> {
                                val books by remember { app.db.books().library() }.collectAsStateWithLifecycle(null)
                                val scan by app.scanner.state.collectAsStateWithLifecycle()
                                val update by app.updater.state.collectAsStateWithLifecycle()
                                LibraryScreen(
                                    books.orEmpty(), settings.folder != null, if (books == null) scan.copy(running = true) else scan,
                                    banner = { UpdateBanner(update, settings.skippedUpdate, updates) },
                                    actions = object : LibraryActions {
                                        override fun chooseFolder() = pickFolder.launch(null)
                                        override fun refresh() = app.scan()
                                        override fun openSettings() = push(Screen.SETTINGS)
                                        override fun open(book: BookEntity) {
                                            app.scope.launch { engine.load(book.id); push(Screen.PLAYER) }
                                        }
                                    },
                                )
                            }

                            Screen.PLAYER -> {
                                val book = state.book
                                val night = morning
                                when {
                                    book == null -> LaunchedEffect(Unit) {
                                        engine.ensureReady()
                                        if (engine.state.value.book == null) pop()
                                    }
                                    night != null -> MorningScreen(
                                        night, book.timeline, state.playing, ::timeOfDay,
                                        object : MorningActions {
                                            override fun continueFrom(ms: Long) = engine.continueFrom(ms)
                                            override fun playClip(ms: Long) = engine.playClip(ms)
                                        },
                                    )
                                    atNight -> NightScreen(
                                        state, timeOfDay(now), state.night?.current?.endedAt?.let(::timeOfDay), player,
                                    )
                                    else -> {
                                        val marks by remember(book.id) { app.db.books().bookmarks(book.id) }.collectAsStateWithLifecycle(emptyList())
                                        val saved = marks.any { state.positionMs - it.positionMs in 0..5_000 }
                                        PlayerScreen(state, settings.barLocked, saved, player)
                                    }
                                }
                            }

                            Screen.LOG -> {
                                val book = state.book ?: return@NavEntry
                                val dao = app.db.books()
                                val marks by remember(book.id) { dao.bookmarks(book.id) }.collectAsStateWithLifecycle(emptyList())
                                val history by remember(book.id) { dao.history(book.id) }.collectAsStateWithLifecycle(emptyList())
                                BookLogScreen(book.title, book.timeline, marks, history, ::dayAndTime, object : BookLogActions {
                                    override fun back() = pop()
                                    override fun jumpTo(ms: Long) { engine.jumpTo(ms); pop() }
                                    override fun saveNote(bookmark: BookmarkEntity, note: String) { app.scope.launch { dao.saveNote(bookmark.id, note) } }
                                    override fun delete(bookmark: BookmarkEntity) { app.scope.launch { dao.deleteBookmark(bookmark.id) } }
                                })
                            }

                            Screen.SETTINGS -> {
                                val update by app.updater.state.collectAsStateWithLifecycle()
                                val updateText = when (val u = update) {
                                    is UpdateState.Current -> "You have the newest version.".takeIf { askedForUpdate }
                                    is UpdateState.Available -> "Version ${u.release.versionName} is ready. You find it at the top of the library."
                                    is UpdateState.Failed -> u.message
                                    else -> null
                                }
                                SettingsScreen(settings, folderName(settings), message ?: updateText, BuildConfig.VERSION_NAME, object : SettingsActions {
                                    override fun back() { message = null; pop() }
                                    override fun change(update: (AppSettings) -> AppSettings) = app.change(update)
                                    override fun chooseFolder() = pickFolder.launch(null)
                                    override fun setWalking(on: Boolean) {
                                        if (on && !AwakeSensors.mayCountSteps(this@MainActivity)) askWalking.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                                        else app.change { it.copy(walking = on) }
                                    }
                                    override fun saveBackup() = saveBackup.launch("audiobook-backup-${LocalDate.now()}.json")
                                    override fun restoreBackup() = openBackup.launch(arrayOf("application/json", "text/*", "application/octet-stream"))
                                    override fun checkForUpdate() {
                                        askedForUpdate = true
                                        message = null
                                        app.change { it.copy(skippedUpdate = 0) }
                                        app.scope.launch { app.updater.check(automatic = false) }
                                    }
                                })
                            }
                        }
                    }
                })
            }
        }
    }

    private var askedForUpdate by mutableStateOf(false)

    private val updates = object : UpdateActions {
        override fun download(release: Release) {
            app.scope.launch {
                app.updater.download(release)
                (app.updater.state.value as? UpdateState.Ready)?.let { install(it.file) }
            }
        }
        override fun later(release: Release) = app.change { it.copy(skippedUpdate = release.versionCode) }
        override fun allow() = app.updater.openPermission(this@MainActivity)
        override fun install(file: File) = app.updater.install(this@MainActivity, file)
    }

    /** "Audiobooks" from a folder address such as …/tree/primary%3AAudiobooks. */
    private fun folderName(s: AppSettings) =
        s.folder?.let { android.net.Uri.decode(it).substringAfterLast("/tree/").substringAfter(':').ifEmpty { "Phone storage" } }
}
