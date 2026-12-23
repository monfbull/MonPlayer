package com.nuvio.tv.livetv.sports

import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.sports.probe.sportsProbeChannelRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SportsChannelOrderTest {
    @Test
    fun `a network's own feed is not a local station`() {
        listOf("ABC", "US: ABC HD", "NBC East FHD", "CBS (West)", "FOX USA 4K", "US | FOX 1080p 60fps", "The CW").forEach {
            assertFalse(it, SportsChannelOrder.isLocal(channel(it)))
        }
    }

    @Test
    fun `another channel that starts with a network's name is not a local station`() {
        listOf("FOX Sports 1", "US: FOX News HD", "NBC Sports Bay Area", "CBS Sports Network", "ABC News Live",
            "ESPN", "TNT Sports 4 (1080p50)", "Fox Soccer Plus").forEach {
            assertFalse(it, SportsChannelOrder.isLocal(channel(it)))
        }
    }

    @Test
    fun `a city's station is local`() {
        listOf("ABC 7 New York", "US: FOX 5 Atlanta HD", "NBC 4 (WNBC) New York FHD", "CBS Los Angeles", "FOX WAGA").forEach {
            assertTrue(it, SportsChannelOrder.isLocal(channel(it)))
        }
        assertTrue(SportsChannelOrder.isLocal(channel("KCBS Los Angeles", group = "USA | CBS")))
        assertTrue(SportsChannelOrder.isLocal(channel("Channel 9", group = "US Locals")))
        assertFalse(SportsChannelOrder.isLocal(channel("West Coast Feed", group = "USA | CBS")))
    }

    @Test
    fun `the same stream or the same name is one row, led by the first or the one playing`() {
        fun entry(key: String, name: String, url: String) =
            listOf(ChannelMatch(channel(name).copy(key = key, url = url), 100, "Guide", null, null, false))
        val rows = listOf(entry("a", "US: ESPN 4K", "u1"), entry("b", "US: ESPN FHD", "u2"), entry("c", "US: ESPN", "u3"),
            entry("d", "US: ESPN", "u4"), entry("e", "ESPN 4K fav", "u1"))
        fun keys(playing: String?) = SportsChannelOrder.foldDuplicates(rows, playing).map { row -> row.map { it.channel.key } }
        assertEquals(listOf(listOf("a", "e"), listOf("b"), listOf("c", "d")), keys(null))
        assertEquals(listOf(listOf("e", "a"), listOf("b"), listOf("d", "c")), keys("e").let { it.dropLast(1) + listOf(keys("d").last()) })
        assertEquals(mapOf("a" to 1, "e" to 1),
            SportsChannelOrder.shareResults(rows.flatten().map { it.channel }, mapOf("a" to 1)))
    }

    @Test
    fun `tiers follow the badge`() {
        assertEquals(listOf(4, 3, 2, 1, 0), listOf(2160, 1080, 720, 576, 0).map(SportsChannelOrder::tier))
    }

    @Test
    fun `inside a tier the network's own feed leads and a better tier still beats it`() {
        val names = listOf("FOX 5 Atlanta FHD", "FOX HD", "FOX 2 Detroit HD", "FOX FHD", "FOX 9 Minneapolis 4K", "FOX 32 Chicago")
        val matches = names.map { match(it) }
        val expected = listOf("FOX 9 Minneapolis 4K", "FOX FHD", "FOX 5 Atlanta FHD", "FOX HD", "FOX 2 Detroit HD", "FOX 32 Chicago")
        assertEquals(expected, SportsMatcher.sortMatches(matches, bestFirst = true).map { it.channel.name })
        assertEquals(expected, sportsProbeChannelRows(matches.map(::listOf), emptyMap(), automatic = false).map { it[0].channel.name })
    }

    @Test
    fun `a channel you picked stays first on the page whatever its size`() {
        val picked = match("FOX 2 Detroit HD").copy(score = 200)
        val rows = listOf(match("FOX 4K"), picked, match("FOX FHD")).map(::listOf)
        assertEquals(listOf("FOX 2 Detroit HD", "FOX 4K", "FOX FHD"),
            sportsProbeChannelRows(rows, emptyMap(), automatic = false).map { it[0].channel.name })
    }

    @Test
    fun `local stations after the first few fold away but a pick and what's playing stay`() {
        val locals = (1..6).map { match("FOX $it City$it HD") }
        val picked = match("FOX 40 Pickville HD").copy(score = 200)
        val rows = (listOf(match("FOX HD"), picked) + locals).map(::listOf)
        val playing = locals[5].channel.key
        val hidden = SportsChannelOrder.hiddenLocals(rows, playing)
        assertEquals(locals.subList(SportsChannelOrder.LOCALS_SHOWN, 5).map { it.channel.key }.toSet(), hidden)
        assertTrue(SportsChannelOrder.hiddenLocals(rows.take(4), null).isEmpty())
    }

    @Test
    fun `Stream Finder's station rules`() {
        assertEquals("fox", SportsChannelOrder.localNetwork(channel("AL | Birmingham | FOX 6 WBRC")))
        assertEquals("cbs", SportsChannelOrder.localNetwork(channel("WXYZ 7", group = "USA | Local CBS")))
        assertEquals("local", SportsChannelOrder.localNetwork(channel("WXYZ-TV Springfield", group = "Pluto TV")))
        assertEquals(null, SportsChannelOrder.localNetwork(channel("US: Fox UHD (Event Only)")))
        assertEquals(null, SportsChannelOrder.localNetwork(channel("US: FOX Sports 1 FHD")))
        // The same two letters are a country on other playlists.
        assertEquals(null, SportsChannelOrder.localNetwork(channel("CA | TSN 1")))
    }

    @Test
    fun `a state code in front is not a quality tag and raised letters are`() {
        assertEquals(null, reportedSportsQuality("SD | Rapid City | FOX"))
        assertEquals("HD", reportedSportsQuality("SD | Rapid City | FOX HD")?.label)
        assertEquals("FHD", reportedSportsQuality("US: ESPN \u1DA0\u1D34\u1D30")?.label)
    }

    private fun channel(name: String, group: String = "Sports") =
        LiveChannel(name, "playlist", "Playlist", name, null, null, null, group, group, 1, "https://fixture.invalid/x.ts")

    private fun match(name: String) = ChannelMatch(channel(name), score = 100, how = "Guide", program = null, quality = null, catchup = false)
}
