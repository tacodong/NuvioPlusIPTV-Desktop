package com.nuvio.app.features.livetv.sync

import com.nuvio.app.features.livetv.data.optString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LiveTvSyncSafetyTest {
    private fun setup(vararg entries: Pair<String, String>) = buildJsonObject {
        for ((key, value) in entries) put(key, buildJsonObject { put("t", "str"); put("v", value) })
    }

    @Test
    fun detectsLossOfFavoritesGroupsAndChannelsInAProfile() {
        val before = setup("favorites_p2" to """["news","sports"]""",
            "custom_groups_p2" to """[{"id":"group","keys":["news","sports"]}]""")
        val fewerFavorites = setup("favorites_p2" to """["news"]""")
        assertTrue(LiveTvCloudSync.losesItems(JsonObject(before.filterKeys { it.startsWith("favorites") }), fewerFavorites))
        val groups = JsonObject(before.filterKeys { it.startsWith("custom_groups") })
        assertTrue(LiveTvCloudSync.losesItems(groups, setup("custom_groups_p2" to "[]")))
        assertTrue(LiveTvCloudSync.losesItems(groups, setup("custom_groups_p2" to """[{"id":"group","keys":["news"]}]""")))
        assertFalse(LiveTvCloudSync.losesItems(before, before))
    }

    @Test
    fun missingRemoteListsAreNotDeletionsAndFirstSyncCombinesFavorites() {
        val local = setup("favorites_p2" to """["news"]""", "custom_groups_p2" to """[{"id":"local","keys":["news"]}]""")
        val merge = LiveTvDriveSync.merge(local, local, setup(), false, emptySet())
        assertEquals(local, merge)
        assertFalse(LiveTvCloudSync.losesItems(local, merge))
        val initial = LiveTvDriveSync.merge(null, local, setup("favorites_p2" to """["sports"]"""), false, emptySet())
        val favorites = (initial["favorites_p2"] as JsonObject).optString("v")
        assertTrue("\"news\"" in favorites && "\"sports\"" in favorites)
        assertFalse(LiveTvCloudSync.losesItems(local, initial))
    }
}
