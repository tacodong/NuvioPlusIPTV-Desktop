package com.nuvio.app.features.simkl

import com.nuvio.app.features.addons.RawHttpResponse
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.profiles.ProfileStorage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A Simkl sign-in belongs to the profile that started it, whenever its answer arrives. */
class SimklAuthProfileSwitchTest {
    private val originalEngine = SimklAuthRepository.tokenEngine
    private val originalPayload = ProfileStorage.loadPayload()

    @BeforeTest
    fun setUp() = reset()

    @AfterTest
    fun tearDown() {
        SimklAuthRepository.tokenEngine = originalEngine
        reset()
        ProfileStorage.savePayload(originalPayload.orEmpty())
        ProfileRepository.clearInMemory()
        SimklAuthRepository.onProfileChanged()
    }

    @Test
    fun `device approval that lands while the profile is switching is discarded`() = runBlocking {
        val requested = CompletableDeferred<Unit>()
        val answer = CompletableDeferred<RawHttpResponse>()
        SimklAuthRepository.tokenEngine = SimklHttpEngine { _, _, _, _ ->
            requested.complete(Unit)
            answer.await()
        }
        setActiveProfileOnly(FIRST)
        SimklAuthStorage.saveMetadataPayload(
            Json.encodeToString(
                SimklStoredAuthState(
                    pendingPinDeviceCode = "device",
                    pendingPinUserCode = "USER",
                    pendingPinVerificationUrl = "https://example.invalid/pin",
                    pendingPinIntervalSeconds = 1,
                    pendingPinExpiresAtEpochMs = SimklPlatformClock.nowEpochMs() + 60_000L,
                ),
            ),
        )
        SimklAuthRepository.onProfileChanged()
        withTimeout(10_000) { requested.await() }

        // The switch has moved the storage keys on, but has not told the repository yet.
        setActiveProfileOnly(SECOND)
        answer.complete(tokenResponse())
        delay(1_000)
        SimklAuthRepository.onProfileChanged()

        assertSignedOut(SECOND)
        assertSignedOut(FIRST)
    }

    @Test
    fun `code exchange that lands while the profile is switching is discarded`() = runBlocking {
        exchangeCodeDuring { setActiveProfileOnly(SECOND) }
        assertSignedOut(SECOND)
        assertSignedOut(FIRST)
    }

    @Test
    fun `code exchange that lands after the profile switched is discarded`() = runBlocking {
        exchangeCodeDuring {
            setActiveProfileOnly(SECOND)
            SimklAuthRepository.onProfileChanged()
        }
        assertFalse(SimklAuthRepository.isAuthenticated.value)
        assertSignedOut(SECOND)
        assertSignedOut(FIRST)
    }

    @Test
    fun `failed code exchange leaves the next profile's own sign-in alone`() = runBlocking {
        setActiveProfileOnly(SECOND)
        SimklAuthStorage.saveCodeVerifier("second-verifier")
        exchangeCodeDuring(tokenResponse().copy(status = 400, body = """{"error":"invalid_grant"}""")) {
            setActiveProfileOnly(SECOND)
        }
        assertEquals("second-verifier", SimklAuthStorage.loadCodeVerifier())
    }

    @Test
    fun `token refresh that lands while the profile is switching is discarded`() = runBlocking {
        setActiveProfileOnly(FIRST)
        SimklAuthStorage.saveAccessToken("old-access")
        SimklAuthStorage.saveRefreshToken("old-refresh")
        SimklAuthStorage.saveMetadataPayload(Json.encodeToString(SimklStoredAuthState(tokenExpiresAtEpochMs = 1L)))
        SimklAuthRepository.onProfileChanged()
        SimklAuthRepository.tokenEngine = SimklHttpEngine { _, _, _, _ ->
            setActiveProfileOnly(SECOND)
            tokenResponse()
        }

        SimklAuthRepository.authorizedAccessToken()

        assertSignedOut(SECOND)
        setActiveProfileOnly(FIRST)
        assertEquals("old-refresh", SimklAuthStorage.loadRefreshToken())
    }

