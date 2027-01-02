package com.nuvio.app.features.simkl

import co.touchlab.kermit.Logger
import com.nuvio.app.isDesktop
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.tracking.TrackingAuthProvider
import com.nuvio.app.features.tracking.TrackingCapability
import com.nuvio.app.features.tracking.TrackingProviderDescriptor
import com.nuvio.app.features.tracking.TrackingProviderId
import com.nuvio.app.features.tracking.TrackingProviderRegistry
import com.nuvio.app.features.tracking.TrackingRefreshIntent
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import com.nuvio.app.features.addons.httpRequestRaw
import kotlin.concurrent.Volatile

object SimklAuthRepository : TrackingAuthProvider {
    private val log = Logger.withTag("SimklAuth")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val authorizationMutex = Mutex()
    private val refreshMutex = Mutex()
    internal var tokenEngine: SimklHttpEngine = SimklHttpEngine { method, url, headers, body ->
        httpRequestRaw(method = method, url = url, headers = headers, body = body)
    }

    private val _uiState = MutableStateFlow(SimklAuthUiState())
    val uiState: StateFlow<SimklAuthUiState> = _uiState.asStateFlow()

    private val _isAuthenticated = MutableStateFlow(false)
    override val isAuthenticated: StateFlow<Boolean> = _isAuthenticated.asStateFlow()

    override val descriptor = TrackingProviderDescriptor(
        id = TrackingProviderId.SIMKL,
        displayName = "Simkl",
        capabilities = setOf(
            TrackingCapability.AUTHENTICATION,
            TrackingCapability.LIBRARY_READ,
            TrackingCapability.LIBRARY_WRITE,
            TrackingCapability.WATCHED_READ,
            TrackingCapability.WATCHED_WRITE,
            TrackingCapability.PROGRESS_READ,
            TrackingCapability.PROGRESS_WRITE,
            TrackingCapability.SCROBBLE,
            TrackingCapability.RATINGS,
        ),
    )

    /**
     * Guards replacing the loaded state together with [profileGeneration]. Taken after the active
     * profile's lock (see [commitIfCurrent]), never before it.
     */
    private val stateLock = SynchronizedObject()

    /** The profile whose state is in memory. During a switch it trails the active profile. */
    @Volatile
    private var loadedProfileId: Int? = null
    @Volatile
    private var profileGeneration = 0L
    private var storedState = SimklStoredAuthState()

    /** Swapped as one reference so readers never see a new access token with a stale refresh token. */
    @Volatile
    private var tokens: SimklTokenSet? = null
    private var pinPollingJob: Job? = null

    init {
        TrackingProviderRegistry.register(this)
    }

    override fun ensureLoaded() {
        if (loadedProfileId == ProfileRepository.activeProfileId) return
        loadFromDisk()
    }

    override fun onProfileChanged() {
        loadFromDisk()
    }

    override fun clearLocalState() {
        synchronized(stateLock) {
            pinPollingJob?.cancel()
            loadedProfileId = null
            profileGeneration += 1L
            storedState = SimklStoredAuthState()
            tokens = null
        }
        publish(isLoading = false)
    }

    override fun removeStoredProfile(profileId: Int) {
        SimklAuthStorage.removeProfile(profileId)
    }

    fun snapshot(): SimklAuthUiState {
        ensureLoaded()
        return uiState.value
    }

    fun hasRequiredCredentials(): Boolean = SimklConfig.CLIENT_ID.isNotBlank()

    fun onConnectRequested(): String? {
        ensureLoaded()
        if (!hasRequiredCredentials()) {
            publish(error = SimklAuthError.MISSING_CLIENT_ID)
            return null
        }

        if (isDesktop) {
            return startPinAuthorization()
        }

        val material = generateSimklPkceMaterial()
        SimklAuthStorage.saveCodeVerifier(material.verifier)
        storedState = storedState.copy(
            pendingAuthorizationState = material.state,
            pendingAuthorizationStartedAtEpochMs = SimklPlatformClock.nowEpochMs(),
        )
        persistMetadata()
        publish(error = null)
        return authorizationUrl(material)
    }

