package com.nuvio.app.features.player.desktop

import com.nuvio.app.features.autosync.AutoSyncMpvCoordinator
import com.nuvio.app.features.autosync.DesktopAutoSyncMpvPlatform
import com.nuvio.app.features.player.PlayerEngineController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertSame

class NativePlayerControllerAccessTest {
    /** Without a VPN every player has subtitle sync on top, and the Live TV control bar never showed. */
    @Test
    fun `finds the desktop player under subtitle sync`() {
        val native = NativePlayerController(host = NativePlayerHost(), nativeDispose = {})
        val coordinator = AutoSyncMpvCoordinator(
            scope = CoroutineScope(Dispatchers.Unconfined),
            sourceUrl = "https://example.invalid/live.ts",
            sourceHeaders = emptyMap(),
            getSubtitleHeaders = { emptyMap() },
            getPreferredLanguage = { null },
            platform = DesktopAutoSyncMpvPlatform,
        )
        assertSame(native, native.nativePlayerController())
        assertSame(native, coordinator.wrap(native) { _, _ -> }.nativePlayerController())
        assertNull((null as PlayerEngineController?).nativePlayerController())
    }
}
