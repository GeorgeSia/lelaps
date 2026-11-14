package eu.lelaps.core.link

import java.net.IDN

/** A link found in text, split into parts. Host is lower case ASCII (punycode for IDN). */
data class FoundUrl(
    val raw: String,
    val scheme: String?,
    val host: String,
    /** Host as written (may contain Unicode). */
    val displayHost: String,
    val path: String,
    val isIp: Boolean,
    /** Text before "@" in the address ("paypal.com@evil.xyz"): the real site is after "@". */
    val hasUserInfo: Boolean = false,
    val port: Int? = null,
) {
    val normalized: String get() = (scheme ?: "https") + "://" + host + (port?.let { ":$it" } ?: "") + path
}

/** Finds links in free text: with or without "http", "www.", Unicode hosts, IP addresses. */
object UrlExtractor {
    // Host labels may contain Unicode letters (IDN). TLD: letters only, or punycode "xn--".
    private val candidate =
        Regex(
            "(?i)(?<![\\p{L}\\p{N}@._-])" +
                "((?:https?://)?(?:[^\\s/@<>\"']{1,256}@)?" +
                "(?:(?:[\\p{L}\\p{N}](?:[\\p{L}\\p{N}-]{0,61}[\\p{L}\\p{N}])?\\.)+" +
                "(?:\\p{L}{2,24}|xn--[a-z0-9-]{2,59})" +
                "|(?:\\d{1,3}\\.){3}\\d{1,3})" +
                "(?::\\d{2,5})?" +
                "(?:[/?#][^\\s<>\"'«»“”]*)?)",
        )

    /** Common TLDs: a bare "word.word" without http or path is only a link if the TLD is one of these. */
    private val commonTlds =
        setOf(
            "com",
            "net",
            "org",
            "info",
            "biz",
            "eu",
            "gr",
            "cy",
            "uk",
            "de",
            "fr",
            "es",
            "it",
            "nl",
            "be",
            "at",
            "ch",
            "pl",
            "pt",
            "ro",
            "bg",
            "ru",
            "us",
            "io",
            "co",
            "me",
            "app",
            "dev",
            "online",
            "site",
            "shop",
            "store",
            "top",
            "xyz",
            "icu",
            "buzz",
            "click",
            "link",
            "live",
            "cfd",
            "sbs",
            "rest",
            "quest",
            "cyou",
            "bond",
            "lat",
            "zip",
            "mov",
            "tk",
            "ml",
            "ga",
            "cf",
            "gq",
            "ly",
            "gl",
            "gd",
            "to",
            "cc",
            "tv",
            "ws",
            "support",
            "help",
            "vip",
        )

    /**
     * Real non-Latin endings a bare address may have: Greece (.ελ), EU (.ευ, .ею), Bulgaria, Russia, Serbia.
     * Any other "xn--" ending without http is text, e.g. the Greek abbreviation "Γ.Ε.ΜΗ." (business register).
     */
    private val idnTlds: Set<String> =
        listOf("ελ", "ευ", "ею", "бг", "рф", "срб").map { IDN.toASCII(it) }.toSet()

    fun extract(text: String): List<FoundUrl> =
        candidate
            .findAll(text)
            .mapNotNull { parse(it.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '…')) }
            .distinctBy { it.host + it.path }
            .toList()

    /** Parses one link-like string. Returns null if it is not a usable link. */
    fun parse(input: String): FoundUrl? {
        var s = input.trim()
        val scheme =
            when {
                s.startsWith("https://", ignoreCase = true) -> "https"
                s.startsWith("http://", ignoreCase = true) -> "http"
                else -> null
            }
        if (scheme != null) s = s.substringAfter("://")
        val hostEnd = s.indexOfFirst { it == '/' || it == '?' || it == '#' }.let { if (it < 0) s.length else it }
        val authority = s.substring(0, hostEnd)
        val hasUserInfo = authority.contains('@')
        if (hasUserInfo && scheme == null) {
            // Without http(s) this is a link trick only if the part before "@" looks like a website name.
            val before = authority.substringBeforeLast('@').lowercase()
            val looksLikeSite = before.startsWith("www.") || before.substringAfterLast('.', "") in commonTlds
            if (!looksLikeSite) return null
        }
        val hostPort = authority.substringAfterLast('@')
        val path = s.substring(hostEnd)
        val displayHost = hostPort.substringBefore(':').trimEnd('.').lowercase()
        if (displayHost.isEmpty()) return null
        val isIp = displayHost.matches(Regex("(\\d{1,3}\\.){3}\\d{1,3}"))
        if (isIp && displayHost.split('.').any { it.toInt() > 255 }) return null
        // A plain IP address without http(s) or a path is text ("blocked IP 34.106.191.72"), not a link (Phase 22).
        if (isIp && scheme == null && path.length <= 1) return null
        val host =
            if (isIp) {
                displayHost
            } else {
                try {
                    IDN.toASCII(displayHost, IDN.ALLOW_UNASSIGNED).lowercase()
                } catch (_: IllegalArgumentException) {
                    return null
                }
            }
        if (!isIp) {
            val labels = host.split('.')
            if (labels.size < 2 || labels.any { it.isEmpty() }) return null
            val tld = labels.last()
            // Bare "word.word" (no scheme, no www, no path) must use a common TLD, to skip things like "file.txt".
            val bare = scheme == null && !host.startsWith("www.") && path.length <= 1
            if (bare && tld !in commonTlds && tld !in idnTlds) return null
            if (scheme == null && labels.size == 2 && labels[0].length < 2) return null
        }
        val port = hostPort.substringAfter(':', "").toIntOrNull()?.takeIf { it in 1..65535 }
        return FoundUrl(input, scheme, host, displayHost, path, isIp, hasUserInfo = hasUserInfo, port = port)
    }
}
