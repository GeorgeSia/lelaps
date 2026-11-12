package eu.lelaps.core.link

import eu.lelaps.core.common.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Follows redirects one by one (max [maxHops]) without loading pages and without cookies.
 * Sends only the link itself to the short-link service (development-steps §2).
 */
class HttpShortLinkExpander(
    baseClient: OkHttpClient,
    private val maxHops: Int = 5,
    /** Only hosts for which this is true are contacted. The first other host is returned without visiting it. */
    private val isShortener: (String) -> Boolean = { true },
) : ShortLinkExpander {
    private val client =
        baseClient
            .newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .cookieJar(okhttp3.CookieJar.NO_COOKIES)
            .callTimeout(8, TimeUnit.SECONDS)
            .build()

    override suspend fun expand(url: String): String? =
        withContext(Dispatchers.IO) {
            var current = url
            repeat(maxHops) {
                val host = current.toHttpUrlOrNull()?.host ?: return@withContext null
                // Stop before contacting a site that is not a short-link service (§2: only the shortener sees the link).
                if (current != url && !isShortener(host)) return@withContext current
                if (!safeToContact(current)) return@withContext current.takeIf { it != url }
                val next = nextHop(current) ?: return@withContext current.takeIf { it != url }
                current = next
            }
            current
        }

    private fun nextHop(url: String): String? =
        try {
            val request =
                Request
                    .Builder()
                    .url(url)
                    .head()
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android) LelapsLinkCheck")
                    .build()
            client.newCall(request).execute().use { r ->
                if (r.code in
                    REDIRECTS
                ) {
                    r.header("Location")?.let { loc -> r.request.url.resolve(loc)?.toString() }
                } else {
                    null
                }
            }
        } catch (e: IOException) {
            failed(e)
        } catch (e: IllegalArgumentException) {
            failed(e)
        }

    /** Logs only the kind of error: the link (host and path) is user data and is never logged. */
    private fun failed(e: Exception): String? {
        Log.w(TAG, "short link check failed: ${e.javaClass.simpleName}")
        return null
    }

    /** https only, no IP addresses, no local names: no requests into the home network. */
    private fun safeToContact(url: String): Boolean {
        val u = url.toHttpUrlOrNull() ?: return false
        if (u.scheme != "https") return false
        val h = u.host
        if (h.all { it.isDigit() || it == '.' } || h.contains(':')) return false
        return !(
            h == "localhost" ||
                h.endsWith(".local") ||
                h.endsWith(".lan") ||
                h.endsWith(".internal") ||
                !h.contains('.')
        )
    }

    private companion object {
        const val TAG = "ShortLink"
        val REDIRECTS = setOf(301, 302, 303, 307, 308)
    }
}
