package eu.lelaps.core.data

import eu.lelaps.core.data.rules.Rules
import eu.lelaps.core.rules.Contact
import eu.lelaps.core.rules.Contacts
import eu.lelaps.core.rules.RegionPack
import org.junit.Assert.assertEquals
import org.junit.Test

class RulesTest {
    @Test
    fun `calling code comes from the country when there is no pack`() {
        assertEquals("+49", Rules("DE", null, null).callingCode)
    }

    @Test
    fun `calling code of the pack wins`() {
        val pack =
            RegionPack(
                type = "region",
                country = "GR",
                version = 1,
                issuedAt = "2026-12-14",
                callingCode = "+30",
                languages = listOf("el"),
                contacts = Contacts(police = Contact(mapOf("en" to "Police"))),
            )
        assertEquals("+30", Rules("GR", pack, null).callingCode)
    }
}
