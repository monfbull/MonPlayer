package com.nuvio.tv.livetv.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CountryFlagsTest {
    @Test
    fun `categories that name a country get its flag`() {
        assertEquals("us", countryFlagCode("US | Sports"))
        assertEquals("gb", countryFlagCode("UK: Entertainment"))
        assertEquals("ma", countryFlagCode("Moroccan Sports"))
        assertEquals("za", countryFlagCode("Sports South Africa"))
        assertEquals("de", countryFlagCode("Cinema - DE"))
    }

    @Test
    fun `other categories get none`() {
        for (title in listOf("", "NFL", "TV Shows", "HD Movies", "NFL IN HD", "OUT OF MARKET", "Georgia Locals", "24/7")) assertNull(title, countryFlagCode(title))
    }
}
