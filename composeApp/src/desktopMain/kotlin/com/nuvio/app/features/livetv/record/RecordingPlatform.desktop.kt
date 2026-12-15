package com.nuvio.app.features.livetv.record

import com.nuvio.app.features.livetv.LiveTvAlarms
import com.nuvio.app.features.livetv.data.LiveTvDirs
import com.nuvio.app.features.livetv.data.LiveTvFiles
import com.nuvio.app.features.livetv.data.LiveTvPreferences
import com.nuvio.app.features.livetv.stalker.StalkerMediaPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.net.NetworkInterface
import java.text.Normalizer

internal actual object RecordingPlatform {
    private val storage = DesktopRecordingStorage()
    private const val ALARMS = "desktop-recording-alarms.json"
    private val alarms = DesktopRecordingAlarms(
        load = { LiveTvFiles.readSmall(LiveTvDirs.STATE, ALARMS) },
        save = { LiveTvFiles.writeSmall(LiveTvDirs.STATE, ALARMS, it) },
        fire = LiveTvAlarms::fire,
    )

    fun start() = alarms.start()
    /** Every Live TV alarm still waiting (recordings, reminders, sports), read by the menu-bar mode. */
    val queuedAlarms get() = alarms.queued
    fun stopAlarms() = alarms.close()
    fun close() {
        stopAlarms()
        DesktopRecordingSleep.close()
        DesktopRecordingNotifications.close()
    }

    actual fun composeUnicode(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFC)
    actual val available: Boolean get() = true
    actual fun recordingsRoot(): String = runCatching {
        storage.captureRoot(LiveTvPreferences.currentSettings().recordingStorage).absolutePath
    }.getOrDefault("")
    actual fun listRecordingDirs() = storage.directories()
    actual fun readText(path: String) = storage.readText(path)
    actual fun writeText(path: String, text: String) = storage.writeText(path, text)
    actual fun replaceText(path: String, expected: String, text: String) = storage.writeText(path, text, expected)
    actual fun exists(path: String): Boolean = path.isNotBlank() && java.nio.file.Files.exists(File(path).toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)
    actual fun deleteDir(path: String) = storage.delete(path)
    actual fun dirSize(path: String) = storage.dirSize(path)
    actual fun fileSize(path: String) = storage.fileSize(path)
    actual fun usableSpace() = storage.free(recordingsRoot())
    actual fun playUrl(path: String): String = File(path).toPath().toUri().toASCIIString()
    actual fun storageChoices() = desktopRecordingChoices()
    actual fun usableSpaceAt(path: String) = storage.free(path)
    actual fun sameRecordingStorage(a: String, b: String) = storage.sameRoot(a, b)
    actual fun ownsRecordingDirectory(path: String, id: String) = storage.owns(path, id)
    actual suspend fun moveRecording(recording: LiveTvRecording, destinationId: String, current: () -> Boolean,
        progress: (Long, Long) -> Unit, publish: (String) -> Boolean): RecordingMoveResult = withContext(Dispatchers.IO) {
        DesktopRecordingMove(storage).move(recording, destinationId, { ensureActive(); current() }, progress, publish)
    }

    actual suspend fun download(url: String, headers: Map<String, String>, path: String, append: Boolean,
        shouldStop: () -> Boolean, mediaPolicy: StalkerMediaPolicy?, onProgress: (Long) -> Unit) =
        DesktopRecordingHttp.download(url, headers, { storage.writableFile(path) }, append, shouldStop, mediaPolicy, onProgress)
    actual suspend fun fetchText(url: String, headers: Map<String, String>, mediaPolicy: StalkerMediaPolicy?) =
        fetchTextAt(url, headers, mediaPolicy).first
    actual suspend fun fetchTextAt(url: String, headers: Map<String, String>, mediaPolicy: StalkerMediaPolicy?) =
        DesktopRecordingHttp.fetch(url, headers, mediaPolicy)
    actual fun online(): Boolean = runCatching {
        NetworkInterface.getNetworkInterfaces()?.asSequence()?.any { it.isUp && !it.isLoopback && it.inetAddresses.hasMoreElements() } == true
    }.getOrDefault(true)

    actual fun keepAlive(active: Boolean) = DesktopRecordingSleep.setActive(active)
    actual fun scheduleAlarm(id: String, atMs: Long) = alarms.schedule(id, atMs)
    actual fun cancelAlarm(id: String) = alarms.cancel(id)
    actual fun canScheduleExact() = true
    actual fun requestExactAlarms() {}
    // The phone Calendar receipt workflow is not offered on desktop.
    actual fun scheduleCalendarAlarm(id: String, atMs: Long, current: () -> Boolean) = false
    actual fun notificationsAllowed() = DesktopRecordingNotifications.supported
    actual fun notify(id: String, title: String, text: String) = DesktopRecordingNotifications.show(id, title, text, null, false)
    actual fun notifyReminder(id: String, title: String, text: String, openUrl: String?, important: Boolean) =
        DesktopRecordingNotifications.show(id, title, text, openUrl, important)
    actual fun cancelNotification(id: String) = DesktopRecordingNotifications.cancel(id)
}
