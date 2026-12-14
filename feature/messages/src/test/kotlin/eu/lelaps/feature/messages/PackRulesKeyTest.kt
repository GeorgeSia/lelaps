package eu.lelaps.feature.messages

import eu.lelaps.core.data.rules.Rules
import eu.lelaps.core.rules.Contact
import eu.lelaps.core.rules.Contacts
import eu.lelaps.core.rules.RegionPack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PackRulesKeyTest {
    private fun pack(
        country: String,
        version: Long,
    ) = RegionPack(
        type = "region",
        country = country,
        version = version,
        issuedAt = "2026-12-14",
        callingCode = "+00",
        languages = listOf("en"),
        contacts = Contacts(police = Contact(mapOf("en" to "Police"))),
    )

    @Test
    fun `packs of two countries with the same version get their own patterns`() {
        val germany = Rules("DE", pack("DE", 2026121401), null)
        val france = Rules("FR", pack("FR", 2026121401), null)
        assertNotEquals(MessageAnalyzer.packKey(germany), MessageAnalyzer.packKey(france))
    }

    @Test
    fun `countries without a pack get their own patterns too`() {
        assertNotEquals(
            MessageAnalyzer.packKey(Rules("US", null, null)),
            MessageAnalyzer.packKey(Rules("CA", null, null)),
        )
    }

    @Test
    fun `same country and versions reuse the patterns`() {
        assertEquals(
            MessageAnalyzer.packKey(Rules("DE", pack("DE", 5), null)),
            MessageAnalyzer.packKey(Rules("DE", pack("DE", 5), null)),
        )
    }
}
