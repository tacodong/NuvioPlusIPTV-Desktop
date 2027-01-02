package com.nuvio.app.features.livetv.record

import com.nuvio.app.core.build.DesktopAppCopy
import com.nuvio.app.features.player.desktop.DesktopHostOs
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.attribute.BasicFileAttributes
import java.util.UUID

internal class DesktopRecordingStorage(private val choices: () -> List<RecordingStorageChoice> = ::desktopRecordingChoices) {
    private fun root(choice: RecordingStorageChoice) = File(choice.root).absoluteFile

    fun captureRoot(selection: String): File {
        val all = choices()
        return prepare(root(all.firstOrNull { it.id == selection } ?: all.first { it.isDevice }))
    }

    fun target(id: String): File = prepare(root(choices().firstOrNull { it.id == id }
        ?: error("The selected recording drive is unavailable")))

    private fun prepare(root: File): File {
        Files.createDirectories(root.toPath())
        check(unlinkedEntry(root, true) && root.canWrite()) { "Recording storage is unavailable" }
        return root
    }

    fun owns(path: String, id: String): Boolean = runCatching {
        if (!validName(id)) return false
        val dir = File(path).absoluteFile
        choices().any { choice ->
            val root = root(choice)
            dir == File(root, id) && unlinkedEntry(root, true) && unlinkedEntry(dir, true) &&
                dir.toPath().toRealPath() == root.toPath().toRealPath().resolve(id)
        }
    }.getOrDefault(false)

    private fun rootOf(path: String): File? {
        if (path.isBlank()) return null
        val file = File(path).absoluteFile
        return choices().firstNotNullOfOrNull { choice ->
            val root = root(choice)
            root.takeIf { file == root || (file.parentFile == root && validName(file.name) &&
                (!Files.exists(file.toPath(), NOFOLLOW_LINKS) || owns(file.path, file.name))) }
        }
    }

    fun sameRoot(a: String, b: String): Boolean = rootOf(a)?.let { it == rootOf(b) } == true
    fun free(path: String): Long = runCatching {
        val root = rootOf(path) ?: return 0L
        if (Files.exists(root.toPath(), NOFOLLOW_LINKS) && !unlinkedEntry(root, true)) 0L
        else freeAtNearestAncestor(root)
    }.getOrDefault(0L)

    fun directories(): List<String> = choices().flatMap { choice ->
        val root = root(choice)
        if (!unlinkedEntry(root, true)) emptyList() else root.listFiles().orEmpty()
            .filter { !it.name.startsWith('.') && owns(it.path, it.name) }
    }.sortedByDescending { File(it, "info.json").lastModified() }.map { it.absolutePath }

    fun delete(path: String) {
        val dir = File(path)
        check(owns(path, dir.name)) { "Recording directory is not owned by this device" }
        // NIO does not follow symlinks, including links nested inside a recording.
        Files.walk(dir.toPath()).use { entries -> entries.sorted(Comparator.reverseOrder()).forEach { Files.delete(it) } }
    }

    fun readText(path: String): String? = File(path).takeIf { unlinkedEntry(it, false) }
        ?.let { runCatching { it.readText() }.getOrNull() }

    @Synchronized
    fun writeText(path: String, text: String, expected: String? = null) {
        val target = writableFile(path)
        atomicRecordingText(target, text) {
            if (expected != null) check(readText(path) == expected) { RecordingRename.CHANGED }
        }
    }

    fun writableFile(path: String): File {
        val target = File(path).absoluteFile
        val directory = checkNotNull(target.parentFile)
        val root = checkNotNull(directory.parentFile)
        check(validName(target.name) && validName(directory.name) && choices().any { root(it) == root } && unlinkedEntry(root, true)) {
            "Recording storage is unavailable"
        }
        try { Files.createDirectory(directory.toPath()) } catch (_: java.nio.file.FileAlreadyExistsException) { }
        check(owns(directory.path, directory.name) &&
            (!Files.exists(target.toPath(), NOFOLLOW_LINKS) || unlinkedEntry(target, false))) { "Recording path is unavailable" }
        return target
    }

    fun dirSize(path: String): Long = runCatching {
        val root = File(path)
        if (!unlinkedEntry(root, true)) return 0L
        Files.walk(root.toPath()).use { entries -> entries.mapToLong { fileSize(it.toString()) }.sum() }
    }.getOrDefault(0L)

    fun fileSize(path: String): Long = File(path).takeIf { unlinkedEntry(it, false) }?.length() ?: 0L
}

internal fun atomicRecordingText(target: File, text: String, beforePublish: () -> Unit = {}) {
    val temp = Files.createTempFile(target.parentFile.toPath(), ".recording-", ".tmp")
    try {
        FileOutputStream(temp.toFile()).use { out -> out.write(text.toByteArray(Charsets.UTF_8)); out.fd.sync() }
        beforePublish()
        Files.move(temp, target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    } finally { Files.deleteIfExists(temp) }
}

private fun validName(name: String) = name.isNotBlank() && name != "." && name != ".." &&
    name.none { it == '/' || it == '\\' || it == ':' || it.code < 32 }

internal fun unlinkedEntry(file: File, directory: Boolean): Boolean = runCatching {
    val attrs = Files.readAttributes(file.toPath(), BasicFileAttributes::class.java, NOFOLLOW_LINKS)
    !attrs.isSymbolicLink && if (directory) attrs.isDirectory else attrs.isRegularFile
}.getOrDefault(false)

private fun freeAtNearestAncestor(target: File): Long = generateSequence(target) { it.parentFile }
    .firstOrNull(File::isDirectory)?.usableSpace ?: 0L

/**
 * The videos folder of this computer, which only macOS calls Movies. Earlier versions used that name
 * everywhere, so a computer that has recordings there goes on using it.
 */
internal fun defaultRecordingRoot(home: File, folder: String, os: DesktopHostOs): File {
    val movies = File(home, "Movies/$folder")
    return if (os == DesktopHostOs.MACOS || movies.isDirectory) movies else File(home, "Videos/$folder")
}

internal fun desktopRecordingChoices(): List<RecordingStorageChoice> {
    val home = File(System.getProperty("user.home"))
    val folder = DesktopAppCopy.name("Nuvio Recordings")
    val defaultRoot = defaultRecordingRoot(home, folder, DesktopHostOs.current)
    val extra = when (DesktopHostOs.current) {
        DesktopHostOs.MACOS -> File("/Volumes").listFiles().orEmpty()
            .filter { unlinkedEntry(it, true) && it.canWrite() && runCatching {
                Files.getFileStore(it.toPath()) != Files.getFileStore(it.parentFile.toPath())
            }.getOrDefault(false) }
            .map { it.name to File(it, folder) }
        else -> listOf("Home folder" to File(home, folder))
    }
    return listOf(RecordingStorageChoice("", "", defaultRoot.absolutePath, freeAtNearestAncestor(defaultRoot))) + extra.map { (label, root) ->
        val uuid = UUID.nameUUIDFromBytes(root.absolutePath.toByteArray(Charsets.UTF_8)).toString()
        RecordingStorageChoice(checkNotNull(RecordingStorageSelection.volumeId(uuid)), label, root.absolutePath, freeAtNearestAncestor(root))
    }
}
