package eu.lelaps.feature.dns.engine

import eu.lelaps.core.data.settings.DnsServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsPresetsTest {
    @Test
    fun `every server preset is a valid encrypted address`() {
        DnsPresets.servers.forEach { p ->
            assertEquals(p.name, DnsServer.Kind.DOH, p.server.kind)
            assertTrue(p.name, DnsAddress.validDoh(p.server.address))
        }
    }

    @Test
    fun `quad9 is the first and default server`() {
        assertEquals(DnsServer.QUAD9, DnsPresets.servers.first().server)
    }

    @Test
    fun `list presets are https and contain no ad lists (Play policy)`() {
        DnsPresets.lists.forEach { l ->
            assertTrue(l.url.startsWith("https://"))
            assertTrue(l.url, listOf("pro", "light", "ads", "oisd", "StevenBlack").none { it in l.url })
        }
    }
}
