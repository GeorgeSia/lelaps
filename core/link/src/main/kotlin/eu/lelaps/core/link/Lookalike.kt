package eu.lelaps.core.link

import eu.lelaps.core.rules.Brand
import java.net.IDN

/** Registrable domain ("eTLD+1") with a small built-in list of multi-part suffixes. */
object RegistrableDomain {
    private val multiPartSuffixes =
        setOf(
            "co.uk",
            "org.uk",
            "ac.uk",
            "gov.uk",
            "me.uk",
            "ltd.uk",
            "plc.uk",
            "net.uk",
            "com.gr",
            "gov.gr",
            "edu.gr",
            "org.gr",
            "net.gr",
            "com.cy",
            "gov.cy",
            "ac.cy",
            "com.au",
            "net.au",
            "co.nz",
            "co.jp",
            "com.br",
            "com.tr",
            "co.za",
            "com.mx",
            "com.cn",
            "com.ua",
            "github.io",
            "blogspot.com",
            "web.app",
            "firebaseapp.com",
            "pages.dev",
            "netlify.app",
            "vercel.app",
            "herokuapp.com",
            "azurewebsites.net",
            "appspot.com",
            "wixsite.com",
            "weebly.com",
            "glitch.me",
            "000webhostapp.com",
            "ngrok.io",
            "ngrok-free.app",
            "workers.dev",
            "r2.dev",
            "sites.google.com",
        )

    private val secondLevel = setOf("com", "co", "org", "net", "gov", "edu", "ac", "gob", "nic", "ltd", "plc", "mil")

    /** A public ending ("com.gr", "co.uk") or a hosting service ("github.io"): many sites, not one. */
    fun isSuffix(host: String): Boolean {
        val labels = host.split('.')
        return labels.size < 2 || host in multiPartSuffixes || (labels.size == 2 && labels[0] in secondLevel)
    }

    fun of(host: String): String {
        val labels = host.split('.')
        if (labels.size <= 2) return host
        val lastTwo = labels.takeLast(2).joinToString(".")
        val lastThree = labels.takeLast(3).joinToString(".")
        return when {
            lastThree in multiPartSuffixes && labels.size >= 4 -> labels.takeLast(4).joinToString(".")
            lastTwo in multiPartSuffixes -> lastThree
            else -> lastTwo
        }
    }

    /** "secure-eurobank" from "login.secure-eurobank.com". */
    fun mainLabel(host: String): String = of(host).substringBefore('.')
}

/** Lookalike checks (plan F8): typos, look-alike letters, brand names on other domains. */
object Lookalike {
    /** Look-alike characters → Latin skeleton (subset of Unicode confusables, focused on Greek + Cyrillic). */
    private val confusables: Map<Char, String> =
        mapOf(
            // Cyrillic
            'а' to "a",
            'в' to "b",
            'е' to "e",
            'к' to "k",
            'м' to "m",
            'н' to "h",
            'о' to "o",
            'р' to "p",
            'с' to "c",
            'т' to "t",
            'у' to "y",
            'х' to "x",
            'ѕ' to "s",
            'і' to "i",
            'ј' to "j",
            'ԁ' to "d",
            'ɡ' to "g",
            'ո' to "n",
            'ս' to "u",
            'ӏ' to "l",
            'һ' to "h",
            'ԛ' to "q",
            'ԝ' to "w",
            // Greek
            'α' to "a",
            'β' to "b",
            'ε' to "e",
            'η' to "n",
            'ι' to "i",
            'κ' to "k",
            'ν' to "v",
            'ο' to "o",
            'ρ' to "p",
            'τ' to "t",
            'υ' to "u",
            'χ' to "x",
            'ω' to "w",
            'ϲ' to "c",
            // Digits and Latin tricks
            '0' to "o",
            '1' to "l",
            '3' to "e",
            '5' to "s",
            '@' to "a",
            'ı' to "i",
            'ł' to "l",
        )

    fun skeleton(text: String): String {
        val sb = StringBuilder()
        for (ch in text.lowercase()) sb.append(confusables[ch] ?: ch)
        return sb
            .toString()
            .replace("rn", "m")
            .replace("vv", "w")
            .replace("-", "")
    }

