package com.nuvio.app.core.auth

import com.nuvio.app.core.build.DesktopAppCopy
import com.nuvio.app.core.network.ServerConfigurationRepository
import com.nuvio.app.core.network.SupabaseProvider
import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.core.storage.LegacyDesktopAccount
import com.nuvio.app.core.storage.writeDesktopAccountFile
import io.github.jan.supabase.auth.AuthConfig
import io.github.jan.supabase.auth.CodeVerifierCache
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.SettingsSessionManager
import io.github.jan.supabase.auth.SignOutScope
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.user.UserSession
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.desktop_account_session_expired
import nuvio.composeapp.generated.resources.desktop_account_wrong_sign_in
import org.jetbrains.compose.resources.getString

internal actual object PlatformAccountSession {
    actual fun configure(config: AuthConfig, backendUrl: String) {
        val server = backendUrl.trimEnd('/')
        val digest = MessageDigest.getInstance("SHA-256").digest(server.encodeToByteArray()).toHexString()
        // supabase-kt 3.4.1 used JVM Java Preferences with this backend-derived key.
        val accounts = DesktopStorage.accounts
        // Moving the old sign-in here removes it from the installed app, so a test copy must not do it.
        val legacy = if (!DesktopAppCopy.isTest && accounts.currentId == LegacyDesktopAccount && !accounts.state.value.legacyAuthMigrated) {
            val key = "sb-${server.substringAfterLast("//").replace('/', '-').replace('.', '-')}-session"
            SettingsSessionManager(key = key)
        } else {
            null
        }
        config.sessionManager = DesktopAccountSessionStore(
            file = DesktopStorage.rootDir.resolve("auth/$digest.json"),
            legacy = legacy,
            legacyMigrated = { session ->
                // Keep the selected identity even if the SDK immediately rejects its refresh.
                session?.user?.takeIf { it.id.isNotBlank() }?.let { accounts.remember(it.id, it.email, server) }
                accounts.completeLegacyAuthMigration()
            },
        )
        // The desktop email and device-link paths do not depend on the old shared PKCE cache.
        config.codeVerifierCache = DesktopCodeVerifierCache(DesktopStorage.rootDir.resolve("auth/$digest.pkce"))
    }

    actual suspend fun remember(userId: String, email: String?): String? {
        val accounts = DesktopStorage.accounts
        val server = ServerConfigurationRepository.active.value.backendUrl.trimEnd('/')
        if (userId.isBlank() || !accounts.canUseIdentity(userId, server)) {
            return getString(Res.string.desktop_account_wrong_sign_in)
        }
        accounts.remember(userId, email, server)
        return null
    }

    actual suspend fun blockedSignInNotice(): String? = getString(Res.string.desktop_account_wrong_sign_in)
    actual fun hasSavedAccount(): Boolean = DesktopStorage.accounts.hasSavedIdentity()
    actual suspend fun sessionLostNotice(): String? = getString(Res.string.desktop_account_session_expired)

    actual fun preserveOnSessionLoss(): Boolean = true

    // LOCAL still revokes the current session on Supabase; GLOBAL would affect other devices.
    actual suspend fun signOutRemotely() = SupabaseProvider.client.auth.signOut(SignOutScope.LOCAL)

    actual fun finishSignOut() {
        DesktopStorage.accounts.queueSignOut()
        DesktopAccountRelaunch.request(closeOnFailure = true)
    }
}

internal class DesktopAccountSessionStore(
    private val file: Path,
    private val legacy: SessionManager? = null,
    private val legacyMigrated: (UserSession?) -> Unit = {},
) : SessionManager {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()

    override suspend fun loadSession(): UserSession? = lock.withLock {
        if (Files.exists(file)) {
            val contents = Files.readString(file)
            val session = try {
                json.decodeFromString<UserSession>(contents)
            } catch (_: SerializationException) {
                // A damaged session file must not block access to the normal sign-in screen.
                null
            }
            return@withLock session
        }
        if (legacy == null) return@withLock null
        val previous = legacy.loadSession()
        if (previous != null) {
            writeDesktopAccountFile(file, json.encodeToString(previous))
        }
        legacyMigrated(previous)
        if (previous != null) legacy.deleteSession()
        previous
    }

    override suspend fun saveSession(session: UserSession) = lock.withLock {
        writeDesktopAccountFile(file, json.encodeToString(session))
    }

    override suspend fun deleteSession() = lock.withLock {
        legacy?.deleteSession()
        Files.deleteIfExists(file)
        Unit
    }
}

private class DesktopCodeVerifierCache(private val file: Path) : CodeVerifierCache {
    override suspend fun saveCodeVerifier(codeVerifier: String) = writeDesktopAccountFile(file, codeVerifier)
    override suspend fun loadCodeVerifier(): String? = if (Files.exists(file)) Files.readString(file) else null
    override suspend fun deleteCodeVerifier() {
        Files.deleteIfExists(file)
    }
}
