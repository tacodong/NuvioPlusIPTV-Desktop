package com.nuvio.app.core.storage

import java.util.prefs.AbstractPreferences
import java.util.prefs.Preferences
import java.util.prefs.PreferencesFactory

/**
 * Keeps Java preferences in memory while tests run. The app's saved sign-in lives there, and macOS and Windows
 * find it without the home folder, so the test task's own profile folder does not cover it.
 */
class TestPreferences : PreferencesFactory {
    override fun userRoot(): Preferences = user
    override fun systemRoot(): Preferences = system

    private class Node(parent: Node?, name: String) : AbstractPreferences(parent, name) {
        private val values = mutableMapOf<String, String>()
        private val children = mutableMapOf<String, Node>()
        override fun putSpi(key: String, value: String) { values[key] = value }
        override fun getSpi(key: String): String? = values[key]
        override fun removeSpi(key: String) { values.remove(key) }
        override fun removeNodeSpi() { (parent() as? Node)?.children?.remove(name()) }
        override fun keysSpi(): Array<String> = values.keys.toTypedArray()
        override fun childrenNamesSpi(): Array<String> = children.keys.toTypedArray()
        override fun childSpi(name: String): AbstractPreferences = children.getOrPut(name) { Node(this, name) }
        override fun syncSpi() = Unit
        override fun flushSpi() = Unit
    }

    private companion object {
        val user = Node(null, "")
        val system = Node(null, "")
    }
}
