package com.nuvio.app

import com.nuvio.app.features.player.desktop.DesktopHostOs
import java.awt.Desktop
import java.awt.KeyEventDispatcher
import java.awt.KeyboardFocusManager
import java.awt.Window
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import javax.swing.SwingUtilities

internal fun desktopNavigationShortcut(keyCode: Int, modifiers: Int, isMac: Boolean): AppScreenTab? {
    val shortcutModifier = if (isMac) InputEvent.META_DOWN_MASK else InputEvent.CTRL_DOWN_MASK
    if (modifiers != shortcutModifier) return null
    return when (keyCode) {
        KeyEvent.VK_COMMA -> AppScreenTab.Settings
        KeyEvent.VK_F -> AppScreenTab.Search
        else -> null
    }
}

internal fun installDesktopAppNavigationShortcuts(window: Window, shortcuts: DesktopAppShortcuts): () -> Unit {
    val isMac = DesktopHostOs.current == DesktopHostOs.MACOS
    val focusManager = KeyboardFocusManager.getCurrentKeyboardFocusManager()
    fun open(tab: AppScreenTab) {
        // Let the current key event finish before it loses its focused node.
        SwingUtilities.invokeLater { if (shortcuts.canOpen()) shortcuts.open(tab) }
    }
    val dispatcher = KeyEventDispatcher { event ->
        if (event.id != KeyEvent.KEY_PRESSED || focusManager.focusedWindow !== window) {
            return@KeyEventDispatcher false
        }
        val tab = desktopNavigationShortcut(event.keyCode, event.modifiersEx, isMac)
            ?: return@KeyEventDispatcher false
        if (!shortcuts.canOpen()) return@KeyEventDispatcher false
        open(tab)
        true
    }
    focusManager.addKeyEventDispatcher(dispatcher)

    val desktop = if (isMac && Desktop.isDesktopSupported()) {
        runCatching { Desktop.getDesktop().takeIf { it.isSupported(Desktop.Action.APP_PREFERENCES) } }
            .getOrNull()
    } else null
    val preferencesInstalled = desktop != null && runCatching {
        desktop.setPreferencesHandler { open(AppScreenTab.Settings) }
    }.isSuccess

    return {
        focusManager.removeKeyEventDispatcher(dispatcher)
        if (preferencesInstalled) runCatching { desktop?.setPreferencesHandler(null) }
        Unit
    }
}
