package eu.lelaps.tools.msgcorpus

import eu.lelaps.core.common.Outcome
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.Verdict
import eu.lelaps.core.link.LinkChecker
import eu.lelaps.core.link.LinkContext
import eu.lelaps.core.lists.HashSetFile
import eu.lelaps.core.lists.asDomainSet
import eu.lelaps.core.rules.PackCodec
import eu.lelaps.core.text.MessageCheck
import eu.lelaps.core.text.SenderCheck
import eu.lelaps.core.text.TextModel
import eu.lelaps.core.text.TextRules
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale

/** The app's message check with the built-in packs and lists (no downloaded lists, no AI, no short-link expansion). */
object Engine {
    const val BUILT_IN_MODEL = "app/src/main/assets/lists/text-model.bin"

    /** [root] = repo root (the commands run there; tests pass it). */
    fun load(
        model: TextModel? = null,
        root: File = File("."),
    ): MessageCheck {
        val region = PackCodec.decodeRegion(File(root, "packs/src/region-gr.json").readBytes())
        val global = PackCodec.decodeGlobal(File(root, "packs/src/global.json").readBytes())
        val lists = File(root, "app/src/main/assets/lists")
        val brands = region.brands + global.brands
        val ctx =
            LinkContext(
                threats = HashSetFile.open(File(lists, "threats-medium.bin")).asDomainSet(),
                shorteners = HashSetFile.open(File(lists, "shorteners.bin")).asDomainSet(),
                shortenerNames = global.shortenerDomains.toSet(),
                brands = brands,
                riskyTlds = global.riskyTlds.toSet(),
            )
        return MessageCheck(
            links = LinkChecker({ ctx }),
            text = TextRules(region.scamPatterns + global.scamPatterns),
            sender = SenderCheck(brands),
            model = model,
            homeCountry = region.country,
        )
    }
}

/** Counts for one group of test messages. An alert = any level above SAFE. */
@Serializable
data class Metrics(
    val normal: Int = 0,
    val falseAlarms: Int = 0,
    val scams: Int = 0,
    val caught: Int = 0,
    val caughtDanger: Int = 0,
) {
    val falseAlarmsPer1000: Double get() = if (normal == 0) 0.0 else falseAlarms * PER_1000 / normal
    val catchRate: Double get() = if (scams == 0) 0.0 else caught.toDouble() / scams

    operator fun plus(r: Pair<Item, Verdict>): Metrics {
        val alert = r.second.level != RiskLevel.SAFE
        return if (r.first.label == Label.NORMAL) {
            copy(normal = normal + 1, falseAlarms = falseAlarms + if (alert) 1 else 0)
        } else {
            copy(
                scams = scams + 1,
                caught = caught + if (alert) 1 else 0,
                caughtDanger = caughtDanger + if (r.second.level == RiskLevel.DANGER) 1 else 0,
            )
        }
    }

    fun line(name: String) =
        "| $name | $normal | $falseAlarms | ${fmt(
            falseAlarmsPer1000,
        )} | $scams | $caught | ${pct(catchRate)} | $caughtDanger |"

    companion object {
        const val PER_1000 = 1000.0

        fun of(results: List<Pair<Item, Verdict>>) = results.fold(Metrics()) { m, r -> m + r }
    }
}

/** What CI compares: overall and Greek. */
@Serializable
data class Baseline(
    val all: Metrics,
    val greek: Metrics,
)

object EvaluateCommand {
    private val json =
        Json {
            prettyPrint = true
            encodeDefaults = true
        }

