// Ported from Nuvio + IPTV for Android TV: livetv/sports/SportsLookPrefs.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.sports

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The match card design picked in Sports settings, read straight away by drawing code (MuiTheme copies it here). */
internal object SportsLookPrefs {
    /** "gradient", "split", "ghost" or "studio". */
    var cardDesign: String by mutableStateOf("gradient")
}
