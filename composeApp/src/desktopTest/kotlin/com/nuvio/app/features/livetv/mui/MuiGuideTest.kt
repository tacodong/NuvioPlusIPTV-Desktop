package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import com.nuvio.app.UiThreadRule
import com.nuvio.app.oneThreadScene
import com.nuvio.app.pointerInput
import com.nuvio.app.draw
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.nuvio.app.core.ui.NuvioTheme
import com.nuvio.app.features.livetv.model.EpgProgram
import com.nuvio.app.features.livetv.model.LiveChannel
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class MuiGuideTest {
    @get:org.junit.Rule val uiThread = UiThreadRule()

    @Test
    fun guideOnlyLooksUpVisibleRowsAndHoverDoesNotRecomposeTheGrid() {
        val start = 1_800_000_000_000L
        val channels = List(3_000) { i ->
            LiveChannel("test-$i", "sample", "Sample", "Channel $i", null, null, null,
                "sample:all", "All", i + 1, "https://fixture.invalid/video/$i")
        }
        val reads = mutableListOf<String>()
        val sample = listOf(EpgProgram(start, start + 3_600_000, "Sample programme", "A local fixture"))
        val listings = object : Map<String, List<EpgProgram>> by emptyMap() {
            override fun get(key: String): List<EpgProgram> {
                reads += key
                return sample
            }
        }
        val scene = oneThreadScene(1000, 650, Density(1f))
        try {
            var frame = System.nanoTime()
            fun settle() { repeat(10) { frame += 32_000_000L; scene.draw(frame).close(); Thread.sleep(5) } }
            scene.setContent {
                NuvioTheme {
                    MuiLiveTvScreen(guide = true, switchTab = {}) {
                        MuiGuide(channels, listings, emptySet(), start, start + 12 * 3_600_000,
                            start + 600_000, remember { ScrollState(0) }, rememberLazyListState(), emptyList(), null,
                            emptyMap(), {}, {}, { _, _ -> }, {}, { _, _ -> }, Modifier.weight(1f).testTag("fixture-grid"),
                            loadDetails = { _, _ -> null })
                    }
                }
            }
            settle()
            assertTrue(reads.distinct().size in 2..24, "Only the first viewport is composed")
            val cell = assertNotNull(scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                .firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == "modern-guide-cell:test-1:$start" })
            reads.clear()
            scene.pointerInput(PointerEventType.Move, cell.boundsInRoot.center)
            settle()
            // GuideInfoPanel may resolve the selected row again; the lazy rows do not read again.
            assertTrue(reads.all { it == "test-1" }, "Hover only updates the info panel: $reads")
        } finally {
            scene.close()
        }
    }
}
