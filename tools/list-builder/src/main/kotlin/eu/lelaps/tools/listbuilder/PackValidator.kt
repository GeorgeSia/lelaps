package eu.lelaps.tools.listbuilder

import eu.lelaps.core.rules.PackCodec
import eu.lelaps.core.rules.ScamPattern
import eu.lelaps.core.rules.TrackerCompany
import java.util.regex.PatternSyntaxException

/** Checks a pack before signing. Returns a list of problems (empty = valid). */
object PackValidator {
    private val e164Prefix = Regex("^\\+[1-9][0-9]{1,14}$")
    private val domain = Regex("^([a-z0-9-]+\\.)+[a-z]{2,}$")

    /** Official company phone as people dial it: digits and single spaces, optional leading "+". */
    private val phone = Regex("^\\+?[0-9]+( [0-9]+)*$")

    fun validate(
        type: String,
        json: ByteArray,
    ): List<String> =
        when (type) {
            "region" -> validateRegion(json)
            "global" -> validateGlobal(json)
            else -> listOf("unknown type $type")
        }

    private fun validateRegion(json: ByteArray): List<String> {
        val pack = PackCodec.decodeRegion(json)
        val problems = mutableListOf<String>()
        if (pack.type != "region") problems += "type must be region"
        if (!Regex("^[A-Z]{2}$").matches(pack.country)) problems += "country must be 2 upper-case letters"
        if (!e164Prefix.matches(pack.callingCode)) problems += "bad callingCode"
        pack.premiumPrefixes.filterNot { e164Prefix.matches(it) }.forEach { problems += "bad premium prefix $it" }
        pack.brands.flatMap { it.domains }.filterNot { domain.matches(it) }.forEach { problems += "bad domain $it" }
        pack.brands.forEach { b ->
            b.phone?.takeUnless { phone.matches(it) && it.count(Char::isDigit) >= MIN_PHONE_DIGITS }?.let {
                problems += "${b.name}: bad phone $it"
            }
            b.ibanCountries.filterNot { Regex("^[A-Z]{2}$").matches(it) }.forEach {
                problems += "${b.name}: bad bank account country $it"
            }
        }
        problems += checkPatterns(pack.scamPatterns)
        if (pack.contacts.police.phone
                .isNullOrBlank()
        ) {
            problems += "police phone missing"
        }
        return problems
    }

    private fun validateGlobal(json: ByteArray): List<String> {
        val pack = PackCodec.decodeGlobal(json)
        val problems = mutableListOf<String>()
        pack.wangiriCallingCodes.filterNot { e164Prefix.matches(it) }.forEach { problems += "bad calling code $it" }
        pack.premiumPrefixes.filterNot { e164Prefix.matches(it) }.forEach { problems += "bad premium prefix $it" }
        pack.shortenerDomains.filterNot { domain.matches(it) }.forEach { problems += "bad shortener $it" }
        pack.brands.flatMap { it.domains }.filterNot { domain.matches(it) }.forEach { problems += "bad domain $it" }
        problems += checkPatterns(pack.scamPatterns)
        problems += checkTrackers(pack.trackerCompanies)
        return problems
    }

    private const val MIN_PHONE_DIGITS = 4

    private val sdkPackage = Regex("^[a-z][a-z0-9_]*(\\.[a-z0-9_]+)+$")

    private fun checkTrackers(companies: List<TrackerCompany>): List<String> {
        val problems = mutableListOf<String>()
        val ids = mutableSetOf<String>()
        val owners = mutableMapOf<String, String>()
        companies.forEach { c ->
            if (!ids.add(c.id)) problems += "duplicate tracker id ${c.id}"
            if (c.name.isBlank()) problems += "${c.id}: no name"
            if (!c.source.startsWith("https://")) problems += "${c.id}: source must be https"
            if (c.domains.isEmpty() && c.sdkPackages.isEmpty()) problems += "${c.id}: no domains or SDK packages"
            if (c.collects.isEmpty()) problems += "${c.id}: no collected data"
            c.domains.filterNot { domain.matches(it) }.forEach { problems += "${c.id}: bad domain $it" }
            c.domains.forEach { d ->
                val other = owners.putIfAbsent(d, c.id)
                if (other != null && other != c.id) problems += "domain $d in two companies ($other, ${c.id})"
            }
            c.sdkPackages.filterNot { sdkPackage.matches(it) }.forEach { problems += "${c.id}: bad SDK package $it" }
        }
        return problems
    }

    private fun checkPatterns(patterns: List<ScamPattern>): List<String> {
        val problems = mutableListOf<String>()
        val ids = mutableSetOf<String>()
        patterns.forEach { p ->
            if (!ids.add(p.id)) problems += "duplicate pattern id ${p.id}"
            if (p.all.isEmpty() && p.any.isEmpty()) problems += "pattern ${p.id} has no rules"
            if (p.weight !in 1..3) problems += "pattern ${p.id} weight must be 1..3"
            (p.all + p.any).forEach { regex ->
                try {
                    Regex(regex)
                } catch (e: PatternSyntaxException) {
                    problems += "pattern ${p.id} bad regex '$regex': ${e.description}"
                }
            }
        }
        return problems
    }
}
