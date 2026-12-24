package eu.lelaps.tools.listbuilder

import eu.lelaps.core.lists.AppKeys
import eu.lelaps.core.lists.BloomFile
import eu.lelaps.core.lists.Domains
import eu.lelaps.core.lists.HashSetFile
import eu.lelaps.core.lists.ListDiff
import eu.lelaps.core.lists.ListKind
import eu.lelaps.core.lists.ListParser
import eu.lelaps.core.lists.asDomainSet
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

@Serializable
data class ListsConfig(
    val outputs: List<OutputConfig>,
    /** Domains that must never be blocked (big sites, banks, government). */
    val neverBlock: List<String> = emptyList(),
    /** Apps that must never be flagged by an app list (Play services, Lelaps; Phase 32). */
    val neverFlagApps: List<String> = emptyList(),
    /**
     * Shared hosts and public suffixes (duckdns.org, com.gr, bit.ly): one bad entry for the whole host would block
     * thousands of unrelated sites, so the host itself is never a new entry (names under it still can be). One that
     * yesterday's list already had stays. For every domain list except one with [OutputConfig.keepSharedHosts];
     * [PublicSuffixes] apply to all of them.
     */
    val sharedHosts: List<String> = emptyList(),
)

@Serializable
data class OutputConfig(
    val file: String,
    val kind: String = "THREATS",
    /** "hashset", "bloom", or "file" (one "file:" source copied as it is, e.g. the text model). */
    val format: String = "hashset",
    val sources: List<String>,
    val falsePositiveRate: Double = 0.01,
    /**
     * For a Bloom list: sites that must not match by accident (a shop that is years old called "new", 2026-12-24).
     * Names in the list's own [sources] still match. "majestic:<source>" reads the Majestic Million CSV, other
     * sources are list text. [ListsConfig.neverBlock] is always added.
     */
    val knownSites: List<String> = emptyList(),
    /** Fewer known sites than this means a broken source, so the build stops. */
    val minKnownSites: Int = 0,
    /** Minimum entries; fewer means a broken source, so the build stops. */
    val minEntries: Int = 1,
    /** "domains" or "apps" ([eu.lelaps.core.lists.AppKeys] entries; Phase 32). */
    val take: String = "domains",
    /** For "mvt:" sources: only lists whose name contains one of these (empty = all). */
    val include: List<String> = emptyList(),
    /** For "mvt:" sources: skip lists whose name contains one of these. */
    val exclude: List<String> = emptyList(),
    /**
     * Also drop entries under a neverBlock domain (spyware: an alarm for sub.microsoft.com would scare people).
     * Threat and tracker lists keep them: phish.blogspot.com is a real entry. Names above a neverBlock domain are
     * dropped from every domain list, and so are public suffixes and shared hosts that yesterday's list did not have.
     */
    val dropUnderNeverBlock: Boolean = false,
    /**
     * The list is made of shared hosts (link shorteners: bit.ly must stay), so [ListsConfig.sharedHosts] is not
     * applied. Public suffixes and names above a neverBlock domain are still dropped.
     */
    val keepSharedHosts: Boolean = false,
    /**
     * A guarded list: one day may add at most this many entries and remove at most half (null = not guarded).
     * A guarded list that fails a check keeps yesterday's copy and is reported (see [BuildListsCommand.heldFile]).
     * Every list in packs/lists.json is guarded (security check M7). For a Bloom list, added = names that
     * yesterday's filter did not have.
     */
    val maxDailyAdded: Int? = null,
    /** For guarded app lists: at most this many new certificates a day (one certificate flags every app it signs). */
    val maxDailyAddedCerts: Int? = null,
)

@Serializable
data class Manifest(
    val version: Long,
    val createdAt: String,
    val files: List<ManifestFile>,
)

@Serializable
data class ManifestFile(
    val name: String,
    val kind: String,
    val format: String,
    val version: Long,
    val count: Int,
    val size: Long,
    val sha256: String,
    val diffs: List<ManifestDiff> = emptyList(),
)

@Serializable
data class ManifestDiff(
    val fromVersion: Long,
    val name: String,
    val size: Long,
    val sha256: String,
)

/**
 * build-lists <config.json> <outDir> [previousDir]
 * Downloads sources, writes list files, diffs against previousDir, writes signed manifest.pack.
 * Sources: http(s) URLs or "file:<path relative to repo root>"; "stix2:<url>" (one STIX2 file) and
 * "mvt:<url of indicators.yaml>" (every file of MVT's index) for the spyware lists (Phase 32);
 * "majestic:<source>" (the Majestic Million CSV) only for known sites.
 */
