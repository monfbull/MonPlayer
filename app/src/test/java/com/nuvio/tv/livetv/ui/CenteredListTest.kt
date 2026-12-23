package com.nuvio.tv.livetv.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class CenteredListTest {
    @Test fun `the highlight stays in the middle except near the ends`() {
        // 20 rows, 7 on screen: the highlight's place on screen as it goes down the list.
        val places = (0 until 20).map { it - centeredTop(it, 20, 7) }
        assertEquals(listOf(0, 1, 2) + List(14) { 3 } + listOf(4, 5, 6), places)
    }

    @Test fun `a list that fits never scrolls`() {
        (0 until 5).forEach { assertEquals(0, centeredTop(it, 5, 7)) }
        assertEquals(0, centeredTop(0, 0, 7))
        assertEquals(4, centeredTop(4, 9, 1))
    }
}
