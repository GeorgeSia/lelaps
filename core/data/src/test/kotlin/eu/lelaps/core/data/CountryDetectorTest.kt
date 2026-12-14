package eu.lelaps.core.data

import eu.lelaps.core.data.country.CallingCodes
import eu.lelaps.core.data.country.CountryDetector
import eu.lelaps.core.data.country.SupportedCountries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    fun `a country without its own pack keeps its own code`() {
        val d = CountryDetector(simCountry = { "de" }, networkCountry = { null })
        assertEquals("DE", d.country(null))
    }

    @Test
    fun `no country at all uses Greece`() {
        assertEquals("GR", CountryDetector({ null }, { null }, { "" }).country(null))
    }

    @Test
    fun `calling code comes from the country`() {
        assertEquals("+49", CallingCodes.of("DE"))
        assertEquals("+44", CallingCodes.of("gb"))
        assertEquals("+30", CallingCodes.of("GR"))
        assertNull(CallingCodes.of("XX"))
    }

    @Test
    fun `country list holds every EU country and the UK`() {
        assertEquals(28, SupportedCountries.all.size)
        assertTrue("DE" in SupportedCountries.all && "GB" in SupportedCountries.all && "GR" in SupportedCountries.all)
    }
}
