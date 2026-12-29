package com.nuvio.app.features.profiles

import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.AuthState
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class NoAccountProfileTest {
    @AfterTest
    fun signOut() = runBlocking {
        AuthRepository.prepareForServerSwitch()
        ProfileRepository.clearInMemory()
    }

    /** "Continue without account" on a fresh install used to stop at an empty profile picker. */
    @Test
    fun `a new user without an account gets a first profile and keeps it`() = runBlocking {
        val userId = continueWithoutAccount()

        ProfileRepository.pullProfiles()

        val state = ProfileRepository.state.value
        assertEquals(listOf(1 to "Profile 1"), state.profiles.map { it.profileIndex to it.name })
        assertEquals(1, state.activeProfile?.profileIndex)

        // The next start reads it back, and a refresh leaves it alone.
        ProfileRepository.clearInMemory()
        ProfileRepository.ensureLoaded(userId)
        assertEquals(state.profiles, ProfileRepository.state.value.profiles)
        ProfileRepository.pullProfiles()
        assertEquals(state.profiles, ProfileRepository.state.value.profiles)
    }

    @Test
    fun `profiles made without an account are not replaced`() = runBlocking {
        continueWithoutAccount()
        ProfileRepository.createProfile(name = "Viewer", avatarColorHex = "#43A047")

        ProfileRepository.pullProfiles()

        assertEquals(listOf("Viewer"), ProfileRepository.state.value.profiles.map { it.name })
    }

    private fun continueWithoutAccount(): String {
        AuthRepository.signInAnonymously()
        val userId = (AuthRepository.state.value as AuthState.Authenticated).userId
        ProfileRepository.ensureLoaded(userId)
        return userId
    }
}
