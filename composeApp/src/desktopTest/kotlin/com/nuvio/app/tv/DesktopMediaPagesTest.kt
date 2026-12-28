package com.nuvio.app.tv

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.nuvio.app.UiThreadRule
import com.nuvio.app.core.ui.NuvioTheme
import com.nuvio.app.draw
import com.nuvio.app.features.livetv.data.LiveTvPreferences
import com.nuvio.app.features.livetv.ui.MediaPages
import com.nuvio.app.features.settings.PlatformVpnProfilesRow
import com.nuvio.app.oneThreadScene
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Assume.assumeTrue
import org.junit.Rule
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertTrue

/** Opens the real pages against the live service and saves pictures. Runs only when NUVIO_MEDIA_RENDER_DIR is set. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopMediaPagesTest {
    @get:Rule val uiThread = UiThreadRule()
    private val folder = System.getenv("NUVIO_MEDIA_RENDER_DIR")?.takeIf(String::isNotBlank)

    private fun ImageComposeScene.texts(): List<String> = semanticsOwners
        .flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
        .flatMap { node: SemanticsNode -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }

    /** Draws in real time until [done], or for [seconds]. */
    private fun ImageComposeScene.run(seconds: Int, done: () -> Boolean = { false }): Boolean {
        val end = System.nanoTime() + seconds * 1_000_000_000L
        while (System.nanoTime() < end) {
            draw(System.nanoTime()).close()
            if (done()) return true
            Thread.sleep(16)
        }
        return false
    }

    private fun ImageComposeScene.save(name: String) {
        draw(System.nanoTime()).use { image ->
            Files.write(Files.createDirectories(Path.of(checkNotNull(folder))).resolve("$name.png"),
                checkNotNull(image.encodeToData(EncodedImageFormat.PNG)).bytes)
        }
        println("$name: ${texts().take(60)}")
    }

    private fun open(videos: Boolean): ImageComposeScene {
        DesktopMedia.install()
        LiveTvPreferences.updateSettings { it.copy(videosEnabled = true, musicEnabled = true) }
        DesktopMedia.show("render-test", LiveTvPreferences.activeProfile.value)
        return oneThreadScene(1280, 800, Density(1f)) {
            NuvioTheme(darkTheme = true) { MediaPages.content!!(videos, LiveTvPreferences.activeProfile.value, {}, null) }
        }
    }

    @Test fun nuTubeSearchesAndPlaysAVideo() {
        assumeTrue(folder != null)
        val scene = open(videos = true)
        try {
            scene.run(10)
            scene.save("nutube-home")
            val catalog = checkNotNull(MediaDesk.room.value).catalog
            catalog.term = "big buck bunny"
            catalog.submit()
            assertTrue(scene.run(25) { catalog.visibleCards.size > 3 }, "search found nothing: ${MediaDesk.status.value}")
            scene.run(4)
            scene.save("nutube-search")
            catalog.select(catalog.visibleCards.first { it.videoId != null })
            scene.run(25)
            scene.save("nutube-playing")
            assertTrue(catalog.playing != null, "the video did not open")
        } finally { scene.close(); MediaDesk.stop() }
    }

    @Test fun musicOpens() {
        assumeTrue(folder != null)
        val scene = open(videos = false)
        try {
            scene.run(15)
            scene.save("music-home")
            assertTrue(scene.texts().size > 5)
        } finally { scene.close(); MediaDesk.stop() }
    }

    @Test fun vpnSettingsOpen() {
        assumeTrue(folder != null)
        val scene = oneThreadScene(900, 700, Density(1f)) {
            NuvioTheme(darkTheme = true) { Column { PlatformVpnProfilesRow(isTablet = true) } }
        }
        try {
            scene.run(2)
            scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                .firstNotNullOf { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick) }.action!!()
            scene.run(3)
            scene.save("vpn-profiles")
            assertTrue(scene.texts().size > 3)
        } finally { scene.close() }
    }
}
