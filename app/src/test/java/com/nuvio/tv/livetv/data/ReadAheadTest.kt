package com.nuvio.tv.livetv.data

import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

class ReadAheadTest {
    @Test fun everythingIsStoredInOrderOnTheCallingThread() {
        val here = Thread.currentThread()
        val stored = ArrayList<Int>()
        val result = ReadAhead.run<Int, String>(4, read = { hand ->
            assertNotSame(here, Thread.currentThread())
            repeat(5_000) { hand(it) }
            "done"
        }) { assertSame(here, Thread.currentThread()); stored += it }
        assertEquals("done", result)
        assertEquals(List(5_000) { it }, stored)
    }

    @Test fun aSlowStoreHoldsTheReadingUp() {
        val handed = AtomicInteger()
        var most = 0
        var stored = 0
        ReadAhead.run<Int, Unit>(3, read = { hand -> repeat(60) { hand(it); handed.incrementAndGet() } }) {
            Thread.sleep(2)
            most = maxOf(most, handed.get() - stored)
            stored++
        }
        assertEquals(60, stored)
        assertTrue(most <= 5, "held $most")
    }

    @Test fun aFailedReadIsThrownAfterWhatCameBeforeIt() {
        val stored = ArrayList<Int>()
        val e = assertFailsWith<IllegalStateException> {
            ReadAhead.run<Int, Unit>(8, read = { hand -> hand(1); hand(2); error("broken") }) { stored += it }
        }
        assertEquals("broken", e.message)
        assertEquals(listOf(1, 2), stored)
    }

    @Test fun aFailedStoreStopsTheReadingAndIsThrown() {
        var reader: Thread? = null
        val e = assertFailsWith<java.io.IOException> {
            ReadAhead.run<Int, Unit>(2, read = { hand -> reader = Thread.currentThread(); var n = 0; while (true) hand(n++) }) {
                if (it == 10) throw java.io.IOException("storage full")
            }
        }
        assertEquals("storage full", e.message)
        assertFalse(reader!!.isAlive)
    }
}
