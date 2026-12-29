package com.nuvio.app.core.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import kotlin.test.Test

class PosterArtworkFallbackTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun blankAndFailedArtworkDisplayTitleInsidePoster() {
        compose.setContent {
            NuvioTheme {
                Column {
                    NuvioPosterCard(title = "Missing artwork", imageUrl = " ", showTitleBelow = false)
                    NuvioPosterCard(title = "Failed artwork", imageUrl = "file:///nuvio-desktop-test/nonexistent-poster.jpg", showTitleBelow = false)
                }
            }
        }

        compose.onNodeWithText("Missing artwork").assertIsDisplayed()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("Failed artwork").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Failed artwork").assertIsDisplayed()
    }
}
