// Ported from Nuvio + IPTV for Android TV: livetv/ui/GuidePresentation.kt and GuideColors.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.nuvio.app.core.ui.ThemeColorPalette

/** The choices for the guide / Sports background: the app icon colors, plus Onyx. */
internal object GuideBackdrops {
    val all: List<String> = listOf("auto", "onyx", "original", "arctic", "emerald", "rose", "copper", "graphite")

    /** Settings saved by earlier versions: Midnight Blue is now Arctic Blue, Dark Red is Rose Gold. */
    fun normalize(key: String): String = when {
        key.startsWith("auto:") -> key // already resolved to the theme's colors
        key == "oled" -> "auto"
        key == "midnight" -> "arctic"
        key == "red" -> "rose"
        key in all -> key
        else -> "auto"
    }

    /** Match theme for a theme with no backdrop of its own: its own two colours. */
    fun ofTheme(palette: ThemeColorPalette): String {
        fun part(c: Color) = lerp(c, Color.Black, 0.25f).toArgb().toLong() and 0xFFFFFFFFL
        return "auto:${part(palette.secondary)}:${part(palette.secondaryVariant)}"
    }
}

/** The corner glows' and cards' colour for a picked background; null for Match theme and Onyx, which stay neutral. */
internal fun modernBackdropTint(styleKey: String): Color? = when (val s = GuideBackdrops.normalize(styleKey)) {
    "auto", "onyx" -> null
    "original" -> Color(0xFF6A4FD0)
    "arctic" -> Color(0xFF2B5FB0)
    "emerald" -> Color(0xFF1FA58B)
    "rose" -> Color(0xFFB05A9A)
    "copper" -> Color(0xFFC8773A)
    "graphite" -> Color(0xFF59606E)
    else -> Color(s.split(':')[1].toLong().toInt())
}
