package eu.lelaps.feature.breach

import eu.lelaps.core.common.AppError
import eu.lelaps.core.common.Outcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.security.MessageDigest

/**
 * plan F18: HIBP Pwned Passwords with k-anonymity.
 * Only the first 5 hex characters of the SHA-1 hash leave the phone. The comparison happens here.
 * "Add-Padding" hides the real response size.
 */
class PwnedPasswords(
    private val client: OkHttpClient,
    private val baseUrl: String = "https://api.pwnedpasswords.com/range/",
) {
    /** Returns how many times the password appears in known leaks (0 = not found). */
    suspend fun count(password: CharArray): Outcome<Int> {
        val hash = sha1Hex(password)
        val prefix = hash.substring(0, PREFIX)
        val suffix = hash.substring(PREFIX)
        return withContext(Dispatchers.IO) {
            try {
                val request =
                    Request
                        .Builder()
                        .url(baseUrl + prefix)
                        .header("Add-Padding", "true")
                        .header("User-Agent", "Lelaps-Android")
                        .build()
                client.newCall(request).execute().use { r ->
                    if (!r.isSuccessful) return@use Outcome.Failure(AppError.Network("HTTP ${r.code}"))
                    Outcome.Success(findCount(r.body.string(), suffix))
                }
            } catch (e: IOException) {
                Outcome.Failure(AppError.Network("pwned passwords failed", e))
            }
        }
    }

    companion object {
        private const val PREFIX = 5

        fun sha1Hex(password: CharArray): String {
            val buf = Charsets.UTF_8.encode(java.nio.CharBuffer.wrap(password))
            val bytes = ByteArray(buf.remaining()).also { buf.get(it) }
            if (buf.hasArray()) buf.array().fill(0)
            val digest = MessageDigest.getInstance("SHA-1").digest(bytes)
            bytes.fill(0)
            return digest.joinToString("") { "%02X".format(it) }
        }

        /** Lines look like "SUFFIX:COUNT". Padding lines have count 0. */
        fun findCount(
            body: String,
            suffix: String,
        ): Int =
            body
                .lineSequence()
                .map { it.trim() }
                .firstOrNull { it.startsWith("$suffix:", ignoreCase = true) }
                ?.substringAfter(':')
                ?.toIntOrNull() ?: 0
    }
}
