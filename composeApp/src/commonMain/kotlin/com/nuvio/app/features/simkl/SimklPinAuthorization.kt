package com.nuvio.app.features.simkl

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/** Simkl AUTH V2 device flow (RFC 8628): https://api.simkl.org/api-reference/oauth2-device.md */
internal const val SIMKL_DEVICE_URL = "$SIMKL_API_BASE_URL/oauth2/device"
internal const val SIMKL_DEVICE_GRANT_TYPE = "urn:ietf:params:oauth:grant-type:device_code"

private const val DEFAULT_POLL_INTERVAL_SECONDS = 5
private const val SLOW_DOWN_SECONDS = 5
private const val DEFAULT_LIFETIME_SECONDS = 900L

internal fun simklDeviceCodeForm(clientId: String): Map<String, String> = linkedMapOf(
    "client_id" to clientId,
    "scope" to SIMKL_OAUTH_SCOPE,
)

internal fun simklDeviceTokenForm(clientId: String, deviceCode: String): Map<String, String> = linkedMapOf(
    "grant_type" to SIMKL_DEVICE_GRANT_TYPE,
    "client_id" to clientId,
    "device_code" to deviceCode,
)

@Serializable
private data class SimklDeviceCodeResponse(
    @SerialName("device_code") val deviceCode: String? = null,
    @SerialName("user_code") val userCode: String? = null,
    @SerialName("verification_uri") val verificationUri: String? = null,
    @SerialName("verification_uri_complete") val verificationUriComplete: String? = null,
    @SerialName("expires_in") val expiresIn: Long? = null,
    val interval: Int? = null,
)

/** [deviceCode] is the credential polled with: never show or log it. [userCode] is what the user types. */
internal class SimklPendingPinAuthorization(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val intervalSeconds: Int,
    val expiresAtEpochMs: Long,
)

internal fun parseSimklDeviceCodeResponse(
    status: Int,
    body: String,
    nowEpochMs: Long,
    json: Json,
): SimklPendingPinAuthorization? {
    if (status !in 200..299) return null
    val response = runCatching { json.decodeFromString<SimklDeviceCodeResponse>(body) }.getOrNull() ?: return null
    return SimklPendingPinAuthorization(
        deviceCode = response.deviceCode.trimmedOrNull() ?: return null,
        userCode = response.userCode.trimmedOrNull() ?: return null,
        // The complete address opens with the code already filled in.
        verificationUrl = response.verificationUriComplete.trimmedOrNull()
            ?: response.verificationUri.trimmedOrNull()
            ?: return null,
        intervalSeconds = response.interval?.coerceAtLeast(1) ?: DEFAULT_POLL_INTERVAL_SECONDS,
        expiresAtEpochMs = nowEpochMs +
            (response.expiresIn?.coerceAtLeast(1L) ?: DEFAULT_LIFETIME_SECONDS) * 1_000L,
    )
}

internal sealed interface SimklPinPollResult {
    data class Authorized(val token: SimklTokenResponse) : SimklPinPollResult
    data object Pending : SimklPinPollResult
    data object SlowDown : SimklPinPollResult
    data object Expired : SimklPinPollResult
    data class Failed(val error: String?) : SimklPinPollResult
}

internal fun SimklTokenResult.toPinPollResult(): SimklPinPollResult = when (this) {
    is SimklTokenResult.Success -> SimklPinPollResult.Authorized(token)
    is SimklTokenResult.InvalidGrant -> SimklPinPollResult.Expired
    is SimklTokenResult.Failed -> when {
        error == "authorization_pending" -> SimklPinPollResult.Pending
        error == "slow_down" || status == 429 -> SimklPinPollResult.SlowDown
        error == "expired_token" -> SimklPinPollResult.Expired
        // The user may still approve once the connection or Simkl is back.
        status == null || status >= 500 -> SimklPinPollResult.Pending
        else -> SimklPinPollResult.Failed(error)
    }
}

/**
 * Polls until Simkl gives a final answer or the code expires. Simkl reports no refusal, so the
 * deadline is what ends the wait when the user declines. Returns null once [isCurrent] turns false
 * (cancelled, replaced or switched profile).
 */
internal suspend fun awaitSimklPinApproval(
    intervalSeconds: Int,
    expiresAtEpochMs: Long,
    nowEpochMs: () -> Long,
    sleep: suspend (Long) -> Unit,
    isCurrent: () -> Boolean,
    onIntervalChanged: (Int) -> Unit,
    poll: suspend () -> SimklPinPollResult,
): SimklPinPollResult? {
    var interval = intervalSeconds.coerceAtLeast(1)
    while (isCurrent()) {
        sleep(interval * 1_000L)
        if (!isCurrent()) return null
        if (isSimklPinAuthorizationExpired(expiresAtEpochMs, nowEpochMs())) return SimklPinPollResult.Expired
        val result = poll()
        if (!isCurrent()) return null
        when (result) {
            SimklPinPollResult.Pending -> Unit
            SimklPinPollResult.SlowDown -> {
                interval += SLOW_DOWN_SECONDS
                onIntervalChanged(interval)
            }
            else -> return result
        }
    }
    return null
}

internal fun isSimklPinAuthorizationExpired(
    expiresAtEpochMs: Long?,
    nowEpochMs: Long,
): Boolean = expiresAtEpochMs == null || nowEpochMs >= expiresAtEpochMs

private fun String?.trimmedOrNull(): String? = this?.trim()?.takeIf(String::isNotEmpty)