    fun run(args: List<String>): Int {
        if (!Paths.corpus.exists()) {
            System.err.println("Run buildCorpus first.")
            return 2
        }
        val engine = Engine.load(modelFrom(args))
        val test = Corpus.read(Paths.corpus).filter { it.split == Split.TEST }
        val results = runBlocking { test.map { it to engine.check(it.text, it.sender).verdict } }
        val now = Baseline(Metrics.of(results), Metrics.of(results.filter { it.first.lang != "en" }))
        val report = Report.markdown(results)
        File(Paths.out, "report.md").apply { parentFile.mkdirs() }.writeText(report)
        // Every alert, one per line, sorted: diff two runs to see exactly what a change gained or lost.
        File(Paths.out, "alerts.tsv").writeText(
            results
                .filter { it.second.level != RiskLevel.SAFE }
                .map { "${it.first.label}\t${it.second.level}\t${it.first.text.replace(Regex("\\s+"), " ")}" }
                .sorted()
                .joinToString("\n", postfix = "\n"),
        )
        println(report.substringBefore("## False alarms"))
        if ("--write-baseline" in args) Paths.baseline.writeText(json.encodeToString(Baseline.serializer(), now) + "\n")
        if ("--check" in args) return check(now)
        return 0
    }

    /** `--model <file>`, else the built-in model the app ships (if there is one). */
    private fun modelFrom(args: List<String>): TextModel? {
        val path = args.indexOf("--model").takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }
        val file = File(path ?: Engine.BUILT_IN_MODEL)
        if (!file.exists()) return null
        return when (val m = TextModel.decode(file.readBytes())) {
            is Outcome.Success ->
                m.value.also {
                    println("model ${file.path}, version ${it.version}, limit ${it.limit}")
                }
            is Outcome.Failure -> error("bad model ${file.path}: ${m.error.message}")
        }
    }

    /** Fails when a change raises false alarms or lowers the catch rate (overall or Greek). */
    private fun check(now: Baseline): Int {
        val base = json.decodeFromString(Baseline.serializer(), Paths.baseline.readText())
        val problems =
            listOf("all" to (base.all to now.all), "greek" to (base.greek to now.greek)).flatMap { (name, p) ->
                val (b, n) = p
                listOfNotNull(
                    "$name: more false alarms (${n.falseAlarms} > ${b.falseAlarms})".takeIf {
                        n.falseAlarms >
                            b.falseAlarms
                    },
                    "$name: fewer scams caught (${n.caught} < ${b.caught})".takeIf { n.caught < b.caught },
                )
            }
        problems.forEach { System.err.println("WORSE THAN BASELINE: $it") }
        return if (problems.isEmpty()) 0 else 1
    }
}

object Report {
    private const val EXAMPLES = 25
    private const val SHOW_CHARS = 160

    fun markdown(results: List<Pair<Item, Verdict>>): String =
        buildString {
            appendLine("# Message check on the test split")
            appendLine()
            appendLine("| group | normal | false alarms | per 1,000 | scams | caught | catch rate | caught 🔴 |")
            appendLine("|---|---|---|---|---|---|---|---|")
            appendLine(Metrics.of(results).line("all"))
            results.groupBy { it.first.lang }.toSortedMap().forEach { (k, v) ->
                appendLine(Metrics.of(v).line("lang $k"))
            }
            results.groupBy { it.first.channel }.toSortedMap().forEach { (k, v) ->
                appendLine(Metrics.of(v).line("channel ${k.name.lowercase()}"))
            }
            results.groupBy { it.first.source }.toSortedMap().forEach { (k, v) ->
                appendLine(Metrics.of(v).line("source $k"))
            }
            appendLine()
            appendLine("## False alarms")
            results
                .filter { it.first.label == Label.NORMAL && it.second.level != RiskLevel.SAFE }
                .take(EXAMPLES)
                .forEach { appendLine("- ${it.second.level} ${it.second.reasons}: ${short(it.first.text)}") }
            appendLine()
            appendLine("## Missed scams (first $EXAMPLES)")
            results
                .filter { it.first.label == Label.SCAM && it.second.level == RiskLevel.SAFE }
                .take(EXAMPLES)
                .forEach { appendLine("- [${it.first.lang}] ${short(it.first.text)}") }
        }

    private fun short(text: String) = text.replace(Regex("\\s+"), " ").take(SHOW_CHARS)
}

private fun fmt(d: Double) = String.format(Locale.ROOT, "%.1f", d)

private fun pct(d: Double) = String.format(Locale.ROOT, "%.1f %%", d * Metrics.PER_1000 / 10)
