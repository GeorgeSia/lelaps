package eu.lelaps.tools.msgcorpus

import eu.lelaps.core.text.TextNormalizer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
enum class Label {
    @SerialName("scam")
    SCAM,

    @SerialName("normal")
    NORMAL,
}

@Serializable
enum class Channel {
    @SerialName("sms")
    SMS,

    @SerialName("chat")
    CHAT,

    @SerialName("email")
    EMAIL,
}

@Serializable
enum class Split {
    @SerialName("train")
    TRAIN,

    @SerialName("validation")
    VALIDATION,

    @SerialName("test")
    TEST,
}

/** One labelled message. [split] is only set for items that must stay in one split (e.g. user reports → test). */
@Serializable
data class Item(
    val text: String,
    val label: Label,
    val lang: String,
    val channel: Channel,
    val source: String,
    val synthetic: Boolean = false,
    val split: Split? = null,
    /** Name or number shown as sender in the notification, if known. */
    val sender: String? = null,
    /** Public report the item was written from (Greek seed set). */
    val ref: String? = null,
)

object Corpus {
    val json =
        Json {
            ignoreUnknownKeys = false
            encodeDefaults = false
            explicitNulls = false
        }

    fun read(file: File): List<Item> =
        file
            .readLines(Charsets.UTF_8)
            .filter { it.isNotBlank() && !it.startsWith("//") }
            .map { json.decodeFromString(Item.serializer(), it) }

    fun write(
        file: File,
        items: List<Item>,
    ) {
        file.parentFile?.mkdirs()
        file.writeText(
            items.joinToString("\n", postfix = "\n") {
                json.encodeToString(Item.serializer(), it)
            },
            Charsets.UTF_8,
        )
    }

    /**
     * Key for duplicates: same words with other numbers, spaces, accents or punctuation count as the same message
     * ("Your code is 1234" = "your code is 9876").
     */
    fun dedupeKey(text: String): String =
        TextNormalizer
            .normalize(text)
            .replace(Regex("\\d+"), "0")
            .filter { it.isLetterOrDigit() }

    /** Keeps the first item for each key; real items win over synthetic ones. */
    fun distinct(items: List<Item>): List<Item> =
        items
            .sortedBy { it.synthetic }
            .distinctBy { dedupeKey(it.text) }

    /** Fixed split from the text itself: the same message always lands in the same split. */
    fun splitOf(item: Item): Split {
        item.split?.let { return it }
        if (item.synthetic) return Split.TRAIN
        val bucket = Math.floorMod(fnv1a(dedupeKey(item.text)), PERCENT)
        // Our small written set: half for training, half for testing (no validation), so the test has enough Greek.
        if (item.source.startsWith(WRITTEN)) return if (bucket < HALF) Split.TRAIN else Split.TEST
        return when {
            bucket < TRAIN_PERCENT -> Split.TRAIN
            bucket < TRAIN_PERCENT + VALIDATION_PERCENT -> Split.VALIDATION
            else -> Split.TEST
        }
    }

    fun withSplits(items: List<Item>): List<Item> = items.map { it.copy(split = splitOf(it)) }

    private fun fnv1a(s: String): Int {
        var h = FNV_OFFSET
        for (c in s) {
            h = h xor c.code
            h *= FNV_PRIME
        }
        return h
    }

    const val WRITTEN = "lelaps-written"
    private const val HALF = 50
    private const val PERCENT = 100
    private const val TRAIN_PERCENT = 70
    private const val VALIDATION_PERCENT = 15
    private const val FNV_OFFSET = -0x7ee3623b // 0x811C9DC5
    private const val FNV_PRIME = 0x01000193
}
