package com.nuvio.app.features.details

import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MetaDetailsSourceCacheTest {
    private val meta = MetaDetails(id = "tt0106332", type = "movie", name = "霸王别姬")

    @BeforeTest
    fun isolateAppData() {
        System.setProperty("user.home", Files.createTempDirectory("nuvio-meta-cache-test").toString())
        MetaDetailsRepository.clear()
    }

    @AfterTest
    fun clearRepository() {
        MetaDetailsRepository.clear()
    }

    @Test
    fun detailsCachedFromTheCurrentAddonsAreReused() {
        cache(meta, currentSourceFingerprint())

        assertEquals("霸王别姬", MetaDetailsRepository.peek(meta.type, meta.id)?.name)
    }

    @Test
    fun detailsCachedFromOtherAddonsAreDropped() {
        cache(meta.copy(name = "Farewell My Concubine"), "https://v3-cinemeta.strem.io/manifest.json|tmdb=0")

        assertNull(MetaDetailsRepository.peek(meta.type, meta.id))
        assertEquals(emptyMap(), cacheMap())
    }

    private fun currentSourceFingerprint(): String =
        MetaDetailsRepository::class.java.getDeclaredMethod("buildMetaSourceFingerprint")
            .apply { isAccessible = true }
            .invoke(MetaDetailsRepository) as String

    @Suppress("UNCHECKED_CAST")
    private fun cacheMap(): MutableMap<String, Any> =
        MetaDetailsRepository::class.java.getDeclaredField("cachedMetaByRequestKey")
            .apply { isAccessible = true }
            .get(MetaDetailsRepository) as MutableMap<String, Any>

    private fun cache(meta: MetaDetails, sourceFingerprint: String) {
        val entryClass = MetaDetailsRepository::class.java.declaredClasses.single { it.simpleName == "CachedMetaEntry" }
        val entry = entryClass.getDeclaredConstructor(
            MetaDetails::class.java,
            String::class.java,
            MetaDetails::class.java,
            String::class.java,
        ).apply { isAccessible = true }
            .newInstance(meta, sourceFingerprint, null, null)
        cacheMap()["${meta.type}:${meta.id}"] = entry
    }
}
