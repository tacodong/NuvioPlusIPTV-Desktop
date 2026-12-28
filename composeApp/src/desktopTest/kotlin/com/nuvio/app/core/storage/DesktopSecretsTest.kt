package com.nuvio.app.core.storage

import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopSecretsTest {
    private val secret = "a saved sign-in".encodeToByteArray()

    @Test fun sealedDataOpensOnlyUnchangedAndWithItsOwnKey() {
        val vault = KeyedSecretVault { ByteArray(32) { 7 } }
        val sealed = vault.protect(secret)
        assertContentEquals(secret, vault.unprotect(sealed))
        assertFalse(sealed.decodeToString().contains("sign-in"))
        assertFalse(sealed.contentEquals(vault.protect(secret)))
        for (index in sealed.indices) {
            assertFails { vault.unprotect(sealed.clone().also { it[index] = (it[index] + 1).toByte() }) }
        }
        assertFails { KeyedSecretVault { ByteArray(32) { 8 } }.unprotect(sealed) }
        assertFailsWith<IOException> { vault.unprotect(ByteArray(3)) }
    }

    @Test fun keychainKeyIsMadeOnceAndNeverPutInTheToolsArguments() {
        var stored: String? = null
        val arguments = mutableListOf<String>()
        val keychain = { args: List<String>, input: String? ->
            arguments += args
            if (input != null) {
                stored = Regex("-w \"([^\"]+)\"").find(input)!!.groupValues[1]
                MacKeychainKey.ToolResult(0, "")
            } else stored?.let { MacKeychainKey.ToolResult(0, "$it\n") } ?: MacKeychainKey.ToolResult(44, "")
        }
        val first = MacKeychainKey(run = keychain)
        assertFailsWith<IOException> { first.key(create = false) }
        val key = first.key(create = true)
        assertEquals(32, key.size)
        assertContentEquals(key, MacKeychainKey(run = keychain).key(create = true))
        assertTrue(arguments.none { it.contains(checkNotNull(stored)) })
    }

    @Test fun aLockedKeychainNeverReplacesTheKey() {
        val commands = mutableListOf<String?>()
        val locked = MacKeychainKey { _, input -> commands += input; MacKeychainKey.ToolResult(36, "") }
        assertFailsWith<IOException> { locked.key(create = true) }
        assertTrue(commands.all { it == null })
    }

    @Test fun keyFileIsPrivateAndKept() {
        val folder = Files.createTempDirectory("nuvio-secrets")
        try {
            if (!Files.getFileStore(folder).supportsFileAttributeView("posix")) return
            val file = folder.resolve("secrets.key")
            assertFailsWith<IOException> { PrivateFileKey { file }.key(create = false) }
            val key = PrivateFileKey { file }.key(create = true)
            assertContentEquals(key, PrivateFileKey { file }.key(create = true))
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)))
            Files.write(file, ByteArray(5))
            assertFailsWith<IOException> { PrivateFileKey { file }.key(create = true) }
        } finally { folder.toFile().deleteRecursively() }
    }
}
