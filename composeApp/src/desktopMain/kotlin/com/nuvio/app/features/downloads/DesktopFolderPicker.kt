/*
 * Copyright (C) 2026 ghbarker
 * Originally developed for Nuvio + IPTV
 * https://github.com/ghbarker/NuvioPlusIPTV-Desktop
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.nuvio.app.features.downloads

import kotlinx.coroutines.suspendCancellableCoroutine
import java.awt.Frame
import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import kotlin.coroutines.resume

internal fun writableDesktopDownloadFolder(folder: DownloadFolder): Path? =
    runCatching {
        val uri = URI(folder.treeUri)
        if (!uri.scheme.equals("file", true) || uri.rawQuery != null || uri.rawFragment != null) return null
        Paths.get(uri).toRealPath().takeIf { Files.isDirectory(it) && Files.isWritable(it) }
    }.getOrNull()

internal suspend fun pickDesktopDownloadFolder(current: DownloadFolder?, failureText: String): Result<File?> =
    suspendCancellableCoroutine { continuation ->
        SwingUtilities.invokeLater {
            if (!continuation.isActive) return@invokeLater
            val result = runCatching {
                JFileChooser(current?.let { writableDesktopDownloadFolder(it)?.toFile() }).apply {
                    fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                    isAcceptAllFileFilterUsed = false
                }.let { picker ->
                    val parent = Frame.getFrames().firstOrNull { it.isActive }
                    when (picker.showOpenDialog(parent)) {
                        JFileChooser.APPROVE_OPTION -> picker.selectedFile
                        JFileChooser.CANCEL_OPTION -> null
                        else -> error(failureText)
                    }
                }
            }
            if (continuation.isActive) continuation.resume(result)
        }
    }
