package com.nuvio.app.features.simkl

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SimklPinAuthorizationTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `device code request asks for write access`() {
        assertEquals("https://api.simkl.com/oauth2/device", SIMKL_DEVICE_URL)
        assertEquals(
            "client_id=client-123&scope=media%3Aread%20media%3Awrite",
            encodeSimklForm(simklDeviceCodeForm("client-123")),
        )
    }

    @Test
    fun `poll request uses the device code grant`() {
        assertEquals(
            "grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Adevice_code" +
                "&client_id=client-123&device_code=device-abc",
            encodeSimklForm(simklDeviceTokenForm("client-123", "device-abc")),
        )
    }

    @Test
    fun `device code response keeps the code interval and expiry`() {
        val pending = assertNotNull(
            parseDevice(
                """{"device_code":"device-abc","user_code":"BDWP-HQPK",
                    "verification_uri":"https://simkl.com/pin",
                    "verification_uri_complete":"https://simkl.com/pin?user_code=BDWP-HQPK",
                    "expires_in":600,"interval":7}""",
            ),
        )

        assertEquals("device-abc", pending.deviceCode)
        assertEquals("BDWP-HQPK", pending.userCode)
        assertEquals("https://simkl.com/pin?user_code=BDWP-HQPK", pending.verificationUrl)
        assertEquals(7, pending.intervalSeconds)
        assertEquals(601_000L, pending.expiresAtEpochMs)
    }

    @Test
    fun `device code response falls back to documented defaults`() {
        val pending = assertNotNull(
            parseDevice("""{"device_code":"d","user_code":"u","verification_uri":"https://simkl.com/pin"}"""),
        )

        assertEquals("https://simkl.com/pin", pending.verificationUrl)
        assertEquals(5, pending.intervalSeconds)
        assertEquals(901_000L, pending.expiresAtEpochMs)
    }

    @Test
    fun `unusable device code responses are rejected`() {
        assertNull(parseDevice("""{"error":"invalid_client"}""", status = 401))
        assertNull(parseDevice("not json"))
        assertNull(parseDevice("""{"user_code":"u","verification_uri":"https://simkl.com/pin"}"""))
        assertNull(parseDevice("""{"device_code":"d","verification_uri":"https://simkl.com/pin"}"""))
        assertNull(parseDevice("""{"device_code":"d","user_code":"u"}"""))
    }

    @Test
    fun `poll answers follow the documented errors`() {
        assertEquals(SimklPinPollResult.Pending, pollResult(400, "authorization_pending"))
        assertEquals(SimklPinPollResult.SlowDown, pollResult(400, "slow_down"))
        assertEquals(SimklPinPollResult.Expired, pollResult(400, "expired_token"))
        assertEquals(SimklPinPollResult.Expired, pollResult(400, "invalid_grant"))
        assertEquals(SimklPinPollResult.Failed("invalid_client"), pollResult(401, "invalid_client"))
    }

    @Test
    fun `connection and server trouble does not end the sign-in`() {
        assertEquals(SimklPinPollResult.Pending, SimklTokenResult.Failed(null, "transport_failure").toPinPollResult())
        assertEquals(SimklPinPollResult.Pending, parseSimklTokenResult(503, "", json).toPinPollResult())
        assertEquals(SimklPinPollResult.SlowDown, parseSimklTokenResult(429, "", json).toPinPollResult())
    }

    @Test
    fun `approval returns the token with its refresh token`() {
        val result = parseSimklTokenResult(
            200,
            """{"access_token":"at","refresh_token":"rt","expires_in":604800,"scope":"media:read media:write"}""",
            json,
        ).toPinPollResult()

        val tokens = assertIs<SimklPinPollResult.Authorized>(result).token.toTokenSet(nowEpochMs = 0L)
        assertEquals("at", tokens.accessToken)
        assertEquals("rt", tokens.refreshToken)
        assertEquals(604_800_000L, tokens.expiresAtEpochMs)
    }

    @Test
    fun `waiting keeps the interval and adds five seconds after slow down`() = runTest {
        val approved = SimklPinPollResult.Authorized(SimklTokenResponse(accessToken = "at"))
        val poller = Poller(
            SimklPinPollResult.Pending,
            SimklPinPollResult.SlowDown,
            SimklPinPollResult.Pending,
            SimklPinPollResult.SlowDown,
            approved,
        )

        assertEquals(approved, poller.await())
        assertEquals(listOf(5_000L, 5_000L, 10_000L, 10_000L, 15_000L), poller.waits)
        assertEquals(listOf(10, 15), poller.intervals)
    }

    @Test
    fun `waiting stops at the deadline without another poll`() = runTest {
        val poller = Poller(SimklPinPollResult.Pending, SimklPinPollResult.Pending)

        assertEquals(SimklPinPollResult.Expired, poller.await(expiresAtEpochMs = 15_000L))
        assertEquals(2, poller.polls)
    }

    @Test
    fun `waiting stops on a final error`() = runTest {
        assertEquals(SimklPinPollResult.Expired, Poller(SimklPinPollResult.Expired).await())
        assertEquals(
            SimklPinPollResult.Failed("invalid_client"),
            Poller(SimklPinPollResult.Failed("invalid_client")).await(),
        )
    }

    @Test
    fun `an approval that arrives after cancelling is dropped`() = runTest {
        val poller = Poller(SimklPinPollResult.Authorized(SimklTokenResponse(accessToken = "at")))
        poller.cancelDuringPoll = true

        assertNull(poller.await())
    }

    @Test
    fun `a pending code saved by the old pin flow is not resumed`() {
        val saved = json.decodeFromString<SimklStoredAuthState>(
            """{"pendingPinUserCode":"ABCDE","pendingPinVerificationUrl":"https://simkl.com/pin",
                "pendingPinIntervalSeconds":5,"pendingPinExpiresAtEpochMs":900000}""",
        )

        assertFalse(saved.hasPendingPinAuthorization)
        assertTrue(saved.copy(pendingPinDeviceCode = "device-abc").hasPendingPinAuthorization)
    }

    @Test
    fun `pin expiry uses the server supplied deadline`() {
        assertFalse(isSimklPinAuthorizationExpired(10_000L, 9_999L))
        assertTrue(isSimklPinAuthorizationExpired(10_000L, 10_000L))
        assertTrue(isSimklPinAuthorizationExpired(null, 1L))
    }

    private fun parseDevice(body: String, status: Int = 200) =
        parseSimklDeviceCodeResponse(status, body, nowEpochMs = 1_000L, json = json)

    private fun pollResult(status: Int, error: String) =
        parseSimklTokenResult(status, """{"error":"$error"}""", json).toPinPollResult()

    private class Poller(vararg answers: SimklPinPollResult) {
        private val remaining = answers.toMutableList()
        private var now = 0L
        private var current = true
        val waits = mutableListOf<Long>()
        val intervals = mutableListOf<Int>()
        var polls = 0
        var cancelDuringPoll = false

        suspend fun await(expiresAtEpochMs: Long = 900_000L) = awaitSimklPinApproval(
            intervalSeconds = 5,
            expiresAtEpochMs = expiresAtEpochMs,
            nowEpochMs = { now },
            sleep = { delayMs ->
                waits += delayMs
                now += delayMs
            },
            isCurrent = { current },
            onIntervalChanged = { seconds -> intervals += seconds },
            poll = {
                polls += 1
                if (cancelDuringPoll) current = false
                remaining.removeAt(0)
            },
        )
    }
}
