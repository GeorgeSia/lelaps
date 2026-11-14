package eu.lelaps.core.text

import eu.lelaps.core.common.AppError
import eu.lelaps.core.common.Outcome
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.sqrt

/** How a text becomes letter groups: groups of [minGram]..[maxGram] characters, hashed into 2^[bits] buckets. */
data class FeatureSpec(
    val bits: Int,
    val minGram: Int,
    val maxGram: Int,
)

/**
 * Letter groups of a message (Phase 22 text model). The PC trainer and the phone use this same code, so a
 * message gets the same score on both. Lower case, no accents, σ for ς, every digit is 0, every link is one sign.
 */
object TextFeatures {
    private val link =
        Regex("(https?://|www\\.)\\S+|\\b[\\w-]+\\.(top|xyz|online|info|site|com|net|gr|org|help|cc)(/\\S*)?")
    private val digit = Regex("\\d")
    private const val LINK_SIGN = " § "
    private const val FNV_OFFSET = -0x7ee3623b // 0x811C9DC5
    private const val FNV_PRIME = 0x01000193

    fun prepare(text: String): String =
        " " + TextNormalizer.normalize(link.replace(text.take(MAX_CHARS), LINK_SIGN)).replace(digit, "0") + " "

    /** Sorted, unique bucket numbers of all letter groups. */
    fun buckets(
        text: String,
        spec: FeatureSpec,
    ): IntArray {
        val s = prepare(text)
        val mask = (1 shl spec.bits) - 1
        val out = HashSet<Int>()
        for (n in spec.minGram..spec.maxGram) {
            for (i in 0..s.length - n) out += hash(s, i, n) and mask
        }
        return out.toIntArray().apply { sort() }
    }

    private fun hash(
        s: String,
        from: Int,
        n: Int,
    ): Int {
        var h = FNV_OFFSET xor n
        for (i in from until from + n) {
            h = h xor s[i].code
            h *= FNV_PRIME
        }
        return h
    }

    private const val MAX_CHARS = 2_000
}

/** What the text model says about one message. */
enum class ModelSign { NONE, LIKELY, SURE }

/**
 * Linear text model: probability = sigmoid(bias + sum of the weights of the message's letter groups / √count).
 * Trained on the PC (`tools/msg-corpus`), shipped in the signed pack. From [limit] the text counts as one strong
 * sign when the message has at least one other sign; from [sure] also on its own. An alert still needs a request
 * (see [MessageVerdict]).
 */
class TextModel(
    val version: Long,
    val spec: FeatureSpec,
    val bias: Float,
    val limit: Float,
    private val weights: FloatArray,
    val sure: Float = limit,
) {
    init {
        require(weights.size == 1 shl spec.bits) { "weights size" }
    }

    fun score(text: String): Float = scoreOf(TextFeatures.buckets(text, spec))

    fun scoreOf(buckets: IntArray): Float {
        if (buckets.isEmpty()) return sigmoid(bias)
        var sum = 0f
        for (b in buckets) sum += weights[b]
        return sigmoid(bias + sum / sqrt(buckets.size.toFloat()))
    }

    fun signOf(text: String): ModelSign =
        score(text).let {
            when {
                it >= sure -> ModelSign.SURE
                it >= limit -> ModelSign.LIKELY
                else -> ModelSign.NONE
            }
        }

    /** Same weights, other limits (the trainer tries several). */
    fun withLimits(
        limit: Float,
        sure: Float,
    ) = TextModel(version, spec, bias, limit, weights, sure)

    /**
     * File: magic, format, version, bits, min, max, bias, limit, sure, scale, then each weight as a 16-bit integer
     * (weight = integer × scale). Big-endian. 2^18 weights = 512 KB.
     */
    fun encode(): ByteArray {
        val maxAbs = weights.maxOfOrNull { kotlin.math.abs(it) }?.takeIf { it > 0f } ?: 1f
        val scale = maxAbs / Short.MAX_VALUE
        val buf = ByteBuffer.allocate(HEADER + weights.size * 2).order(ByteOrder.BIG_ENDIAN)
        buf.putInt(MAGIC).putShort(FORMAT).putLong(version)
        buf.put(spec.bits.toByte()).put(spec.minGram.toByte()).put(spec.maxGram.toByte()).put(0)
        buf.putFloat(bias).putFloat(limit).putFloat(sure).putFloat(scale)
        weights.forEach { buf.putShort(Math.round(it / scale).toShort()) }
        return buf.array()
    }

    companion object {
        private const val MAGIC = 0x4C544D31 // "LTM1"
        private const val FORMAT: Short = 1
        private const val HEADER = 4 + 2 + 8 + 4 + 4 + 4 + 4 + 4
        private const val MAX_BITS = 20

        /**
         * The model to use: the newest of the downloaded and the built-in one. A downloaded file older than the
         * built-in copy (e.g. left from before an app update) never replaces it.
         */
        fun newest(vararg candidates: TextModel?): TextModel? = candidates.filterNotNull().maxByOrNull { it.version }

        fun decode(bytes: ByteArray): Outcome<TextModel> {
            if (bytes.size < HEADER) return Outcome.Failure(AppError.Parse("text model too short"))
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            if (buf.getInt() != MAGIC ||
                buf.getShort() != FORMAT
            ) {
                return Outcome.Failure(AppError.Parse("not a text model"))
            }
            val version = buf.getLong()
            val spec = FeatureSpec(buf.get().toInt(), buf.get().toInt(), buf.get().toInt())
            buf.get()
            val bias = buf.getFloat()
            val limit = buf.getFloat()
            val sure = buf.getFloat()
            val scale = buf.getFloat()
            if (spec.bits !in 1..MAX_BITS || spec.minGram !in 1..spec.maxGram || !scale.isFinite()) {
                return Outcome.Failure(AppError.Parse("bad text model settings"))
            }
            val count = 1 shl spec.bits
            if (bytes.size != HEADER + count * 2) return Outcome.Failure(AppError.Parse("text model size mismatch"))
            val weights = FloatArray(count) { buf.getShort() * scale }
            return Outcome.Success(TextModel(version, spec, bias, limit, weights, sure))
        }
    }
}

private fun sigmoid(x: Float) = (1.0 / (1.0 + exp(-x.toDouble()))).toFloat()
