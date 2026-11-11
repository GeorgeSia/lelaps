package eu.lelaps.core.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackerCatalogTest {
    private val meta =
        TrackerCompany(
            id = "meta",
            name = "Meta (Facebook)",
            kind = TrackerKind.ADS,
            domains = listOf("facebook.com", "facebook.net"),
            sdkPackages = listOf("com.facebook.ads", "com.facebook.appevents"),
            collects = listOf(CollectedData.AD_ID, CollectedData.APP_USAGE),
            source = "https://www.facebook.com/privacy/policy/",
        )
    private val metaGraph = meta.copy(id = "meta-graph", name = "Meta Graph", domains = listOf("graph.facebook.com"))
    private val appsflyer =
        TrackerCompany(
            id = "appsflyer",
            name = "AppsFlyer",
            kind = TrackerKind.ATTRIBUTION,
            domains = listOf("appsflyer.com", "appsflyersdk.com"),
            sdkPackages = listOf("com.appsflyer"),
            collects = listOf(CollectedData.AD_ID, CollectedData.DEVICE_INFO),
            source = "https://www.appsflyer.com/legal/services-privacy-policy/",
        )
    private val catalog = TrackerCatalog(listOf(meta, appsflyer))

    @Test
    fun `finds the company of a blocked address and its parents`() {
        assertEquals(meta, catalog.companyFor("facebook.com"))
        assertEquals(meta, catalog.companyFor("graph.facebook.com"))
        assertEquals(appsflyer, catalog.companyFor("t.appsflyersdk.com"))
    }

    @Test
    fun `ignores case and a final dot`() {
        assertEquals(meta, catalog.companyFor("Graph.FACEBOOK.com."))
    }

    @Test
    fun `longest match wins`() {
        val c = TrackerCatalog(listOf(meta, metaGraph))
        assertEquals(metaGraph, c.companyFor("x.graph.facebook.com"))
        assertEquals(meta, c.companyFor("www.facebook.com"))
    }

    @Test
    fun `unknown address or look-alike name is no company`() {
        assertNull(catalog.companyFor("example.com"))
        assertNull(catalog.companyFor("notfacebook.com"))
        assertNull(catalog.companyFor("com"))
        assertNull(catalog.companyFor(""))
    }

    @Test
    fun `finds companies by SDK code in an app`() {
        val found =
            catalog.sdksIn(
                setOf("Lcom/appsflyer/AppsFlyerLib;", "Lcom/facebook/ads/AdView;", "Lcom/example/A;"),
            )
        assertEquals(listOf(appsflyer, meta).map { it.id }.sorted(), found.map { it.id }.sorted())
    }

    @Test
    fun `SDK match needs a whole package part`() {
        assertEquals(emptyList<TrackerCompany>(), catalog.sdksIn(setOf("Lcom/appsflyerfake/X;")))
    }
}
