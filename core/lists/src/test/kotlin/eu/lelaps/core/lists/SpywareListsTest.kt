package eu.lelaps.core.lists

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpywareListsTest {
    @Test
    fun `app keys accept package names and certificate hashes`() {
        assertEquals("pkg:com.example.spy", AppKeys.pkg("com.example.spy"))
        assertEquals("pkg:Com.Example_2.Spy", AppKeys.pkg(" Com.Example_2.Spy "))
        assertEquals("cert1:" + "ab".repeat(20), AppKeys.cert1("AB:".repeat(19) + "AB"))
        assertEquals("cert256:" + "0f".repeat(32), AppKeys.cert256("0F".repeat(32)))
    }

    @Test
    fun `app keys refuse anything else`() {
        assertNull(AppKeys.pkg("nodot"))
        assertNull(AppKeys.pkg("com.example/evil"))
        assertNull(AppKeys.pkg("1com.example"))
        assertNull(AppKeys.cert1("ab".repeat(19)))
        assertNull(AppKeys.cert256("zz".repeat(32)))
        assertNull(AppKeys.parse("md5:" + "ab".repeat(16)))
        assertEquals("pkg:com.example.spy", AppKeys.parse("pkg:com.example.spy"))
    }

    @Test
    fun `spyware server wins over the threat list and blocks subdomains`() {
        val matcher =
            DomainMatcher(
                threats = DomainSet.of(setOf("spy.test")),
                spyware = DomainSet.of(setOf("spy.test")),
            )
        assertEquals(BlockCategory.SPYWARE, matcher.match("c2.spy.test")?.category)
    }

    @Test
    fun `own allow list still wins, own block does not hide spyware`() {
        val spyware = DomainSet.of(setOf("spy.test"))
        assertNull(DomainMatcher(spyware = spyware, ownAllowed = DomainSet.of(setOf("spy.test"))).match("spy.test"))
        assertEquals(
            BlockCategory.SPYWARE,
            DomainMatcher(spyware = spyware, ownBlocked = DomainSet.of(setOf("spy.test"))).match("spy.test")?.category,
        )
    }

    @Test
    fun `two sets joined match entries of either`() {
        val both = DomainSet.of(setOf("a.test")) or DomainSet.of(setOf("b.test"))
        assertEquals("a.test", both.match("x.a.test"))
        assertEquals("b.test", both.match("b.test"))
        assertNull(both.match("c.test"))
    }
}
