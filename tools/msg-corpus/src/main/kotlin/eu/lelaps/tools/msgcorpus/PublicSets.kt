package eu.lelaps.tools.msgcorpus

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/** A public data set at a pinned version (docs/message-data.md). */
data class PublicSet(
    val id: String,
    val url: String,
    val sha256: String,
    val entry: String,
    val parse: (String) -> List<Item>,
)

object PublicSets {
    val all =
        listOf(
            PublicSet(
                id = "mishra-soni-2022",
                url =
                    "https://data.mendeley.com/public-files/datasets/f45bkkt8pr/files/" +
                        "edb361de-918d-469f-9106-e84823830665/file_downloaded",
                sha256 = "9bbf3188fdad81495d8e82825648b9b63b53fc86841a3d26c02629990b233cc3",
                entry = "Dataset_5971.csv",
                parse = ::parseMishraSoni,
            ),
            PublicSet(
                id = "uci-sms-spam",
                url = "https://archive.ics.uci.edu/static/public/228/sms+spam+collection.zip",
                sha256 = "1587ea43e58e82b14ff1f5425c88e17f8496bfcdb67a583dbff9eefaf9963ce3",
                entry = "SMSSpamCollection",
                parse = ::parseUci,
            ),
        )

    /**
     * Uses the copy kept in the repo ([keptDir], tools/msg-corpus/data/public) if there is one, else downloads (or
     * reuses the cached copy). Checks SHA-256 either way and returns the parsed items. Copies are kept because
     * Mendeley started refusing automated downloads (CI, 2026-12-19); both sets are CC BY 4.0 (SOURCES.txt).
     */
    fun load(
        set: PublicSet,
        cacheDir: File,
        client: OkHttpClient = defaultClient(),
        keptDir: File? = null,
    ): List<Item> {
        val kept = keptDir?.let { File(it, "${set.id}.zip") }
        val zip = if (kept != null && kept.exists()) kept else File(cacheDir, "${set.id}.zip")
        if (zip != kept && (!zip.exists() || sha256(zip.readBytes()) != set.sha256)) {
            cacheDir.mkdirs()
            client.newCall(Request.Builder().url(set.url).build()).execute().use { r ->
                if (!r.isSuccessful) throw IOException("${set.id}: HTTP ${r.code}")
                zip.writeBytes(r.body.bytes())
            }
        }
        val bytes = zip.readBytes()
        val hash = sha256(bytes)
        if (hash != set.sha256) throw IOException("${set.id}: SHA-256 mismatch ($hash)")
        return set.parse(unzipEntry(bytes, set.entry))
    }

    /** Mishra & Soni: LABEL,TEXT,URL,EMAIL,PHONE. Smishing = scam, ham = normal, spam (advertising) dropped. */
    fun parseMishraSoni(csv: String): List<Item> =
        Csv.parse(csv).drop(1).mapNotNull { row ->
            val label =
                when (row.getOrNull(0)?.trim()?.lowercase()) {
                    "smishing" -> Label.SCAM
                    "ham" -> Label.NORMAL
                    else -> null
                }
            val text = row.getOrNull(1)?.trim().orEmpty()
            if (label == null || text.isEmpty()) null else Item(text, label, "en", Channel.SMS, "mishra-soni-2022")
        }

    /** UCI: "ham\ttext". Only ham is used: its spam mixes advertising and scams. */
    fun parseUci(tsv: String): List<Item> =
        tsv.lineSequence().mapNotNull { line ->
            val label = line.substringBefore('\t')
            val text = line.substringAfter('\t', "").trim()
            if (label == "ham" &&
                text.isNotEmpty()
            ) {
                Item(text, Label.NORMAL, "en", Channel.SMS, "uci-sms-spam")
            } else {
                null
            }
        }.toList()

    private fun unzipEntry(
        zip: ByteArray,
        name: String,
    ): String {
        ZipInputStream(zip.inputStream()).use { z ->
            generateSequence { z.nextEntry }.forEach { e ->
                if (e.name == name) return z.readBytes().toString(Charsets.UTF_8)
            }
        }
        throw IOException("$name not in zip")
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
            "%02x".format(it)
        }

    private fun defaultClient() =
        OkHttpClient
            .Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.MINUTES)
            .build()
}

/** Minimal RFC 4180 reader: quoted fields, "" inside quotes, line breaks inside quotes. */
object Csv {
    fun parse(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> {
                    field.append('"')
                    i++
                }
                c == '"' -> quoted = !quoted
                !quoted && c == ',' -> {
                    row += field.toString()
                    field.clear()
                }
                !quoted && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && text.getOrNull(i + 1) == '\n') i++
                    row += field.toString()
                    field.clear()
                    if (row.any { it.isNotEmpty() }) rows += row
                    row = mutableListOf()
                }
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row += field.toString()
            rows += row
        }
        return rows
    }
}
