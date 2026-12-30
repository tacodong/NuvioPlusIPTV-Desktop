package com.nuvio.app.features.livetv.ui

import com.nuvio.app.features.livetv.model.ChannelGroup
import com.nuvio.app.features.livetv.model.ChannelPlacement
import com.nuvio.app.features.livetv.model.LiveChannel
import kotlin.test.Test
import kotlin.test.assertEquals

class SteppingChannelsTest {
    private fun channel(key: String, group: String = "news") =
        LiveChannel(key, "pl", "Playlist", key, null, null, null, group, group, 1, "http://h/$key.ts")
    private fun section(id: String, vararg channels: LiveChannel, special: Boolean = false) =
        LiveGroupSection(ChannelGroup(id, id, channels.size, special = special), channels.toList())

    private val fox = channel("fox")
    private val cnn = channel("cnn")
    private val ms = channel("ms")
    private val espn = channel("espn", "sports")
    private val recent = section(ChannelGroup.RECENT, cnn, special = true)
    private val favorites = section("favorites", cnn, espn, special = true)
    private val news = section("news", fox, cnn, ms)
    private val sports = section("sports", espn)
    private val sections = listOf(recent, favorites, news, sports)
    private val everything = listOf(fox, cnn, ms, espn)

    private fun stepping(key: String?, picked: String? = null, browsed: String? = null, from: List<LiveGroupSection> = sections) =
        steppingChannels(key, picked, browsed, from) { everything }

    @Test
    fun `recently watched is never what the keys go through`() {
        assertEquals(news.channels, stepping("cnn"))
        assertEquals(news.channels, stepping("cnn", browsed = ChannelGroup.RECENT))
        assertEquals(news.channels, stepping("cnn", picked = ChannelGroup.RECENT))
    }

    @Test
    fun `the keys go on in the group the channel was opened from`() {
        assertEquals(everything, stepping("cnn", browsed = ChannelGroup.ALL))
        assertEquals(favorites.channels, stepping("cnn", browsed = "favorites"))
        assertEquals(news.channels, stepping("cnn", browsed = "news"))
    }

    @Test
    fun `a group picked in the player wins`() {
        assertEquals(favorites.channels, stepping("cnn", picked = "favorites", browsed = ChannelGroup.ALL))
        assertEquals(sports.channels, stepping("cnn", picked = "sports", browsed = "news"))
    }

    @Test
    fun `a channel opened elsewhere uses its own group`() {
        assertEquals(news.channels, stepping("ms", browsed = "sports"))
        assertEquals(sports.channels, stepping("espn", browsed = "gone"))
    }

    @Test
    fun `a copy steps through the group its spot is in`() {
        val copy = channel(ChannelPlacement.keyFor("cnn", "mine"))
        val mine = section("mine", copy, espn)
        assertEquals(mine.channels, stepping(copy.key, from = sections + mine))
    }

    @Test
    fun `an unknown channel starts from the group you were in`() {
        assertEquals(sports.channels, stepping("addon", browsed = "sports"))
        assertEquals(news.channels, stepping(null))
        assertEquals(emptyList(), stepping("cnn", from = listOf(recent)))
    }
}
