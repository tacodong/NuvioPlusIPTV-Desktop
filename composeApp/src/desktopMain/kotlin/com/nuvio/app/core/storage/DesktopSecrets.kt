package com.nuvio.app.core.storage

import com.nuvio.app.core.build.DesktopAppCopy
import com.sun.jna.Platform
import com.sun.jna.platform.win32.Crypt32Util
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypts saved sign-ins and VPN profiles for the current computer user.
 *
 * Windows uses DPAPI. macOS keeps a random AES key in the login Keychain. Linux keeps that key in a
 * file only the user can read, because a keyring is not present on every desktop: there the
 * protection is the file's permissions, not a separate lock.
 */
internal object DesktopSecrets {
    private val vault: SecretVault by lazy {
        // Tests and isolated test copies must never touch the signed-in user's real Keychain.
        val testKey = System.getProperty("nuvio.secrets.keyfile")
        when {
            testKey != null && !Platform.isWindows() -> KeyedSecretVault(PrivateFileKey { Path.of(testKey) })
            Platform.isWindows() -> WindowsSecretVault
            Platform.isMac() -> KeyedSecretVault(MacKeychainKey())
            else -> KeyedSecretVault(PrivateFileKey { DesktopStorage.appDataDir.resolve("secrets.key") })
        }
    }

    fun protect(clear: ByteArray): ByteArray = vault.protect(clear)

    /** Throws when the data was changed, belongs to another user, or the key cannot be read. */
    fun unprotect(sealed: ByteArray): ByteArray = vault.unprotect(sealed)
}

internal interface SecretVault {
    fun protect(clear: ByteArray): ByteArray
    fun unprotect(sealed: ByteArray): ByteArray
}

private object WindowsSecretVault : SecretVault {
    override fun protect(clear: ByteArray): ByteArray = Crypt32Util.cryptProtectData(clear)
    override fun unprotect(sealed: ByteArray): ByteArray = Crypt32Util.cryptUnprotectData(sealed)
}

/** Supplies one stable 256-bit key. [create] is false when only existing data is being read. */
internal fun interface SecretKeySource {
    fun key(create: Boolean): ByteArray
}

internal class KeyedSecretVault(private val source: SecretKeySource) : SecretVault {
    private var cached: ByteArray? = null

    @Synchronized private fun key(create: Boolean): SecretKeySpec {
        val bytes = cached ?: source.key(create).also {
            check(it.size == KEY_BYTES)
            cached = it
        }
        return SecretKeySpec(bytes, "AES")
    }

    override fun protect(clear: ByteArray): ByteArray {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(create = true), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(MAGIC)
        return MAGIC + nonce + cipher.doFinal(clear)
    }

    override fun unprotect(sealed: ByteArray): ByteArray {
        val body = MAGIC.size + NONCE_BYTES
        if (sealed.size < body + TAG_BITS / 8 || !sealed.copyOf(MAGIC.size).contentEquals(MAGIC)) {
            throw IOException("The saved data is not in a supported format.")
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(create = false),
            GCMParameterSpec(TAG_BITS, sealed, MAGIC.size, NONCE_BYTES))
        cipher.updateAAD(MAGIC)
        return cipher.doFinal(sealed, body, sealed.size - body)
    }

    private companion object {
        val MAGIC = "NVS1".encodeToByteArray()
        const val KEY_BYTES = 32
        const val NONCE_BYTES = 12
        const val TAG_BITS = 128
        val random = SecureRandom()
    }
}

/**
 * The key's Keychain item is made and read by Apple's own `security` tool. An item made by the app
 * itself is tied to that build's signature, so every update of an ad-hoc signed app would ask for
 * the login password. The key goes through the tool's standard input, never its arguments.
 */
internal class MacKeychainKey(
    private val service: String = DesktopAppCopy.name("Nuvio+IPTV saved sign-ins"),
    private val account: String = "encryption-key",
    private val run: (List<String>, String?) -> ToolResult = ::runSecurityTool,
) : SecretKeySource {
    class ToolResult(val exitCode: Int, val output: String)

    override fun key(create: Boolean): ByteArray {
        read()?.let { return it }
        if (!create) throw IOException("The Keychain no longer has the key for this saved data.")
        val fresh = ByteArray(32).also(SecureRandom()::nextBytes)
        val text = Base64.getEncoder().encodeToString(fresh)
        // Without -U an existing item is never replaced, so a key in use cannot be lost here.
        run(listOf("-i"), "add-generic-password -a \"$account\" -s \"$service\" -w \"$text\"\n")
        // Another copy of the app may have won the race: what the Keychain holds is the key.
        return read() ?: throw IOException("The macOS Keychain did not save the key.")
    }

    /** Null only when the item does not exist. A locked Keychain is an error, not a missing key. */
    private fun read(): ByteArray? {
        val found = run(listOf("find-generic-password", "-a", account, "-s", service, "-w"), null)
        if (found.exitCode == ITEM_NOT_FOUND) return null
        if (found.exitCode != 0) throw IOException("The macOS Keychain is locked or unavailable.")
        val key = runCatching { Base64.getDecoder().decode(found.output.trim()) }.getOrNull()
        return key?.takeIf { it.size == 32 } ?: throw IOException("The key in the macOS Keychain is damaged.")
    }

    private companion object { const val ITEM_NOT_FOUND = 44 }
}

private fun runSecurityTool(arguments: List<String>, input: String?): MacKeychainKey.ToolResult {
    val process = ProcessBuilder(listOf("/usr/bin/security") + arguments)
        .redirectError(ProcessBuilder.Redirect.DISCARD).start()
    try {
        process.outputStream.use { stream -> input?.let { stream.write(it.encodeToByteArray()) } }
        // One short line, so it fits the pipe. A Keychain password prompt may keep the tool waiting.
        if (!process.waitFor(60, TimeUnit.SECONDS)) throw IOException("The macOS Keychain did not answer.")
        return MacKeychainKey.ToolResult(process.exitValue(), process.inputStream.readNBytes(4096).decodeToString())
    } finally {
        if (process.isAlive) process.destroyForcibly()
    }
}

internal class PrivateFileKey(private val path: () -> Path) : SecretKeySource {
    override fun key(create: Boolean): ByteArray {
        val file = path()
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            if (!create) throw IOException("The key for this saved data is missing.")
            Files.createDirectories(file.parent)
            val fresh = ByteArray(32).also(SecureRandom()::nextBytes)
            val owner = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))
            // CREATE_NEW semantics: a second copy of the app cannot replace a key already in use.
            val temp = Files.createTempFile(file.parent, "secrets-", ".tmp", owner)
            try {
                Files.write(temp, fresh, StandardOpenOption.WRITE)
                runCatching { Files.createLink(file, temp) }
            } finally { Files.deleteIfExists(temp) }
        }
        val key = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS).use { it.readNBytes(33) }
        if (key.size != 32) throw IOException("The key for saved data is damaged.")
        return key
    }
}
