package com.nuvio.app.features.livetv.record

import com.nuvio.app.features.menubar.TrayMenuModel
import com.nuvio.app.core.deeplink.isDesktopAppUrl
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.features.menubar.DesktopMenuBarMode
import com.nuvio.app.features.menubar.DesktopMenuBarTray
import com.nuvio.app.features.player.desktop.DesktopHostOs
import java.awt.EventQueue
import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.Window

internal object DesktopRecordingNotifications {
    val supported: Boolean get() = !GraphicsEnvironment.isHeadless()
    private var closed = false
    // A distinct icon per active popup keeps a click from opening a different game's URL.
    private data class Notice(val icon: TrayIcon?, val toast: Long?)
    private val notices = mutableMapOf<String, Notice>()

    fun show(id: String, title: String, text: String, openUrl: String?, important: Boolean) {
        if (!supported) return
        EventQueue.invokeLater {
            if (closed) return@invokeLater
            clear(id)
            val window = mainWindow()
            val toast = if (window != null && window.extendedState and Frame.ICONIFIED == 0) {
                NuvioToastController.show("$title · $text", durationMillis = 4_000L)
                NuvioToastController.currentToast.value?.id
            } else null
            // In menu-bar mode the persistent icon carries the notice, so there's never a second icon.
            val shared = runCatching { DesktopMenuBarTray.notify(title, text, important, openUrl) }.getOrDefault(false)
            val tray = if (shared) null else runCatching {
                if (!SystemTray.isSupported()) return@runCatching null
                val icon = TrayIcon(DesktopMenuBarTray.iconImage(recording = false), "Nuvio+IPTV").apply {
                    isImageAutoSize = DesktopHostOs.current != DesktopHostOs.MACOS
                    addActionListener {
                        DesktopMenuBarMode.openWindow(openUrl?.takeIf(::isDesktopAppUrl))
                        clear(id)
                    }
                }
                SystemTray.getSystemTray().add(icon)
                icon.displayMessage(title, text, if (important) TrayIcon.MessageType.INFO else TrayIcon.MessageType.NONE)
                icon
            }.getOrNull()
            // AWT tray balloons are not supported on every Mac/desktop environment.
            if (!shared && tray == null && DesktopHostOs.current == DesktopHostOs.MACOS) macNotification(title, text)
            val notice = Notice(tray, toast)
            notices[id] = notice
            javax.swing.Timer(15_000) { if (notices[id] === notice) clear(id) }.apply { isRepeats = false; start() }
        }
    }

    fun cancel(id: String) { if (supported) EventQueue.invokeLater { clear(id) } }

    /** The menu-bar icon is going up: drop the notices' own icons so there's only ever one. Event thread only. */
    fun releaseTrayIcons() {
        notices.replaceAll { _, notice ->
            notice.icon?.let { runCatching { SystemTray.getSystemTray().remove(it) } }
            notice.copy(icon = null)
        }
    }

    fun close() {
        if (!supported) return
        val dispose = Runnable {
            closed = true
            notices.keys.toList().forEach(::clear)
        }
        if (EventQueue.isDispatchThread()) dispose.run() else EventQueue.invokeAndWait(dispose)
    }

    private fun clear(id: String) {
        val item = notices.remove(id) ?: return
        item.icon?.let { runCatching { SystemTray.getSystemTray().remove(it) } }
        item.toast?.let(NuvioToastController::dismiss)
    }

    private fun mainWindow(): Frame? = Window.getWindows().filterIsInstance<Frame>().firstOrNull { it.isVisible && it.title == TrayMenuModel.APP_NAME }

    private fun macNotification(title: String, text: String) {
        // Arguments are data, not interpolated AppleScript. macOS owns delivery and dismissal.
        runCatching {
            ProcessBuilder("/usr/bin/osascript", "-e", "on run argv", "-e",
                "display notification (item 2 of argv) with title (item 1 of argv)", "-e", "end run", "--", title, text)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        }
    }
}
