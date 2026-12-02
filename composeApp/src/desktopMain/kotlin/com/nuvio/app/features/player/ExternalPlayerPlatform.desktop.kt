package com.nuvio.app.features.player

import java.awt.Desktop
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

private data class DesktopExternalPlayerIntent(
    val request: ExternalPlayerPlaybackRequest,
    val playerId: String?,
)

internal actual object ExternalPlayerPlatform {
    private const val systemPlayerId = "system"
    private val isMac = System.getProperty("os.name").orEmpty().lowercase().contains("mac")

    /** Video players on a Mac that can play a stream link. Detected by their app bundle. */
    private enum class MacPlayer(val id: String, val label: String, val bundleName: String, val bundleId: String) {
        Iina("iina", "IINA", "IINA.app", "com.colliderli.iina"),
        Vlc("vlc", "VLC", "VLC.app", "org.videolan.vlc"),
        Mpv("mpv", "mpv", "mpv.app", "io.mpv"),
        Infuse("infuse", "Infuse", "Infuse 8.app", "com.firecore.infuse"),
    }

    actual fun defaultPlayerId(): String? =
        if (isMac) installedMacPlayers().firstOrNull()?.first?.id else systemPlayerId

    actual fun availablePlayers(): List<ExternalPlayerApp> =
        if (isMac) {
            installedMacPlayers().map { (player, _) -> ExternalPlayerApp(player.id, player.label) }
        } else {
            listOf(ExternalPlayerApp(systemPlayerId, "System default"))
        }

    actual fun open(
        request: ExternalPlayerPlaybackRequest,
        playerId: String?,
    ): ExternalPlayerOpenResult {
        if (!isMac) {
            return if (openUri(request.sourceUrl)) ExternalPlayerOpenResult.Opened else ExternalPlayerOpenResult.Failed
        }
        val installed = installedMacPlayers()
        if (installed.isEmpty()) return ExternalPlayerOpenResult.NoPlayerAvailable
        // A saved choice that's been uninstalled falls back to the first player that's there.
        val (player, app) = installed.firstOrNull { it.first.id == playerId } ?: installed.first()
        val command = macCommand(player, app, request) ?: return ExternalPlayerOpenResult.Failed
        return if (runCatching { ProcessBuilder(command).redirectErrorStream(true).start() }.isSuccess) {
            ExternalPlayerOpenResult.Opened
        } else {
            ExternalPlayerOpenResult.Failed
        }
    }

    actual fun buildIntent(
        request: ExternalPlayerPlaybackRequest,
        playerId: String?,
    ): ExternalPlayerIntentResult =
        ExternalPlayerIntentResult.Success(DesktopExternalPlayerIntent(request, playerId))

    internal fun launch(intent: Any): Boolean {
        val desktopIntent = intent as? DesktopExternalPlayerIntent ?: return false
        return open(desktopIntent.request, desktopIntent.playerId) == ExternalPlayerOpenResult.Opened
    }

    private fun installedMacPlayers(): List<Pair<MacPlayer, File>> =
        MacPlayer.entries.mapNotNull { player -> findApp(player)?.let { player to it } }

    private fun findApp(player: MacPlayer): File? {
        val home = System.getProperty("user.home").orEmpty()
        val names = if (player == MacPlayer.Infuse) listOf("Infuse 8.app", "Infuse 7.app", "Infuse.app") else listOf(player.bundleName)
        listOf("/Applications", "$home/Applications").forEach { dir ->
            names.forEach { name -> File(dir, name).takeIf { it.isDirectory }?.let { return it } }
        }
        // Apps kept somewhere else: ask Spotlight by bundle id.
        return runCatching {
            val process = ProcessBuilder("mdfind", "kMDItemCFBundleIdentifier == '${player.bundleId}'")
                .redirectErrorStream(true).start()
            val found = process.inputStream.bufferedReader().readLines()
            process.waitFor()
            found.map(::File).firstOrNull { it.isDirectory && it.name.endsWith(".app") }
        }.getOrNull()
    }

    private fun macCommand(player: MacPlayer, app: File, request: ExternalPlayerPlaybackRequest): List<String>? {
        val url = request.sourceUrl
        val title = request.buildPlayerTitle(includeEpisodeTitle = true).trim()
        val startSeconds = request.resumePositionMs.takeIf { it > 0 }?.let { it / 1000 }
        val subtitles = request.subtitles.orEmpty().map { it.url }.filter { it.isNotBlank() }
        val headers = request.sourceHeaders.filter { (k, v) -> k.isNotBlank() && v.isNotBlank() }
        return when (player) {
            MacPlayer.Iina, MacPlayer.Mpv -> {
                // IINA takes mpv's own options with an --mpv- prefix through its command-line tool.
                val prefix = if (player == MacPlayer.Iina) "--mpv-" else "--"
                val binary = if (player == MacPlayer.Iina) File(app, "Contents/MacOS/iina-cli") else File(app, "Contents/MacOS/mpv")
                val options = buildList {
                    headers.forEach { (k, v) -> add("${prefix}http-header-fields-append=$k: $v") }
                    startSeconds?.let { add("${prefix}start=$it") }
                    if (title.isNotEmpty()) add("${prefix}force-media-title=$title")
                    subtitles.forEach { add("${prefix}sub-files-append=$it") }
                }
                if (binary.canExecute()) listOf(binary.path, url) + options
                else listOf("open", "-a", app.path, url) // older IINA without its CLI: play without extras
            }
            MacPlayer.Vlc -> {
                val binary = File(app, "Contents/MacOS/VLC")
                val options = buildList {
                    headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.let { add("--http-user-agent=${it.value}") }
                    headers.entries.firstOrNull { it.key.equals("Referer", true) }?.let { add("--http-referrer=${it.value}") }
                    startSeconds?.let { add("--start-time=$it") }
                    if (title.isNotEmpty()) add("--meta-title=$title")
                    subtitles.firstOrNull()?.let { add("--sub-file=$it") }
                }
                if (binary.canExecute()) listOf(binary.path, url) + options else listOf("open", "-a", app.path, url)
            }
            MacPlayer.Infuse -> {
                val encoded = URLEncoder.encode(url, StandardCharsets.UTF_8)
                listOf("open", "infuse://x-callback-url/play?url=$encoded")
            }
        }
    }

    private fun openUri(rawUri: String): Boolean {
        val uri = runCatching { URI(rawUri) }.getOrNull() ?: return false
        val desktop = runCatching { Desktop.getDesktop() }.getOrNull()

        if (desktop != null && Desktop.isDesktopSupported()) {
            val opened = runCatching {
                if (uri.scheme.equals("file", ignoreCase = true)) {
                    desktop.open(File(uri))
                } else {
                    desktop.browse(uri)
                }
            }.isSuccess
            if (opened) return true
        }

        return openWithPlatformCommand(rawUri)
    }

    private fun openWithPlatformCommand(rawUri: String): Boolean {
        val osName = System.getProperty("os.name").orEmpty().lowercase()
        val command = when {
            osName.contains("win") -> listOf("rundll32", "url.dll,FileProtocolHandler", rawUri)
            else -> listOf("xdg-open", rawUri)
        }
        return runCatching { ProcessBuilder(command).start() }.isSuccess
    }
}
