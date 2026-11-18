package eu.lelaps.core.rules

import java.util.Base64

/**
 * Public keys that may sign packs and lists. Pinned in the app.
 * Private keys never go in git. Local copies: C:/Users/giorg/lelaps-env/keys/<id>.key (back them up).
 *
 * - rel1: packs, block lists, text model. Private key = GitHub Actions secret LELAPS_SIGNING_KEY (data.yml).
 * - srv1: shared number files from the community server only. Kept on the server, apart from rel1,
 *   so a broken-into server cannot sign app rules or block lists.
 * - dev1: local development key. Trusted only by debug builds and local-server test builds.
 */
object TrustedKeys {
    private const val DEV1 = "o7iIhob4YQui95OreyzH4myWqxtOdD259kItOdV7Fvs="
    private const val REL1 = "HGXUvTHbnhPfb4kLOhgdtxSkPum5kBvB8EO6+JIY9+U="
    private const val SRV1 = "KjbD+DOOHIXgLFQ+DURNpShHIJOqYoTL6m7ju270LG4="

    /** Keys for packs, lists and the text model. */
    fun dataKeys(allowDevKey: Boolean): Map<String, ByteArray> = keys("rel1" to REL1, allowDevKey)

    /** Keys for shared number files from the community server. */
    fun communityKeys(allowDevKey: Boolean): Map<String, ByteArray> = keys("srv1" to SRV1, allowDevKey)

    fun data(allowDevKey: Boolean): EnvelopeVerifier = EnvelopeVerifier(dataKeys(allowDevKey))

    fun community(allowDevKey: Boolean): EnvelopeVerifier = EnvelopeVerifier(communityKeys(allowDevKey))

    private fun keys(
        release: Pair<String, String>,
        allowDevKey: Boolean,
    ): Map<String, ByteArray> {
        val ids = if (allowDevKey) mapOf(release, "dev1" to DEV1) else mapOf(release)
        return ids.mapValues { Base64.getDecoder().decode(it.value) }
    }
}
