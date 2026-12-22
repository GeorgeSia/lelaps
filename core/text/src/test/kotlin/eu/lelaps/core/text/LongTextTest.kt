package eu.lelaps.core.text

import eu.lelaps.core.common.Outcome
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.link.LinkChecker
import eu.lelaps.core.link.LinkContext
import eu.lelaps.core.rules.PackCodec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Security check L5: sharing 120,000 characters froze Check for seconds; real messages are far shorter. */
class LongTextTest {
    private val root =
        generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private val region = PackCodec.decodeRegion(File(root, "packs/src/region-gr.json").readBytes())
    private val global = PackCodec.decodeGlobal(File(root, "packs/src/global.json").readBytes())
    private val model =
        (TextModel.decode(File(root, "app/src/main/assets/lists/text-model.bin").readBytes()) as Outcome.Success).value
    private val check =
        MessageCheck(
            LinkChecker({ LinkContext(brands = region.brands + global.brands) }),
            TextRules(region.scamPatterns + global.scamPatterns),
            SenderCheck(region.brands + global.brands),
            model,
            homeCountry = "GR",
        )

    private fun level(text: String) = runBlocking { check.check(text, "+306912345678").verdict.level }

    @Test(timeout = 20_000)
    fun `a very long text is checked quickly from its start`() {
        val scam = "Please pay the fee with gift card or bitcoin today. "
        assertEquals(RiskLevel.DANGER, level(scam + "lorem ipsum dolor sit amet ".repeat(40_000)))
        assertEquals(RiskLevel.SAFE, level("a.".repeat(500_000)))
        assertEquals(MessageCheck.MAX_CHARS, 20_000)
    }
}
