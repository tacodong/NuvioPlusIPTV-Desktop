package com.nuvio.app.core.build

/**
 * A test app is packaged with `-Pnuvio.desktop.testCopy=true` so it can be tried beside the installed
 * app. Everything the two would share on one computer is named through here: data and cache folders,
 * the Keychain item and the recordings folder. The test app also leaves alone what has only one owner:
 * the old sign-in in Java preferences, the login item, `nuvio://` links and updates.
 */
internal object DesktopAppCopy {
    const val PROPERTY = "nuvio.desktop.testCopy"
    val isTest: Boolean get() = System.getProperty(PROPERTY) == "true"

    fun name(installed: String): String = if (isTest) "$installed Test" else installed
}
