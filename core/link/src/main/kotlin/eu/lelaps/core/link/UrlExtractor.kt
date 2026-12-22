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
    /**
     * The address hides its real site (security check M1): characters nobody sees inside the site name, "%2e"
     * for a dot, a number form of an IP address ("http://3232235777"), or "\\" after the site. Browsers still
     * open it.
     */
    val disguised: Boolean = false,
) {
    val normalized: String get() = (scheme ?: "https") + "://" + host + (port?.let { ":$it" } ?: "") + path
}

/** Finds links in free text: with or without "http", "www.", Unicode hosts, IP addresses. */
object UrlExtractor {
    // Host labels may contain Unicode letters (IDN). TLD: letters only, or punycode "xn--".
    // At most 126 labels, as in a real name: an unbounded repeat overflowed the stack on "a.a.a…" (L5).
    private val candidate =
        Regex(
            "(?i)(?<![\\p{L}\\p{N}@._-])" +
                "((?:https?://)?(?:[^\\s/@<>\"']{1,256}@)?" +
                "(?:(?:[\\p{L}\\p{N}](?:[\\p{L}\\p{N}_-]{0,61}[\\p{L}\\p{N}])?\\.){1,126}" +
                "(?:\\p{L}{2,24}|xn--[a-z0-9-]{2,59})" +
                "|(?:\\d{1,3}\\.){3}\\d{1,3})" +
                "(?::\\d{2,5})?" +
                "(?:[/?#][^\\s\\p{Z}<>\"'«»“”]*)?)",
        )

    /**
     * "http(s)://" links are read the way a browser reads them (M1): the whole address up to "/", "?", "#", "\\",
     * a comma, a bracket or a space, whatever characters it has. Other links need the stricter [candidate] form.
     */
    private val withScheme =
        Regex(
            "(?i)(?<![\\p{L}\\p{N}])https?://[^\\s\\p{Z}/?#\\\\<>\"'«»“”,(){}|^]+" +
                "(?:[/?#\\\\][^\\s\\p{Z}<>\"'«»“”]*)?",
        )

    private val dottedQuad = Regex("(\\d{1,3}\\.){3}\\d{1,3}")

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

    fun extract(text: String): List<FoundUrl> {
        val schemeLinks = withScheme.findAll(text).toList()
        val rest = StringBuilder(text)
        schemeLinks.forEach { m -> m.range.forEach { rest.setCharAt(it, ' ') } }
        val visible = VisibleText.of(rest.toString())
        val found =
            schemeLinks.mapNotNull { m -> parse(trimTail(m.value))?.let { m.range.first to it } } +
                candidate.findAll(visible.text).mapNotNull { m ->
                    val raw = trimTail(m.value)
                    val site = siteLength(raw)
                    val start = visible.origin(m.range.first)
                    val end = visible.origin(m.range.first + site - 1) + 1
                    // Characters nobody sees inside the site of a link without http: the text shows another site.
                    val hidden = text.substring(start, end) != raw.substring(0, site)
                    parse(raw)?.let { start to if (hidden) it.copy(disguised = true) else it }
                }
        return found.sortedBy { it.first }.map { it.second }.distinctBy { it.host + it.path }
    }

    private fun trimTail(link: String) = link.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '…')

    /** Length of "https://user@site:port" in a link: up to the path. */
    private fun siteLength(link: String): Int {
        val from = link.indexOf("://").let { if (it < 0) 0 else it + "://".length }
        return (from until link.length).firstOrNull { link[it] in "/?#" } ?: link.length
    }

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
        // A browser ends the site at "\\" too, for http(s).
        val hostEnd =
            s
                .indexOfFirst { it == '/' || it == '?' || it == '#' || (scheme != null && it == '\\') }
                .let { if (it < 0) s.length else it }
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
        if (hostPort.startsWith('[')) return ipv6(input, scheme, hostPort, path, hasUserInfo)
        val written = hostPort.substringBefore(':')
        val unescaped = unescape(written) ?: return null
        val seen = VisibleText.of(unescaped).text
        // "。" and "．" are dots for browsers too: read through them, but they alone are not a trick (Chinese text).
        val displayHost = VisibleText.dots(seen).trimEnd('.').lowercase()
        if (displayHost.isEmpty()) return null
        val ascii =
            try {
                IDN.toASCII(displayHost, IDN.ALLOW_UNASSIGNED).lowercase()
            } catch (_: IllegalArgumentException) {
                return null
            }
        val ip =
            when {
                scheme != null && Ipv4.endsInNumber(ascii) -> Ipv4.parse(ascii) ?: return null
                ascii.matches(dottedQuad) ->
                    ascii.takeUnless { h -> h.split('.').any { it.toInt() > MAX_BYTE } }
                        ?: return null
                else -> null
            }
        val isIp = ip != null
        val numberIp = ip != null && ip != ascii
        val disguised = unescaped != written || seen != unescaped || path.startsWith('\\') || numberIp
        // A plain IP address without http(s) or a path is text ("blocked IP 34.106.191.72"), not a link (Phase 22).
        if (isIp && scheme == null && path.length <= 1) return null
        val host = ip ?: ascii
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
        return FoundUrl(
            input,
            scheme,
            host,
            if (isIp) host else displayHost,
            path,
            isIp,
            hasUserInfo = hasUserInfo,
            port = port,
            disguised = disguised,
        )
    }

    /** "[::1]": an IPv6 address in a link. Only with http(s). */
    private fun ipv6(
        input: String,
        scheme: String?,
        hostPort: String,
        path: String,
        hasUserInfo: Boolean,
    ): FoundUrl? {
        val end = hostPort.indexOf(']')
        if (scheme == null || end < 2) return null
        val inside = hostPort.substring(1, end).lowercase()
        if (':' !in inside || !inside.all { it in "0123456789abcdef:." }) return null
        val host = "[$inside]"
        val port = hostPort.substring(end + 1).removePrefix(":").toIntOrNull()?.takeIf { it in 1..65535 }
        return FoundUrl(input, scheme, host, host, path, isIp = true, hasUserInfo = hasUserInfo, port = port)
    }

    /** "%2e" → "." and other escapes, as browsers do for the site part. Null when an escape is broken. */
    private fun unescape(host: String): String? {
        if ('%' !in host) return host
        val bytes = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < host.length) {
            val c = host[i]
            if (c == '%') {
                if (i + 3 > host.length) return null
                val high = HEX_DIGITS.indexOf(host[i + 1].lowercaseChar())
                val low = HEX_DIGITS.indexOf(host[i + 2].lowercaseChar())
                if (high < 0 || low < 0) return null
                bytes.write(high * HEX_DIGITS.length + low)
                i += 3
            } else {
                bytes.write(c.toString().toByteArray(Charsets.UTF_8))
                i++
            }
        }
        return String(bytes.toByteArray(), Charsets.UTF_8)
    }

    private const val HEX_DIGITS = "0123456789abcdef"
    private const val MAX_BYTE = 255
}

