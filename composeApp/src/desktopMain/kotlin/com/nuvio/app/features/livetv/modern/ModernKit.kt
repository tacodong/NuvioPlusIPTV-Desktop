// Ported from Nuvio + IPTV for Android TV: livetv/modern/ModernKit.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.modern

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nuvio.app.core.storage.DesktopStorage

/** The Modern Interface's extra settings. Kept on this computer only: a TV's size choice makes no sense at a desk. */
internal object ModernPrefs {
    private val store get() = DesktopStorage.store("livetv_desktop")
    private fun saved(key: String): String? = runCatching { store.getString(key) }.getOrNull()
    private fun keep(key: String, value: String) { runCatching { store.putString(key, value) } }

    /** "smooth" (focus scale and fades), "light" (fades only) or "off". */
    var motion by mutableStateOf("smooth")

    private var fullBarState by mutableStateOf(saved("modern_full_bar") ?: "fade")
    /** The full screen info bar style: "fade" or "panel". */
    var fullBar: String
        get() = fullBarState
        set(value) { fullBarState = value; keep("modern_full_bar", value) }

    private var flagsState by mutableStateOf(saved("modern_flags") != "off")
    /** Country flags beside category names. */
    var flags: Boolean
        get() = flagsState
        set(value) { flagsState = value; keep("modern_flags", if (value) "on" else "off") }

    private var sizeState by mutableStateOf(saved("modern_size") ?: "default")
    /** Interface size (accessibility): "compact", "default", "large" or "xlarge". */
    var size: String
        get() = sizeState
        set(value) { sizeState = value; keep("modern_size", value) }

    /** How much the redesigned Live TV and Sports are enlarged (1 = the design's own size). */
    val sizeFactor: Float get() = when (size) { "compact" -> 0.9f; "large" -> 1.14f; "xlarge" -> 1.3f; else -> 1f }

    val animationsOn: Boolean get() = motion != "off"
    val scaleOn: Boolean get() = motion == "smooth"
}

/** The value after [current] in [all], wrapping round (for the settings rows that cycle on a click). */
internal fun modernNext(current: String, all: List<String>): String {
    val i = all.indexOf(current)
    return all[(i + 1).mod(all.size)]
}
