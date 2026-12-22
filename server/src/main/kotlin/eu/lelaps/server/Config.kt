package eu.lelaps.server

import eu.lelaps.core.common.AppError
import eu.lelaps.core.common.Outcome
import eu.lelaps.core.rules.TrustedKeys
import java.io.File
import java.util.Base64

enum class IntegrityMode { GOOGLE, LOCAL_TEST }

/** Server settings, all from environment variables (see server/README.md). Secrets never in git. */
class Config(
    val production: Boolean,
    val dataDir: File,
    val reporterSecret: ByteArray,
    val signingKeyId: String,
    val signingKey: ByteArray,
    val adminToken: String,
    val integrity: IntegrityMode,
    val googleCredentials: File?,
    val packageName: String,
    val certificates: Set<String>,
    val port: Int,
    /** The HTTPS proxy in front (Caddy): only from there is X-Forwarded-For believed. Empty = no proxy. */
    val trustedProxies: List<IpRange>,
    /** Play Integrity checks per day for everyone together (Google's quota is 10,000 unless raised). */
    val integrityDailyMax: Int,
    /** Production: reports of one number from one network count as one phone a day (see [Guard]). */
    val onePhonePerNetwork: Boolean,
) {
    companion object {
        private const val MIN_SECRET_BYTES = 32
        private const val ED25519_KEY_BYTES = 32
        private const val MIN_ADMIN_TOKEN = 32
        private const val DEFAULT_PORT = 8080
        private const val DEFAULT_INTEGRITY_DAILY_MAX = 8000

        @Suppress("CyclomaticComplexMethod", "ReturnCount")
        fun fromEnv(env: Map<String, String>): Outcome<Config> {
            fun fail(why: String) = Outcome.Failure(AppError.Invalid(why))

            val production = (env["LELAPS_ENV"] ?: "production") == "production"
            val reporterSecret = base64(env["LELAPS_REPORTER_SECRET"])
            if (reporterSecret == null || reporterSecret.size < MIN_SECRET_BYTES) {
                return fail("LELAPS_REPORTER_SECRET: base64, at least 32 bytes")
            }
            val signingKey =
                base64(env["LELAPS_SIGNING_KEY"])
                    ?: env["LELAPS_SIGNING_KEY_FILE"]?.let { f -> File(f).takeIf { it.isFile }?.readText()?.trim() }
                        .let(::base64)
            if (signingKey == null || signingKey.size != ED25519_KEY_BYTES) {
                return fail("LELAPS_SIGNING_KEY or LELAPS_SIGNING_KEY_FILE: base64 Ed25519 private key")
            }
            val keyId = env["LELAPS_SIGNING_KEY_ID"]?.takeIf { it.isNotBlank() } ?: return fail("LELAPS_SIGNING_KEY_ID")
            // Play builds trust only the server key for number lists; any other key makes every phone refuse them.
            val releaseKeyIds = TrustedKeys.communityKeys(allowDevKey = false).keys
            if (production && keyId !in releaseKeyIds) {
                return fail("LELAPS_SIGNING_KEY_ID: production must use ${releaseKeyIds.joinToString()}")
            }
            val admin = env["LELAPS_ADMIN_TOKEN"].orEmpty()
            if (admin.length < MIN_ADMIN_TOKEN) return fail("LELAPS_ADMIN_TOKEN: at least 32 characters")
            val integrity =
                when (env["LELAPS_INTEGRITY"] ?: "google") {
                    "google" -> IntegrityMode.GOOGLE
                    "local-test" -> IntegrityMode.LOCAL_TEST
                    else -> return fail("LELAPS_INTEGRITY: google or local-test")
                }
            if (production && integrity == IntegrityMode.LOCAL_TEST) {
                return fail("local-test integrity is not allowed in production")
            }
            val credentials = env["LELAPS_GOOGLE_CREDENTIALS"]?.let(::File)?.takeIf { it.isFile }
            if (integrity == IntegrityMode.GOOGLE && credentials == null) {
                return fail("LELAPS_GOOGLE_CREDENTIALS: service account JSON file")
            }
            val port = env["LELAPS_PORT"]?.toIntOrNull() ?: DEFAULT_PORT
            // Production runs behind Caddy: without its addresses every sender would share the proxy's limits.
            val proxiesText = env["LELAPS_TRUSTED_PROXIES"]
            if (production && proxiesText.isNullOrBlank()) {
                return fail("LELAPS_TRUSTED_PROXIES: Caddy's addresses (compose: 172.16.0.0/12) or none")
            }
            val proxies =
                IpRange.parseList(proxiesText.orEmpty())
                    ?: return fail("LELAPS_TRUSTED_PROXIES: addresses or ranges like 172.16.0.0/12, comma separated")
            val dailyText = env["LELAPS_INTEGRITY_DAILY_MAX"]
            val dailyMax = if (dailyText == null) DEFAULT_INTEGRITY_DAILY_MAX else dailyText.toIntOrNull() ?: 0
            if (dailyMax < 1) return fail("LELAPS_INTEGRITY_DAILY_MAX: a whole number from 1")
            return Outcome.Success(
                Config(
                    production = production,
                    dataDir = File(env["LELAPS_DATA_DIR"] ?: "/data"),
                    reporterSecret = reporterSecret,
                    signingKeyId = keyId,
                    signingKey = signingKey,
                    adminToken = admin,
                    integrity = integrity,
                    googleCredentials = credentials,
                    packageName = env["LELAPS_PACKAGE"] ?: "eu.lelaps.app",
                    certificates =
                        env["LELAPS_APP_CERTS"]
                            .orEmpty()
                            .split(',')
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .toSet(),
                    port = port,
                    trustedProxies = proxies,
                    integrityDailyMax = dailyMax,
                    onePhonePerNetwork = production,
                ),
            )
        }

        private fun base64(value: String?): ByteArray? =
            try {
                value?.trim()?.takeIf { it.isNotEmpty() }?.let { Base64.getDecoder().decode(it) }
            } catch (_: IllegalArgumentException) {
                null
            }
    }
}