    /** Damerau-Levenshtein (optimal string alignment) distance. */
    fun distance(
        a: String,
        b: String,
    ): Int {
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) {
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    d[i][j] = minOf(d[i][j], d[i - 2][j - 2] + 1)
                }
            }
        }
        return d[a.length][b.length]
    }

    /** True if the host contains Unicode letters from more than one script in one label (e.g. Latin + Cyrillic). */
    fun mixedScript(displayHost: String): Boolean =
        displayHost.split('.').any { label ->
            val scripts =
                label
                    .filter { it.isLetter() }
                    .map { Character.UnicodeScript.of(it.code) }
                    .toSet()
            scripts.size > 1
        }

    fun hasNonAscii(displayHost: String): Boolean = displayHost.any { it.code > 127 } || displayHost.contains("xn--")

    enum class Kind { NONE, OFFICIAL, TYPO, HOMOGLYPH, BRAND_ON_OTHER_DOMAIN }

    data class Result(
        val kind: Kind,
        val brand: Brand? = null,
    )

    /** Compares one host with known brands. */
    fun check(
        host: String,
        displayHost: String,
        brands: List<Brand>,
    ): Result {
        val registrable = RegistrableDomain.of(host)
        val brandDomains = brands.flatMap { b -> b.domains.map { it to b } }
        // Official domain or subdomain of it.
        brandDomains.firstOrNull { (d, _) ->
            host == d || host.endsWith(".$d")
        }?.let { return Result(Kind.OFFICIAL, it.second) }

        val unicodeHost =
            try {
                IDN.toUnicode(displayHost, IDN.ALLOW_UNASSIGNED)
            } catch (_: IllegalArgumentException) {
                displayHost
            }
        val main = RegistrableDomain.mainLabel(host)
        val mainUnicode = unicodeHost.removeSuffix("." + registrable.substringAfter('.')).substringAfterLast('.')
        val mainSkeleton = skeleton(mainUnicode)
        for ((domain, brand) in brandDomains) {
            val brandMain = RegistrableDomain.mainLabel(domain)
            if (brandMain.length < MIN_BRAND_LEN) continue
            // Same letters after mapping look-alike characters, but different domain → homoglyph.
            if (mainSkeleton == skeleton(brandMain) && main != brandMain) return Result(Kind.HOMOGLYPH, brand)
            // Typo: 1 edit for names of 6+ letters, 2 edits for 9+ letters. Short names give too many false alarms.
            val maxEdits =
                when {
                    brandMain.length >= LONG_BRAND_LEN -> 2
                    brandMain.length >= TYPO_MIN_LEN -> 1
                    else -> 0
                }
            val dist = distance(main, brandMain)
            if (dist in 1..maxEdits) return Result(Kind.TYPO, brand)
        }
        // Brand name inside another domain: "eurobank-secure.com", "elta.gr.delivery.top", "micros0ft-support.com".
        val tokens = unicodeHost.split('.', '-').filter { it.isNotEmpty() }
        val tokenSkeletons = tokens.map { skeleton(it) }.toSet()
        for (brand in brands) {
            val names =
                (brand.domains.map { RegistrableDomain.mainLabel(it) } + brand.keywords.map { it.replace(" ", "") })
                    .filter { name -> name.all { it.isLetterOrDigit() && it.code < 128 } }
                    .toSet()
            val tokenHit = names.any { it.length >= MIN_TOKEN_LEN && (it in tokens || skeleton(it) in tokenSkeletons) }
            val substringHit = names.any { it.length >= SUBSTRING_MIN_LEN && host.contains(it) }
            if (tokenHit || substringHit) return Result(Kind.BRAND_ON_OTHER_DOMAIN, brand)
        }
        return Result(Kind.NONE)
    }

    private const val MIN_BRAND_LEN = 4
    private const val TYPO_MIN_LEN = 6
    private const val LONG_BRAND_LEN = 9
    private const val MIN_TOKEN_LEN = 3
    private const val SUBSTRING_MIN_LEN = 7
}
