package eu.lelaps.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardTest {
    private var now = 1_800_000_000_000L // a whole hour
    private val hour = 60L * 60 * 1000
    private val day = 24 * hour

    @Test
    fun `addresses are read strictly and never looked up as names`() {
        assertEquals(4, Ip.parse("192.0.2.1")!!.size)
        assertEquals(16, Ip.parse("2001:db8::1")!!.size)
        assertEquals(4, Ip.parse("::ffff:192.0.2.1")!!.size)
        val notAddresses =
            listOf(
                "example.com",
                "localhost",
                "1234",
                "1.2.3",
                "01.2.3.4",
                "1.2.3.256",
                "fe80::1%eth0",
                "1:2:3:4:5:6:7:8:9",
                "",
                ".1:2",
            )
        notAddresses.forEach { assertNull(it, Ip.parse(it)) }
    }

    @Test
    fun `proxy lists accept addresses and ranges only`() {
        assertEquals(2, IpRange.parseList("10.0.0.0/8, ::1")!!.size)
        assertTrue(IpRange.parseList("")!!.isEmpty())
        assertTrue(IpRange.parseList("none")!!.isEmpty())
        listOf("caddy", "10.0.0.0/33", "10.0.0.0/", "0.0.0.0/0", "::/0", "10.0.0.0/8, nonsense")
            .forEach { assertNull(it, IpRange.parseList(it)) }
    }

    @Test
    fun `ranges match the right addresses`() {
        val ranges = IpRange.parseList("10.1.2.0/23, 2001:db8::/32, ::1")!!

        fun hit(ip: String) = ranges.any { it.contains(Ip.parse(ip)!!) }
        assertTrue(hit("10.1.3.255"))
        assertFalse(hit("10.1.4.0"))
        assertFalse(hit("10.1.1.255"))
        assertTrue(hit("2001:db8:ffff::1"))
        assertFalse(hit("2001:db9::1"))
        assertTrue(hit("::1"))
        assertFalse(hit("::2"))
        assertTrue(hit("::ffff:10.1.2.9"))
    }

    @Test
    fun `the forwarded sender counts only behind a trusted proxy`() {
        val s = SenderNetworks(IpRange.parseList("172.16.0.0/12")!!)
        assertEquals("192.0.2.7", s.of("172.18.0.3", "192.0.2.7"))
        assertEquals("192.0.2.7", s.of("172.18.0.3", "6.6.6.6, 192.0.2.7"))
        assertEquals("192.0.2.8", s.of("172.18.0.3", "192.0.2.8, 172.18.0.9"))
        assertEquals("192.0.2.7", s.of("::ffff:172.18.0.3", "::ffff:192.0.2.7"))
        assertEquals("203.0.113.9", s.of("203.0.113.9", "192.0.2.7"))
        assertEquals("172.18.0.3", s.of("172.18.0.3", null))
        assertEquals("172.18.0.3", s.of("172.18.0.3", "192.0.2.7, garbage"))
    }

    @Test
    fun `IPv6 senders count by their 64 network`() {
        val s = SenderNetworks(emptyList())
        assertEquals(s.of("2001:db8:1:2::1", null), s.of("2001:db8:1:2:ffff::9", null))
        assertNotEquals(s.of("2001:db8:1:2::1", null), s.of("2001:db8:1:3::1", null))
    }

    @Test
    fun `one network gets a few Integrity checks an hour`() {
        val g = Guard({ now }, GuardLimits(checksPerHour = 3))
        repeat(3) { assertEquals(CheckGate.GO, g.admitCheck("n1", "t$it")) }
        assertEquals(CheckGate.BUSY, g.admitCheck("n1", "t9"))
        assertEquals(CheckGate.GO, g.admitCheck("n2", "u1"))
        now += hour
        assertEquals(CheckGate.GO, g.admitCheck("n1", "t10"))
    }

    @Test
    fun `each token is checked once`() {
        val g = Guard({ now })
        assertEquals(CheckGate.GO, g.admitCheck("n1", "token"))
        assertEquals(CheckGate.REPLAY, g.admitCheck("n2", "token"))
        // Kept only while the token could still pass the age check; then Play Integrity refuses it anyway.
        now += 2 * IntegrityRules.MAX_AGE_MS + 1
        assertEquals(CheckGate.GO, g.admitCheck("n2", "token"))
    }

    @Test
    fun `Integrity checks for everyone stop at the daily budget`() {
        val g = Guard({ now }, GuardLimits(checksPerDay = 2))
        assertEquals(CheckGate.GO, g.admitCheck("n1", "a"))
        assertEquals(CheckGate.GO, g.admitCheck("n2", "b"))
        assertEquals(CheckGate.NO_BUDGET, g.admitCheck("n3", "c"))
        now += day
        assertEquals(CheckGate.GO, g.admitCheck("n3", "c2"))
    }

    @Test
    fun `too many networks at once are refused, not remembered`() {
        val g = Guard({ now }, GuardLimits(maxNetworks = 2))
        assertEquals(CheckGate.GO, g.admitCheck("n1", "a"))
        assertEquals(CheckGate.GO, g.admitCheck("n2", "b"))
        assertEquals(CheckGate.BUSY, g.admitCheck("n3", "c"))
        assertEquals(CheckGate.GO, g.admitCheck("n1", "d"))
    }

    @Test
    fun `one network counts as one phone per number a day`() {
        val g = Guard({ now })
        assertEquals(ReportGate.STORE, g.admitReport("n1", "+306912345678", "phoneA"))
        assertEquals(ReportGate.STORE, g.admitReport("n1", "+306912345678", "phoneA"))
        assertEquals(ReportGate.SKIP, g.admitReport("n1", "+306912345678", "phoneB"))
        assertEquals(ReportGate.STORE, g.admitReport("n2", "+306912345678", "phoneB"))
        assertEquals(ReportGate.STORE, g.admitReport("n1", "+306900000000", "phoneB"))
        now += day
        assertEquals(ReportGate.STORE, g.admitReport("n1", "+306912345678", "phoneC"))
    }

    @Test
    fun `local tests may count every phone on one network`() {
        val g = Guard({ now }, GuardLimits(onePhonePerNetwork = false))
        assertEquals(ReportGate.STORE, g.admitReport("n1", "+306912345678", "phoneA"))
        assertEquals(ReportGate.STORE, g.admitReport("n1", "+306912345678", "phoneB"))
    }

    @Test
    fun `one network sends a few reports a day`() {
        val g = Guard({ now }, GuardLimits(reportsPerDay = 2))
        assertEquals(ReportGate.STORE, g.admitReport("n1", "+306911111111", "a"))
        assertEquals(ReportGate.STORE, g.admitReport("n1", "+306922222222", "a"))
        assertEquals(ReportGate.BUSY, g.admitReport("n1", "+306933333333", "a"))
        assertEquals(ReportGate.STORE, g.admitReport("n2", "+306933333333", "a"))
    }
}
