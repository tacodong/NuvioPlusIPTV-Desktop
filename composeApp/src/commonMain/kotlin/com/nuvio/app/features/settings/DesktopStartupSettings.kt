package com.nuvio.app.features.settings

/**
 * Desktop-only Startup rows. The desktop app registers [openAtLogin] at startup (menu-bar mode);
 * it stays null on Android and iOS, so nothing shows there.
 */
internal object DesktopStartupSettings {
    interface Toggle {
        val isAvailable: Boolean
        fun isEnabled(): Boolean
        /** Returns whether the change took effect. */
        fun setEnabled(enabled: Boolean): Boolean
    }

    /** "Open at login (in the menu bar)". */
    var openAtLogin: Toggle? = null
}
