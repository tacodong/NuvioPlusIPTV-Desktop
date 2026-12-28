package com.nuvio.app.core.storage

import com.nuvio.app.core.build.DesktopAppCopy
import co.touchlab.kermit.Logger
import com.nuvio.app.features.sharing.DesktopSharingKeys
import com.nuvio.app.features.sharing.SharingPlatform
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.Locale
import java.util.Properties
import kotlin.io.path.exists

internal object DesktopStorage {
    private val json = Json { ignoreUnknownKeys = true }
    private val log = Logger.withTag("DesktopStorage")
    private val stores = mutableMapOf<String, Store>()

    val appDataDir by lazy { resolveAppDataDir() }
    val accounts by lazy { DesktopAccounts(appDataDir) }
    val legacyImageCacheDir: Path
        get() = Paths.get(System.getProperty("java.io.tmpdir")).resolve(DesktopAppCopy.name("coil3_desktop_image_cache"))

    private val directories by lazy {
        val cache = runCatching { resolveCacheDir().also { Files.createDirectories(it) } }
            .getOrElse {
                Paths.get(System.getProperty("java.io.tmpdir")).resolve(DesktopAppCopy.name("nuvio-cache"))
                    .also { Files.createDirectories(it) }
            }
        DesktopAccountDirectories(appDataDir, cache, legacyImageCacheDir)
    }

    val rootDir: Path by lazy {
        directories.data(accounts.currentId).also { Files.createDirectories(it) }
    }

    val cacheDir: Path by lazy {
        directories.cache(accounts.currentId).also { Files.createDirectories(it) }
    }

    fun store(name: String): Store = synchronized(stores) {
        stores.getOrPut(name) { Store(rootDir.resolve("$name.properties"), name) }
    }

    fun acquireInstanceLock() = lockDesktopAccountStorage(appDataDir)

    fun completePendingSignOut() {
        accounts.completeSignOut { directories.wipe(it) }
    }

    fun wipe() {
        synchronized(stores) {
            stores.values.forEach(Store::clearInMemory)
            stores.clear()
        }
        directories.wipe(accounts.currentId)
    }

