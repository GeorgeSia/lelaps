package eu.lelaps.feature.dns.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class AppListTest {
    @Test
    fun `blocked app without a home screen icon is still listed so it can be undone`() {
        assertEquals(setOf("eu.keys"), extraPackages(setOf("com.maps"), setOf("eu.keys", "com.maps")))
    }

    @Test
    fun `nothing extra when every changed app has an icon`() {
        assertEquals(emptySet<String>(), extraPackages(setOf("com.maps"), setOf("com.maps")))
    }
}