    fun pendingAuthorizationUrl(): String? {
        ensureLoaded()
        if (isDesktop) {
            val verificationUrl = storedState.pendingPinVerificationUrl
                ?.takeIf { storedState.hasPendingPinAuthorization }
            if (verificationUrl == null) return null
            if (isSimklPinAuthorizationExpired(
                    expiresAtEpochMs = storedState.pendingPinExpiresAtEpochMs,
                    nowEpochMs = SimklPlatformClock.nowEpochMs(),
                )
            ) {
                pinPollingJob?.cancel()
                clearPendingAuthorization()
                persistMetadata()
                publish(error = SimklAuthError.AUTHORIZATION_EXPIRED)
                return null
            }
            startPinPollingIfNeeded()
            return verificationUrl
        }
        val state = storedState.pendingAuthorizationState?.takeIf(String::isNotBlank) ?: return null
        val verifier = SimklAuthStorage.loadCodeVerifier()?.takeIf(String::isNotBlank) ?: run {
            clearPendingAuthorization()
            persistMetadata()
            publish(error = SimklAuthError.AUTHORIZATION_EXPIRED)
            return null
        }
        if (isSimklAuthorizationExpired(
                startedAtEpochMs = storedState.pendingAuthorizationStartedAtEpochMs,
                nowEpochMs = SimklPlatformClock.nowEpochMs(),
            )
        ) {
            clearPendingAuthorization()
            persistMetadata()
            publish(error = SimklAuthError.AUTHORIZATION_EXPIRED)
            return null
        }
        return authorizationUrl(
            SimklPkceMaterial(
                verifier = verifier,
                challenge = SimklPkceCrypto.sha256(verifier.encodeToByteArray()).base64UrlWithoutPadding(),
                state = state,
            ),
        )
    }

    fun onCancelAuthorization() {
        ensureLoaded()
        synchronized(stateLock) {
            pinPollingJob?.cancel()
            profileGeneration += 1L
            clearPendingAuthorization()
            persistMetadata()
        }
        // An exchange still in flight is discarded and no longer reports back.
        publish(isLoading = false, error = null)
    }

    override fun handleAuthCallback(url: String): Boolean {
        ensureLoaded()
        if (isDesktop) return false
        return when (val callback = parseSimklAuthCallback(url, SimklConfig.REDIRECT_URI)) {
            SimklAuthCallback.NotSimkl -> false
            SimklAuthCallback.Invalid -> {
                clearPendingAuthorization()
                persistMetadata()
                publish(error = SimklAuthError.INVALID_CALLBACK)
                true
            }
            is SimklAuthCallback.AuthorizationCode -> {
                val session = currentSession()
                scope.launch { completeAuthorization(callback, session) }
                true
            }
        }
    }

    fun onDisconnectRequested() {
        ensureLoaded()
        clearCredentials()
        SimklSyncRepository.clearLocalState()
        SimklRewatchConsentRepository.clear()
        publish(isLoading = false, error = null)
    }

    /**
     * Returns a usable access token, refreshing it first when it is within the expiry skew.
     * Legacy tokens without a refresh token are used as-is until the API rejects them.
     */
    internal suspend fun authorizedAccessToken(): String? {
        ensureLoaded()
        val current = tokens ?: return null
        return when (simklTokenRefreshDecision(current, SimklPlatformClock.nowEpochMs())) {
            SimklTokenRefreshDecision.NO_TOKEN -> null
            SimklTokenRefreshDecision.USE_CURRENT -> current.accessToken
            SimklTokenRefreshDecision.REFRESH -> refreshTokenIfNeeded(force = false)
                // A transient refresh failure keeps the current token; a 401 will force another try.
                ?: tokens?.accessToken
        }
    }

    internal fun onUnauthorizedResponse() {
        invalidateCredentials(SimklAuthError.AUTHORIZATION_REVOKED)
    }

    /** Called by the API client once per request after a 401: force a refresh and replay. */
    internal suspend fun recoverFromUnauthorized(rejectedAccessToken: String): SimklUnauthorizedRecovery {
        ensureLoaded()
        val current = tokens ?: return SimklUnauthorizedRecovery.Abort
        if (current.accessToken != rejectedAccessToken) {
            // Another caller already refreshed (the old token died with that refresh); replay.
            return SimklUnauthorizedRecovery.Retry(current.accessToken)
        }
        if (!current.canRefresh) return SimklUnauthorizedRecovery.SignOut
        val refreshed = refreshTokenIfNeeded(force = true, rejectedAccessToken = rejectedAccessToken)
        // null: either invalid_grant (already signed out with a reconnect message) or a transient
        // failure, where the session is kept and only this request fails.
        return refreshed?.let(SimklUnauthorizedRecovery::Retry) ?: SimklUnauthorizedRecovery.Abort
    }