    private fun resolveAppDataDir(): Path {
        val osName = System.getProperty("os.name").orEmpty().lowercase(Locale.ROOT)
        val userHome = Paths.get(System.getProperty("user.home").orEmpty())
        return when {
            osName.contains("mac") -> userHome.resolve(DesktopAppCopy.name("Library/Application Support/Nuvio+IPTV"))
            osName.contains("win") -> {
                val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
                (appData?.let(Paths::get) ?: userHome.resolve("AppData/Roaming")).resolve(DesktopAppCopy.name("Nuvio+IPTV"))
            }
            else -> {
                val xdgConfig = System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() }
                (xdgConfig?.let(Paths::get) ?: userHome.resolve(".config")).resolve(DesktopAppCopy.name("nuvio-iptv"))
            }
        }
    }

    private fun resolveCacheDir(): Path {
        val osName = System.getProperty("os.name").orEmpty().lowercase(Locale.ROOT)
        val userHome = Paths.get(System.getProperty("user.home").orEmpty())
        return when {
            osName.contains("mac") -> userHome.resolve(DesktopAppCopy.name("Library/Caches/Nuvio+IPTV"))
            osName.contains("win") -> {
                val localAppData = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
                (localAppData?.let(Paths::get) ?: userHome.resolve("AppData/Local")).resolve("${DesktopAppCopy.name("Nuvio+IPTV")}/Cache")
            }
            else -> {
                val xdgCache = System.getenv("XDG_CACHE_HOME")?.takeIf { it.isNotBlank() }
                (xdgCache?.let(Paths::get) ?: userHome.resolve(".cache")).resolve(DesktopAppCopy.name("nuvio-iptv"))
            }
        }
    }

    internal class Store(
        private val file: Path,
        private val name: String = file.fileName.toString().removeSuffix(".properties"),
    ) {
        private val lock = Any()
        private val properties = Properties()
        private var loaded = false

        fun keys(): Set<String> = synchronized(lock) {
            ensureLoaded()
            properties.stringPropertyNames()
        }

        fun contains(key: String): Boolean = getString(key) != null

        fun getString(key: String): String? {
            val route = DesktopSharingKeys.route(name, key)
            return synchronized(lock) {
                ensureLoaded()
                route.read(properties::getProperty)
            }
        }

        fun putString(key: String, value: String?) = editRouted(listOf(key), value)

        private fun editRouted(keys: Iterable<String>, value: String?) {
            val routes = keys.map { DesktopSharingKeys.route(name, it) }
            updateRaw { read ->
                val updates = linkedMapOf<String, String?>()
                for (route in routes) {
                    updates.putAll(route.write(value) { if (it in updates) updates[it] else read(it) })
                }
                updates
            }
        }

        fun getRawString(key: String): String? = synchronized(lock) {
            ensureLoaded()
            properties.getProperty(key)
        }

        /** Change a group of physical keys in one file write, bypassing profile routing. */
        fun updateRaw(strict: Boolean = false, updates: ((String) -> String?) -> Map<String, String?>) {
            val changed = synchronized(lock) {
                ensureLoaded()
                val edits = updates(properties::getProperty).filter { (key, value) -> properties.getProperty(key) != value }
                val previous = if (strict) edits.keys.associateWith(properties::getProperty) else emptyMap()
                for ((key, value) in edits) setRaw(key, value)
                if (edits.isNotEmpty()) {
                    val result = persist()
                    if (strict && result.isFailure) {
                        for ((key, value) in previous) setRaw(key, value)
                        throw IllegalStateException("Settings could not be saved.", result.exceptionOrNull())
                    }
                }
                edits.keys
            }
            if (changed.isNotEmpty()) SharingPlatform.storeChanged(name, changed)
        }

        internal fun rawGet(key: String): String? = getRawString(key)

        /**
         * Edits the physical keys as one map. The edit is all or nothing: [guard] runs just before saving and
         * may throw to abandon it, and a failed save throws and leaves the previous values in place.
         */
        internal fun editRaw(guard: () -> Unit = {}, write: (MutableMap<String, String>) -> Unit): Boolean {
            var edited = false
            updateRaw(strict = true) { read ->
                val previous = keys().mapNotNull { key -> read(key)?.let { key to it } }.toMap()
                val next = previous.toMutableMap().also(write)
                edited = previous != next
                if (edited) guard()
                (previous.keys + next.keys).filter { previous[it] != next[it] }.associateWith { next[it] }
            }
            return edited
        }

        private fun setRaw(key: String, value: String?) {
            if (value == null) properties.remove(key) else properties.setProperty(key, value)
        }

        fun getBoolean(key: String): Boolean? =
            getString(key)?.toBooleanStrictOrNull()

        fun putBoolean(key: String, value: Boolean) {
            putString(key, value.toString())
        }

        fun getInt(key: String): Int? =
            getString(key)?.toIntOrNull()

        fun putInt(key: String, value: Int) {
            putString(key, value.toString())
        }

        fun getFloat(key: String): Float? =
            getString(key)?.toFloatOrNull()

        fun putFloat(key: String, value: Float) {
            putString(key, value.toString())
        }

        fun getStringSet(key: String): Set<String>? =
            getString(key)?.let { payload ->
                runCatching { json.decodeFromString<List<String>>(payload).toSet() }.getOrNull()
            }

        fun putStringSet(key: String, values: Set<String>) {
            putString(key, json.encodeToString(values.toList()))
        }

        fun remove(key: String) = putString(key, null)

        /** Removes every physical key of this store in one write. */
        fun clear() = updateRaw { properties.stringPropertyNames().associateWith { null } }

        fun removeAll(keys: Iterable<String>) = editRouted(keys, null)

        fun clearInMemory() = synchronized(lock) {
            properties.clear()
            loaded = false
        }

        private fun ensureLoaded() {
            if (loaded) return
            loaded = true
            properties.clear()
            if (!file.exists()) return
            runCatching {
                Files.newInputStream(file).use { input ->
                    properties.load(input)
                }
            }
        }

        private fun persist(): Result<Unit> =
            runCatching {
                DesktopCache.writeAtomically(file) { pending ->
                    Files.newOutputStream(pending).use { output ->
                        properties.store(output, "Nuvio desktop preferences")
                    }
                }
            }.onFailure { error -> log.w(error) { "could not save ${file.fileName}" } }
    }
}
