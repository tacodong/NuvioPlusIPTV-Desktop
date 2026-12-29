package com.nuvio.app.features.player.desktop

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer

@Suppress("FunctionName")
internal interface LibMpv : Library {
    fun mpv_create(): Pointer?
    fun mpv_initialize(ctx: Pointer): Int
    fun mpv_set_option_string(ctx: Pointer, name: String, data: String): Int
    fun mpv_command(ctx: Pointer, args: Array<String?>): Int
    fun mpv_wait_event(ctx: Pointer, timeout: Double): Pointer
    fun mpv_get_property_string(ctx: Pointer, name: String): Pointer?
    fun mpv_request_log_messages(ctx: Pointer, minLevel: String): Int
    fun mpv_free(data: Pointer)
    fun mpv_terminate_destroy(ctx: Pointer)
}

/**
 * Linux libmpv brings in MuJS, whose js_malloc has the same name as the one in the plugin engine
 * (QuickJS). JNA shares a library's names with the whole app by default, so plugins would call the
 * wrong one and crash. Loading libmpv privately keeps them apart.
 */
internal val libMpvLoadOptions: Map<String, Any> = buildMap {
    put(Library.OPTION_STRING_ENCODING, "UTF-8")
    if (DesktopHostOs.current == DesktopHostOs.LINUX) put(Library.OPTION_OPEN_FLAGS, LINUX_RTLD_LAZY)
}

private const val LINUX_RTLD_LAZY = 1

internal object DesktopLibMpv {
    val library: LibMpv? by lazy {
        candidates().firstNotNullOfOrNull { path ->
            runCatching {
                Native.load(path, LibMpv::class.java, libMpvLoadOptions)
            }.getOrNull()
        }
    }

    private fun candidates(): List<String> {
        val directory = if (DesktopHostOs.current == DesktopHostOs.LINUX) null else
            runCatching { NativePlayerBridge.ensureLoaded(); NativePlayerBridge.nativeLibraryDirectory }.getOrNull()
        return when (DesktopHostOs.current) {
            DesktopHostOs.WINDOWS -> listOfNotNull(directory?.resolve("libmpv-2.dll")?.absolutePath, "libmpv-2.dll")
            DesktopHostOs.MACOS -> listOfNotNull(directory?.resolve("libmpv.2.dylib")?.absolutePath, "libmpv.2.dylib")
            DesktopHostOs.LINUX -> listOf("libmpv.so.2", "libmpv.so")
            DesktopHostOs.UNKNOWN -> emptyList()
        }
    }
}
