package com.nuvio.app.features.sharing

import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.userId
import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.features.debrid.DebridSettingsRepository
import com.nuvio.app.features.livetv.data.DnsChoice
import com.nuvio.app.features.livetv.data.ForkDns
import com.nuvio.app.features.livetv.data.LiveTvBackup
import com.nuvio.app.features.livetv.data.LiveTvPreferences
import com.nuvio.app.features.livetv.data.PrefValue
import com.nuvio.app.features.livetv.model.LiveTvLoadReport
import com.nuvio.app.features.livetv.sync.SyncParts
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.settings.SentrySettingsRepository
import com.nuvio.app.features.trakt.TraktCommentsSettings
import com.nuvio.app.features.updater.UpdatePreferences
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*

internal actual object SharingPlatform {
    @Volatile private var initialized = false
    actual val available: Boolean get() = initialized
    private val revision = MutableStateFlow(0L)
    actual val changes: StateFlow<Long> = revision.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private fun slots() = ProfileRepository.state.value.profiles.associate { it.profileIndex to it.id }
    private val adapter = DesktopSharingStore(
        store = DesktopStorage::store,
        slots = ::slots,
        activeProfile = { ProfileRepository.activeProfileId },
        readLive = { profile, fields -> LiveTvPreferences.sharingRead(profile, fields) },
        writeLive = { profile, fields, values, shared -> LiveTvPreferences.sharingWrite(profile, fields, values, shared = shared) },
        refreshOwner = ::refresh,
        reloadActive = SharingController::reloadActive,
        consume = ::consume,
    )

    /** Install before profile settings are read and before Live TV starts Setup Sync. */
    fun initialize() {
        if (initialized) return
        val policy = DesktopStorage.store("settings_sharing")
        fun persist(key: String, value: String): Boolean = runCatching {
            policy.updateRaw(strict = true) { mapOf(key to value) }
        }.isSuccess
        SharingPolicy.install(policy.getString(SharingPolicy.KEY)) { persist(SharingPolicy.KEY, it) }
        SharingPolicy.bindAccount({ AuthRepository.state.value.userId.orEmpty() },
            { policy.getString("${SharingPolicy.KEY}_$it") },
            { account, value -> persist("${SharingPolicy.KEY}_$account", value) })
        SharingTransfer.profileSlot = { uuid -> slots().entries.firstOrNull { it.value == uuid }?.key }
        SharingPolicy.legacyChoice = { field -> SharingTransfer.legacyWire(field)?.let(SyncParts::explicitChoice) }
        SharingUiFields.supported = DesktopSharingKeys::supports
        initialized = true
        scope.launch {
            AuthRepository.state.map { it.userId.orEmpty() }.distinctUntilChanged().collect {
                SharingPolicy.ensureAccount()
                // Startup loads cached profile settings before the auth state is hydrated.
                if (it.isNotEmpty()) SharingController.reloadActive()
            }
        }
    }

    /** Start after desktop Live TV persistence has loaded deferred transfer entries. */
    fun replayDeferred() {
        scope.launch {
            var lastAttempt: Pair<Map<String, PrefValue>, Map<Int, String>>? = null
            val roster = ProfileRepository.state.map { state -> state.profiles.associate { it.profileIndex to it.id } }.distinctUntilChanged()
            combine(roster, SharingTransactions.changes, LiveTvPreferences.rawData) { profiles, epoch, raw ->
                Triple(profiles, epoch, raw)
            }.collect { (profiles, epoch, raw) ->
                if (epoch % 2L != 0L) return@collect
                val pending = raw.filterKeys { it.startsWith(SharingTransfer.PREFIX + "mobile_") }
                val attempt = pending to profiles
                if (pending.isEmpty() || attempt == lastAttempt) return@collect
                val token = runCatching { SharingTransactions.begin() }.getOrNull() ?: return@collect
                lastAttempt = attempt
                try {
                    restore(LiveTvBackup.exportForSync(pending), backup = false)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    LiveTvLoadReport.add("Settings sharing: deferred restore could not be completed; retry setup sync.")
                } finally {
                    SharingTransactions.finish(token)
                }
            }
        }
    }

    fun storeChanged(file: String, keys: Set<String>) {
        if (available && keys.any { DesktopSharingKeys.relevant(file, it) }) {
            revision.update { it + 1 }
            LiveTvPreferences.platformSettingsChanged()
        }
    }

    fun forgetProfile(profile: Int) {
        if (!available) return
        adapter.forgetProfile(profile)
        val rules = SharingPolicy.current
        val next = rules.withoutProfile(profile)
        if (next.encode() != rules.encode()) SharingPolicy.saveNow(next, rules.revision)
    }

    actual fun read(profile: Int, fields: List<SharingField>): Map<String, JsonElement> = adapter.read(profile, fields)

    actual fun write(profile: Int, fields: List<SharingField>, values: Map<String, JsonElement>, guard: () -> Unit, shared: Boolean) =
        adapter.write(profile, fields, values, guard, shared)

    actual fun export(backup: Boolean): JsonObject = if (available) adapter.export(backup) else JsonObject(emptyMap())

    actual fun restore(data: JsonObject, backup: Boolean) {
        if (available) adapter.restore(data, backup)
    }

    private fun consume(data: JsonObject, entries: List<SharingTransfer.Incoming>) {
        LiveTvPreferences.edit { prefs ->
            // Only remove entries successfully applied from this exact snapshot.
            for ((wire, value) in data) {
                if (entries.none { it.field.id == wire.substringAfter('/') && SharingTransfer.bridge(wire)?.second == it.profile }) continue
                val expected = value.jsonObject["v"]?.jsonPrimitive?.content
                if ((prefs[wire] as? PrefValue.Str)?.value == expected) prefs.remove(wire)
            }
        }
    }

    private fun refresh(owner: String) {
        when (owner) {
            "native:livetv_dns" -> {
                val value = DesktopStorage.store("livetv_dns").getString("choice")
                ForkDns.set(DnsChoice.entries.firstOrNull { it.name == value } ?: DnsChoice.SYSTEM)
            }
            "native:nuvio_sentry_settings" -> SentrySettingsRepository.setEnabled(
                DesktopStorage.store("nuvio_sentry_settings").getBoolean("enabled") ?: true)
            "native:nuvio_updater" -> UpdatePreferences.shared.reloadAfterRestore()
            "native:nuvio_debrid_settings" -> DebridSettingsRepository.onProfileChanged()
            "native:nuvio_trakt_comments" -> TraktCommentsSettings.onProfileChanged()
        }
    }
}
