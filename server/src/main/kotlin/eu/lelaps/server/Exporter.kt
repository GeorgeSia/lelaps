package eu.lelaps.server

import com.google.i18n.phonenumbers.NumberParseException
import com.google.i18n.phonenumbers.PhoneNumberUtil
import eu.lelaps.core.common.Outcome
import eu.lelaps.core.common.outcomeOf
import eu.lelaps.core.community.ListEntry
import eu.lelaps.core.community.ListingRules
import eu.lelaps.core.community.NumberList
import eu.lelaps.core.community.ProtectedNumbers
import eu.lelaps.core.rules.EnvelopeSigner
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Builds the signed lists phones download (Phase 19a):
 * - numbers-<country code>.bin: listed numbers of that country code;
 * - numbers-abroad-<region>.bin: listed foreign numbers reported by phones in that region.
 * Files that exist from an earlier run are always rewritten (maybe empty), so expired numbers really disappear.
 */
class Exporter(
    private val signer: EnvelopeSigner,
    val dir: File,
) {
    private val phone = PhoneNumberUtil.getInstance()
    private val national = Regex("^numbers-(\\d{1,3})\\.bin$")
    private val abroad = Regex("^numbers-abroad-([A-Z]{2})\\.bin$")

    val numbersDir: File get() = File(dir, "numbers")

    /** Returns file name → number count. */
    @Synchronized
    fun run(
        store: Store,
        now: Long,
    ): Outcome<Map<String, Int>> =
        outcomeOf {
            store.purge(now - ListingRules.YEAR_MS)
            val protectedSet = store.protectedNumbers()
            val approved = store.approvedNames()
            val byCode = mutableMapOf<Int, MutableList<ListEntry>>()
            val byRegion = mutableMapOf<String, MutableList<ListEntry>>()
            store.reportsSince(now - ListingRules.YEAR_MS).forEach { (number, rows) ->
                rows.forEach { byRegion.getOrPut(it.country) { mutableListOf() } }
                val listing =
                    ListingRules.listing(
                        rows.map { it.report },
                        now,
                        approved,
                        ProtectedNumbers.isProtected(number, protectedSet),
                    ) ?: return@forEach
                val code = countryCode(number) ?: return@forEach
                val entry = ListEntry(number, listing.reason, listing.company)
                byCode.getOrPut(code) { mutableListOf() }.add(entry)
                rows
                    .map { it.country }
                    .distinct()
                    .filter { phone.getCountryCodeForRegion(it) != code }
                    .forEach { byRegion.getValue(it).add(entry) }
            }
            byRegion.keys.forEach { r ->
                phone.getCountryCodeForRegion(r).takeIf { it > 0 }?.let { byCode.getOrPut(it) { mutableListOf() } }
            }
            numbersDir.mkdirs()
            numbersDir.list().orEmpty().forEach { name ->
                national.find(name)?.let { byCode.getOrPut(it.groupValues[1].toInt()) { mutableListOf() } }
                abroad.find(name)?.let { byRegion.getOrPut(it.groupValues[1]) { mutableListOf() } }
            }
            val version = VERSION.format(Instant.ofEpochMilli(now)).toLong()
            val files =
                byCode.mapKeys { NumberList.nationalFile(it.key) } + byRegion.mapKeys { NumberList.abroadFile(it.key) }
            files.forEach { (name, entries) -> write(name, signer.sign(NumberList.write(version, entries))) }
            files.mapValues { it.value.size }
        }

    private fun countryCode(number: String): Int? =
        try {
            phone.parse(number, "ZZ").countryCode
        } catch (_: NumberParseException) {
            null
        }

    private fun write(
        name: String,
        bytes: ByteArray,
    ) {
        val tmp = File(numbersDir, "$name.tmp")
        tmp.writeBytes(bytes)
        Files.move(
            tmp.toPath(),
            File(numbersDir, name).toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE,
        )
    }

    private companion object {
        val VERSION: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMddHH").withZone(ZoneOffset.UTC)
    }
}
