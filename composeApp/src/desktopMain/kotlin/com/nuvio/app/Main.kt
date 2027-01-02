package com.nuvio.app

import com.nuvio.app.core.build.DesktopAppCopy
import com.nuvio.app.features.autosync.AutoSyncPreferencesDesktop
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.awt.SwingWindow
import androidx.compose.ui.configureSwingGlobalsForCompose
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.auth.DesktopAccountRelaunch
import com.nuvio.app.core.deeplink.DesktopLaunchLinks
import com.nuvio.app.core.deeplink.handleAppUrl
import com.nuvio.app.core.deeplink.isDesktopAppUrl
import com.nuvio.app.core.diagnostics.NativeCrashReporter
import com.nuvio.app.core.diagnostics.SentryInitializer
import com.nuvio.app.core.storage.DesktopClassArchive
import com.nuvio.app.core.storage.DesktopJnaBootstrap
import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.core.ui.NuvioTheme
import com.nuvio.app.core.ui.ProvideDesktopWindowInsets
import com.nuvio.app.core.ui.platformTouchScroll
import com.nuvio.app.features.discordrpc.DiscordPresenceManager
import com.nuvio.app.features.p2p.P2pStreamingEngine
import com.nuvio.app.features.player.desktop.WithOverVideo
import com.nuvio.app.features.vpn.WindowsPlaybackVpn
import com.nuvio.app.tv.DesktopMedia
import com.nuvio.app.features.plugins.configureDesktopQuickJsLibrary
import com.nuvio.app.features.player.PlatformPlayerSurface
import com.nuvio.app.features.player.desktop.DesktopAppFullscreenController
import com.nuvio.app.features.livetv.multiview.MultiviewHostWindow
import com.nuvio.app.features.livetv.record.RecordingPlatform
import com.nuvio.app.features.livetv.record.LiveTvRecorder
import com.nuvio.app.features.livetv.record.LiveTvRecordingScheduler
import com.nuvio.app.features.menubar.DesktopMenuBarMode
import com.nuvio.app.features.player.desktop.DesktopHostOs
import com.nuvio.app.features.player.desktop.DesktopWindowGeometry
import com.nuvio.app.features.player.desktop.DesktopWindowModeStorage
import com.nuvio.app.features.player.desktop.NativePlayerBridge
import com.nuvio.app.features.player.desktop.applyNativeDesktopWindowChrome
import com.nuvio.app.features.player.desktop.configureMacosWindowBeforePeer
import com.nuvio.app.features.player.desktop.installDesktopAppFullscreenShortcuts
import com.nuvio.app.features.player.desktop.macosTitleBarDoubleClick
import com.nuvio.app.features.player.desktop.MacosAppMenuBar
import com.nuvio.app.features.player.desktop.preloadNativePlayerBridgeAsync
import com.nuvio.app.features.player.desktop.registerDesktopAppFullscreenToggle
import com.nuvio.app.features.player.desktop.trackMaximizedBoundsForCurrentScreen
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.settings.AppIconRepository
import com.nuvio.app.features.settings.LocalAppIconPreview
import com.nuvio.app.features.settings.MacAppIconUpdater
import com.nuvio.app.features.settings.WindowsAppShortcutIconUpdater
import com.nuvio.app.features.settings.applyDesktopRendererPreference
import com.nuvio.app.features.settings.transparentPreviewResource
import com.nuvio.app.features.settings.windowIcons
import com.nuvio.app.features.settings.windowsIconPreview
import java.awt.Desktop
import java.awt.Color as AwtColor
import javax.swing.JComponent
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

private val NuvioDesktopNativeBackground = AwtColor(0x0D, 0x0D, 0x0D)
private const val MacosDarkAquaAppearance = "NSAppearanceNameDarkAqua"

