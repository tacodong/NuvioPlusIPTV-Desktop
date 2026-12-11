package com.nuvio.app.features.sharing

import com.nuvio.app.core.storage.DesktopStorage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import java.nio.file.Files
import kotlin.test.*

class DesktopSharingStoreTest {
    private val directory = Files.createTempDirectory("desktop-sharing-test")
    private val stores = mutableMapOf<String, DesktopStorage.Store>()
    private var roster = mapOf(1 to "main-id", 2 to "second-id")
    private val adapter = DesktopSharingStore(::store, { roster }, { 1 })

    private fun store(file: String) = stores.getOrPut(file) { DesktopStorage.Store(directory.resolve("$file.properties")) }
    private fun field(owner: String, key: String) = SharingCatalog.byId.getValue("native:$owner/$key")

    @BeforeTest fun setUp() = SharingPolicy.install(null) { true }

    @AfterTest fun tearDown() {
        SharingPolicy.install(null) { true }
        directory.toFile().deleteRecursively()
    }

    @Test fun nativeTypesRoundTripWithoutGuessingStringTypes() {
        val examples = mapOf<String, Any>(
            "b" to true, "i" to Int.MIN_VALUE, "l" to Long.MAX_VALUE,
            "f" to -0.0f, "str" to "false\n[\"x\"]", "s" to setOf("b", "a,\"é\""),
        )
        val file = store("codec")
        for ((type, value) in examples) file.putString(type, DesktopSharingValues.encode(SharingValue.encode(value), type))
        val reopened = DesktopStorage.Store(directory.resolve("codec.properties"))
        for ((type, value) in examples) {
            assertEquals(SharingValue.encode(value), DesktopSharingValues.decode(reopened.getString(type)!!, type))
        }
        assertEquals(Long.MAX_VALUE.toString(), reopened.getString("l"))
        assertEquals(examples.getValue("str") as String, reopened.getString("str"))
        assertEquals(setOf("b", "a,\"é\""), reopened.getStringSet("s"))
    }

    @Test fun sharingRoutesNativeReadsAndWritesAndKeepsPrivateKeys() {
        val theme = field("nuvio_theme_settings", "selected_theme")
        val prefs = store("nuvio_theme_settings")
        prefs.putString("selected_theme_1", "dark")
        prefs.putString("selected_theme_2", "light")
        assertEquals(mapOf(theme.id to SharingValue.encode("light")), adapter.read(2, listOf(theme)))
        adapter.write(1, listOf(theme), adapter.read(1, listOf(theme)), shared = true)
        SharingPolicy.saveNow(SharingPolicy.current.withScope(theme, 1, SharingScope.ALL_PROFILES))
        assertEquals("dark", prefs.getString("selected_theme_2"))
        prefs.putString("selected_theme_2", "blue")
        assertEquals("blue", prefs.getRawString("selected_theme_all"))
        assertEquals("blue", prefs.getString("selected_theme_1"))
        assertEquals("light", prefs.getRawString("selected_theme_2"))
        adapter.forgetProfile(2)
        assertNull(prefs.getRawString("selected_theme_2"))
        assertEquals("blue", prefs.getRawString("selected_theme_all"))
    }

    @Test fun sharedJsonLeafUsesDesktopAliasWithoutMovingSiblings() {
        val leaf = SharingCatalog.byOwner.getValue("native:nuvio_home_catalog_settings").first { it.path.size == 1 }
        val key = leaf.path.single()
        val prefs = store("nuvio_home_catalog_settings")
        prefs.putString("home_catalog_settings_1", """{"$key":true,"marker":"main"}""")
        prefs.putString("home_catalog_settings_2", """{"$key":false,"marker":"second"}""")
        adapter.write(1, listOf(leaf), adapter.read(1, listOf(leaf)), shared = true)
        SharingPolicy.saveNow(SharingPolicy.current.withScope(leaf, 1, SharingScope.ALL_PROFILES))
        assertEquals(Json.parseToJsonElement("""{"$key":true,"marker":"second"}"""),
            Json.parseToJsonElement(prefs.getString("home_catalog_settings_2")!!))
        prefs.putString("home_catalog_settings_2", """{"$key":false,"marker":"changed"}""")
        assertEquals(Json.parseToJsonElement("""{"$key":false,"marker":"main"}"""),
            Json.parseToJsonElement(prefs.getString("home_catalog_settings_1")!!))
        assertEquals(Json.parseToJsonElement("""{"$key":false,"marker":"changed"}"""),
            Json.parseToJsonElement(prefs.getRawString("home_catalog_settings_2")!!))
        assertNull(prefs.getRawString("catalog_settings_payload_2"))
    }

    @Test fun backupRestoresSharedAndPrivateValuesButNotReusedProfileSlots() {
        val theme = field("nuvio_theme_settings", "selected_theme")
        val amo = field("nuvio_theme_settings", "amoled_enabled")
        val prefs = store("nuvio_theme_settings")
        prefs.putString("selected_theme_2", "42")
        adapter.write(1, listOf(amo), mapOf(amo.id to SharingValue.encode(true)), shared = true)
        SharingPolicy.saveNow(SharingPolicy.current.withScope(amo, 1, SharingScope.ALL_PROFILES))
        val exported = adapter.export(backup = true)
        assertEquals(JsonPrimitive("str"), exported[SharingTransfer.wire(theme, 2)]?.let { (it as kotlinx.serialization.json.JsonObject)["t"] })
        prefs.putString("selected_theme_2", "overwritten")
        prefs.putBoolean("amoled_enabled_all", false)
        adapter.restore(exported, backup = true)
        assertEquals("42", prefs.getString("selected_theme_2"))
        assertEquals(true, prefs.getBoolean("amoled_enabled_2"))
        roster = mapOf(1 to "main-id", 2 to "new-second-id")
        prefs.putString("selected_theme_2", "new profile")
        adapter.restore(exported, backup = true)
        assertEquals("new profile", prefs.getString("selected_theme_2"))
    }
}
