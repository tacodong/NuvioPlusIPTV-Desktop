package com.nuvio.app.features.livetv.sync

import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.features.livetv.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import java.net.ProtocolException
import java.util.concurrent.TimeUnit

internal fun startupPairing(native: Boolean, load: () -> String?, retire: () -> Unit): String? {
    if (!native) return load()
    retire()
    return null
}

/** The remote command has read-only access to one dedicated, already signed-in Android instance. */
internal object TvRelay {
    private const val PAIR = "tv_relay_owner"
    private const val MAX_BYTES = 8 * 1024 * 1024
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val owner = MutableStateFlow<String?>(null)
    private val _status = MutableStateFlow(Status())
    val status = _status.asStateFlow()

    data class Status(val enabled: Boolean = false, val busy: Boolean = false, val message: String? = null)

    private fun account(): String? = (AuthRepository.state.value as? AuthState.Authenticated)
        ?.takeUnless { it.isAnonymous }?.email?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        ?.let(LiveTvDriveHttp::sha256)

    val nativeSetup = LiveTvCloudSync.nativeSetup

    fun start() {
        owner.value = startupPairing(nativeSetup, { LiveTvDriveHttp.getString(PAIR) }, ::stop)
        if (nativeSetup) return
        scope.launch {
            combine(owner, AuthRepository.state) { paired, _ -> paired?.takeIf { it == account() } }
                .distinctUntilChanged().collectLatest { current ->
                    _status.value = Status(enabled = current != null)
                    if (current != null) while (isActive) {
                        pull(current)
                        delay(15 * 60_000L)
                    }
                }
        }
    }

    class Preview(val owner: String, val playlistCount: Int, val epgCount: Int)

    suspend fun preview(): Preview = withContext(Dispatchers.IO) {
        check(!nativeSetup)
        val uid = checkNotNull(account())
        val info = read(uid)
        check(uid == account())
        Preview(uid, info.playlistCount, info.epgCount)
    }

    fun enable(preview: Preview) {
        if (nativeSetup || preview.owner != account()) return
        LiveTvDriveHttp.putString(PAIR, preview.owner)
        owner.value = preview.owner
    }

    fun stop() {
        owner.value = null
        LiveTvDriveHttp.putString(PAIR, null)
        _status.value = Status()
    }

    fun refresh() {
        val uid = owner.value ?: return
        scope.launch { pull(uid) }
    }

    private suspend fun pull(uid: String) = mutex.withLock {
        fun active() = !nativeSetup && uid == account() && owner.value == uid
        if (!active()) return@withLock
        _status.value = Status(true, true, "Checking Android TV…")
        val message = try {
            val info = read(uid)
            currentCoroutineContext().ensureActive()
            check(active())
            val prefs = LiveTvPreferences
            val incoming = portable(info.data)
            val changed = apply(prefs, incoming, ::active)
            if (changed) "Updated from Android TV." else "Up to date with Android TV."
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            "Sync paused. Check the relay and its signed-in TV account. Retrying in 15 minutes."
        }
        if (active()) _status.value = Status(true, false, message)
    }

    // Use OpenSSH's existing local config and pinned host. No shell, credentials or setup data in args/logs.
    private fun read(uid: String): BackupFileInfo {
        check(!nativeSetup)
        val process = ProcessBuilder("ssh", "-T", "-oBatchMode=yes", "-oStrictHostKeyChecking=yes",
            "-oConnectTimeout=8", "-oClearAllForwardings=yes", "-oForwardAgent=no",
            "nuvio-tv-relay", "nuvio-tv-backup").redirectError(ProcessBuilder.Redirect.DISCARD).start()
        // A closed dialog takes several accessibility snapshots. Allow the gateway
        // to finish its bounded recovery and return the same request's result.
        val timeout = scope.launch { delay(115_000); process.destroyForcibly() }
        try {
            process.outputStream.use { it.write((uid + "\n").encodeToByteArray()) }
            val bytes = process.inputStream.use { it.readNBytes(MAX_BYTES + 66) }
            check(bytes.size <= MAX_BYTES + 65 && process.waitFor(2, TimeUnit.SECONDS) && process.exitValue() == 0)
            return decode(bytes.decodeToString(throwOnInvalidSequence = true), uid)
        } finally {
            timeout.cancel()
            process.destroyForcibly()
        }
    }

    internal fun decode(response: String, uid: String): BackupFileInfo {
        if (response.substringBefore('\n') != uid) throw ProtocolException("Wrong relay account")
        val text = response.substringAfter('\n')
        val root = parseObject(text)
        require(root["format"] == JsonPrimitive("nuvio-plus-iptv-backup") && root["version"] == JsonPrimitive(1))
        val info = parseBackupFile(text).getOrThrow()
        require(info.playlistCount + info.epgCount > 0)
        for (key in listOf(LiveTvKeys.playlists, LiveTvKeys.epgs)) {
            val entry = info.data.optJSONObject(key) ?: continue
            require(entry.optString("t") == "str")
            val sources = Json.parseToJsonElement(entry.optString("v")).jsonArray
            val ids = sources.map { it.jsonObject.optString("id") }
            require(ids.none { it.isBlank() } && ids.distinct().size == sources.size)
            require(sources.size == if (key == LiveTvKeys.playlists) info.playlistCount else info.epgCount)
        }
        return info
    }

    // Keep local hardware, PIN, VPN, network shares, unrelated account settings and unknown keys out.
    internal fun portable(data: JsonObject): JsonObject = SyncParts.strip(JsonObject(data.filterKeys { key ->
        val base = key.removeSuffix("_all").replace(LiveTvKeys.PROFILE_SUFFIX, "")
        base != LiveTvKeys.networkFolder && key !in LiveTvKeys.SYNC_EXCLUDED &&
            !base.startsWith(MobileSetupSettings.PREFIX) && SyncParts.partOf(base) in setOf(
                SyncPart.LOGINS, SyncPart.FAVORITES, SyncPart.HOME_ROWS, SyncPart.SPORTS, SyncPart.CALENDAR, SyncPart.BEHAVIOR)
    }))

    internal fun apply(
        prefs: LiveTvPreferencesStore, incoming: JsonObject, active: () -> Boolean,
        backup: () -> Boolean = { LiveTvAutoBackups.save("Android TV sync") },
        reload: (Set<String>) -> Unit = LiveTvRepository::reloadAfterSync,
    ): Boolean {
        require(incoming.isNotEmpty())
        var changes: Set<String>? = null
        prefs.editImported { current ->
            val local = LiveTvBackup.exportForSync(current)
            val combined = LiveTvDriveSync.merge(null, local, incoming, false, prefs.removedSourceIds())
            // The TV supplies updates, never a deletion of a Desktop-only source or preference.
            val patch = JsonObject(combined.filterKeys { it in incoming })
            val imported = LiveTvBackup.importInto(current, JsonObject(local + patch))
            val updated = imported.data.filterKeys { it in patch }
            if (updated.all { (key, value) -> current[key] == value }) return@editImported
            check(active() && backup() && active())
            current.putAll(updated)
            changes = imported.changed
        }
        changes?.let(reload)
        return changes != null
    }
}