object BuildListsCommand {
    /** Tries per download. A short outage of a list server must not stop the daily build (2026-12-15). */
    const val FETCH_TRIES = 3

    /** The biggest source file the build reads (the biggest list today is under 20 MB). */
    const val MAX_DOWNLOAD_BYTES = 64L * 1024 * 1024

    /** The Majestic Million is about 80 MB. */
    private const val MAX_KNOWN_BYTES = 192L * 1024 * 1024

    /** Keeping known sites out may cost at most 1 in this many entries of a Bloom list. */
    private const val MAX_LOST_PART = 100

    /** At most this many dropped names are printed per list. */
    private const val LOGGED_NAMES = 50

    private const val MAJESTIC = "majestic:"

    /** Wait before the 2nd try; the 3rd waits twice as long. Tests set 0. */
    internal var retryWaitMs = 15_000L

    /** Where "mvt:" index items are fetched from. Tests point it at a local server. */
    internal var mvtRawBase = "https://raw.githubusercontent.com"

    /** A person checked a big change of a guarded list ("Run workflow" with allow_big_change). */
    internal var allowBigChange = System.getenv("LELAPS_ALLOW_BIG_CHANGE") == "1"

    /** Where the names of held guarded lists are written; the workflow fails after publishing if it is not empty. */
    internal var heldFile: File? = System.getenv("LELAPS_HELD_FILE")?.let(::File)

