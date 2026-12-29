package com.nuvio.app.features.player.desktop

import com.nuvio.app.features.plugins.runtime.PluginRuntime
import com.sun.jna.NativeLibrary
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopLibMpvTest {
    @Test
    fun `plugins still run after the video library has loaded`() = runBlocking {
        assumeTrue("Linux only", DesktopHostOs.current == DesktopHostOs.LINUX)
        assumeTrue("libmpv is unavailable", DesktopLibMpv.library != null)
        com.nuvio.app.tv.LibMpv.instance

        // Checked first: a shared js_malloc takes the whole test process down in the next step.
        assertTrue(
            runCatching { NativeLibrary.getProcess().getFunction("js_malloc") }.isFailure,
            "libmpv's js_malloc is visible to the plugin engine",
        )

        PluginRuntime.setSearchPaused(false)
        val streams = PluginRuntime.executePlugin(
            code = """
                module.exports.getStreams = async function() {
                    return [{ title: "Test", url: "https://example.test/movie.mp4" }];
                };
            """.trimIndent(),
            tmdbId = "1",
            mediaType = "movie",
            season = null,
            episode = null,
            scraperId = "after-libmpv",
        )
        assertEquals("https://example.test/movie.mp4", streams.single().url)
    }
}
