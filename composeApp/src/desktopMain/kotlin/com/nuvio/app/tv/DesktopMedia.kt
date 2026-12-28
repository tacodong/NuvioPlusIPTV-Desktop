package com.nuvio.app.tv

import com.nuvio.app.tv.music.UnifiedMusicScreen
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.i18n.tx
import com.nuvio.app.core.ui.AppPresenceState
import com.nuvio.app.core.ui.PlatformBackHandler
import com.nuvio.app.core.ui.PresenceSnapshot
import com.nuvio.app.features.livetv.data.LiveTvPreferences
import com.nuvio.app.features.livetv.ui.MediaPages
import com.nuvio.app.features.menubar.DesktopMenuBarMode
import com.nuvio.app.features.sharing.SharingPlatform
import com.nuvio.app.tv.music.UnifiedMusicController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

/**
 * Connects GHBarker's NuTube and Music to this app's own pages ([MediaPages]).
 *
 * One profile's songs keep playing while its page is closed, so they belong to the app and not to
 * the page. Switching profile, signing out or turning Music off ends them.
 */
internal object DesktopMedia {
    class Session(val account: String, val profile: Int) {
        val settings = DeskSettings(mediaProfile(account, profile), profile)
        private val state = mutableStateOf<WindowsDownloads?>(null)
        val host: WindowsDownloads? get() = state.value
        var controller by mutableStateOf<UnifiedMusicController?>(null)
            private set
        /** Now Playing is showing instead of the music library. */
        var nowPlaying by mutableStateOf(false)
        var openMusicSettings by mutableStateOf(false)

        fun apply() {
            settings.refresh()
            if (settings.music && host == null) {
                val library = WindowsMusicTransferTray.open(settings.id, profile, settings.keepMusicTransfers) {
                    MusicLibrary(settings.id, settings.queue)
                }
                val next = WindowsDownloads(settings, library)
                state.value = next
                controller = UnifiedMusicController(settings.id, settings, next)
            } else if (!settings.music && host != null) {
                if (MediaDesk.current.value != null || MediaDesk.room.value?.music == true) MediaDesk.stop()
                closeMusic()
            }
            if (!settings.videos && MediaDesk.room.value?.music == false) MediaDesk.stop()
        }

        private fun closeMusic() {
            controller?.close()
            controller = null
            val library = state.value?.library
            state.value = null
            nowPlaying = false
            if (library != null) WindowsMusicTransferTray.detach(library, !DesktopMenuBarMode.windowOpen.value)
        }

