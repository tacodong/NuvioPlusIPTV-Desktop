package com.nuvio.app.features.livetv.record

import com.nuvio.app.core.deeplink.handleAppUrl
import com.nuvio.app.core.deeplink.isDesktopAppUrl
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.features.player.desktop.DesktopHostOs
import java.awt.Color
import java.awt.EventQueue
import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.Window
import java.awt.image.BufferedImage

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
            val tray = runCatching {
                if (!SystemTray.isSupported()) return@runCatching null
                val icon = TrayIcon(window?.iconImages?.firstOrNull() ?: makeIcon(), "Nuvio+IPTV").apply {
                    isImageAutoSize = true
                    addActionListener {
                        mainWindow()?.let { frame ->
                            frame.extendedState = frame.extendedState and Frame.ICONIFIED.inv()
                            frame.toFront()
                        }
                        openUrl?.takeIf(::isDesktopAppUrl)?.let(::handleAppUrl)
                        clear(id)
                    }
                }
                SystemTray.getSystemTray().add(icon)
                icon.displayMessage(title, text, if (important) TrayIcon.MessageType.INFO else TrayIcon.MessageType.NONE)
                icon
            }.getOrNull()
            // AWT tray balloons are not supported on every Mac/desktop environment.
            if (tray == null && DesktopHostOs.current == DesktopHostOs.MACOS) macNotification(title, text)
            val notice = Notice(tray, toast)
            notices[id] = notice
            javax.swing.Timer(15_000) { if (notices[id] === notice) clear(id) }.apply { isRepeats = false; start() }
        }
    }

    fun cancel(id: String) { if (supported) EventQueue.invokeLater { clear(id) } }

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

    private fun mainWindow(): Frame? = Window.getWindows().filterIsInstance<Frame>().firstOrNull { it.isVisible && it.title == "Nuvio+IPTV" }

    private fun macNotification(title: String, text: String) {
        // Arguments are data, not interpolated AppleScript. macOS owns delivery and dismissal.
        runCatching {
            ProcessBuilder("/usr/bin/osascript", "-e", "on run argv", "-e",
                "display notification (item 2 of argv) with title (item 1 of argv)", "-e", "end run", "--", title, text)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        }
    }

    private fun makeIcon() = BufferedImage(24, 24, BufferedImage.TYPE_INT_ARGB).apply {
        val graphics = createGraphics()
        try {
            graphics.color = Color(0x165BCE)
            graphics.fillRoundRect(1, 1, 22, 22, 8, 8)
            graphics.color = Color.WHITE
            graphics.fillPolygon(intArrayOf(9, 9, 17), intArrayOf(6, 18, 12), 3)
        } finally { graphics.dispose() }
    }
}
