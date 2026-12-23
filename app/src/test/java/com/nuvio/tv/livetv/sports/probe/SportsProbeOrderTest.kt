package com.nuvio.tv.livetv.sports.probe

import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.sports.ChannelMatch
import com.nuvio.tv.livetv.sports.SportsChannelSort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class SportsProbeOrderTest {
    @Test
    fun `working leads uncertain stays in original order and unavailable trails`() {
        val states = listOf(null, SportsProbeStatus.UNAVAILABLE, SportsProbeStatus.CHECKING,
            SportsProbeStatus.WORKING, SportsProbeStatus.PROTECTED, SportsProbeStatus.DEFERRED,
            SportsProbeStatus.UNVERIFIED, SportsProbeStatus.QUEUED, SportsProbeStatus.WORKING,
            SportsProbeStatus.UNAVAILABLE)
        val matches = states.indices.map { match("source-$it") }
        val checks = states.mapIndexedNotNull { i, status ->
            status?.let { matches[i].channel.key to SportsProbeResult(it, playbackVerified = i == 8) }
        }.toMap()
        val original = matches.chunked(2)
        val actual = sportsProbeChannelRows(original, checks, automatic = true).flatten()
        assertEquals(listOf(3, 8, 0, 2, 4, 5, 6, 7, 1, 9).map { matches[it] }, actual)
        actual.forEach { assertSame(matches.single { m -> m.channel.key == it.channel.key }, it) }
        assertEquals(matches, original.flatten())
    }

    @Test
    fun `off keeps original folded rows and ignores cached health`() {
        val first = match("preferred")
        val copy = match("copy")
        val original = listOf(listOf(first, copy), listOf(match("another")))
        val checks = mapOf(first.channel.key to SportsProbeResult(SportsProbeStatus.UNAVAILABLE),
            copy.channel.key to SportsProbeResult(SportsProbeStatus.WORKING))
        assertEquals(original.flatten(), sportsProbeChannelRows(original, checks, automatic = false).flatten())
        assertSame(original, sportsProbeChannelRows(original, checks, automatic = false, bestChannelFirst = false))
    }

    @Test
    fun `actual backup switch moves only the failed copy below preferred channels`() {
        val failed = match("preferred").copy(score = 200)
        val sibling = match("sibling")
        val other = match("another")
        val groups = listOf(listOf(failed, sibling), listOf(other))
        val ranking = SportsChannelSort.from(LiveTvSettings(backupSourceOrder = "preferred\nsibling\nanother"))
        val unavailable = SportsProbeResult(SportsProbeStatus.UNAVAILABLE)
        val checks = mapOf(failed.channel.key to unavailable)
        assertEquals(listOf(sibling, other, failed), sportsProbeChannelRows(groups, checks, automatic = true,
            channelSort = ranking).flatten())

        val failedOver = checks + (failed.channel.key to unavailable.copy(failedOver = true))
        assertEquals(listOf(listOf(sibling), listOf(other), listOf(failed)),
            sportsProbeChannelRows(groups, failedOver, automatic = true, channelSort = ranking))
    }

    @Test
    fun `with checks off actual backup switch still demotes the failed copy and leaves other copies folded`() {
        val failed = match("failure")
        val sibling = match("sibling")
        val anotherCopy = match("another-copy")
        val other = match("independent")
        val groups = listOf(listOf(failed, sibling, anotherCopy), listOf(other))
        val checks = mapOf(failed.channel.key to SportsProbeResult(SportsProbeStatus.UNAVAILABLE, failedOver = true),
            other.channel.key to SportsProbeResult(SportsProbeStatus.UNAVAILABLE))

        assertEquals(listOf(listOf(sibling, anotherCopy), listOf(other), listOf(failed)),
            sportsProbeChannelRows(groups, checks, automatic = false, bestChannelFirst = false))
    }

    @Test
    fun `result changes never borrow another copy's health or break original tie order`() {
        val preferred = match("preferred")
        val copy = match("copy")
        val groups = listOf(listOf(preferred, copy, preferred))
        val copyOnly = mapOf(copy.channel.key to SportsProbeResult(SportsProbeStatus.WORKING))
        assertEquals(listOf(copy, preferred), sportsProbeChannelRows(groups, copyOnly, true).flatten())
        val bothWorking = copyOnly + (preferred.channel.key to SportsProbeResult(SportsProbeStatus.WORKING))
        assertEquals(listOf(preferred, copy), sportsProbeChannelRows(groups, bothWorking, true).flatten())
        assertEquals(listOf(preferred, copy), sportsProbeChannelRows(groups, emptyMap(), true).flatten())
    }

    @Test
    fun `working feeds sort by size then fps and failed UHD stays last`() {
        val sources = listOf("TNT Sports 4 (1080p50)", "TNT Sports 4 (720p25)", "TNT Sports 4 (1080p25)",
            "4K", "Unknown", "720p25").map(::match)
        val checks = sources.mapIndexed { i, source ->
            val result = when (i) {
                0 -> SportsProbeResult(SportsProbeStatus.WORKING, 1280, 720, frameRate = 25f)
                1 -> SportsProbeResult(SportsProbeStatus.WORKING, 1920, 1080, frameRate = 50f)
                3 -> SportsProbeResult(SportsProbeStatus.UNAVAILABLE)
                else -> SportsProbeResult(SportsProbeStatus.WORKING)
            }
            source.channel.key to result
        }.toMap()
        val groups = sources.map(::listOf)
        assertEquals(listOf(1, 2, 0, 5, 4, 3).map(sources::get),
            sportsProbeChannelRows(groups, checks, automatic = true).flatten())
        assertEquals(listOf(0, 1, 2, 4, 5, 3).map(sources::get),
            sportsProbeChannelRows(groups, checks, automatic = true, bestChannelFirst = false).flatten())
    }

    @Test
    fun `each advertised quality is individually selectable without an active check`() {
        val low = match("TNT 4 (480p25)")
        val high = match("TNT 4 (1080p50)")
        val other = match("Other (720p25)")
        val groups = listOf(listOf(other), listOf(low, high))
        assertEquals(listOf(listOf(high), listOf(other), listOf(low)), sportsProbeChannelRows(groups, emptyMap(), false))
        assertSame(groups, sportsProbeChannelRows(groups, emptyMap(), false, bestChannelFirst = false))
    }

    @Test
    fun `badge distinguishes reported and measured values including partial checks`() {
        val source = match("TNT 4 (1080p50)")
        val reported = sportsRowQuality(source, null)!!
        assertEquals("1080p50", reported.label)
        assertEquals("Reported", reported.source)
        val sizeOnly = SportsProbeResult(SportsProbeStatus.WORKING, 1920, 1080)
        val partial = sportsRowQuality(source, sizeOnly)!!
        assertEquals("1920×1080", partial.label)
        assertEquals("50 fps reported", partial.source)
        assertEquals(50f, partial.frameRate, 0f)
        val mismatch = sportsRowQuality(source, sizeOnly.copy(height = 720))!!
        assertEquals(0f, mismatch.frameRate, 0f)
        assertEquals("Measured", mismatch.source)
        val measured = sportsRowQuality(source, sizeOnly.copy(frameRate = 29.97f))!!
        assertEquals("1920×1080 · 29.97 fps", measured.label)
        assertEquals("Measured", measured.source)
        val saved = sportsRowQuality(source.copy(quality = "SD"), null)!!
        assertEquals("SD", saved.label)
        assertEquals("Saved", saved.source)
        assertEquals(null, sportsRowQuality(match("Unknown"), null))
    }

    @Test
    fun `the right game comes before quality and checked comes before unchecked`() {
        val golf = match("golf 4K").copy(score = 60)
        val maybe = match("maybe 4K").copy(score = 60)
        val sureUnchecked = match("sure 4K")
        val sureWorks = match("sure 1080p50")
        val broken = match("broken 4K")
        val groups = listOf(golf, maybe, sureUnchecked, sureWorks, broken).map(::listOf)
        val works = SportsProbeResult(SportsProbeStatus.WORKING, 1920, 1080)
        val checks = mapOf(golf.channel.key to works, sureWorks.channel.key to works,
            broken.channel.key to SportsProbeResult(SportsProbeStatus.UNAVAILABLE))
        val likelihood = mapOf(golf.channel.key to 2, maybe.channel.key to 1)
        listOf(null, SportsChannelSort.from(LiveTvSettings(backupQualityOrder = "4K,FHD"))).forEach { sort ->
            assertEquals(listOf(sureWorks, sureUnchecked, maybe, golf, broken), sportsProbeChannelRows(
                groups, checks, automatic = true, channelSort = sort, likelihood = likelihood).flatten())
        }
    }

    @Test
    fun `with nothing checked the list still goes by the game, then the stated picture`() {
        val golf = match("US: GOLF 4K"); val hd = match("US: NHL HD"); val fhd = match("US: NHL FHD"); val maybe = match("US: ESPN 4K")
        val likelihood = mapOf(golf.channel.key to 2, maybe.channel.key to 1)
        assertEquals(listOf(fhd, hd, maybe, golf),
            sportsGameChannelRows(listOf(golf, maybe, hd, fhd).map(::listOf), emptyMap(), false, true, null, likelihood).flatten())
    }

    @Test
    fun `the summary counts what was checked`() {
        val works = SportsProbeResult(SportsProbeStatus.WORKING)
        val down = SportsProbeResult(SportsProbeStatus.UNAVAILABLE)
        val waiting = SportsProbeResult(SportsProbeStatus.QUEUED)
        assertEquals(null, checkSummary(listOf(null, null), 0L))
        assertEquals("Checking: 1 of 3 done", checkSummary(listOf(works, waiting, null), 0L)?.first)
        assertEquals("2 of 3 checked · 1 works", checkSummary(listOf(works, down, null), 0L)?.first)
        assertEquals("All 2 checked · 2 work", checkSummary(listOf(works, works), 0L)?.first)
    }

    @Test
    fun `checks start with the likely game then the best stated picture`() {
        val list = listOf("golf 4K", "sd SD", "plain", "hd 720p", "full 1080p", "big 4K").map(::match)
        val golf = mapOf("golf 4K" to 2)
        assertEquals(listOf("big 4K", "full 1080p", "plain", "hd 720p", "sd SD", "golf 4K"), sportsCheckOrder(list, golf))
        assertEquals(list.map { it.channel.key }.toSet() - "golf 4K", sportsLikelyChannels(list, golf))
    }

    private fun match(key: String) = ChannelMatch(
        LiveChannel(key, key, key, key, null, null, null, key, "Sports", 1, "https://fixture.invalid/$key.ts"),
        score = 100, how = "Guide", program = null, quality = null, catchup = false,
    )
}
