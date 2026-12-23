package com.nuvio.tv.livetv.data

import com.nuvio.tv.livetv.data.RefreshProgress.Step
import kotlin.test.*

class RefreshProgressTest {
    @Test fun runsThroughTheStepsAndNeverGoesBack() {
        val p = RefreshProgress()
        assertNull(p.percent)
        p.start(*Step.values())
        assertEquals(0, p.percent)
        p.part(Step.PLAYLISTS, 0, 2); p.within(50, 100); assertEquals(5, p.percent)
        p.part(Step.PLAYLISTS, 1, 2); assertEquals(10, p.percent)
        p.part(Step.READING, 0, 2); assertEquals(55, p.percent)
        p.within(50, 100); assertEquals(65, p.percent)
        p.part(Step.READING, 0, 2); p.within(1, 100); assertEquals(65, p.percent)
        p.stop(); assertNull(p.percent)
    }

    @Test fun unknownOrWrongTotalsAreHarmless() {
        val p = RefreshProgress()
        p.within(5, 10); assertNull(p.percent)
        p.start(Step.READING, Step.FINISHING)
        p.part(Step.READING); p.within(5, null); p.within(5, 0); assertEquals(0, p.percent)
        p.within(500, 100); assertTrue(p.percent!! in 87..88)
        p.part(Step.PLAYLISTS); assertTrue(p.percent!! in 87..88)
    }

    @Test fun statusLineAddsThePercentage() {
        assertEquals("Reading guide… 38%", LiveTvStatus(message = "Reading guide…", percent = 38).line)
        assertEquals("Downloading… 5 MB · 38%", LiveTvStatus(message = "Downloading… 5 MB", percent = 38).line)
        assertEquals("Updating guide…", LiveTvStatus(message = "Updating guide…").line)
        assertNull(LiveTvStatus(percent = 38).line)
    }
}
