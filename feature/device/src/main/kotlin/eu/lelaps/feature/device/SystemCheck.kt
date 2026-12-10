package eu.lelaps.feature.device

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.RiskLevel
import java.math.BigInteger
import java.security.GeneralSecurityException
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PublicKey
import java.security.SecureRandom
import java.security.cert.X509Certificate

/** Boot state signed by the phone's security chip (Android key attestation, RootOfTrust). */
enum class BootState { VERIFIED, SELF_SIGNED, UNVERIFIED, FAILED }

/** What the security chip's report says (Phase 27.1). */
class AttestationFacts(
    /** Signed by the chip (TEE or StrongBox), not by Android's software. */
    val hardware: Boolean,
    val challenge: ByteArray,
    val deviceLocked: Boolean?,
    val bootState: BootState?,
    /** The real security patch: YYYYMM, or YYYYMMDD on some phones. */
    val osPatchLevel: Int?,
)

enum class SystemState { ORIGINAL, OTHER_SYSTEM, OPEN, NOT_CONFIRMED, PATCH_BEHIND, UNAVAILABLE }

/** Reads the KeyDescription of an attestation certificate. Pure DER, no Android. */
object AttestationParser {
    const val OID = "1.3.6.1.4.1.11129.2.1.17"
    private const val TAG_ROOT_OF_TRUST = 704
    private const val TAG_OS_PATCH = 706
    private const val FIELDS = 8

    private class Tlv(
        val constructed: Boolean,
        val tagClass: Int,
        val tag: Int,
        val value: ByteArray,
    )

    /** `X509Certificate.getExtensionValue` wraps the extension in an OCTET STRING. */
    fun unwrap(extension: ByteArray): ByteArray = read(extension, 0)?.first?.value ?: ByteArray(0)

    fun parse(der: ByteArray): AttestationFacts? {
        val top = read(der, 0)?.first ?: return null
        val f = children(top.value) ?: return null
        if (f.size < FIELDS) return null
        val hardware = int(f[1]) in setOf(1L, 2L)
        val enforced = children(f[7].value) ?: return null
        val root = enforced.firstOrNull { it.tagClass == 2 && it.tag == TAG_ROOT_OF_TRUST }?.let(::inner)
        val parts = root?.let { children(it.value) }
        val patch = enforced.firstOrNull { it.tagClass == 2 && it.tag == TAG_OS_PATCH }?.let(::inner)?.let(::int)
        return AttestationFacts(
            hardware = hardware,
            challenge = f[4].value,
            deviceLocked = parts?.getOrNull(1)?.value?.firstOrNull()?.let { it != 0.toByte() },
            bootState = parts?.getOrNull(2)?.let(::int)?.toInt()?.let { BootState.entries.getOrNull(it) },
            osPatchLevel = patch?.toInt(),
        )
    }

    private fun inner(t: Tlv): Tlv? = read(t.value, 0)?.first

    private fun int(t: Tlv): Long? = if (t.value.isEmpty() || t.value.size > 8) null else BigInteger(t.value).toLong()

    private fun children(bytes: ByteArray): List<Tlv>? {
        val out = mutableListOf<Tlv>()
        var at = 0
        while (at < bytes.size) {
            val (t, next) = read(bytes, at) ?: return null
            out += t
            at = next
        }
        return out
    }

    /** One TLV at [start]; null when the data is broken. */
    private fun read(
        b: ByteArray,
        start: Int,
    ): Pair<Tlv, Int>? {
        var at = start
        if (at >= b.size) return null
        val first = b[at++].toInt() and 0xff
        var tag = first and 0x1f
        if (tag == 0x1f) {
            tag = 0
            do {
                if (at >= b.size || tag > (Int.MAX_VALUE shr 7)) return null
                val x = b[at++].toInt() and 0xff
                tag = (tag shl 7) or (x and 0x7f)
            } while (x and 0x80 != 0)
        }
        if (at >= b.size) return null
        var len = b[at++].toInt() and 0xff
        if (len and 0x80 != 0) {
            val n = len and 0x7f
            if (n == 0 || n > 3) return null
            len = 0
            repeat(n) {
                if (at >= b.size) return null
                len = (len shl 8) or (b[at++].toInt() and 0xff)
            }
        }
        if (len < 0 || at + len > b.size) return null
        return Tlv(first and 0x20 != 0, first shr 6, tag, b.copyOfRange(at, at + len)) to at + len
    }
}

