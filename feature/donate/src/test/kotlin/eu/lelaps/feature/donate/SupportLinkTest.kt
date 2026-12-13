package eu.lelaps.feature.donate

import org.junit.Assert.assertEquals
import org.junit.Test

class SupportLinkTest {
    @Test
    fun `opens the GitHub Sponsors page over https`() {
        assertEquals("https://github.com/sponsors/GeorgeSia", SupportLink.URL)
    }
}
