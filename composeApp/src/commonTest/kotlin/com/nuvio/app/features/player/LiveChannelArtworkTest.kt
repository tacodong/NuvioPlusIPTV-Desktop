package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LiveChannelArtworkTest {
    private val logos = mapOf("news" to "news.png", "sports" to "sports.png")

    private fun artwork(current: String?) = liveChannelArtwork(current, "news", "opened.png") { logos[it] }

    @Test
    fun theOpenedChannelKeepsItsArtwork() {
        assertEquals("opened.png", artwork("news"))
        assertEquals("opened.png", artwork(null))
    }

    @Test
    fun aSwitchedChannelShowsItsOwnLogo() = assertEquals("sports.png", artwork("sports"))

    @Test
    fun aSwitchedChannelWithoutALogoDoesNotKeepTheOldOne() = assertNull(artwork("movies"))
}
