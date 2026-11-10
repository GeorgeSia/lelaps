package eu.lelaps.core.data

import eu.lelaps.core.data.country.CountryDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CountryDetectorTest {
    @Test
    fun `greek sim gives GR`() {
        val d = CountryDetector(simCountry = { "gr" }, networkCountry = { "de" }, localeCountry = { "US" })
        assertEquals("GR", d.detect(null))
    }

    @Test
    fun `override wins over sim`() {
        val d = CountryDetector(simCountry = { "gr" }, networkCountry = { null })
        assertEquals("GB", d.detect("gb"))
    }

    @Test
    fun `no sim uses network then locale`() {
        assertEquals("GB", CountryDetector({ "" }, { "gb" }, { "US" }).detect(null))
        assertEquals("US", CountryDetector({ null }, { null }, { "US" }).detect(null))
        assertNull(CountryDetector({ null }, { null }, { "" }).detect(null))
    }

    @Test
    fun `unsupported country falls back to Greek pack`() {
        val d = CountryDetector(simCountry = { "gb" }, networkCountry = { null })
        assertEquals("GR", d.packCountry(null))
    }
}