    @Test
    fun `sign-in of the current profile is stored`() = runBlocking {
        setActiveProfileOnly(FIRST)
        SimklAuthRepository.onProfileChanged()

        val stored = SimklAuthRepository.storeAuthorization(
            SimklTokenResponse(accessToken = "test-access", refreshToken = "test-refresh"),
            SimklAuthRepository.currentSession(),
        )

        assertTrue(stored)
        assertEquals("test-access", SimklAuthStorage.loadAccessToken())
        assertEquals("test-refresh", SimklAuthStorage.loadRefreshToken())
        assertSignedOut(SECOND)
    }

    @Test
    fun `sign-in survives its own profile being selected again but not a round trip`() = runBlocking {
        val token = SimklTokenResponse(accessToken = "test-access", refreshToken = "test-refresh")
        setActiveProfileOnly(FIRST)
        SimklAuthRepository.onProfileChanged()
        val session = SimklAuthRepository.currentSession()

        SimklAuthRepository.onProfileChanged()
        assertTrue(SimklAuthRepository.storeAuthorization(token, session))

        setActiveProfileOnly(SECOND)
        SimklAuthRepository.onProfileChanged()
        setActiveProfileOnly(FIRST)
        SimklAuthRepository.onProfileChanged()
        assertFalse(SimklAuthRepository.storeAuthorization(token, session))
    }

    @Test
    fun `profile switch waits for a store step that already started`() {
        setActiveProfileOnly(FIRST)
        lateinit var switch: Thread
        val ran = ProfileRepository.runIfActive(FIRST) {
            switch = thread { setActiveProfileOnly(SECOND) }
            switch.join(500)
            assertTrue(switch.isAlive)
            assertEquals(FIRST, ProfileRepository.activeProfileId)
            true
        }
        switch.join(10_000)

        assertTrue(ran)
        assertEquals(SECOND, ProfileRepository.activeProfileId)
        assertFalse(ProfileRepository.runIfActive(FIRST) { error("must not run") })
    }

    /** Runs the mobile code exchange for the first profile, with [duringRequest] before the answer. */
    private suspend fun exchangeCodeDuring(
        response: RawHttpResponse = tokenResponse(),
        duringRequest: () -> Unit,
    ) {
        setActiveProfileOnly(FIRST)
        SimklAuthRepository.onProfileChanged()
        SimklAuthRepository.tokenEngine = SimklHttpEngine { _, _, _, _ ->
            duringRequest()
            response
        }
        SimklAuthRepository.exchangeAuthorizationCode("code", "verifier", SimklAuthRepository.currentSession())
    }

    private fun assertSignedOut(profileId: Int) {
        setActiveProfileOnly(profileId)
        assertNull(SimklAuthStorage.loadAccessToken(), "access token of profile $profileId")
        assertNull(SimklAuthStorage.loadRefreshToken(), "refresh token of profile $profileId")
    }

    /** The first step of a profile switch: storage follows the new profile, repositories do not yet. */
    private fun setActiveProfileOnly(profileId: Int) {
        ProfileStorage.savePayload("""{"userId":"test","activeProfileIndex":$profileId}""")
        ProfileRepository.loadCachedProfiles()
        assertEquals(profileId, ProfileRepository.activeProfileId)
    }

    private fun reset() {
        SimklAuthRepository.clearLocalState()
        SimklAuthStorage.removeProfile(FIRST)
        SimklAuthStorage.removeProfile(SECOND)
    }

    private fun tokenResponse() = RawHttpResponse(
        status = 200,
        statusText = "OK",
        url = SIMKL_TOKEN_URL,
        body = """{"access_token":"test-access","refresh_token":"test-refresh","expires_in":604800,
            "scope":"media:read media:write"}""",
        headers = emptyMap(),
    )

    private companion object {
        const val FIRST = 101
        const val SECOND = 102
    }
}
