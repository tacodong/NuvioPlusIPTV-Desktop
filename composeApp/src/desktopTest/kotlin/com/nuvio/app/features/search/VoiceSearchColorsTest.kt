package com.nuvio.app.features.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.nuvio.app.core.ui.NuvioTheme
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertTrue

class VoiceSearchColorsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun micAndArrowShowOnTheDarkSearchPage() {
        compose.setContent {
            NuvioTheme {
                Box(Modifier.background(MaterialTheme.colorScheme.background).testTag("row")) {
                    VoiceSearchRow {
                        IconButton(onClick = {}) { Icon(Icons.Rounded.Mic, contentDescription = null) }
                        VoiceSearchLanguageChip(DEVICE_LANGUAGE, listOf(DEVICE_LANGUAGE), false, {}, {})
                    }
                }
            }
        }

        val pixels = compose.onNodeWithTag("row").captureToImage().toPixelMap()
        fun brightest(columns: IntRange) =
            columns.maxOf { x -> (0 until pixels.height).maxOf { y -> pixels[x, y].luminance() } }
        // The mic is the first 40 dp and the arrow the last 40 dp, drawn at one pixel per dp.
        assertTrue(brightest(0 until 40) > 0.2f, "The mic is too dark to see")
        assertTrue(brightest(pixels.width - 40 until pixels.width) > 0.2f, "The arrow is too dark to see")
    }
}