    /**
     * Refreshes under [refreshMutex]. Returns the new access token, or null when no refresh happened.
     * On invalid_grant the user is signed out with [SimklAuthError.RECONNECT_REQUIRED].
     */
    private suspend fun refreshTokenIfNeeded(
        force: Boolean,
        rejectedAccessToken: String? = null,
    ): String? = refreshMutex.withLock {
        val session = currentSession()
        val current = tokens ?: return@withLock null
        if (rejectedAccessToken != null && current.accessToken != rejectedAccessToken) {
            return@withLock current.accessToken
        }
        if (!force && simklTokenRefreshDecision(current, SimklPlatformClock.nowEpochMs()) !=
            SimklTokenRefreshDecision.REFRESH
        ) {
            return@withLock current.accessToken
        }
        val refreshToken = current.refreshToken?.takeIf(String::isNotBlank) ?: return@withLock null

        val result = postTokenRequest(
            simklRefreshTokenForm(
                clientId = SimklConfig.CLIENT_ID,
                refreshToken = refreshToken,
            ),
        )
        if (tokens != current || ProfileRepository.activeProfileId != session.profileId) {
            // Signed out or replaced while the request was in flight; do not resurrect credentials.
            return@withLock tokens?.takeIf { it != current }?.accessToken
        }
        when (result) {
            is SimklTokenResult.Success -> {
                val refreshed = result.token.toTokenSet(
                    nowEpochMs = SimklPlatformClock.nowEpochMs(),
                    previousRefreshToken = refreshToken,
                )
                val stored = commitIfCurrent(session) {
                    storeTokens(refreshed, grantedScope = result.token.scope)
                }
                if (stored) publish(error = null)
                refreshed.accessToken.takeIf { stored }
            }
            is SimklTokenResult.InvalidGrant -> {
                log.w { "Simkl rejected the refresh token; signing out" }
                val cleared = commitIfCurrent(session) { clearCredentials() }
                if (cleared) {
                    SimklSyncRepository.clearLocalState()
                    publish(isLoading = false, error = SimklAuthError.RECONNECT_REQUIRED)
                }
                null
            }
            is SimklTokenResult.Failed -> {
                log.w { "Simkl token refresh failed: status=${result.status} error=${result.error}" }
                null
            }
        }
    }

