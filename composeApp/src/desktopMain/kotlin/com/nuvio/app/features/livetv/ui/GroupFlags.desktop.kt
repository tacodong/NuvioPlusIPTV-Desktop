package com.nuvio.app.features.livetv.ui

/** Off here: the Modern Interface draws its own flags (MuiFlags), with its own switch. */
internal actual object GroupFlags {
    actual val available: Boolean = false
    actual fun of(title: String): String? = null
}
