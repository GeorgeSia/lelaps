package eu.lelaps.tools.listbuilder

import eu.lelaps.core.lists.AppKeys
import eu.lelaps.core.lists.BloomFile
import eu.lelaps.core.lists.HashSetFile
import eu.lelaps.core.lists.ListDiff
import eu.lelaps.core.lists.ListKind
import eu.lelaps.core.lists.ListParser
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
)

@Serializable
data class OutputConfig(
    val file: String,
    val kind: String = "THREATS",
    /** "hashset", "bloom", or "file" (one "file:" source copied as it is, e.g. the text model). */
    val format: String = "hashset",
    val sources: List<String>,
    val falsePositiveRate: Double = 0.01,
    /** Minimum entries; fewer means a broken source, so the build stops. */
    val minEntries: Int = 1,
    /** "domains" or "apps" ([eu.lelaps.core.lists.AppKeys] entries; Phase 32). */
    val take: String = "domains",
    /** For "mvt:" sources: only lists whose name contains one of these (empty = all). */
    val include: List<String> = emptyList(),
    /** For "mvt:" sources: skip lists whose name contains one of these. */
    val exclude: List<String> = emptyList(),
    /** Also drop entries under a neverBlock domain (not only the domain itself). */
    val dropUnderNeverBlock: Boolean = false,
    /** Stop the build if one day adds more than this, or removes more than half (null = no check). */
    val maxDailyAdded: Int? = null,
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
 * "mvt:<url of indicators.yaml>" (every file of MVT's index) for the spyware lists (Phase 32).
 */
object BuildListsCommand {
    /** Tries per download. A short outage of a list server must not stop the daily build (2026-12-15). */
    const val FETCH_TRIES = 3

    /** Wait before the 2nd try; the 3rd waits twice as long. Tests set 0. */
    internal var retryWaitMs = 15_000L

    /** Where "mvt:" index items are fetched from. Tests point it at a local server. */
    internal var mvtRawBase = "https://raw.githubusercontent.com"

    /** A person checked a big change of a guarded list ("Run workflow" with allow_big_change). */
    internal var allowBigChange = System.getenv("LELAPS_ALLOW_BIG_CHANGE") == "1"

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
        val get = { source: String -> fetched.getOrPut(source) { fetch(source, root) } }
        val files = mutableListOf<ManifestFile>()
        for (output in config.outputs) {
            if (output.format == "file") {
                files += copyFile(output, root, out, version)
                continue
            }
            val domains = HashSet<String>()
            for (source in output.sources) {
                val parsed = entriesOf(source, output, get)
                println("  ${output.file} <- $source: ${parsed.blocked.size} entries (${parsed.skipped} skipped)")
                domains += parsed.blocked
                domains -= parsed.allowed
            }
            domains -= neverBlock
            domains -= neverFlag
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
                    HashSetFile.write(target, kind, version, hashes)
                    val prev = previous?.let { File(it, output.file) }?.takeIf { it.isFile }
                    if (prev != null) {
                        val base = HashSetFile.open(prev)
                        output.maxDailyAdded?.let { checkChange(output.file, base.toLongArray(), hashes, it) }
                        val diff = ListDiff.between(kind, base.version, base.toLongArray(), version, hashes)
                        val diffFile = File(out, "${output.file}.${base.version}.diff")
                        diffFile.writeBytes(diff.encode())
                        diffs += ManifestDiff(base.version, diffFile.name, diffFile.length(), sha256(diffFile))
                        println("  diff ${diffFile.name}: +${diff.added.size} -${diff.removed.size}")
                    }
                }
                "bloom" -> BloomFile.build(domains, output.falsePositiveRate, version, target)
                else -> error("unknown format ${output.format}")
            }
            files +=
                ManifestFile(
                    name = output.file,
                    kind = output.kind,
                    format = output.format,
                    version = version,
                    count = domains.size,
                    size = target.length(),
                    sha256 = sha256(target),
                    diffs = diffs,
                )
            println("${output.file}: ${domains.size} entries, ${target.length() / 1024} KiB")
        }
        val manifest = Manifest(version, ZonedDateTime.now(ZoneOffset.UTC).toString(), files)
        val manifestBytes = json.encodeToString(Manifest.serializer(), manifest).encodeToByteArray()
        File(out, "manifest.pack").writeBytes(loadSigner().sign(manifestBytes))
        println("manifest.pack: version $version, ${files.size} files")
        return 0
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
     * A guarded list (Phase 32) may not change a lot in one day: a broken or hostile source could otherwise
     * raise alerts on every phone. A person checks and runs the workflow with allow_big_change.
     */
    internal fun checkChange(
        file: String,
        before: LongArray,
        after: LongArray,
        maxAdded: Int,
    ) {
        val old = before.toHashSet()
        val new = after.toHashSet()
        val added = new.count { it !in old }
        val removed = old.count { it !in new }
        val tooBig = added > maxAdded || removed * 2 > old.size
        println("  $file: +$added -$removed since the last build")
        check(!tooBig || allowBigChange) {
            "$file: +$added -$removed in one day (limit +$maxAdded, or half removed). Check the source, then run " +
                "the workflow with allow_big_change."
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
    ): String =
        if (source.startsWith("file:")) {
            File(root, source.removePrefix("file:")).readText()
        } else {
            download(source)
        }

    /** Retries server errors (5xx), "too many requests" (429) and network errors; other answers fail at once. */
    private fun download(source: String): String {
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
                        if (it.isSuccessful) return it.body.string()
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