        fun close() {
            MediaDesk.stop()
            closeMusic()
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    var session by mutableStateOf<Session?>(null)
        private set
    private var installed = false

    fun install() {
        if (installed) return
        installed = true
        MediaPages.videosAvailable = true
        MediaPages.content = { videos, _, close, inline -> Page(videos, close, inline ?: Modifier) }
        MediaPages.options = { videos, _ ->
            session?.let { WindowsMediaOptions(it.settings, music = !videos, host = it.host) }
        }
        MediaPages.continueVideos = { ContinueVideos() }
        MediaPages.musicBar = { modifier -> MusicBar(modifier) }

        scope.launch {
            combine(AuthRepository.state, LiveTvPreferences.activeProfile, LiveTvPreferences.settings) { auth, profile, _ ->
                (auth as? AuthState.Authenticated)?.userId.orEmpty().takeUnless { auth is AuthState.Loading } to profile
            }.collect { (account, profile) ->
                // The account is not known yet: another account's songs must not be opened by mistake.
                if (account == null) return@collect
                show(account, profile)
            }
        }
        scope.launch { SharingPlatform.changes.collect { session?.apply() } }
        scope.launch {
            // Another player has started: songs and videos make way for it.
            AppPresenceState.current.map { it is PresenceSnapshot.Player }.distinctUntilChanged()
                .collect { playing -> if (playing) makeWay() }
        }
        scope.launch {
            snapshotFlow { DesktopMenuBarMode.windowOpen.value to (session?.settings?.musicBackgroundPlay == true) }
                .collectLatest { (open, background) ->
                    if (!open && !background && MediaDesk.current.value != null) MediaDesk.paused.value = true
                }
        }
    }

    internal fun show(account: String, profile: Int) {
        val current = session
        if (current == null || current.account != account || current.profile != profile) {
            current?.close()
            session = Session(account, profile)
        }
        session?.apply()
    }

    /** Live TV, a film or a preview is about to use the speakers. */
    fun makeWay() {
        if (MediaDesk.current.value != null || MediaDesk.room.value != null) MediaDesk.stop()
        MediaPages.close()
    }

    /** Called once while the app quits. The returned library can be waited for, so a file is not left half written. */
    fun shutdown(): MusicLibrary? {
        MediaDesk.stop()
        return WindowsMusicTransferTray.close()
    }

    @Composable
    private fun Page(videos: Boolean, close: () -> Unit, modifier: Modifier) {
        val current = session ?: return
        Surface(modifier.fillMaxSize(), color = ink, contentColor = Color.White) {
            Box(Modifier.fillMaxSize().statusBarsPadding()) {
                key(current, videos) { if (videos) Videos(current, close) else Music(current, close) }
            }
        }
    }

    @Composable
    private fun Videos(current: Session, close: () -> Unit) {
        val settings = current.settings
        LaunchedEffect(current) { MediaDesk.browse(settings.id, music = false, background = false) }
        DisposableEffect(current) {
            onDispose { if (MediaDesk.room.value?.let { !it.music && it.profile == settings.id } == true) MediaDesk.stop() }
        }
        val room by MediaDesk.room.collectAsState()
        val section = room?.takeIf { !it.music && it.profile == settings.id }
        val requested = settings.videoToResume
        LaunchedEffect(requested, section) {
            val selected = requested ?: return@LaunchedEffect
            val target = section ?: return@LaunchedEffect
            settings.videoToResume = null
            target.catalog.playFromHistory(selected)
        }
        fun back() {
            if (section?.catalog?.canReturn == true) section.goBack() else close()
        }
        PlatformBackHandler(enabled = true) { back() }
        Column(Modifier.fillMaxSize()) {
            // A playing video has its own heading and back arrow.
            if (section?.catalog?.playing == null) Heading(stringResource(Res.string.mobile_videos_enabled), ::back)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (section != null) key(section) {
                    EmbeddedMedia(section, false, Modifier.fillMaxSize(), settings.autoplay, settings.nuTubeBrowse) {
                        if (settings.music) MediaPages.open(MediaPages.MUSIC)
                    }
                }
                Problem(Modifier.align(Alignment.BottomCenter))
            }
        }
    }

    @Composable
    private fun Music(current: Session, close: () -> Unit) {
        val settings = current.settings
        val host = current.host ?: return
        val controller = current.controller ?: return
        LaunchedEffect(current) {
            if (MediaDesk.current.value == null) {
                MediaDesk.browse(settings.id, music = true, background = settings.background, lastFm = host.library?.lastFm)
            }
        }
        DisposableEffect(current) {
            // Leaving the page keeps the song going only when that is switched on.
            onDispose {
                if (!settings.background && MediaDesk.current.value != null) MediaDesk.paused.value = true
            }
        }
        val room by MediaDesk.room.collectAsState()
        LaunchedEffect(room) { room?.takeIf { it.music }?.let(MediaDesk::attach) }
        LaunchedEffect(settings.openMusicIntegrations) {
            if (settings.openMusicIntegrations) {
                settings.openMusicIntegrations = false
                current.nowPlaying = false
                current.openMusicSettings = true
            }
        }
        val playing by MediaDesk.current.collectAsState()
        val queue by MediaDesk.queue.collectAsState()
        val hasNowPlaying = playing != null && queue?.profile == settings.id
        LaunchedEffect(hasNowPlaying) { if (!hasNowPlaying) current.nowPlaying = false }
        fun back() { if (current.nowPlaying) current.nowPlaying = false else close() }
        PlatformBackHandler(enabled = true) { back() }
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Heading(stringResource(Res.string.mobile_music_enabled), ::back)
                UnifiedMusicScreen(
                    controller = controller,
                    onOpenNowPlaying = { if (hasNowPlaying) current.nowPlaying = true },
                    openSettingsInitially = current.openMusicSettings,
                    onSettingsInitiallyConsumed = { current.openMusicSettings = false },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
            if (current.nowPlaying && hasNowPlaying) {
                MusicNowPlaying(
                    host = host,
                    close = { current.nowPlaying = false },
                    modifier = Modifier.fillMaxSize().background(ink),
                    openLibrary = { current.nowPlaying = false },
                    controller = controller,
                    onOpenArtist = { song ->
                        current.nowPlaying = false
                        controller.openArtistBySong(song)
                    },
                    onOpenAlbum = { song ->
                        current.nowPlaying = false
                        controller.openAlbumBySong(song)
                    },
                    onOpenSettings = {
                        current.nowPlaying = false
                        current.openMusicSettings = true
                    },
                )
            }
            Problem(Modifier.align(Alignment.BottomCenter))
        }
    }

