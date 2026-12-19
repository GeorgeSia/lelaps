package eu.lelaps.tools.msgcorpus

import java.io.File
import kotlin.system.exitProcess

/** Paths, relative to the repo root (Gradle runs the commands there). */
object Paths {
    val data = File("tools/msg-corpus/data")

    /** Copies of the public sets (Mendeley blocks automated downloads). */
    val kept = File(data, "public")
    val out = File("build/msg-corpus")
    val cache = File(out, "cache")
    val corpus = File(out, "corpus.jsonl")
    val baseline = File("tools/msg-corpus/baseline.json")
}

fun main(args: Array<String>) {
    exitProcess(run(args.toList()))
}

fun run(args: List<String>): Int =
    when (args.firstOrNull()) {
        "build" -> BuildCommand.run()
        "evaluate" -> EvaluateCommand.run(args.drop(1))
        "train" -> TrainCommand.run()
        else -> {
            System.err.println("usage: build | evaluate [--check] [--write-baseline] | train")
            2
        }
    }

/** Reads the public sets (kept copies), adds the seed files, removes duplicates, fixes the splits. */
object BuildCommand {
    fun run(): Int {
        val public = PublicSets.all.flatMap { PublicSets.load(it, Paths.cache, keptDir = Paths.kept) }
        val seeds =
            Paths.data.listFiles { f ->
                f.name.endsWith(".jsonl")
            }.orEmpty().sortedBy { it.name }.flatMap(Corpus::read)
        val items = Corpus.withSplits(Corpus.distinct(public + seeds + Augment.of(seeds)))
        Corpus.write(Paths.corpus, items)
        println(Stats.table(items))
        return 0
    }
}

object Stats {
    fun table(items: List<Item>): String =
        buildString {
            appendLine("| split | lang | channel | scam | normal |")
            appendLine("|---|---|---|---|---|")
            items
                .groupBy { Triple(it.split, it.lang, it.channel) }
                .toSortedMap(compareBy({ it.first }, { it.second }, { it.third }))
                .forEach { (k, list) ->
                    val scam = list.count { it.label == Label.SCAM }
                    appendLine(
                        "| ${k.first?.name?.lowercase()} | ${k.second} | ${k.third.name.lowercase()} | $scam | ${list.size - scam} |",
                    )
                }
        }
}
