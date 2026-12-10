package com.nuvio.app.features.trakt

import kotlin.test.Test
import kotlin.test.assertEquals

class TraktPersonalListRanksTest {
    @Test fun mapsOnlyNumericPersonalListKeysInRequestedOrder() {
        assertEquals(listOf(8L, 3L, 41L), traktPersonalListRanks(listOf(
            "trakt:list:8", "trakt:watchlist", "trakt:list:3", "trakt:list:slug", "trakt:list:8",
            "41", "trakt:list:41", "trakt:list:0", "trakt:list:-1",
        )))
    }
}
