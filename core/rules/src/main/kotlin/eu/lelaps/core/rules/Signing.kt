package eu.lelaps.core.rules

import eu.lelaps.core.common.AppError
import eu.lelaps.core.common.Outcome
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.bouncycastle.crypto.generators.Ed25519KeyPairGenerator
import org.bouncycastle.crypto.params.Ed25519KeyGenerationParameters
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import java.security.SecureRandom
import java.util.Base64

/**
 * Signed file format for packs and lists:
 * {"keyId":"k1","payload":"<base64>","signature":"<base64 Ed25519 over payload bytes>"}
 */
@Serializable
data class SignedEnvelope(
    val keyId: String,
    val payload: String,
    val signature: String,
)

internal val PackJson =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
        prettyPrint = false
    }

/** Checks signatures with pinned public keys (keyId -> 32-byte Ed25519 public key). */
class EnvelopeVerifier(
    private val trustedKeys: Map<String, ByteArray>,
) {
    fun verify(envelopeBytes: ByteArray): Outcome<ByteArray> {
        val envelope =
            try {
                PackJson.decodeFromString(SignedEnvelope.serializer(), envelopeBytes.decodeToString())
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                return Outcome.Failure(AppError.Parse("envelope not readable", e))
            }
        val key = trustedKeys[envelope.keyId] ?: return Outcome.Failure(AppError.Security("unknown key id"))
        val payload: ByteArray
        val signature: ByteArray
        try {
            payload = Base64.getDecoder().decode(envelope.payload)
            signature = Base64.getDecoder().decode(envelope.signature)
        } catch (e: IllegalArgumentException) {
            return Outcome.Failure(AppError.Parse("bad base64", e))
        }
        val verifier = Ed25519Signer()
        verifier.init(false, Ed25519PublicKeyParameters(key, 0))
        verifier.update(payload, 0, payload.size)
        return if (verifier.verifySignature(signature)) {
            Outcome.Success(payload)
        } else {
            Outcome.Failure(AppError.Security("bad signature"))
        }
    }
}

/** Signs payloads. Used by tools/list-builder only. Private key never ships in the app. */
class EnvelopeSigner(
    private val keyId: String,
    privateKey: ByteArray,
) {
    private val key = Ed25519PrivateKeyParameters(privateKey, 0)

    fun sign(payload: ByteArray): ByteArray {
        val signer = Ed25519Signer()
        signer.init(true, key)
        signer.update(payload, 0, payload.size)
        val envelope =
            SignedEnvelope(
                keyId = keyId,
                payload = Base64.getEncoder().encodeToString(payload),
                signature = Base64.getEncoder().encodeToString(signer.generateSignature()),
            )
        return PackJson.encodeToString(SignedEnvelope.serializer(), envelope).encodeToByteArray()
    }

    val publicKey: ByteArray get() = key.generatePublicKey().encoded

    companion object {
        /** Returns (privateKey, publicKey), 32 bytes each. */
        fun generateKeyPair(random: SecureRandom = SecureRandom()): Pair<ByteArray, ByteArray> {
            val gen = Ed25519KeyPairGenerator()
            gen.init(Ed25519KeyGenerationParameters(random))
            val pair = gen.generateKeyPair()
            val priv = (pair.private as Ed25519PrivateKeyParameters).encoded
            val pub = (pair.public as Ed25519PublicKeyParameters).encoded
            return priv to pub
        }
    }
}