    private suspend fun postTokenRequest(form: Map<String, String>): SimklTokenResult {
        val response = try {
            tokenEngine.execute(
                method = "POST",
                url = SIMKL_TOKEN_URL,
                headers = simklTokenRequestHeaders(),
                body = encodeSimklForm(form),
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            log.w { "Simkl token request transport failure: ${error.message}" }
            return SimklTokenResult.Failed(status = null, error = "transport_failure")
        }
        return parseSimklTokenResult(response.status, response.body, json)
    }

    private fun storeTokens(newTokens: SimklTokenSet, grantedScope: String?) {
        // In-memory swap first: after a refresh the previous access token is already dead server-side.
        tokens = newTokens
        storedState = storedState.copy(
            tokenExpiresAtEpochMs = newTokens.expiresAtEpochMs,
            grantedScope = grantedScope ?: storedState.grantedScope,
        )
        SimklAuthStorage.saveAccessToken(newTokens.accessToken)
        SimklAuthStorage.saveRefreshToken(newTokens.refreshToken)
        persistMetadata()
    }

    private fun clearStoredTokens() {
        tokens = null
        SimklAuthStorage.saveAccessToken(null)
        SimklAuthStorage.saveRefreshToken(null)
    }

    suspend fun refreshUserSettings(): String? {
        authorizedAccessToken() ?: return null
        return if (fetchAndStoreUserSettings()) storedState.username else null
    }

    /**
     * Returns the cached plan, refetching `/users/settings` once when it is still unknown or does
     * not prove Pro/VIP. Used to validate the rewatch setting at the moment the user enables it.
     */
    suspend fun ensurePlanLoaded(): String? {
        authorizedAccessToken() ?: return storedState.accountType
        if (isSimklRewatchPlanEligible(storedState.accountType)) return storedState.accountType
        fetchAndStoreUserSettings()
        return storedState.accountType
    }

    /**
     * Corrects the cached plan when the account says rewatches are not part of it.
     *
     * Simkl answers a stop with `rewatch_status: "pro_required"` when the account can no longer record
     * rewatches, and its guide names that answer as the moment to correct the cached plan. Without the
     * correction every rewatch decision would keep being made against a plan the account no longer has,
     * so the flag would keep going out and each rewatch would be dropped.
     *
     * Only the plan is written. The user's own setting and the sessions already on their account are
     * left alone, so an account that resubscribes finds everything as it was: a plan that does not
     * prove Pro or VIP is read again, which is where the upgrade is picked up.
     *
     * Answers whether the plan was corrected, so a caller can tell a real correction from an account
     * that was on a plan without rewatches already.
     */
    suspend fun markPlanAsFree(): Boolean {
        ensureLoaded()
        authorizedAccessToken() ?: return false
        val current = storedState
        if (!isSimklRewatchPlanEligible(current.accountType)) return false
        storedState = current.copy(accountType = SIMKL_FREE_PLAN)
        persistMetadata()
        return true
    }

    internal suspend fun synchronizeUserSettings(activityWatermark: String?) {
        authorizedAccessToken() ?: return
        when (simklSettingsRefreshAction(storedState, activityWatermark)) {
            SimklSettingsRefreshAction.NONE -> Unit
            SimklSettingsRefreshAction.RECORD_WATERMARK -> {
                storedState = storedState.copy(settingsActivityWatermark = activityWatermark)
                persistMetadata()
            }
            SimklSettingsRefreshAction.FETCH -> {
                fetchAndStoreUserSettings(activityWatermark)
            }
        }
    }

    private fun startPinAuthorization(): String? {
        val existingVerificationUrl = storedState.pendingPinVerificationUrl
            ?.takeIf { storedState.hasPendingPinAuthorization }
            ?.takeUnless {
                isSimklPinAuthorizationExpired(
                    expiresAtEpochMs = storedState.pendingPinExpiresAtEpochMs,
                    nowEpochMs = SimklPlatformClock.nowEpochMs(),
                )
            }
        if (existingVerificationUrl != null) {
            publish(isLoading = false, error = null)
            startPinPollingIfNeeded()
            return existingVerificationUrl
        }

        val session = synchronized(stateLock) {
            pinPollingJob?.cancel()
            profileGeneration += 1L
            clearPendingAuthorization()
            persistMetadata()
            currentSession()
        }
        publish(isLoading = true, error = null)
        scope.launch {
            requestPinAuthorization(session)
        }
        return null
    }

    private suspend fun requestPinAuthorization(session: SimklAuthSession) {
        val response = try {
            tokenEngine.execute(
                method = "POST",
                url = SIMKL_DEVICE_URL,
                headers = simklTokenRequestHeaders(),
                body = encodeSimklForm(simklDeviceCodeForm(SimklConfig.CLIENT_ID)),
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            log.w { "Failed to start Simkl PIN authorization: ${error.message}" }
            null
        }
        val now = SimklPlatformClock.nowEpochMs()
        val pending = response?.let { parseSimklDeviceCodeResponse(it.status, it.body, now, json) }
        if (response != null && pending == null) {
            log.w { "Simkl did not issue a sign-in code: status=${response.status}" }
        }
        if (pending == null) {
            failAuthorization(session, SimklAuthError.INVALID_TOKEN_RESPONSE)
            return
        }

        val stored = commitIfCurrent(session) {
            SimklAuthStorage.saveCodeVerifier(null)
            storedState = storedState.copy(
                pendingAuthorizationState = null,
                pendingAuthorizationStartedAtEpochMs = now,
                pendingPinDeviceCode = pending.deviceCode,
                pendingPinUserCode = pending.userCode,
                pendingPinVerificationUrl = pending.verificationUrl,
                pendingPinIntervalSeconds = pending.intervalSeconds,
                pendingPinExpiresAtEpochMs = pending.expiresAtEpochMs,
            )
            persistMetadata()
        }
        if (!stored) return
        publish(isLoading = false, error = null)
        startPinPollingIfNeeded()
    }

    private fun startPinPollingIfNeeded() {
        if (!isDesktop || !storedState.hasPendingPinAuthorization) return
        if (isSimklPinAuthorizationExpired(
                expiresAtEpochMs = storedState.pendingPinExpiresAtEpochMs,
                nowEpochMs = SimklPlatformClock.nowEpochMs(),
            )
        ) {
            expirePinAuthorization()
            return
        }
        if (pinPollingJob?.isActive == true) return
        val deviceCode = storedState.pendingPinDeviceCode ?: return
        val session = currentSession()
        pinPollingJob = scope.launch {
            pollPinAuthorization(deviceCode, session)
        }
    }

    private suspend fun pollPinAuthorization(
        deviceCode: String,
        session: SimklAuthSession,
    ) {
        val result = awaitSimklPinApproval(
            intervalSeconds = storedState.pendingPinIntervalSeconds ?: return,
            expiresAtEpochMs = storedState.pendingPinExpiresAtEpochMs ?: return,
            nowEpochMs = SimklPlatformClock::nowEpochMs,
            sleep = { delayMs -> delay(delayMs) },
            isCurrent = { isCurrentPinAuthorization(deviceCode, session) },
            onIntervalChanged = { seconds ->
                commitIfCurrent(session) {
                    storedState = storedState.copy(pendingPinIntervalSeconds = seconds)
                    persistMetadata()
                }
            },
            poll = {
                postTokenRequest(simklDeviceTokenForm(SimklConfig.CLIENT_ID, deviceCode)).toPinPollResult()
            },
        )
        when (result) {
            is SimklPinPollResult.Authorized -> completePinAuthorization(result.token, session)
            SimklPinPollResult.Expired -> failAuthorization(session, SimklAuthError.AUTHORIZATION_EXPIRED)
            is SimklPinPollResult.Failed -> {
                log.w { "Simkl PIN authorization failed: error=${result.error}" }
                failAuthorization(session, SimklAuthError.TOKEN_EXCHANGE_FAILED)
            }
            SimklPinPollResult.Pending, SimklPinPollResult.SlowDown, null -> Unit
        }
    }

    private suspend fun completePinAuthorization(
        token: SimklTokenResponse,
        session: SimklAuthSession,
    ) = authorizationMutex.withLock {
        finishAuthorization(token, session)
    }

    private suspend fun finishAuthorization(token: SimklTokenResponse, session: SimklAuthSession) {
        if (!storeAuthorization(token, session)) {
            log.i { "Discarded a Simkl sign-in: its profile is no longer current" }
            return
        }
        val grantedScope = token.scope
        if (grantedScope != null && "media:write" !in grantedScope.split(' ')) {
            log.w { "Simkl granted scope '${token.scope}' without media:write; writes will be rejected" }
        }
        publish(isLoading = false, error = null)
        fetchAndStoreUserSettings()
        SimklSyncRepository.refreshAsync(
            intent = TrackingRefreshIntent.INVALIDATED,
            origin = SimklRefreshOrigin.AUTHORIZATION,
        )
    }

    /** Stores the tokens of a finished sign-in for the profile that started it, or drops them. */
    internal suspend fun storeAuthorization(token: SimklTokenResponse, session: SimklAuthSession): Boolean =
        refreshMutex.withLock {
            commitIfCurrent(session) {
                clearPendingAuthorization()
                storeTokens(
                    token.toTokenSet(nowEpochMs = SimklPlatformClock.nowEpochMs()),
                    grantedScope = token.scope,
                )
            }
        }

    private fun failAuthorization(session: SimklAuthSession, error: SimklAuthError) {
        val cleared = commitIfCurrent(session) {
            clearPendingAuthorization()
            persistMetadata()
        }
        if (cleared) publish(isLoading = false, error = error)
    }

    /** Identifies the loaded state that a request starts from. Take it before the request. */
    internal fun currentSession(): SimklAuthSession = synchronized(stateLock) {
        SimklAuthSession(loadedProfileId, profileGeneration)
    }

    /**
     * Runs [write] only while [session] is still current, atomically with a profile switch. The
     * generation alone is not enough: a switch moves the storage keys to the new profile before it
     * calls [onProfileChanged].
     */
    private fun commitIfCurrent(session: SimklAuthSession, write: () -> Unit): Boolean {
        val profileId = session.profileId ?: return false
        return ProfileRepository.runIfActive(profileId) {
            synchronized(stateLock) {
                val isCurrent = profileGeneration == session.generation
                if (isCurrent) write()
                isCurrent
            }
        }
    }

    private fun isCurrentPinAuthorization(
        deviceCode: String,
        session: SimklAuthSession,
    ): Boolean = isDesktop &&
        profileGeneration == session.generation &&
        storedState.pendingPinDeviceCode == deviceCode &&
        storedState.hasPendingPinAuthorization &&
        tokens?.accessToken.isNullOrBlank()

    private fun expirePinAuthorization() {
        clearPendingAuthorization()
        persistMetadata()
        publish(isLoading = false, error = SimklAuthError.AUTHORIZATION_EXPIRED)
    }

    private suspend fun completeAuthorization(
        callback: SimklAuthCallback.AuthorizationCode,
        session: SimklAuthSession,
    ) =
        authorizationMutex.withLock {
            var pending = SimklStoredAuthState()
            var verifier: String? = null
            val isCurrent = commitIfCurrent(session) {
                pending = storedState
                verifier = SimklAuthStorage.loadCodeVerifier()
                // Inside the guard, so a switch or cancel always has the last word on isLoading.
                publish(isLoading = true, error = null)
            }
            if (!isCurrent) return@withLock
            val expectedState = pending.pendingAuthorizationState
            val codeVerifier = verifier
            val isExpired = isSimklAuthorizationExpired(
                startedAtEpochMs = pending.pendingAuthorizationStartedAtEpochMs,
                nowEpochMs = SimklPlatformClock.nowEpochMs(),
            )
            if (expectedState.isNullOrBlank() || codeVerifier.isNullOrBlank() || isExpired) {
                failAuthorization(session, SimklAuthError.AUTHORIZATION_EXPIRED)
                return@withLock
            }
            if (!constantTimeEquals(callback.state, expectedState)) {
                failAuthorization(session, SimklAuthError.INVALID_CALLBACK_STATE)
                return@withLock
            }

            exchangeAuthorizationCode(callback.code, codeVerifier, session)
        }

    internal suspend fun exchangeAuthorizationCode(
        code: String,
        codeVerifier: String,
        session: SimklAuthSession,
    ) {
        val result = postTokenRequest(
            simklAuthorizationCodeForm(
                clientId = SimklConfig.CLIENT_ID,
                code = code,
                codeVerifier = codeVerifier,
                redirectUri = SimklConfig.REDIRECT_URI,
            ),
        )
        when (result) {
            is SimklTokenResult.Success -> finishAuthorization(result.token, session)
            is SimklTokenResult.InvalidGrant -> {
                log.w { "Simkl token exchange rejected: ${result.error}" }
                failAuthorization(session, SimklAuthError.TOKEN_EXCHANGE_FAILED)
            }
            is SimklTokenResult.Failed -> {
                log.w { "Simkl token exchange failed: status=${result.status} error=${result.error}" }
                failAuthorization(
                    session,
                    if (result.error == "invalid_token_response") {
                        SimklAuthError.INVALID_TOKEN_RESPONSE
                    } else {
                        SimklAuthError.TOKEN_EXCHANGE_FAILED
                    },
                )
            }
        }
    }

    private suspend fun fetchAndStoreUserSettings(activityWatermark: String? = null): Boolean {
        val session = currentSession()
        val response = try {
            SimklApi.client.execute(
                SimklApiRequest(
                    method = SimklHttpMethod.GET,
                    path = "/users/settings",
                ),
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            log.w { "Failed to fetch Simkl user settings: ${error.message}" }
            return false
        }
        val settings = runCatching { json.decodeFromString<SimklUserSettingsResponse>(response.body) }
            .getOrNull() ?: return false
        val stored = commitIfCurrent(session) {
            storedState = storedState.copy(
                username = settings.user?.name,
                accountId = settings.account?.id,
                accountType = settings.account?.type?.takeIf(String::isNotBlank) ?: storedState.accountType,
                hasFetchedUserSettings = true,
                settingsActivityWatermark = activityWatermark ?: storedState.settingsActivityWatermark,
            )
            persistMetadata()
        }
        if (stored) publish(error = null)
        return stored
    }

    private fun loadFromDisk() {
        synchronized(stateLock) { replaceStateFromDisk() }
        // A request the previous profile still had in flight no longer reports back.
        publish(isLoading = false, error = null)
        startPinPollingIfNeeded()
    }

    private fun replaceStateFromDisk() {
        pinPollingJob?.cancel()
        val profileId = ProfileRepository.activeProfileId
        // Selecting the same profile again, as a cold start does, must not drop its own sign-in.
        if (loadedProfileId != profileId) profileGeneration += 1L
        loadedProfileId = profileId
        storedState = SimklAuthStorage.loadMetadataPayload()
            ?.trim()
            ?.takeIf(String::isNotEmpty)
            ?.let { payload ->
                runCatching { json.decodeFromString<SimklStoredAuthState>(payload) }
                    .onFailure { error -> log.w { "Failed to parse Simkl auth metadata: ${error.message}" } }
                    .getOrNull()
            }
            ?: SimklStoredAuthState()
        tokens = resolveSimklStoredTokens(
            accessToken = SimklAuthStorage.loadAccessToken(),
            refreshToken = SimklAuthStorage.loadRefreshToken(),
            state = storedState,
        )
        val hasWrongPlatformAuthorization = if (isDesktop) {
            !storedState.pendingAuthorizationState.isNullOrBlank()
        } else {
            storedState.hasPendingPinAuthorization
        }
        val hasExpiredAuthorization = when {
            storedState.hasPendingPinAuthorization -> isSimklPinAuthorizationExpired(
                expiresAtEpochMs = storedState.pendingPinExpiresAtEpochMs,
                nowEpochMs = SimklPlatformClock.nowEpochMs(),
            )
            !storedState.pendingAuthorizationState.isNullOrBlank() -> isSimklAuthorizationExpired(
                startedAtEpochMs = storedState.pendingAuthorizationStartedAtEpochMs,
                nowEpochMs = SimklPlatformClock.nowEpochMs(),
            )
            else -> false
        }
        if (hasWrongPlatformAuthorization || hasExpiredAuthorization) {
            clearPendingAuthorization()
            persistMetadata()
        }
    }

    private fun clearCredentials() = synchronized(stateLock) {
        pinPollingJob?.cancel()
        profileGeneration += 1L
        clearStoredTokens()
        clearPendingAuthorization()
        storedState = SimklStoredAuthState()
        persistMetadata()
    }

    private fun invalidateCredentials(error: SimklAuthError) {
        clearCredentials()
        SimklSyncRepository.clearLocalState()
        publish(isLoading = false, error = error)
    }

    private fun clearPendingAuthorization() {
        SimklAuthStorage.saveCodeVerifier(null)
        storedState = storedState.copy(
            pendingAuthorizationState = null,
            pendingAuthorizationStartedAtEpochMs = null,
            pendingPinDeviceCode = null,
            pendingPinUserCode = null,
            pendingPinVerificationUrl = null,
            pendingPinIntervalSeconds = null,
            pendingPinExpiresAtEpochMs = null,
        )
    }

    private fun persistMetadata() {
        SimklAuthStorage.saveMetadataPayload(json.encodeToString(storedState))
    }

    private fun publish(
        isLoading: Boolean = _uiState.value.isLoading,
        error: SimklAuthError? = _uiState.value.error,
    ) {
        val authenticated = !tokens?.accessToken.isNullOrBlank()
        _isAuthenticated.value = authenticated
        _uiState.value = SimklAuthUiState(
            mode = when {
                authenticated -> SimklConnectionMode.CONNECTED
                storedState.hasPendingAuthorization -> SimklConnectionMode.AWAITING_APPROVAL
                else -> SimklConnectionMode.DISCONNECTED
            },
            credentialsConfigured = hasRequiredCredentials(),
            isLoading = isLoading,
            username = storedState.username,
            accountId = storedState.accountId,
            accountType = storedState.accountType,
            tokenExpiresAtEpochMs = storedState.tokenExpiresAtEpochMs,
            pendingAuthorizationStartedAtEpochMs = storedState.pendingAuthorizationStartedAtEpochMs,
            usesPinFlow = isDesktop,
            pendingPinUserCode = storedState.pendingPinUserCode,
            pendingPinVerificationUrl = storedState.pendingPinVerificationUrl,
            pendingPinExpiresAtEpochMs = storedState.pendingPinExpiresAtEpochMs,
            error = error,
        )
    }

    private fun authorizationUrl(material: SimklPkceMaterial): String =
        buildSimklAuthorizationUrl(
            clientId = SimklConfig.CLIENT_ID,
            redirectUri = SimklConfig.REDIRECT_URI,
            material = material,
        )
}

/** The profile a Simkl request was started for, and the generation of its loaded state. */
internal data class SimklAuthSession(val profileId: Int?, val generation: Long)

@Serializable
private data class SimklUserSettingsResponse(
    val user: SimklUser? = null,
    val account: SimklAccount? = null,
)

@Serializable
private data class SimklUser(
    val name: String? = null,
)

@Serializable
private data class SimklAccount(
    val id: Long? = null,
    val type: String? = null,
)
