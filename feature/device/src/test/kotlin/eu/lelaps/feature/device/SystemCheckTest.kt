package eu.lelaps.feature.device

import eu.lelaps.core.common.RiskLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.security.KeyPairGenerator
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

class SystemCheckTest {
    // --- A tiny DER writer, enough to build the KeyDescription a phone's security chip signs. ---
    private fun tlv(
        first: Int,
        tagNumber: Int,
        content: ByteArray,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        if (tagNumber < 31) {
            out.write(first or tagNumber)
        } else {
            out.write(first or 0x1f)
            val parts = generateSequence(tagNumber) { (it shr 7).takeIf { n -> n > 0 } }.map { it and 0x7f }.toList()
            parts.reversed().forEachIndexed { i, p -> out.write(if (i < parts.size - 1) p or 0x80 else p) }
        }
        if (content.size < 128) {
            out.write(content.size)
        } else {
            val len = generateSequence(content.size) { (it shr 8).takeIf { n -> n > 0 } }.map { it and 0xff }.toList()
            out.write(0x80 or len.size)
            len.reversed().forEach { out.write(it) }
        }
        out.write(content)
        return out.toByteArray()
    }

    private fun seq(vararg parts: ByteArray) = tlv(0x20, 16, parts.fold(ByteArray(0)) { a, b -> a + b })

    private fun int(v: Long) = tlv(0, 2, java.math.BigInteger.valueOf(v).toByteArray())

    private fun enum(v: Int) = tlv(0, 10, byteArrayOf(v.toByte()))

    private fun octets(b: ByteArray) = tlv(0, 4, b)

    private fun bool(v: Boolean) = tlv(0, 1, byteArrayOf(if (v) 0xff.toByte() else 0))

    private fun explicit(
        tag: Int,
        inner: ByteArray,
    ) = tlv(0xa0, tag, inner)

    private val challenge = "lelaps-test-1234".toByteArray()

    private fun description(
        securityLevel: Int = 1,
        locked: Boolean? = true,
        bootState: Int = 0,
        patch: Long? = 202512,
        challengeBytes: ByteArray = challenge,
    ): ByteArray {
        val hw = mutableListOf<ByteArray>()
        // Purpose and algorithm come first on real phones; the parser must skip what it does not need.
        hw += explicit(1, tlv(0x20, 17, int(2)))
        hw += explicit(2, int(3))
        if (locked != null) {
            hw += explicit(704, seq(octets(ByteArray(32) { 7 }), bool(locked), enum(bootState), octets(ByteArray(32))))
        }
        hw += explicit(705, int(160000))
        if (patch != null) hw += explicit(706, int(patch))
        return seq(
            int(300),
            enum(securityLevel),
            int(300),
            enum(securityLevel),
            octets(challengeBytes),
            octets(ByteArray(0)),
            seq(explicit(701, int(1_700_000_000_000))),
            seq(*hw.toTypedArray()),
        )
    }

    private fun facts(der: ByteArray) = AttestationParser.parse(AttestationParser.unwrap(octets(der)))!!

    private fun state(
        der: ByteArray,
        trusted: Boolean = true,
        shownPatch: String? = "2025-12-01",
    ) = SystemRules.state(facts(der), trusted, challenge, shownPatch)

    @Test
    fun `reads the security chip report`() {
        val f = facts(description())
        assertTrue(f.hardware)
        assertEquals(true, f.deviceLocked)
        assertEquals(BootState.VERIFIED, f.bootState)
        assertEquals(202512, f.osPatchLevel)
        assertTrue(f.challenge.contentEquals(challenge))
    }

    @Test
    fun `broken data gives no report instead of a crash`() {
        assertNull(AttestationParser.parse(byteArrayOf(0x30, 0x05, 0x02)))
        assertNull(AttestationParser.parse(ByteArray(0)))
    }

    @Test
    fun `original locked system is confirmed`() {
        assertEquals(SystemState.ORIGINAL, state(description()))
        assertEquals(RiskLevel.SAFE, SystemRules.level(SystemState.ORIGINAL))
    }

    @Test
    fun `an open or changed system is danger`() {
        assertEquals(SystemState.OPEN, state(description(locked = false)))
        assertEquals(SystemState.OPEN, state(description(bootState = 2)))
        assertEquals(SystemState.OPEN, state(description(bootState = 3)))
        assertEquals(RiskLevel.DANGER, SystemRules.level(SystemState.OPEN))
    }

    @Test
    fun `another maker's system on a locked phone is caution`() {
        assertEquals(SystemState.OTHER_SYSTEM, state(description(bootState = 1)))
        assertEquals(RiskLevel.CAUTION, SystemRules.level(SystemState.OTHER_SYSTEM))
    }

    @Test
    fun `a report Lelaps cannot trust is caution`() {
        assertEquals(SystemState.NOT_CONFIRMED, state(description(), trusted = false))
        assertEquals(SystemState.NOT_CONFIRMED, state(description(challengeBytes = "old".toByteArray())))
        assertEquals(SystemState.NOT_CONFIRMED, state(description(locked = null)))
        assertEquals(RiskLevel.CAUTION, SystemRules.level(SystemState.NOT_CONFIRMED))
    }

    @Test
    fun `a phone that shows a newer update than it has is caution`() {
        assertEquals(SystemState.PATCH_BEHIND, state(description(patch = 202507), shownPatch = "2025-12-01"))
        // Same month, or a day-precise value from newer chips, is fine.
        assertEquals(SystemState.ORIGINAL, state(description(patch = 202512), shownPatch = "2025-12-05"))
        assertEquals(SystemState.ORIGINAL, state(description(patch = 20251201), shownPatch = "2025-12-01"))
        assertEquals(SystemState.ORIGINAL, state(description(patch = null), shownPatch = "2025-12-01"))
        assertEquals(RiskLevel.CAUTION, SystemRules.level(SystemState.PATCH_BEHIND))
    }

    @Test
    fun `software-only report is not shown`() {
        assertEquals(SystemState.UNAVAILABLE, state(description(securityLevel = 0)))
        assertEquals(SystemState.UNAVAILABLE, SystemRules.state(null, true, challenge, "2025-12-01"))
        assertNull(SystemRules.level(SystemState.UNAVAILABLE))
    }

    private fun cert(name: String): X509Certificate =
        javaClass.getResourceAsStream("/attestation/$name")!!.use {
            CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate
        }

    @Test
    fun `only Google's attestation roots are trusted`() {
        val rsa = cert("google-root-rsa.pem")
        val ec = cert("google-root-ec.pem")
        assertTrue(GoogleRoots.isGoogle(rsa.publicKey))
        assertTrue(GoogleRoots.isGoogle(ec.publicKey))
        assertTrue(GoogleRoots.chainTrusted(listOf(rsa, rsa)))
        val other = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
        assertFalse(GoogleRoots.isGoogle(other.public))
        // A chain of one is not a hardware report; a link that does not sign the next fails.
        assertFalse(GoogleRoots.chainTrusted(listOf(rsa)))
        assertFalse(GoogleRoots.chainTrusted(listOf(rsa, ec)))
    }
}
