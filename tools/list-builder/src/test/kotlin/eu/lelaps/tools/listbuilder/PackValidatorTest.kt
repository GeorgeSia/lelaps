package eu.lelaps.tools.listbuilder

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
    fun `global pack is valid`() {
        val problems = PackValidator.validate("global", repoFile("packs/src/global.json").readBytes())
        assertEquals(emptyList<String>(), problems)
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
