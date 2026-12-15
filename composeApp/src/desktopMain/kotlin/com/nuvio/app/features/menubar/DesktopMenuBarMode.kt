package com.nuvio.app.features.menubar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import co.touchlab.kermit.Logger
import com.nuvio.app.core.deeplink.handleAppUrl
import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.features.livetv.record.DesktopRecordingNotifications
import com.nuvio.app.features.livetv.record.LiveTvRecorder
import com.nuvio.app.features.livetv.record.RecordingPlatform
import com.nuvio.app.features.player.desktop.DesktopHostOs
import com.nuvio.app.features.player.desktop.DesktopPlayerPictureInPicture
import com.nuvio.app.features.settings.DesktopStartupSettings
import java.awt.Desktop
import java.awt.EventQueue
import java.awt.desktop.AppReopenedListener
import javax.swing.JOptionPane
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine

/**
 * Menu-bar mode (desktop only). Closing the window while Live TV has work left (a recording, a
 * scheduled recording, a reminder or score alert) hides it into the menu bar / system tray instead
 * of quitting. The window's whole composition is removed (player, WebView, PiP), the Dock icon is
 * hidden on macOS, and the app quits by itself once nothing is left to do. Started at login with
 * [DesktopMenuBarPolicy.BACKGROUND_ARG], it waits in the menu bar without a window.
 *
 * Main.kt's hooks: [prepare] before AWT starts, [windowOpen] around the window, [onCloseRequested]
 * as the window's close action, and [Host] in the application scope.
 */
internal object DesktopMenuBarMode {
    private val log = Logger.withTag("DesktopMenuBarMode")
    private const val STORE = "nuvio_desktop_menubar"
    private const val EXPLAINED_KEY = "explained"

    /** Whether the main window (and everything in it) is composed. */
    val windowOpen = mutableStateOf(true)
    /** Bumped to bring the open window to the front. */
    val focusRequests = mutableIntStateOf(0)
    /** Started at login: stay resident in the menu bar. */
    var resident = false
        private set

    private var quit: (() -> Unit)? = null
    private val autoQuit = DesktopMenuBarPolicy.AutoQuit()

    val loginItem by lazy { DesktopLoginItem() }

    /** Before AWT starts: template tray images, and whether to start without the window. */
    fun prepare(args: Array<String>) {
        DesktopMenuBarTray.configureBeforeAwt()
        resident = DesktopMenuBarPolicy.isBackgroundLaunch(args)
        val hidden = DesktopMenuBarPolicy.startHidden(resident, traySupported())
        if (resident && !hidden) log.i { "started at login, but there's no system tray here: opening the window" }
        windowOpen.value = !hidden
        DesktopStartupSettings.openAtLogin = object : DesktopStartupSettings.Toggle {
            // Without a tray icon a login launch would have no way back to the window.
            override val isAvailable get() = traySupported() && loginItem.isAvailable
            override fun isEnabled() = loginItem.isEnabled()
            override fun setEnabled(enabled: Boolean) = loginItem.setEnabled(enabled)
        }
    }

    /** What a second launch forwards to this copy. */
    fun forwardedArgs(args: Array<String>) = DesktopMenuBarPolicy.forwardedArgs(args)

    /** Links from a second launch: handle them, and show the window. */
    fun onArrival(links: Array<String>, handle: (Array<String>) -> Unit) {
        handle(links.filterNot(DesktopMenuBarPolicy::isOpenWindowUrl).toTypedArray())
        openWindow(null)
    }

    /**
     * The window's close button, Cmd+W or Alt+F4. Returns true when the window was hidden into the
     * menu bar; false when the caller should quit as before.
     */
    fun onCloseRequested(): Boolean {
        val work = DesktopPendingWork.read()
        val supported = traySupported()
        if (!supported) log.i { "no system tray: closing quits" }
        if (DesktopMenuBarPolicy.closeAction(work, supported, resident) == DesktopMenuBarPolicy.CloseAction.QUIT) return false
        // Up before the notice below, so it uses this icon rather than adding a second one. If the
        // icon can't be added there'd be no way back to the window: quit as before.
        DesktopRecordingNotifications.releaseTrayIcons()
        if (!DesktopMenuBarTray.show(actions)) {
            log.w { "couldn't add the tray icon: closing quits" }
            return false
        }
        DesktopPlayerPictureInPicture.release()
        windowOpen.value = false
        explainOnce(work)
        return true
    }

