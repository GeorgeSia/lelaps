package eu.lelaps.core.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PacksTest {
    private val regionJson =
        """
        {"type":"region","country":"GR","version":1,"issuedAt":"2026-12-10","callingCode":"+30",
         "languages":["el"],"contacts":{"police":{"name":{"en":"Police"},"phone":"100"}},
         "scamPatterns":[
           {"id":"known","category":"bank","any":["x"]},
           {"id":"future","category":"something_new","any":["y"]}
         ],
         "brands":[{"name":"ΔΕΗ","domains":["dei.gr"],"phone":"11770","ibanCountries":["GR"]}]}
        """.trimIndent()

    @Test
    fun `a pattern with an unknown category is skipped, not the whole pack`() {
        val pack = PackCodec.decodeRegion(regionJson.encodeToByteArray())
        assertEquals(listOf("known"), pack.scamPatterns.map { it.id })
    }

    @Test
    fun `brands carry an official phone and the countries of their bank accounts`() {
        val brand = PackCodec.decodeRegion(regionJson.encodeToByteArray()).brands.single()
        assertEquals("11770", brand.phone)
        assertEquals(listOf("GR"), brand.ibanCountries)
        val plain = Brand("ACS", listOf("acscourier.net"))
        assertNull(plain.phone)
        assertEquals(emptyList<String>(), plain.ibanCountries)
    }

    @Test
    fun `patterns survive an encode and decode round trip`() {
        val p = ScamPattern("p", PatternCategory.BANK, "en", listOf("a"), listOf("b"), 3)
        val global = GlobalPack(type = "global", version = 1, issuedAt = "x", scamPatterns = listOf(p))
        assertEquals(listOf(p), PackCodec.decodeGlobal(PackCodec.encodeGlobal(global)).scamPatterns)
    }
}
