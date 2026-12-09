package com.nuvio.app.core.auth

import io.github.jan.supabase.auth.AuthConfig

internal expect object PlatformAccountSession {
    fun configure(config: AuthConfig, backendUrl: String)
    suspend fun remember(userId: String, email: String?): String?
    suspend fun blockedSignInNotice(): String?
    fun hasSavedAccount(): Boolean
    suspend fun sessionLostNotice(): String?
    fun preserveOnSessionLoss(): Boolean
    suspend fun signOutRemotely()
    fun finishSignOut()
}