/** Pure rules for the "Original system" row. */
object SystemRules {
    fun state(
        facts: AttestationFacts?,
        trustedRoot: Boolean,
        challenge: ByteArray,
        shownPatch: String?,
    ): SystemState {
        if (facts == null || !facts.hardware) return SystemState.UNAVAILABLE
        if (!trustedRoot || !facts.challenge.contentEquals(challenge)) return SystemState.NOT_CONFIRMED
        val locked = facts.deviceLocked ?: return SystemState.NOT_CONFIRMED
        val boot = facts.bootState ?: return SystemState.NOT_CONFIRMED
        return when {
            !locked || boot == BootState.UNVERIFIED || boot == BootState.FAILED -> SystemState.OPEN
            boot == BootState.SELF_SIGNED -> SystemState.OTHER_SYSTEM
            patchBehind(facts.osPatchLevel, shownPatch) -> SystemState.PATCH_BEHIND
            else -> SystemState.ORIGINAL
        }
    }

    /** The chip's patch month is older than the month the phone shows ("2025-12-05" → 202512). */
    fun patchBehind(
        attested: Int?,
        shown: String?,
    ): Boolean {
        val real = attested?.let { if (it > MAX_MONTH) it / 100 else it } ?: return false
        val claimed = shown?.take(7)?.replace("-", "")?.toIntOrNull() ?: return false
        return real < claimed
    }

    fun level(state: SystemState): RiskLevel? =
        when (state) {
            SystemState.ORIGINAL -> RiskLevel.SAFE
            SystemState.OPEN -> RiskLevel.DANGER
            SystemState.OTHER_SYSTEM, SystemState.NOT_CONFIRMED, SystemState.PATCH_BEHIND -> RiskLevel.CAUTION
            SystemState.UNAVAILABLE -> null
        }

    private const val MAX_MONTH = 999_999
}

/** Google hardware attestation roots: SHA-256 of the public key (android.googleapis.com/attestation/root, 2026-12). */
object GoogleRoots {
    private val KEYS =
        setOf(
            // RSA 4096 root (certificates of 2016, 2019 and 2022 share this key).
            "feb2ea7551ee316ed4bb443c8293b884dbfdea40b603ee3e4f4a897e4580fbae",
            // ECDSA P-384 "Key Attestation CA1" root (2025).
            "3ee44512a1af2beb39c889490c60ea3f82e43f5d5a5532f5ab9419f676cd07ec",
        )

    fun isGoogle(key: PublicKey): Boolean =
        MessageDigest.getInstance("SHA-256").digest(key.encoded).joinToString("") { "%02x".format(it) } in KEYS

    /** Each certificate is signed by the next one, and the last is a Google root. */
    fun chainTrusted(chain: List<X509Certificate>): Boolean {
        if (chain.size < 2) return false
        return try {
            for (i in 0 until chain.size - 1) chain[i].verify(chain[i + 1].publicKey)
            chain.last().verify(chain.last().publicKey)
            isGoogle(chain.last().publicKey)
        } catch (_: GeneralSecurityException) {
            false
        }
    }
}

/** Asks the security chip once per app run (the answer only changes after a restart). */
object SystemAttestation {
    private const val TAG = "SystemCheck"
    private const val ALIAS = "lelaps_system_check"
    private const val CHALLENGE_BYTES = 32

    @Volatile
    private var cached: SystemState? = null

    fun state(): SystemState = cached ?: read().also { cached = it }

    private fun read(): SystemState {
        val challenge = ByteArray(CHALLENGE_BYTES).also { SecureRandom().nextBytes(it) }
        val store = KeyStore.getInstance("AndroidKeyStore")
        return try {
            store.load(null)
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").run {
                initialize(
                    KeyGenParameterSpec
                        .Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .setAttestationChallenge(challenge)
                        .build(),
                )
                generateKeyPair()
            }
            val chain = store.getCertificateChain(ALIAS).orEmpty().filterIsInstance<X509Certificate>()
            val facts =
                chain.firstOrNull()?.getExtensionValue(AttestationParser.OID)?.let {
                    AttestationParser.parse(AttestationParser.unwrap(it))
                }
            SystemRules.state(facts, GoogleRoots.chainTrusted(chain), challenge, Build.VERSION.SECURITY_PATCH)
        } catch (e: Exception) {
            // Keystore errors differ per phone (ProviderException, KeyStoreException…): no row instead of a wrong one.
            Log.w(TAG, "attestation not available: ${e.javaClass.simpleName}")
            SystemState.UNAVAILABLE
        } finally {
            runCatching {
                store.deleteEntry(ALIAS)
            }.onFailure { Log.w(TAG, "key not removed: ${it.javaClass.simpleName}") }
        }
    }
}