/** IPv4 addresses the way browsers read them: "3232235777", "0x7f000001", "0300.0250.1.1", "127.1". */
internal object Ipv4 {
    private const val PARTS = 4
    private const val BYTE = 256L

    /** The site ends in a number ("….123", "0x7f"): a browser reads the whole site as an IPv4 address. */
    fun endsInNumber(host: String): Boolean {
        val last = host.trimEnd('.').substringAfterLast('.').lowercase()
        if (last.isEmpty()) return false
        if (last.all { it in '0'..'9' }) return true
        return last.startsWith("0x") && last.drop(2).all { it in HEX }
    }

    /** Dotted form ("192.168.1.1"), or null when a browser would refuse the address. */
    fun parse(host: String): String? {
        val parts = host.trimEnd('.').split('.')
        if (parts.size > PARTS) return null
        val numbers = parts.map { number(it) ?: return null }
        if (numbers.dropLast(1).any { it > BYTE - 1 }) return null
        val last = numbers.last()
        var limit = 1L
        repeat(PARTS + 1 - numbers.size) { limit *= BYTE }
        if (last >= limit) return null
        var value = last
        numbers.dropLast(1).forEachIndexed { i, n ->
            var weight = 1L
            repeat(PARTS - 1 - i) { weight *= BYTE }
            value += n * weight
        }
        return (PARTS - 1 downTo 0).joinToString(".") { shift -> ((value shr (8 * shift)) and 0xFF).toString() }
    }

    private fun number(part: String): Long? {
        val p = part.lowercase()
        if (p.isEmpty() || p.length > MAX_DIGITS) return null
        val (digits, radix) =
            when {
                p.startsWith("0x") -> p.drop(2) to 16
                p.length > 1 && p.startsWith("0") -> p.drop(1) to 8
                else -> p to 10
            }
        if (!digits.all { it in HEX.take(radix) }) return null
        return if (digits.isEmpty()) 0 else digits.toLongOrNull(radix)
    }

    private const val MAX_DIGITS = 32
    private const val HEX = "0123456789abcdef"
}

/**
 * Text as people see it (M1): characters nobody sees are left out, the way browsers read a site. [origin] gives
 * the position of each kept character in the original text.
 */
internal class VisibleText private constructor(
    val text: String,
    private val origins: IntArray,
) {
    fun origin(index: Int): Int = origins[index]

    companion object {
        private val dots = setOf('\u3002', '\uFF0E', '\uFF61')

        fun isHidden(cp: Int): Boolean =
            Character.getType(cp) == Character.FORMAT.toInt() ||
                cp == 0x034F ||
                cp == 0x17B4 ||
                cp == 0x17B5 ||
                cp in 0x180B..0x180F ||
                cp in 0xFE00..0xFE0F ||
                cp in 0xE0100..0xE01EF ||
                cp == 0x115F ||
                cp == 0x1160 ||
                cp == 0x3164 ||
                cp == 0xFFA0

        fun of(text: String): VisibleText {
            val out = StringBuilder(text.length)
            val origins = IntArray(text.length)
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                val size = Character.charCount(cp)
                if (!isHidden(cp)) {
                    for (k in 0 until size) {
                        origins[out.length] = i + k
                        out.append(text[i + k])
                    }
                }
                i += size
            }
            return VisibleText(out.toString(), origins.copyOf(out.length))
        }

        /** "。", "．" and "｡" as ".", the way browsers read a site. */
        fun dots(host: String): String = String(CharArray(host.length) { if (host[it] in dots) '.' else host[it] })
    }
}