    @Composable
    private fun Heading(title: String, back: () -> Unit) {
        Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, tx(Res.string.wct_back), tint = Color.White) }
            Text(title, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleLarge)
        }
    }

    @Composable
    private fun Problem(modifier: Modifier) {
        val message by MediaDesk.status.collectAsState()
        if (message.isBlank()) return
        Surface(modifier.padding(16.dp), color = tile, contentColor = Color.White, shape = RoundedCornerShape(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(message, Modifier.padding(14.dp))
                Action("Dismiss") { MediaDesk.status.value = "" }
            }
        }
    }

    /** The song that is playing, on every other page. */
    @Composable
    private fun MusicBar(modifier: Modifier): Boolean {
        val current = session ?: return false
        val host = current.host ?: return false
        val song = MediaDesk.current.collectAsState().value ?: return false
        val queue by MediaDesk.queue.collectAsState()
        val paused by MediaDesk.paused.collectAsState()
        val repeat by MediaDesk.repeatMode.collectAsState()
        val showing by MediaPages.showing.collectAsState()
        val owned = queue?.takeIf { it.profile == current.settings.id } ?: return false
        if (showing != null) return false
        Surface(modifier, color = tile, contentColor = Color.White, shape = RoundedCornerShape(14.dp), shadowElevation = 8.dp) {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    listOf(song.title, song.artist).filter { !it.isNullOrBlank() }.joinToString(" · "),
                    Modifier.weight(1f).clickable {
                        current.nowPlaying = true
                        MediaPages.open(MediaPages.MUSIC)
                    }.padding(10.dp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (owned.skipTarget(song, -1, repeat) != null) IconButton({ host.skip(-1, song) }) {
                    Icon(Icons.Outlined.SkipPrevious, tx(Res.string.wct_previous_track))
                }
                IconButton({ MediaDesk.paused.value = !paused }) {
                    Icon(if (paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                        tx(if (paused) Res.string.wct_resume else Res.string.wct_pause))
                }
                if (owned.skipTarget(song, 1, repeat) != null) IconButton({ host.skip(1, song) }) {
                    Icon(Icons.Outlined.SkipNext, tx(Res.string.wct_next_track))
                }
                IconButton({ MediaDesk.stop() }) { Icon(Icons.Outlined.Close, tx(Res.string.wct_stop)) }
            }
        }
        return true
    }

    /** Unfinished NuTube videos on Home. */
    @Composable
    private fun ContinueVideos() {
        val settings = session?.settings ?: return
        if (!settings.videos) return
        val preferences = remember(settings.id) { NuTubeSettings.forProfile(settings.id) }
        if (!preferences.continueWatchingOnHome) return
        val loaded by key(settings.id) {
            produceState<NuTubeHistory?>(null) {
                value = withContext(Dispatchers.IO) { NuTubeHistory.forProfile(settings.id) }
            }
        }
        val history = loaded ?: return
        val entries by history.continueWatching.collectAsState()
        val visible = remember(entries, settings.nuTubeHideShorts) {
            if (settings.nuTubeHideShorts) entries.filterNot { it.tile.isShort } else entries
        }
        val scope = rememberCoroutineScope()
        WindowsNuTubeHomeRow(
            visible, sectionPadding = 24.dp,
            onResume = { entry ->
                settings.videoToResume = entry.tile
                MediaPages.open(MediaPages.VIDEOS)
            },
            onRemove = { entry -> scope.launch(Dispatchers.IO) { history.remove(entry.tile) } },
        )
    }
}
