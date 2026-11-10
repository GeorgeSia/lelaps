package eu.lelaps.feature.breach

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PwnedPasswordsTest {
    @Test
    fun `sha1 of password is upper hex`() {
        assertEquals("5BAA61E4C9B93F3F0682250B6CF8331B7EE68FD8", PwnedPasswords.sha1Hex("password".toCharArray()))
    }

    @Test
    fun `sends only 5 characters and finds count`() =
        runTest {
            val server = MockWebServer()
            server.enqueue(
                MockResponse
                    .Builder()
                    .body(
                        "0018A45C4D1DEF81644B54AB7F969B88D65:1\r\n1E4C9B93F3F0682250B6CF8331B7EE68FD8:3861493\r\nABCDEF0123456789ABCDEF0123456789ABC:0",
                    )
                    .build(),
            )
            server.start()
            val api = PwnedPasswords(OkHttpClient(), server.url("/range/").toString())
            assertEquals(3861493, api.count("password".toCharArray()).getOrNull())
            val req = server.takeRequest()
            assertEquals("/range/5BAA6", req.url.encodedPath)
            assertEquals("true", req.headers["Add-Padding"])
            assertFalse(req.url.toString().contains("1E4C9B93"))
            server.close()
        }

    @Test
    fun `padding line with zero count is not a hit`() {
        assertEquals(0, PwnedPasswords.findCount("ABC:0\nDEF:5", "ABC"))
        assertEquals(5, PwnedPasswords.findCount("ABC:0\nDEF:5", "def"))
    }
}
