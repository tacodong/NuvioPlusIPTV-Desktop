package com.nuvio.app.features.livetv.data

import com.nuvio.app.core.storage.DesktopStorage
import kotlinx.coroutines.ensureActive
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.PosixFilePermissions
import com.nuvio.app.features.livetv.model.PlaylistSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

internal actual object LiveTvFiles {
    internal var directoryForTests: Path? = null
    private val sweptDirectories = ConcurrentHashMap.newKeySet<Path>()

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            // A provider that trickles data forever would otherwise hold up every other update.
            .callTimeout(10, TimeUnit.MINUTES)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .dns(ForkDns.provider)
            .addInterceptor(com.nuvio.app.features.vpn.ProviderVpnInterceptor(redirects = true))
            .build()
    }

    private fun dir(dir: String): File {
        require(dir.matches(Regex("[a-z]+")))
        val base = (directoryForTests ?: DesktopStorage.rootDir).resolve("livetv")
        val subfolder = base.resolve(dir)
        for (path in listOf(base, subfolder)) {
            if (!Files.exists(path, NOFOLLOW_LINKS)) {
                try {
                    if (Files.getFileStore(path.parent).supportsFileAttributeView("posix")) {
                        Files.createDirectory(path, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
                    } else Files.createDirectory(path)
                } catch (_: java.nio.file.FileAlreadyExistsException) { }
            }
            check(Files.isDirectory(path, NOFOLLOW_LINKS))
        }
        if (sweptDirectories.add(subfolder)) sweepStaleTemps(subfolder)
        return subfolder.toFile()
    }

    private fun sweepStaleTemps(dir: Path) {
        val cutoff = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(1)
        runCatching {
            Files.newDirectoryStream(dir) { entry ->
                val name = entry.fileName.toString()
                name.startsWith(".livetv-") && name.endsWith(".tmp")
            }.use { entries ->
                for (entry in entries) {
                    runCatching {
                        val attrs = Files.readAttributes(entry, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
                        if (attrs.isRegularFile && attrs.lastModifiedTime().toMillis() < cutoff) {
                            Files.deleteIfExists(entry)
                        }
                    }
                }
            }
        }
    }

    private fun file(dir: String, name: String): File {
        require(name.isNotBlank() && name != "." && name != ".." && name.none { it == '/' || it == '\\' })
        val target = File(dir(dir), name)
        check(!Files.isSymbolicLink(target.toPath()))
        return target
    }

    private fun publish(tmp: File, target: File) {
        Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    private fun temporary(target: File): File {
        val parent = target.parentFile.toPath()
        val path = if (Files.getFileStore(parent).supportsFileAttributeView("posix")) {
            Files.createTempFile(parent, ".livetv-", ".tmp", PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        } else Files.createTempFile(parent, ".livetv-", ".tmp")
        return path.toFile()
    }

    private fun deleteTemporary(tmp: File) {
        runCatching { Files.deleteIfExists(tmp.toPath()) }
    }

    actual fun exists(dir: String, name: String): Boolean = file(dir, name).isFile

    actual fun lastModified(dir: String, name: String): Long = file(dir, name).takeIf { it.isFile }?.lastModified() ?: 0L

    actual fun size(dir: String, name: String): Long = file(dir, name).takeIf { it.isFile }?.length() ?: 0L

    actual fun contentStamp(dir: String, name: String): String {
        val target = file(dir, name)
        return if (target.isFile) decodedDigest(target).toHexString() else "missing"
    }

    actual fun delete(dir: String, name: String) {
        file(dir, name).delete()
    }

    actual fun replace(dir: String, from: String, to: String): Boolean = runCatching {
        publish(file(dir, from), file(dir, to))
    }.isSuccess

    actual fun readSmallAtomic(dir: String, name: String, maxBytes: Int): String? = runCatching {
        file(dir, name).inputStream().use { input ->
            input.readNBytes(maxBytes + 1).takeIf { it.size <= maxBytes }?.decodeToString()
        }
    }.getOrNull()

    actual fun writeSmallAtomic(dir: String, name: String, text: String, canCommit: () -> Boolean): Boolean = runCatching {
        val target = file(dir, name)
        val tmp = temporary(target)
        try {
            tmp.writeText(text)
            if (!canCommit()) return false
            publish(tmp, target)
            true
        } finally {
            deleteTemporary(tmp)
        }
    }.getOrDefault(false)

    actual fun list(dir: String): List<String> = dir(dir).listFiles()?.filter { it.isFile && !it.name.startsWith(".livetv-") }?.map { it.name }.orEmpty()

    fun storeGuideFile(input: InputStream, dir: String, name: String, maxBytes: Long): Boolean = runCatching {
        val target = file(dir, name)
        val tmp = temporary(target)
        try {
            unzipIfNeeded(BufferedInputStream(input, 64 * 1024)).use { decoded ->
                val head = decoded.readNBytes(8 * 1024)
                if (!head.decodeToString().contains("<tv", ignoreCase = true)) return false
                var bytes = head.size.toLong()
                require(bytes <= maxBytes)
                GZIPOutputStream(tmp.outputStream().buffered(64 * 1024)).use { out ->
                    out.write(head)
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val size = decoded.read(buffer)
                        if (size < 0) break
                        bytes += size
                        require(bytes <= maxBytes) { "Guide file is too large" }
                        out.write(buffer, 0, size)
                    }
                }
            }
            publish(tmp, target)
            true
        } finally {
            deleteTemporary(tmp)
        }
    }.getOrDefault(false)

    actual suspend fun download(
        url: String,
        dir: String,
        name: String,
        userAgent: String,
        checkPlaylist: Boolean,
        onProgress: ((bytes: Long) -> Unit)?,
    ): Boolean = withContext(Dispatchers.IO) {
        val target = file(dir, name)
        val tmp = temporary(target)
        try {
            val request = Request.Builder()
                .url(PlaylistSource.tidyLink(url))
                .header("User-Agent", userAgent.ifBlank { XtreamClient.DEFAULT_UA })
                .header("Accept", "*/*")
                .header("Accept-Encoding", "gzip")
                .get()
                .build()
            http.newCall(request).execute().use { response ->
                if (checkPlaylist && (response.code == 403 || response.code == 406)) {
                    throw NotAPlaylistException("an error (${XtreamClient.httpError(response.code)})")
                }
                if (!response.isSuccessful) throw HttpStatusException(response.code, XtreamClient.httpError(response.code))
                val body = response.body ?: error("Empty response")
                val raw: InputStream = body.byteStream()
                // Whatever came down (gzip from the server, a .gz file, or plain text) is stored
                // compressed, so reading it back is always the same.
                val input = BufferedInputStream(raw, 64 * 1024)
                // Peeking needs a stream that can go back (a zipped one is wrapped for it).
                val plain = unzipIfNeeded(input).let { if (checkPlaylist && !it.markSupported()) BufferedInputStream(it, 64 * 1024) else it }
                if (checkPlaylist) notAPlaylist(plain)?.let { throw NotAPlaylistException(it) }
                var total = 0L
                GZIPOutputStream(tmp.outputStream().buffered(64 * 1024), 64 * 1024).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val n = plain.read(buf)
                        if (n < 0) break
                        if (n == 0) continue
                        out.write(buf, 0, n)
                        total += n
                        onProgress?.invoke(total)
                    }
                }
                if (total == 0L) error("Empty response")
            }
            val changed = !target.isFile || !sameDecoded(target, tmp)
            publish(tmp, target)
            // Touch it so "last updated" is now even when the content didn't change.
            target.setLastModified(System.currentTimeMillis())
            changed
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException || e is NotAPlaylistException || e is HttpStatusException) throw e
            throw IllegalStateException(describe(e), e)
        } finally {
            deleteTemporary(tmp)
        }
    }

    /**
     * Looks at the start of a (plain, unzipped) download, leaving it unread, and says what it is
     * when it's clearly not an M3U: a video or other binary file, or a web page. Anything else,
     * including lists without the usual header, is let through as before.
     */
    private fun notAPlaylist(plain: InputStream): String? {
        val input = if (plain.markSupported()) plain else return null
        val peekSize = 16 * 1024
        input.mark(peekSize + 1)
        val raw = ByteArray(peekSize)
        var n = 0
        while (n < peekSize) {
            val r = input.read(raw, n, peekSize - n)
            if (r < 0) break
            n += r
        }
        input.reset()
        if (n == 0) return null // empty: reported as an empty response as before
        val text = String(raw, 0, n, Charsets.UTF_8)
        if (text.contains("#EXTM3U", ignoreCase = true) || text.contains("#EXTINF", ignoreCase = true)) return null
        val binary = (0 until minOf(n, 1024)).any { val c = raw[it].toInt() and 0xff; c == 0 || c < 0x09 }
        if (binary) return "a video or other file"
        if (text.trimStart('\uFEFF', ' ', '\t', '\r', '\n').startsWith("<")) return "a web page"
        return null
    }

    private fun describe(e: Exception): String = when (e) {
        // Names the address that wasn't found (as the TV app does): it can differ from the one typed
        // in, when the provider sends the app on to another server.
        is UnknownHostException -> "Couldn't find the provider's server${missingHost(e)}. Check the address, your internet, or try again later."
        is SocketTimeoutException -> "The provider took too long to answer (timeout). It may be busy; try again later."
        is java.net.ConnectException -> "Couldn't connect to the provider's server."
        is javax.net.ssl.SSLException -> "Secure connection to the provider failed."
        is IllegalArgumentException -> "That isn't a valid web address."
        else -> e.message ?: e.javaClass.simpleName
    }

    /** " (cdn.example.com)" from Android's "Unable to resolve host "cdn.example.com": …", or "" when it names none. */
    private fun missingHost(e: Exception): String {
        val message = e.message.orEmpty()
        val host = if ('"' in message) message.substringAfter('"').substringBefore('"') else message.trim()
        return if (host.isNotEmpty() && host.length <= 100 && host.none { it.isWhitespace() }) " ($host)" else ""
    }

    /** A gzip stream is read through; anything else is handed back as is. */
    private fun unzipIfNeeded(input: BufferedInputStream): InputStream {
        input.mark(2)
        val b1 = input.read()
        val b2 = input.read()
        input.reset()
        return if (b1 == 0x1f && b2 == 0x8b) GZIPInputStream(input, 64 * 1024) else input
    }

    private fun decodedDigest(file: File): ByteArray {
        val digest = MessageDigest.getInstance("SHA-1")
        open(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest()
    }

    private fun sameDecoded(a: File, b: File): Boolean = runCatching {
        decodedDigest(a).contentEquals(decodedDigest(b))
    }.getOrDefault(false)

    private fun open(f: File): InputStream {
        val input = BufferedInputStream(f.inputStream(), 64 * 1024)
        return unzipIfNeeded(input)
    }

    actual fun writeText(dir: String, name: String, text: String): Boolean {
        val target = file(dir, name)
        val tmp = temporary(target)
        try {
            GZIPOutputStream(tmp.outputStream().buffered(64 * 1024), 64 * 1024).use { it.write(text.toByteArray()) }
            val changed = !target.isFile || !sameDecoded(target, tmp)
            publish(tmp, target)
            return changed
        } finally { deleteTemporary(tmp) }
    }

    actual suspend fun writeTextStream(dir: String, name: String,
        publish: (() -> Unit) -> Unit, producer: suspend ((String) -> Unit) -> Unit): Boolean = withContext(Dispatchers.IO) {
        val target = file(dir, name)
        val tmp = temporary(target)
        try {
            GZIPOutputStream(tmp.outputStream().buffered(64 * 1024), 64 * 1024).bufferedWriter(Charsets.UTF_8).use { writer ->
                producer { writer.write(it) }
            }
            val changed = !target.isFile || !sameDecoded(target, tmp)
            publish {
                // Publish the completed snapshot in one move.
                publish(tmp, target)
                target.setLastModified(System.currentTimeMillis())
            }
            changed
        } finally { deleteTemporary(tmp) }
    }

    actual fun <T> readChunks(dir: String, name: String, block: (Sequence<String>) -> T): T? {
        val f = file(dir, name)
        if (!f.isFile) return null
        return InputStreamReader(open(f), Charsets.UTF_8).use { reader ->
            val buf = CharArray(256 * 1024)
            val seq = generateSequence {
                val n = reader.read(buf)
                if (n < 0) null else String(buf, 0, n)
            }
            block(seq)
        }
    }

    actual fun readSmall(dir: String, name: String): String? =
        file(dir, name).takeIf { it.isFile }?.readText()

    actual fun writeSmall(dir: String, name: String, text: String) {
        val target = file(dir, name)
        val tmp = temporary(target)
        try {
            tmp.writeText(text)
            publish(tmp, target)
        } finally { deleteTemporary(tmp) }
    }

    actual val deviceName: String
        get() = System.getProperty("os.name", "Desktop")
}
