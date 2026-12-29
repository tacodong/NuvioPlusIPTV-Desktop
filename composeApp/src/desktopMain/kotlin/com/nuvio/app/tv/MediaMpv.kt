package com.nuvio.app.tv

import com.nuvio.app.features.player.desktop.DesktopHostOs
import com.nuvio.app.features.player.desktop.NativePlayerBridge
import com.nuvio.app.features.player.desktop.libMpvLoadOptions
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer

/** The parts of libmpv that play a song or make a preview, from the same library as the main player. */
@Suppress("FunctionName")
internal interface LibMpv : Library {
    fun mpv_create(): Pointer?
    fun mpv_initialize(ctx: Pointer): Int
    fun mpv_terminate_destroy(ctx: Pointer)
    fun mpv_set_option_string(ctx: Pointer, name: String, data: String): Int
    fun mpv_set_property_string(ctx: Pointer, name: String, data: String): Int
    fun mpv_get_property_string(ctx: Pointer, name: String): Pointer?
    fun mpv_free(data: Pointer)
    fun mpv_command(ctx: Pointer, args: Array<String?>): Int
    fun mpv_wait_event(ctx: Pointer, timeout: Double): Pointer?

    companion object {
        const val EVENT_SHUTDOWN = 1
        const val EVENT_END_FILE = 7
        const val END_FILE_REASON_ERROR = 4

        val instance: LibMpv? by lazy {
            // Loading the player first makes its bundled codecs available to libmpv.
            runCatching(NativePlayerBridge::ensureLoaded)
            keepNumbersPlain()
            val folder = NativePlayerBridge.nativeLibraryDirectory
            val names = when (DesktopHostOs.current) {
                DesktopHostOs.WINDOWS -> listOf("libmpv-2.dll")
                DesktopHostOs.MACOS -> listOf("libmpv.2.dylib")
                else -> listOf("libmpv.so.2", "libmpv.so")
            }
            (names.mapNotNull { folder?.resolve(it)?.takeIf { file -> file.isFile }?.absolutePath } + names)
                .firstNotNullOfOrNull { path ->
                    runCatching {
                        Native.load(path, LibMpv::class.java, libMpvLoadOptions)
                    }.getOrNull()
                }
        }

        /** mpv refuses to start where the system writes decimals with a comma. The main player does the same. */
        private fun keepNumbersPlain() {
            val category = when (DesktopHostOs.current) {
                DesktopHostOs.MACOS -> 4
                DesktopHostOs.LINUX -> 1
                else -> return
            }
            runCatching {
                com.sun.jna.NativeLibrary.getProcess().getFunction("setlocale")
                    .invokePointer(arrayOf<Any>(category, "C"))
            }
        }
    }
}
