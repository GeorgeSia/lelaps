package eu.lelaps.core.data.rules

import eu.lelaps.core.rules.EnvelopeVerifier
import eu.lelaps.core.rules.TrustedKeys

/**
 * Which signing keys this build trusts. Provided by the app from its build type:
 * the dev key only in debug builds and local-server test builds, never in a Play build.
 */
data class KeyTrust(
    val allowDevKey: Boolean,
) {
    /** Packs, lists and the text model. */
    fun data(): EnvelopeVerifier = TrustedKeys.data(allowDevKey)

    /** Shared number files from the community server. */
    fun community(): EnvelopeVerifier = TrustedKeys.community(allowDevKey)
}
