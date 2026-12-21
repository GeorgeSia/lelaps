package eu.lelaps.tools.listbuilder

import eu.lelaps.core.lists.AppKeys
import eu.lelaps.core.lists.Domains
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Reads spyware indicators from STIX2 files (Phase 32, Amnesty's MVT format). Only what Lelaps can use on the phone:
 * server names, app names and signing certificates. IP addresses, file hashes, emails and the rest are ignored.
 */
object Stix2 {
    /** What one output takes from the files. */
    enum class Take { DOMAINS, APPS }

    data class Parsed(
        val entries: Set<String>,
        /** Indicators of the wanted type that were not valid (bad name, IP address, …). */
        val skipped: Int,
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val comparison = Regex("""\[\s*([a-z0-9-]+:[a-z0-9_.-]+)\s*=\s*'((?:[^'\\]|\\.)*)'\s*]""")

    fun parse(
        text: String,
        take: Take,
    ): Parsed {
        val objects =
            (json.parseToJsonElement(text) as? JsonObject)?.get("objects") as? JsonArray ?: return Parsed(emptySet(), 0)
        val entries = HashSet<String>()
        var skipped = 0
        for (obj in objects) {
            if (obj !is JsonObject || obj["type"]?.jsonPrimitive?.content != "indicator") continue
            val pattern = obj["pattern"]?.jsonPrimitive?.content ?: continue
            for (m in comparison.findAll(pattern)) {
                val (field, raw) = m.destructured
                val value = raw.replace("\\'", "'").replace("\\\\", "\\")
                val entry =
                    when {
                        take == Take.DOMAINS && field == "domain-name:value" -> Domains.normalize(value)
                        take == Take.APPS && field == "app:id" -> AppKeys.pkg(value)
                        take == Take.APPS && field == "app:cert.sha1" -> AppKeys.cert1(value)
                        take == Take.APPS && field == "app:cert.sha256" -> AppKeys.cert256(value)
                        else -> continue
                    }
                if (entry == null) skipped++ else entries += entry
            }
        }
        return Parsed(entries, skipped)
    }
}

/**
 * The index of MVT's indicator files (`indicators.yaml` in mvt-project/mvt-indicators). A small reader for its
 * fixed layout, so no YAML library is needed: each item has a `name` and a `github` block (owner, repo, branch,
 * path). Items of another type are returned with a null url, so the build can print them.
 */
object MvtIndex {
    data class Item(
        val name: String,
        val url: String?,
    )

    fun parse(
        yaml: String,
        rawBase: String = "https://raw.githubusercontent.com",
    ): List<Item> {
        val items = mutableListOf<MutableMap<String, String>>()
        for (line in yaml.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed == "-" || trimmed.startsWith("- ") && line.indexOf('-') <= 2) {
                items += mutableMapOf()
                val rest = trimmed.removePrefix("-").trim()
                if (rest.isNotEmpty()) items.last().put(rest)
                continue
            }
            if (items.isEmpty() || trimmed.startsWith("#") || !trimmed.contains(':')) continue
            items.last().put(trimmed)
        }
        return items.mapNotNull { item ->
            val name = item["name"] ?: return@mapNotNull null
            val parts = listOf("owner", "repo", "branch", "path").map { item[it] }
            val url =
                if (item["type"] == "github" && parts.all { !it.isNullOrBlank() && !it.contains("..") }) {
                    rawBase.trimEnd('/') + "/" + parts.joinToString("/")
                } else {
                    null
                }
            Item(name, url)
        }
    }

    private fun MutableMap<String, String>.put(line: String) {
        val key = line.substringBefore(':').trim()
        val value = line.substringAfter(':').trim().trim('"', '\'')
        if (value.isNotEmpty() && key !in this) this[key] = value
    }
}
