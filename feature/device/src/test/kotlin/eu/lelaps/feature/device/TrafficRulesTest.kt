package eu.lelaps.feature.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrafficRulesTest {
    @Test
    fun `only certificates a person added count`() {
        val aliases = listOf("system:a1b2c3d4.0", "user:9f8e7d6c.0", "system:11223344.0", "user:55667788.1")
        assertEquals(listOf("user:9f8e7d6c.0", "user:55667788.1"), TrafficRules.userCertificates(aliases))
        assertEquals(emptyList<String>(), TrafficRules.userCertificates(listOf("system:a.0")))
    }

    @Test
    fun `certificate names are readable`() {
        assertEquals("Avast Web/Mail Shield Root", TrafficRules.certName("CN=Avast Web/Mail Shield Root,O=Avast,C=CZ"))
        assertEquals("Foo, Inc", TrafficRules.certName("CN=Foo\\, Inc,O=X"))
        assertEquals("Example Org", TrafficRules.certName("O=Example Org,C=GR"))
        assertEquals("C=GR", TrafficRules.certName("C=GR"))
    }

    @Test
    fun `a proxy is shown by its address`() {
        assertEquals("10.0.0.2:8080", TrafficRules.proxy("10.0.0.2", 8080, null))
        assertEquals("proxy.example.com", TrafficRules.proxy(null, 0, "http://proxy.example.com/wpad.dat"))
        assertNull(TrafficRules.proxy(null, 0, null))
        assertNull(TrafficRules.proxy("", 0, ""))
    }
}
