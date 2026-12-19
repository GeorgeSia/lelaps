package eu.lelaps.core.data

import eu.lelaps.core.data.settings.AppSettings
import eu.lelaps.core.data.settings.CustomList
import eu.lelaps.core.data.settings.DiagnosticSettings
import eu.lelaps.core.data.settings.DnsServer
import eu.lelaps.core.data.settings.HeldLink
import eu.lelaps.core.data.settings.OpenWarning
import eu.lelaps.core.data.settings.PickedPerson
import eu.lelaps.core.data.settings.RepeatCallSettings
import eu.lelaps.core.data.settings.RepeatCallers
import eu.lelaps.core.data.settings.TrustedApp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticSettingsTest {
    private val private =
        AppSettings(
            dnsServer = DnsServer(DnsServer.Kind.DOH, "https://dns.my-home-secret.example/q"),
            customLists = listOf(CustomList("https://lists.secret-list.example/hosts.txt")),
            ownBlockedDomains = setOf("blocked-by-me.example"),
            ownAllowedDomains = setOf("allowed-by-me.example"),
            appsWithoutInternet = setOf("com.secret.game"),
            appsTrackersAllowed = setOf("com.secret.shop"),
            pausedNetwork = "MyHomeWifi",
            trustedApps = listOf(TrustedApp("com.secret.bank", "ab12cd34")),
            repeatCalls =
                RepeatCallSettings(
                    who = RepeatCallers.PICKED,
                    people = listOf(PickedPerson("Maria Papadopoulou", "+306912345678")),
                    skip = listOf("Nikos"),
                ),
            heldLinks = listOf(HeldLink("held-site.example", Long.MAX_VALUE)),
            openWarnings = listOf(OpenWarning(1, "com.whatsapp", "Eurobank Alert", Long.MAX_VALUE)),
            countryOverride = "GR",
        )

    @Test
    fun `settings lines never hold names, numbers, sites, apps or addresses`() {
        val text = DiagnosticSettings.lines(private, now = 0).joinToString("\n")
        listOf(
            "my-home-secret",
            "secret-list",
            "blocked-by-me",
            "allowed-by-me",
            "com.secret",
            "MyHomeWifi",
            "ab12cd34",
            "Maria",
            "6912345678",
            "Nikos",
            "held-site",
            "Eurobank",
            "whatsapp",
        ).forEach { assertFalse("$it in report", text.contains(it)) }
    }

    @Test
    fun `settings lines say what is on and how many`() {
        val text = DiagnosticSettings.lines(private, now = 0).joinToString("\n")
        assertTrue(text.contains("DNS server: other (DOH)"))
        assertTrue(text.contains("extra lists: 1"))
        assertTrue(text.contains("Someone needs me: PICKED, 5 min, 1 people, 1 turned off"))
        assertTrue(text.contains("stopped sites now: 1"))
        assertTrue(text.contains("country: GR (chosen)"))
    }

    @Test
    fun `the default DNS server is named`() {
        assertTrue(DiagnosticSettings.lines(AppSettings(), now = 0).contains("DNS server: Quad9 (default)"))
    }
}
