package eu.lelaps.core.link

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

    private companion object {
        val REDIRECTS = setOf(301, 302, 303, 307, 308)
    }
}