    private val json =
        Json {
            ignoreUnknownKeys = true
            prettyPrint = true
            encodeDefaults = true
        }
    private val client =
        OkHttpClient
            .Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.MINUTES)
            .build()

    fun run(args: List<String>): Int {
        if (args.size < 2) {
            System.err.println("usage: build-lists <config.json> <outDir> [previousDir]")
            return 2
        }
        val configFile = File(args[0])
        val root = repoRoot(configFile)
        val config = json.decodeFromString(ListsConfig.serializer(), configFile.readText())
        val out = File(args[1]).apply { mkdirs() }
        val previous = args.getOrNull(2)?.let(::File)
        val version = ZonedDateTime.now(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("yyyyMMddHH")).toLong()
        val neverBlock = config.neverBlock.toSet()
        val neverFlag = config.neverFlagApps.mapNotNull(AppKeys::pkg).toSet()
        val fetched = HashMap<String, String>()
        val get = { source: String ->
            // The big CSV is read once, for one list: not kept in memory.
            if (source.startsWith(MAJESTIC)) {
                fetch(source.removePrefix(MAJESTIC), root, MAX_KNOWN_BYTES)
            } else {
                fetched.getOrPut(source) { fetch(source, root) }
            }
        }
        val sharedHosts = config.sharedHosts.toSet()
        val files = mutableListOf<ManifestFile>()
        val held = mutableListOf<String>()
        for (output in config.outputs) {
            if (output.format == "file") {
                files += copyFile(output, root, out, version)
                continue
            }
            val prev = previous?.let { File(it, output.file) }?.takeIf { it.isFile }
            if (output.maxDailyAdded == null) {
                files += buildOutput(output, get, neverBlock, neverFlag, sharedHosts, out, version, prev)
                continue
            }
            // A guarded list (Phase 32): any failure keeps yesterday's copy, so the other lists still update.
            try {
                check(prev != null || allowBigChange) {
                    "${output.file}: no copy from yesterday to compare with. Check the source, then run the " +
                        "workflow with allow_big_change."
                }
                files += buildOutput(output, get, neverBlock, neverFlag, sharedHosts, out, version, prev)
            } catch (e: RuntimeException) {
                // Download, parse and guard failures: the list waits for a person, the rest still updates.
                held += output.file
                println("::warning::${output.file} held: ${e.message}")
                if (prev != null) files += keepPrevious(output, prev, out)
            }
        }
        heldFile?.writeText(held.joinToString("\n"))
        val manifest = Manifest(version, ZonedDateTime.now(ZoneOffset.UTC).toString(), files)
        val manifestBytes = json.encodeToString(Manifest.serializer(), manifest).encodeToByteArray()
        File(out, "manifest.pack").writeBytes(loadSigner().sign(manifestBytes))
        println("manifest.pack: version $version, ${files.size} files")
        return 0
    }

    /**
     * Never a whole public suffix or shared host, and never a site that must not be blocked or a name above one:
     * one such entry would block thousands of unrelated sites (security check M7).
     */
    internal fun shield(
        domains: Set<String>,
        neverBlock: Set<String>,
        sharedHosts: Set<String>,
    ): Set<String> = domains.filterNotTo(HashSet(), tooWide(neverBlock, sharedHosts))

    /** True for a name that [shield] drops. */
    private fun tooWide(
        neverBlock: Set<String>,
        sharedHosts: Set<String>,
    ): (String) -> Boolean {
        val neverOrAbove = neverBlock.flatMapTo(HashSet(), Domains::withParents)
        return { d -> d in sharedHosts || d in neverOrAbove || PublicSuffixes.covers(d) }
    }

    /**
     * The [wide] names that yesterday's published list already had: phones block them today, so they stay. The
     * source chose them on purpose (Hagezi lists some abused hosts whole, such as glitch.me); only a name that
     * appears overnight, as from a broken source, is dropped (security check M7). Never a name at or above a
     * site that must never be blocked, and never in a Bloom list, whose filter cannot say exactly what it had.
     */
    private fun alreadyBlocked(
        output: OutputConfig,
        wide: List<String>,
        neverBlock: Set<String>,
        prev: File?,
    ): Set<String> {
        if (wide.isEmpty() || prev == null || output.format != "hashset") return emptySet()
        val published = HashSetFile.open(prev).asDomainSet()
        val neverOrAbove = neverBlock.flatMapTo(HashSet(), Domains::withParents)
        return wide.filterTo(HashSet()) { it !in neverOrAbove && published.containsExact(it) }
    }

    /** Yesterday's file, unchanged (same version, so phones that have it download nothing). */
    private fun keepPrevious(
        output: OutputConfig,
        prev: File,
        out: File,
    ): ManifestFile {
        val target = File(out, output.file)
        prev.copyTo(target, overwrite = true)
        val (version, count) =
            if (output.format == "bloom") {
                BloomFile.parse(target.readBytes()).let { it.version to it.count }
            } else {
                HashSetFile.open(target).let { it.version to it.count }
            }
        return ManifestFile(output.file, output.kind, output.format, version, count, target.length(), sha256(target))
    }

    private fun buildOutput(
        output: OutputConfig,
        get: (String) -> String,
        neverBlock: Set<String>,
        neverFlag: Set<String>,
        sharedHosts: Set<String>,
        out: File,
        version: Long,
        prev: File?,
    ): ManifestFile {
        val domains = HashSet<String>()
        for (source in output.sources) {
            val parsed = entriesOf(source, output, get)
            println("  ${output.file} <- $source: ${parsed.blocked.size} entries (${parsed.skipped} skipped)")
            domains += parsed.blocked
            domains -= parsed.allowed
        }
        domains -= neverBlock
        domains -= neverFlag
        if (output.take == "domains") {
            val wide = domains.filter(tooWide(neverBlock, if (output.keepSharedHosts) emptySet() else sharedHosts))
            val kept = alreadyBlocked(output, wide, neverBlock, prev)
            if (kept.isNotEmpty()) {
                println(
                    "  ${output.file}: kept ${kept.size} public suffixes or shared hosts that phones already block:",
                )
                println("    ${kept.sorted().take(LOGGED_NAMES)}")
            }
            val dropped = wide.filterNot { it in kept }
            if (dropped.isNotEmpty()) {
                println(
                    "  ${output.file}: dropped ${dropped.size} public suffixes, shared hosts or never-block parents:",
                )
                println("    ${dropped.sorted().take(LOGGED_NAMES)}")
            }
            domains -= dropped.toSet()
        }
        if (output.dropUnderNeverBlock) {
            val under = domains.filter { d -> neverBlock.any { d.endsWith(".$it") } }
            if (under.isNotEmpty()) println("  ${output.file}: dropped ${under.size} under neverBlock: $under")
            domains -= under.toSet()
        }
        check(domains.size >= output.minEntries) {
            "${output.file}: only ${domains.size} entries (min ${output.minEntries}); a source may be broken"
        }
        val target = File(out, output.file)
        val diffs = mutableListOf<ManifestDiff>()
        when (output.format) {
            "hashset" -> {
                val kind = ListKind.valueOf(output.kind)
                val hashes = HashSetFile.hashesOf(domains)
                if (prev != null) {
                    val base = HashSetFile.open(prev)
                    output.maxDailyAdded?.let { checkChange(output.file, base.toLongArray(), hashes, it) }
                    output.maxDailyAddedCerts?.let { max ->
                        checkCerts(output.file, base.toLongArray(), domains.filter { it.startsWith("cert") }, max)
                    }
                }
                HashSetFile.write(target, kind, version, hashes)
                if (prev != null) {
                    val base = HashSetFile.open(prev)
                    val diff = ListDiff.between(kind, base.version, base.toLongArray(), version, hashes)
                    val diffFile = File(out, "${output.file}.${base.version}.diff")
                    diffFile.writeBytes(diff.encode())
                    diffs += ManifestDiff(base.version, diffFile.name, diffFile.length(), sha256(diffFile))
                    println("  diff ${diffFile.name}: +${diff.added.size} -${diff.removed.size}")
                }
            }
            "bloom" -> {
                if (prev != null) {
                    output.maxDailyAdded?.let {
                        checkBloomChange(output.file, BloomFile.parse(prev.readBytes()), domains, it)
                    }
                }
                buildBloom(output, domains, knownSites(output, get, neverBlock), version, target)
            }
            else -> error("unknown format ${output.format}")
        }
        return ManifestFile(
            name = output.file,
            kind = output.kind,
            format = output.format,
            version = version,
            count = domains.size,
            size = target.length(),
            sha256 = sha256(target),
            diffs = diffs,
        ).also { println("${output.file}: ${domains.size} entries, ${target.length() / 1024} KiB") }
    }

    /** Builds a Bloom list and reads it back: one known site that still matches stops the build. */
    private fun buildBloom(
        output: OutputConfig,
        domains: Set<String>,
        known: Set<String>,
        version: Long,
        target: File,
    ) {
        val lost = BloomFile.build(domains, output.falsePositiveRate, version, target, known)
        println("  ${output.file}: ${known.size} known sites kept out, $lost entries lost for it")
        check(lost * MAX_LOST_PART <= domains.size) { "${output.file}: $lost entries lost for the known sites" }
        val built = BloomFile.parse(target.readBytes())
        val wrong = known.filter { it !in domains && built.mightContain(it) }
        check(wrong.isEmpty()) { "${output.file}: ${wrong.size} known sites still match" }
    }

    /** The known sites and the names above them: the app asks about "shop.gr", also for "www.shop.gr". */
    private fun knownSites(
        output: OutputConfig,
        get: (String) -> String,
        neverBlock: Set<String>,
    ): Set<String> {
        val names = HashSet<String>()
        for (source in output.knownSites) {
            val text = get(source)
            if (source.startsWith(MAJESTIC)) {
                // GlobalRank,TldRank,Domain,TLD,…
                text.lineSequence().drop(1).mapNotNullTo(names) { line ->
                    line.split(',', limit = 4).getOrNull(2)?.let(Domains::normalize)
                }
            } else {
                names += ListParser.parse(text).blocked
            }
        }
        check(names.size >= output.minKnownSites) {
            "${output.file}: only ${names.size} known sites (min ${output.minKnownSites}); a source may be broken"
        }
        return (names + neverBlock).flatMapTo(HashSet(), Domains::withParents)
    }

    /** Reads one source in the way the output wants: list text, STIX2 file, or MVT index. */
    private fun entriesOf(
        source: String,
        output: OutputConfig,
        get: (String) -> String,
    ): ListParser.Parsed {
        val take = Stix2.Take.valueOf(output.take.uppercase())
        val stixFiles: List<String> =
            when {
                source.startsWith("stix2:") -> listOf(source.removePrefix("stix2:"))
                source.startsWith("mvt:") -> {
                    val items = MvtIndex.parse(get(source.removePrefix("mvt:")), mvtRawBase)
                    val chosen =
                        items.filter { item ->
                            (output.include.isEmpty() || output.include.any { item.name.contains(it, true) }) &&
                                output.exclude.none { item.name.contains(it, true) }
                        }
                    chosen.filter { it.url == null }.forEach { println("  skipped (not a GitHub file): ${it.name}") }
                    check(chosen.any { it.url != null }) { "${output.file}: no list chosen from $source" }
                    chosen.mapNotNull { it.url }
                }
                else -> emptyList()
            }
        if (source.startsWith("stix2:") || source.startsWith("mvt:")) {
            val entries = HashSet<String>()
            var skipped = 0
            for (url in stixFiles) {
                val parsed = Stix2.parse(get(url), take)
                entries += parsed.entries
                skipped += parsed.skipped
            }
            return ListParser.Parsed(entries, emptySet(), skipped)
        }
        val text = get(source)
        if (take == Stix2.Take.DOMAINS) return ListParser.parse(text.lineSequence())
        val lines = text.lineSequence().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }.toList()
        val keys = lines.mapNotNull(AppKeys::parse).toSet()
        return ListParser.Parsed(keys, emptySet(), lines.size - keys.size)
    }

    /**
     * A guarded list (Phase 32, all lists since security check M7) may not change a lot in one day: a broken or
     * hostile source could otherwise block sites or raise alerts on every phone. A person checks and runs the
     * workflow with allow_big_change.
     */
    internal fun checkChange(
        file: String,
        before: LongArray,
        after: LongArray,
        maxAdded: Int,
    ) {
        val old = before.toHashSet()
        val new = after.toHashSet()
        checkCounts(file, added = new.count { it !in old }, removed = old.count { it !in new }, old.size, maxAdded)
    }

    /**
     * [checkChange] for a Bloom list (new sites), which keeps no names: added = names that yesterday's filter did
     * not have (about 1% of new names look old), removed = yesterday's count minus the names that stayed.
     */
    internal fun checkBloomChange(
        file: String,
        before: BloomFile,
        after: Collection<String>,
        maxAdded: Int,
    ) {
        val added = after.count { !before.mightContain(it) }
        val removed = (before.count - (after.size - added)).coerceAtLeast(0)
        checkCounts(file, added, removed, before.count, maxAdded)
    }

    private fun checkCounts(
        file: String,
        added: Int,
        removed: Int,
        oldSize: Int,
        maxAdded: Int,
    ) {
        val tooBig = added > maxAdded || removed * 2 > oldSize
        println("  $file: +$added -$removed since the last build")
        check(!tooBig || allowBigChange) {
            "$file: +$added -$removed in one day (limit +$maxAdded, or half removed). Check the source, then run " +
                "the workflow with allow_big_change."
        }
    }

    /** One certificate flags every app it signs, so new certificates have their own small daily limit. */
    internal fun checkCerts(
        file: String,
        before: LongArray,
        certKeys: Collection<String>,
        maxAdded: Int,
    ) {
        val old = before.toHashSet()
        val added = HashSetFile.hashesOf(certKeys).count { it !in old }
        println("  $file: +$added new certificates since the last build")
        check(added <= maxAdded || allowBigChange) {
            "$file: +$added new certificates in one day (limit +$maxAdded). Check the source, then run the " +
                "workflow with allow_big_change."
        }
    }

    /** Copies one file from the repo (the text model, 22.7) into the signed manifest without changing it. */
    private fun copyFile(
        output: OutputConfig,
        root: File,
        out: File,
        version: Long,
    ): ManifestFile {
        val source = output.sources.single()
        require(source.startsWith("file:")) { "${output.file}: format file needs one file: source" }
        val target = File(out, output.file)
        File(root, source.removePrefix("file:")).copyTo(target, overwrite = true)
        println("${output.file}: copied, ${target.length() / 1024} KiB")
        return ManifestFile(output.file, output.kind, output.format, version, 0, target.length(), sha256(target))
    }

    private fun fetch(
        source: String,
        root: File,
        maxBytes: Long = MAX_DOWNLOAD_BYTES,
    ): String =
        if (source.startsWith("file:")) {
            File(root, source.removePrefix("file:")).readText()
        } else {
            download(source, maxBytes)
        }

    /** Retries server errors (5xx), "too many requests" (429) and network errors; other answers fail at once. */
    private fun download(
        source: String,
        maxBytes: Long,
    ): String {
        var last: Exception? = null
        repeat(FETCH_TRIES) { attempt ->
            if (attempt > 0) {
                println("  try ${attempt + 1}/$FETCH_TRIES for $source after: ${last?.message}")
                Thread.sleep(retryWaitMs * attempt)
            }
            try {
                client
                    .newCall(Request.Builder().url(source).header("User-Agent", "lelaps-list-builder").build())
                    .execute()
                    .use {
                        if (it.isSuccessful) {
                            val body = it.body.source()
                            check(!body.request(maxBytes + 1)) { "$source is over $maxBytes bytes" }
                            return body.buffer.readUtf8()
                        }
                        val error = IllegalStateException("HTTP ${it.code} for $source")
                        if (it.code != 429 && it.code < 500) throw error
                        last = error
                    }
            } catch (e: IOException) {
                last = e
            }
        }
        val failure = last
        throw if (failure is IllegalStateException) {
            failure
        } else {
            IllegalStateException(
                "download failed for $source",
                failure,
            )
        }
    }

    private fun repoRoot(start: File): File =
        generateSequence(start.absoluteFile.parentFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").exists() } ?: start.absoluteFile.parentFile

    fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
