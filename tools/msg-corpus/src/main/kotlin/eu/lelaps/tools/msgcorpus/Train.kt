package eu.lelaps.tools.msgcorpus

import eu.lelaps.core.common.Outcome
import eu.lelaps.core.text.FeatureSpec
import eu.lelaps.core.text.TextFeatures
import eu.lelaps.core.text.TextModel
import kotlinx.coroutines.runBlocking
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.exp
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Logistic regression on hashed letter groups (22.6), trained with AdaGrad.
 * Weights per item: inside each language, scams and normal messages weigh the same in total, so the model cannot
 * learn "Greek = scam". Greek (incl. Greeklish) as a whole weighs [GREEK_SHARE] of English (far fewer items).
 */
object Trainer {
    val SPEC = FeatureSpec(bits = 18, minGram = 3, maxGram = 5)
    private const val EPOCHS = 12
    private const val RATE = 0.5
    private const val L2 = 1e-6
    private const val GREEK_SHARE = 0.5
    private const val SEED = 2026
    private const val EPS = 1e-8

    private class Row(
        val buckets: IntArray,
        val y: Double,
        val weight: Double,
    )

    fun train(
        items: List<Item>,
        version: Long,
        spec: FeatureSpec = SPEC,
    ): TextModel {
        val cells = items.groupingBy { cellOf(it) }.eachCount()
        val rows =
            items.map {
                val cell = cellOf(it)
                val share = if (cell.first) GREEK_SHARE else 1.0
                Row(
                    TextFeatures.buckets(it.text, spec),
                    if (it.label ==
                        Label.SCAM
                    ) {
                        1.0
                    } else {
                        0.0
                    },
                    share / (2.0 * cells.getValue(cell)),
                )
            }
        val scale = rows.size / rows.sumOf { it.weight } // mean weight 1 keeps the learning rate meaningful
        val w = DoubleArray(1 shl spec.bits)
        val g2 = DoubleArray(w.size)
        var bias = 0.0
        var biasG2 = 0.0
        val random = Random(SEED)
        repeat(EPOCHS) {
            for (row in rows.shuffled(random)) {
                val x = if (row.buckets.isEmpty()) 0.0 else 1.0 / sqrt(row.buckets.size.toDouble())
                var z = bias
                for (b in row.buckets) z += w[b] * x
                val g = (1.0 / (1.0 + exp(-z)) - row.y) * row.weight * scale
                for (b in row.buckets) {
                    val gb = g * x + L2 * w[b]
                    g2[b] += gb * gb
                    w[b] -= RATE * gb / sqrt(g2[b] + EPS)
                }
                biasG2 += g * g
                bias -= RATE * g / sqrt(biasG2 + EPS)
            }
        }
        return TextModel(version, spec, bias.toFloat(), limit = 1f, weights = FloatArray(w.size) { w[it].toFloat() })
    }

    /** (Greek or Greeklish?, label). */
    private fun cellOf(item: Item) = (item.lang != "en") to item.label
}

/**
 * Trains on the train split and writes build/msg-corpus/text-model.bin. The limit is the lowest score at which the
 * whole check stays within the goal (≤ 1 false alarm per 1,000 normal messages, and none on our Greek normal set)
 * on items the model did not see: the validation split plus the train split scored out-of-fold (two halves, each
 * scored by a model trained on the other half; generated variants stay with their original).
 */
object TrainCommand {
    private const val MAX_FALSE_ALARMS_PER_1000 = 1.0
    private val limits = (50..95 step 5).map { it / 100f }

    /**
     * The model never counts alone (decision 2026-11-14): every false alarm found on real and QA messages came from
     * the model as the only sign, and e-mails are outside its training data. "1.01" = never sure. A lower value can
     * be tried again once real e-mails are in the training data.
     */
    private val sures = listOf(1.01f)

    fun run(): Int {
        val corpus = Corpus.read(Paths.corpus)
        // yyyyMMddHHmm: two models made on the same day must still differ (the phone keeps the newest).
        val version = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmm")).toLong()
        val train = corpus.filter { it.split == Split.TRAIN }
        val validation = corpus.filter { it.split == Split.VALIDATION }
        val final = shipped(Trainer.train(train, version))

        // Out-of-fold: (model trained without fold f) checks the real items of fold f.
        val folds = train.groupBy { foldOf(it) }
        val checks =
            folds.map { (f, held) ->
                shipped(Trainer.train(train.filter { foldOf(it) != f }, version)) to
                    held.filter { !it.synthetic }
            } +
                listOf(final to validation)
        // Every pair (limit ≤ sure) within the goal; keep the one that catches the most scams.
        val (limit, sure, caught) =
            limits
                .flatMap { l -> sures.filter { it >= l }.map { l to it } }
                .mapNotNull { (l, su) ->
                    val results = checks.flatMap { (m, items) -> resultsWith(m.withLimits(l, su), items) }
                    val all = Metrics.of(results)
                    val greek = Metrics.of(results.filter { it.first.lang != "en" })
                    println("limit $l sure $su: ${all.line("all")} ${greek.line("greek")}")
                    val ok = all.falseAlarmsPer1000 <= MAX_FALSE_ALARMS_PER_1000 && greek.falseAlarms == 0
                    if (ok) Triple(l, su, all.caught) else null
                }.maxWithOrNull(compareBy({ it.third }, { -it.first }))
                ?: Triple(limits.last(), sures.last(), 0)
        println("chosen: limit $limit, sure $sure, $caught caught")
        val model = final.withLimits(limit, sure)
        val file = File(Paths.out, "text-model.bin")
        file.writeBytes(model.encode())
        println("${file.path}: ${file.length() / 1024} KB")
        return 0
    }

    /** Two folds by the original text, so a generated variant lands in the same fold as its original. */
    private fun foldOf(
        item: Item,
    ) = Math.floorMod((item.ref?.takeIf { item.synthetic } ?: Augment.refOf(item.text)).hashCode(), 2)

    /** Through the file format once, so the limit is chosen with the precision the phone gets. */
    private fun shipped(m: TextModel) = (TextModel.decode(m.encode()) as Outcome.Success).value

    private fun resultsWith(
        model: TextModel,
        items: List<Item>,
    ) = runBlocking {
        val engine = Engine.load(model)
        items.map { it to engine.check(it.text, it.sender).verdict }
    }
}
