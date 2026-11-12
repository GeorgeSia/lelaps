package eu.lelaps.core.link

import eu.lelaps.core.common.Log
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException

class HttpShortLinkExpanderTest {
    private val logged = mutableListOf<Pair<Log.Level, String>>()

    @After
    fun reset() {
        Log.sink = Log.Sink { _, _, _, _ -> }
    }

    @Test
    fun `network failure is logged without the link and gives no result`() =
        runBlocking {
            Log.sink = Log.Sink { level, _, message, error -> logged += level to (message + (error?.message ?: "")) }
            val failing = OkHttpClient.Builder().addInterceptor(Interceptor { throw IOException("offline") }).build()
            val result = HttpShortLinkExpander(failing).expand("https://bit.ly/secret-path")
            assertNull(result)
            assertEquals(Log.Level.WARN, logged.single().first)
            assertFalse(logged.single().second.contains("secret-path"))
            assertFalse(logged.single().second.contains("bit.ly"))
        }
}
