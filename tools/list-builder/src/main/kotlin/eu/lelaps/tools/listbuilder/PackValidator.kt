package eu.lelaps.tools.listbuilder

import eu.lelaps.core.rules.PackCodec
import eu.lelaps.core.rules.ScamPattern
import java.util.regex.PatternSyntaxException

/** Checks a pack before signing. Returns a list of problems (empty = valid). */
object PackValidator {
    private val e164Prefix = Regex("^\\+[1-9][0-9]{1,14}$")
    private val domain = Regex("^([a-z0-9-]+\\.)+[a-z]{2,}$")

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
        pack.shortenerDomains.filterNot { domain.matches(it) }.forEach { problems += "bad shortener $it" }
        pack.brands.flatMap { it.domains }.filterNot { domain.matches(it) }.forEach { problems += "bad domain $it" }
        problems += checkPatterns(pack.scamPatterns)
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