fun main(args: Array<String>) {
    if (!DesktopAccountRelaunch.waitForPreviousInstance(args)) return
    val root = DesktopStorage.appDataDir
    val lock = DesktopStorage.acquireInstanceLock()
    if (lock == null) {
        DesktopLaunchLinks.forward(root, DesktopMenuBarMode.forwardedArgs(args))
        return
    }
    lock.use {
        val arrivals = Channel<Array<String>>(Channel.BUFFERED)
        DesktopLaunchLinks(root) { arrivals.trySend(it).isSuccess }.use {
            DesktopStorage.completePendingSignOut()
            try { launchDesktopApp(args, arrivals) } finally { RecordingPlatform.close() }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
private fun launchDesktopApp(args: Array<String>, arrivals: Channel<Array<String>>) {
    // Before any native library loads, so a native crash from here on can be
    // reported on the next launch.
    NativeCrashReporter.recordCurrentSession()
    // On Linux, initialize GTK BEFORE AWT/Compose/Skia to prevent GdkDisplayManager
    // type registration conflict (Skiko partially loads GDK without full GTK init).
    if (System.getProperty("os.name", "").lowercase().contains("linux")) {
        runCatching { NativePlayerBridge.initGtkEarly() }
    }
    DesktopClassArchive.prepare()
    applyDesktopRendererPreference()
    SentryInitializer.start()
    DesktopJnaBootstrap.configure()
    configureDesktopQuickJsLibrary()
    configureDesktopChrome()
    configureLinuxSwingGlobalsBeforeAwt()
    // Menu-bar mode hook (template tray images, --background start). It starts AWT, so it
    // comes after the Linux Swing globals.
    DesktopMenuBarMode.prepare(args)
    installDesktopOpenUriHandler()
    handleDesktopLaunchArgs(args)
    preloadNativePlayerBridgeAsync()
    // Load cached profile data synchronously so the profile color is available
    // on the very first Compose frame (matching Android's SharedPreferences behavior).
    com.nuvio.app.features.sharing.SharingPlatform.initialize()
    ProfileRepository.loadCachedProfiles()
    AppIconRepository.ensureLoaded()
    AutoSyncPreferencesDesktop.initialize()
    com.nuvio.app.features.livetv.LiveTvPreferencesDesktop.initialize()
    com.nuvio.app.features.sharing.SharingPlatform.replayDeferred()
    DesktopMedia.install()
    DiscordPresenceManager.start()

    application {
        val appIconState by AppIconRepository.state.collectAsState()
        val smokePlayerUrl = (
            System.getProperty("nuvio.desktop.smokePlayerUrl")
                ?: System.getenv("NUVIO_DESKTOP_SMOKE_PLAYER_URL")
            )
            ?.takeIf { it.isNotBlank() }
        val wasFullscreenOnLastExit = remember { DesktopWindowModeStorage.loadWasFullscreen() }
        val wasMaximizedOnLastExit = remember { DesktopWindowModeStorage.loadWasMaximized() }
        val savedGeometry = remember { DesktopWindowModeStorage.loadWindowedGeometry() }
        val restoresMaximizedWindowPlacement = DesktopHostOs.current != DesktopHostOs.MACOS
        val windowedPlacement = if (restoresMaximizedWindowPlacement && (wasMaximizedOnLastExit != false || savedGeometry == null)) {
            WindowPlacement.Maximized
        } else {
            WindowPlacement.Floating
        }
        val initialPlacement = if (wasFullscreenOnLastExit && DesktopHostOs.current != DesktopHostOs.WINDOWS) {
            WindowPlacement.Fullscreen
        } else {
            windowedPlacement
        }
        val windowState = rememberWindowState(
            width = savedGeometry?.width?.dp ?: 1280.dp,
            height = savedGeometry?.height?.dp ?: 820.dp,
            position = savedGeometry?.let { WindowPosition.Absolute(x = it.x.dp, y = it.y.dp) }
                ?: WindowPosition.PlatformDefault,
            // Windows fullscreen is emulated natively (see DesktopAppFullscreenController)
            // rather than driven by WindowPlacement, so it's restored separately below.
            placement = initialPlacement,
        )
        val fullscreenController = remember { DesktopAppFullscreenController(windowedPlacement) }
        val closeScope = rememberCoroutineScope()
        val closing = remember { mutableStateOf(false) }
        val closeApplication: () -> Unit = {
            if (!closing.value) {
                closing.value = true
                RecordingPlatform.stopAlarms()
                val music = DesktopMedia.shutdown()
                closeScope.launch {
                    LiveTvRecorder.recordings.value.filter { it.isRecording }.forEach { LiveTvRecorder.stop(it.id) }
                    withTimeoutOrNull(2_000L) {
                        LiveTvRecorder.writerCount.first { it == 0 }
                        music?.awaitClosed()
                    }
                    RecordingPlatform.close()
                    P2pStreamingEngine.shutdown()
                    DiscordPresenceManager.shutdown()
                    WindowsPlaybackVpn.shutdown()
                    SentryInitializer.close()
                    exitApplication()
                }
            }
        }

        LaunchedEffect(Unit) {
            DesktopAccountRelaunch.requested.collect { if (it) closeApplication() }
        }

        // Menu-bar mode hooks: alarms, second launches and the tray live outside the window,
        // so closing the window into the menu bar keeps them running.
        val closeWindow: () -> Unit = {
            when {
                smokePlayerUrl != null -> closeApplication()
                // Hidden into the menu bar, or quitting (asked first while recording, e.g. no tray).
                !DesktopMenuBarMode.onCloseRequested() -> DesktopMenuBarMode.requestQuit(closeApplication)
            }
        }
        if (smokePlayerUrl == null) {
            LaunchedEffect(Unit) {
                LiveTvRecordingScheduler.awaitDesktopAlarmsReady()
                RecordingPlatform.start()
            }
            DesktopMenuBarMode.Host(quitApp = closeApplication)
        }
        LaunchedEffect(Unit) {
            for (links in arrivals) DesktopMenuBarMode.onArrival(links, ::handleDesktopLaunchArgs)
        }

        if (DesktopMenuBarMode.windowOpen.value) SwingWindow(
            onCloseRequest = closeWindow,
            title = if (smokePlayerUrl == null) DesktopAppCopy.name("Nuvio+IPTV") else "Nuvio Player Smoke",
            state = windowState,
            icon = remember(appIconState.selected) { windowsIconPreview(appIconState.selected) }
                ?: painterResource(appIconState.selected.transparentPreviewResource),
            init = ::configureMacosWindowBeforePeer,
        ) {
            val appShortcuts = remember(window) { DesktopAppShortcuts() }
            DisposableEffect(window, appShortcuts) {
                val uninstall = installDesktopAppNavigationShortcuts(window, appShortcuts)
                onDispose { uninstall() }
            }
            MacosAppMenuBar(
                onCloseRequest = closeWindow,
                onMinimizeRequest = { windowState.isMinimized = true },
            )
            LaunchedEffect(window, DesktopMenuBarMode.focusRequests.intValue) {
                if (DesktopMenuBarMode.focusRequests.intValue == 0) return@LaunchedEffect
                windowState.isMinimized = false
                window.toFront()
                window.requestFocus()
            }
            SideEffect {
                window.background = NuvioDesktopNativeBackground
                window.rootPane.background = NuvioDesktopNativeBackground
                window.contentPane.background = NuvioDesktopNativeBackground
                (window.contentPane as? JComponent)?.isOpaque = true
            }
            LaunchedEffect(window, appIconState.selected) {
                val images = appIconState.selected.windowIcons()
                if (images.isNotEmpty()) window.iconImages = images
                WindowsAppShortcutIconUpdater.refreshCachedIcon(appIconState.selected)
            }
            LaunchedEffect(Unit) { MacAppIconUpdater.restoreAfterUpdate(appIconState.selected) }

            LaunchedEffect(window) {
                applyNativeDesktopWindowChrome(window)
                installLinuxExtendedMouseButtons()
                installWindowsTouchScroll()
                // Windows fullscreen is emulated natively and isn't reflected by
                // WindowPlacement, so it must be re-applied once the window peer exists.
                fullscreenController.applyRestoredFullscreenState(window, windowState, wasFullscreenOnLastExit)
            }
            LaunchedEffect(windowState) {
                snapshotFlow { windowState.isMinimized }.collect { MultiviewHostWindow.minimized.value = it }
            }
            LaunchedEffect(windowState) {
                // Covers OS-driven placement changes too (e.g. the native macOS
                // green-button fullscreen toggle), not just our own shortcuts.
                if (DesktopHostOs.current != DesktopHostOs.WINDOWS) {
                    snapshotFlow { windowState.placement }
                        .collect { placement ->
                            DesktopWindowModeStorage.saveWasFullscreen(placement == WindowPlacement.Fullscreen)
                        }
                }
            }
            LaunchedEffect(windowState) {
                // Only persist geometry while windowed: fullscreen/native-Windows-fullscreen
                // coordinates aren't a meaningful "windowed position" to restore later.
                snapshotFlow {
                    if (windowState.isMinimized) null else Triple(windowState.placement, windowState.position, windowState.size)
                }.collect { geometry ->
                    val (placement, position, size) = geometry ?: return@collect
                    if (fullscreenController.isFullscreen(window, windowState)) return@collect
                    if (restoresMaximizedWindowPlacement) {
                        DesktopWindowModeStorage.saveWasMaximized(placement == WindowPlacement.Maximized)
                    }
                    if (placement == WindowPlacement.Floating && position.isSpecified) {
                        DesktopWindowModeStorage.saveWindowedGeometry(
                            DesktopWindowGeometry(
                                x = position.x.value,
                                y = position.y.value,
                                width = size.width.value,
                                height = size.height.value,
                            ),
                        )
                    }
                }
            }
            DisposableEffect(window, windowState) {
                val unregisterFullscreenToggle = registerDesktopAppFullscreenToggle(
                    handler = { targetWindow ->
                        if (targetWindow == null || targetWindow === window) {
                            fullscreenController.toggle(window, windowState)
                            DesktopWindowModeStorage.saveWasFullscreen(
                                fullscreenController.isFullscreen(window, windowState),
                            )
                        }
                    },
                    isFullscreen = { targetWindow ->
                        (targetWindow == null || targetWindow === window) &&
                            fullscreenController.isFullscreen(window, windowState)
                    },
                )
                val uninstallFullscreenShortcuts = installDesktopAppFullscreenShortcuts(window)
                val untrackMaximizedBounds = window.trackMaximizedBoundsForCurrentScreen()
                onDispose {
                    fullscreenController.dispose(window)
                    uninstallFullscreenShortcuts()
                    untrackMaximizedBounds()
                    unregisterFullscreenToggle()
                }
            }

            if (smokePlayerUrl == null) {
                ClickableHandCursor(window)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .platformTouchScroll()
                        .macosTitleBarDoubleClick(window = window, windowState = windowState),
                ) {
                    ProvideDesktopWindowInsets(
                        isFullscreen = windowState.placement == WindowPlacement.Fullscreen,
                    ) {
                        CompositionLocalProvider(
                            LocalDesktopAppShortcuts provides appShortcuts,
                            LocalLaunchIcon provides appIconState.selected,
                            LocalAppIconPreview provides ::windowsIconPreview,
                        ) {
                            WithOverVideo(window) { MiddleClickAutoscroll { App() } }
                        }
                    }
                }
            } else {
                // The player surface reads LocalNuvioPlatformDensity, which only
                // NuvioTheme provides — the bare smoke harness must supply it too.
                NuvioTheme {
                    PlatformPlayerSurface(
                        sourceUrl = smokePlayerUrl,
                        modifier = Modifier.fillMaxSize(),
                        onControllerReady = {},
                        onSnapshot = {},
                        onError = {},
                    )
                }
            }
        }
    }
}

private fun configureDesktopChrome() {
    if (System.getProperty("os.name").contains("mac", ignoreCase = true)) {
        System.setProperty("apple.awt.application.appearance", MacosDarkAquaAppearance)
        // AWT only installs a window's JMenuBar in the macOS screen menu bar when this is set
        // before AWT starts; otherwise it would be drawn inside our full-window-content window.
        System.setProperty("apple.laf.useScreenMenuBar", "true")
    }
}

// application {} applies Compose's Swing globals, which on Linux include Skiko's
// display-scale detection (it sets sun.java2d.uiScale). AWT reads that property
// once, when its graphics environment starts, and installDesktopOpenUriHandler()
// starts it before application {} runs, which left the UI at 1x on HiDPI Linux
// desktops (#514). Apply the globals before anything touches AWT.
@OptIn(ExperimentalComposeUiApi::class)
private fun configureLinuxSwingGlobalsBeforeAwt() {
    if (DesktopHostOs.current != DesktopHostOs.LINUX) return
    if (System.getProperty("compose.application.configure.swing.globals") != "true") return
    // Skiko's detection overwrites sun.java2d.uiScale, so keep an explicitly
    // set scale (the documented #514 workaround) working by skipping it.
    configureSwingGlobalsForCompose(
        useAutoDpiOnLinux = System.getProperty("sun.java2d.uiScale") == null &&
            System.getProperty("skiko.linux.autodpi", "true") == "true",
    )
}

private fun installDesktopOpenUriHandler() {
    if (!Desktop.isDesktopSupported()) return
    val desktop = runCatching { Desktop.getDesktop() }.getOrNull() ?: return
    if (!desktop.isSupported(Desktop.Action.APP_OPEN_URI)) return

    runCatching {
        desktop.setOpenURIHandler { event ->
            event.uri
                ?.toString()
                ?.trim()
                ?.takeIf(::isDesktopAppUrl)
                ?.let { DesktopMenuBarMode.onArrival(arrayOf(it), ::handleDesktopLaunchArgs) }
        }
    }
}

private fun handleDesktopLaunchArgs(args: Array<String>) {
    args.asSequence()
        .map(String::trim)
        .filter(::isDesktopAppUrl)
        .forEach(::handleAppUrl)
}
