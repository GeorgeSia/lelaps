package eu.lelaps.core.rules

import java.util.Base64

/**
 * Public keys that may sign packs and lists. Pinned in the app.
 * dev1: local dev key (private key in C:/Users/giorg/lelaps-env/keys, never in git).
 * Before release: add the release key (kept as a GitHub Actions secret) and remove dev1.
 */
object TrustedKeys {
    private val keys =
        mapOf(
            "dev1" to "o7iIhob4YQui95OreyzH4myWqxtOdD259kItOdV7Fvs=",
        )

    val all: Map<String, ByteArray> = keys.mapValues { Base64.getDecoder().decode(it.value) }

    fun verifier(): EnvelopeVerifier = EnvelopeVerifier(all)
}
