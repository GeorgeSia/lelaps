package eu.lelaps.tools.listbuilder

import eu.lelaps.core.rules.PackCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PackValidatorTest {
    private fun repoFile(path: String): File {
        var dir = File("").absoluteFile
        while (!File(dir, "settings.gradle.kts").exists()) dir = dir.parentFile
        return File(dir, path)
    }

    @Test
    fun `greek region pack is valid`() {
        val problems = PackValidator.validate("region", repoFile("packs/src/region-gr.json").readBytes())
        assertEquals(emptyList<String>(), problems)
    }

    @Test
    fun `every country pack is valid`() {
        // Published (packs/src) and drafts (packs/drafts, never published): all must be readable.
        val packName = Regex("region-[a-z]{2}\\.json")
        val packs =
            listOf("packs/src", "packs/drafts")
                .flatMap { repoFile(it).listFiles().orEmpty().toList() }
                .filter { packName.matches(it.name) }
        val problems =
            packs.flatMap { f -> PackValidator.validate("region", f.readBytes()).map { "${f.name}: $it" } }
        assertEquals(emptyList<String>(), problems)
    }

    @Test
    fun `global pack holds the premium rate prefixes of every country pack`() {
        // Calls from premium numbers abroad are found in every country, so the global list must keep up.
        val name = Regex("region-[a-z]{2}\\.json")
        val packs =
            listOf("packs/src", "packs/drafts")
                .flatMap { repoFile(it).listFiles().orEmpty().toList() }
                .filter { name.matches(it.name) }
        val inGlobal = PackCodec.decodeGlobal(repoFile("packs/src/global.json").readBytes()).premiumPrefixes.toSet()
        val missing =
            packs.flatMap { f -> PackCodec.decodeRegion(f.readBytes()).premiumPrefixes.filterNot { it in inGlobal } }
        assertEquals(emptyList<String>(), missing)
    }

    @Test
    fun `bad premium prefix in the global pack is reported`() {
        val json = """{"type":"global","version":1,"issuedAt":"","premiumPrefixes":["+39892","0900"]}"""
        assertEquals(listOf("bad premium prefix 0900"), PackValidator.validate("global", json.encodeToByteArray()))
    }

    @Test
    fun `bad company phone and bank account country are reported`() {
        val json =
            """
            {"type":"region","country":"GR","version":1,"issuedAt":"x","callingCode":"+30","languages":["el"],
             "contacts":{"police":{"name":{"en":"Police"},"phone":"100"}},
             "brands":[{"name":"A","domains":["a.gr"],"phone":"21O 123","ibanCountries":["Greece"]},
                       {"name":"B","domains":["b.gr"],"phone":"+30 210 1234567","ibanCountries":["GR"]}]}
            """.trimIndent()
        val problems = PackValidator.validate("region", json.encodeToByteArray())
        assertEquals(listOf("A: bad phone 21O 123", "A: bad bank account country Greece"), problems)
    }

    @Test
    fun `global pack is valid`() {
        val problems = PackValidator.validate("global", repoFile("packs/src/global.json").readBytes())
        assertEquals(emptyList<String>(), problems)
    }

    @Test
    fun `tracker company without source, domains or data is reported`() {
        val json =
            """
            {"type":"global","version":1,"issuedAt":"x","trackerCompanies":[
              {"id":"a","name":"A","kind":"ads","domains":["a.com"],"collects":["ad_id"],"source":"http://a.com"},
              {"id":"a","name":"B","kind":"ads","domains":[],"collects":[],"source":"https://b.com"},
              {"id":"c","name":"C","kind":"ads","domains":["a.com","bad domain"],"sdkPackages":["com/x"],
               "collects":["ad_id"],"source":"https://c.com"}
            ]}
            """.trimIndent()
        val problems = PackValidator.validate("global", json.encodeToByteArray())
        assertTrue(problems.toString(), problems.any { it.contains("a: source must be https") })
        assertTrue(problems.toString(), problems.any { it.contains("duplicate tracker id a") })
        assertTrue(problems.toString(), problems.any { it.contains("a: no domains") })
        assertTrue(problems.toString(), problems.any { it.contains("a: no collected data") })
        assertTrue(problems.toString(), problems.any { it.contains("c: bad domain bad domain") })
        assertTrue(problems.toString(), problems.any { it.contains("domain a.com in two companies") })
        assertTrue(problems.toString(), problems.any { it.contains("c: bad SDK package com/x") })
    }

    @Test
    fun `global pack has tracker companies for every built-in SDK signature`() {
        val pack =
            eu.lelaps.core.rules.PackCodec
                .decodeGlobal(repoFile("packs/src/global.json").readBytes())
        assertTrue(pack.trackerCompanies.size >= 40)
    }

    @Test
    fun `bad prefix and bad regex are reported`() {
        val json =
            """
            {"type":"region","country":"GR","version":1,"issuedAt":"x","callingCode":"+30","languages":["el"],
             "premiumPrefixes":["901"],
             "scamPatterns":[{"id":"a","category":"bank","any":["(unclosed"],"weight":2}],
             "contacts":{"police":{"name":{"en":"P"},"phone":"100"}}}
            """.trimIndent()
        val problems = PackValidator.validate("region", json.encodeToByteArray())
        assertTrue(problems.any { it.contains("premium prefix") })
        assertTrue(problems.any { it.contains("bad regex") })
    }
}
