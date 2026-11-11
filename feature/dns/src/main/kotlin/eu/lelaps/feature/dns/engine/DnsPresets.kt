package eu.lelaps.feature.dns.engine

import eu.lelaps.core.data.settings.DnsServer

/**
 * One-tap choices on the advanced website filter screen (v1.1).
 * Servers: well-known encrypted DNS services. Lists: security / family lists only.
 * General ad lists are not offered as presets (Google Play rule on blocking other apps' ads);
 * users can still add any list link themselves, like in Pi-hole.
 */
object DnsPresets {
    data class Server(
        val name: String,
        val server: DnsServer,
    )

    data class ListPreset(
        val id: String,
        val url: String,
    )

    val servers =
        listOf(
            Server("Quad9", DnsServer.QUAD9),
            Server(
                "Cloudflare Security",
                DnsServer(DnsServer.Kind.DOH, "https://security.cloudflare-dns.com/dns-query"),
            ),
            Server("AdGuard", DnsServer(DnsServer.Kind.DOH, "https://dns.adguard-dns.com/dns-query")),
            Server("Mullvad", DnsServer(DnsServer.Kind.DOH, "https://dns.mullvad.net/dns-query")),
        )

    private const val HAGEZI = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/"

    val lists =
        listOf(
            ListPreset("fake", HAGEZI + "fake-onlydomains.txt"),
            ListPreset("gambling", HAGEZI + "gambling-onlydomains.txt"),
        )
}