    /** Shows the window (from the tray, a notification or a second launch), then opens [url]. */
    fun openWindow(url: String?) {
        url?.let(::handleAppUrl)
        windowOpen.value = true
        focusRequests.intValue++
    }

    private fun traySupported() = runCatching { DesktopMenuBarTray.isSupported }.getOrDefault(false)

    private fun explainOnce(work: PendingWork) {
        val store = runCatching { DesktopStorage.store(STORE) }.getOrNull() ?: return
        if (store.getBoolean(EXPLAINED_KEY) == true) return
        store.putBoolean(EXPLAINED_KEY, true)
        val where = if (DesktopHostOs.current == DesktopHostOs.MACOS) "the menu bar" else "the system tray"
        val why = if (work.recordings.isNotEmpty() || work.writers > 0) "to finish your recordings" else "for your recordings and reminders"
        RecordingPlatform.notify("menubar-explained", TrayMenuModel.APP_NAME, "${TrayMenuModel.APP_NAME} is still running in $where $why.")
    }

    private val actions = object : DesktopMenuBarTray.Actions {
        override fun open(url: String?) = openWindow(url)
        override fun stop(recordingId: String) = LiveTvRecorder.stop(recordingId)
        override fun quit() = confirmQuit()
    }

    /** Quit from the tray: asks first while something is recording, then stops recordings cleanly. */
    private fun confirmQuit() {
        val recording = LiveTvRecorder.recordings.value.count { it.isRecording }
        if (recording > 0) {
            val message = if (recording == 1) "A recording is in progress. Quitting stops it and saves what's been recorded so far."
            else "$recording recordings are in progress. Quitting stops them and saves what's been recorded so far."
            val pane = JOptionPane(message, JOptionPane.WARNING_MESSAGE, JOptionPane.OK_CANCEL_OPTION, null,
                arrayOf<Any>("Quit", "Keep recording"), "Keep recording")
            val dialog = pane.createDialog(null, "Quit ${TrayMenuModel.APP_NAME}?").apply { isAlwaysOnTop = true }
            dialog.isVisible = true
            dialog.dispose()
            if (pane.value != "Quit") return
        }
        quit?.invoke()
    }

    /**
     * Application-scope hook: owns the tray icon, the Dock icon, macOS reopen (clicking the app
     * again) and quitting by itself once nothing is left. [quitApp] is the app's normal clean quit.
     */
    @Composable
    fun Host(quitApp: () -> Unit) {
        DisposableEffect(quitApp) {
            quit = quitApp
            val reopen = AppReopenedListener { EventQueue.invokeLater { openWindow(null) } }
            val desktop = runCatching { Desktop.getDesktop().takeIf { DesktopHostOs.current == DesktopHostOs.MACOS } }.getOrNull()
            runCatching { desktop?.addAppEventListener(reopen) }
            onDispose {
                runCatching { desktop?.removeAppEventListener(reopen) }
                DesktopMenuBarTray.hide()
                quit = null
            }
        }
        LaunchedEffect(Unit) {
            snapshotFlow { windowOpen.value }.collect { open ->
                // The window shows the app; without it the tray icon is the way back.
                if (open) DesktopMenuBarTray.hide()
                else if (!DesktopMenuBarTray.show(actions)) {
                    log.w { "couldn't add the tray icon: showing the window" }
                    windowOpen.value = true
                    return@collect
                }
                MacosDockIcon.setVisible(open)
            }
        }
        LaunchedEffect(Unit) {
            combine(snapshotFlow { windowOpen.value }, DesktopPendingWork.changes()) { open, work -> open to work }
                .collectLatest { (open, work) ->
                    DesktopMenuBarTray.update(TrayMenuModel.build(work, System.currentTimeMillis(), DesktopPendingWork::time))
                    while (true) {
                        val current = if (open) work else DesktopPendingWork.read()
                        if (autoQuit.update(hidden = !open, resident = resident, work = current, nowMs = System.currentTimeMillis())) {
                            log.i { "nothing left to do in the menu bar: quitting" }
                            quit?.invoke()
                            return@collectLatest
                        }
                        delay(5_000L)
                    }
                }
        }
    }
}
