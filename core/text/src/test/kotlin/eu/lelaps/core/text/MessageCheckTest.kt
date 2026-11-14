package eu.lelaps.core.text

import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.link.LinkChecker
import eu.lelaps.core.link.LinkContext
import eu.lelaps.core.lists.DomainSet
import eu.lelaps.core.rules.PatternCategory
import eu.lelaps.core.rules.ScamPattern
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class MessageCheckTest {
    private val courier =
        ScamPattern(
            id = "t-courier",
            category = PatternCategory.COURIER,
            language = "*",
            all = listOf("parcel"),
            any = listOf("pay"),
            weight = 2,
        )
    private val check =
        MessageCheck(
            links = LinkChecker({ LinkContext(threats = DomainSet.of(setOf("evil.example"))) }),
            text = TextRules(listOf(courier)),
            sender = SenderCheck(emptyList()),
        )

    private var aiCalls = 0
    private val ai =
        AiTextClassifier {
            aiCalls++
            AiResult(true, 0.9f)
        }

    @Test
    fun `joins links and patterns like the app`() =
        runBlocking {
            val r = check.check("Your parcel is waiting, pay the fee at https://evil.example/x")
            assertEquals(RiskLevel.DANGER, r.verdict.level)
            assertEquals(1, r.links.size)
        }

    @Test
    fun `a link checked on its own keeps the link's own verdict`() =
        runBlocking {
            val alone =
                MessageCheck(
                    LinkChecker({
                        LinkContext(riskyTlds = setOf("top"))
                    }),
                    TextRules(emptyList()),
                    SenderCheck(emptyList()),
                )
            assertEquals(RiskLevel.CAUTION, alone.check("https://cheap-shoes.top").verdict.level)
            assertEquals(RiskLevel.CAUTION, alone.check("  cheap-shoes.top/x ").verdict.level)
            // Inside a message the same single weak sign is not enough.
            assertEquals(RiskLevel.SAFE, alone.check("New shoes at https://cheap-shoes.top see you").verdict.level)
        }

    @Test
    fun `AI is skipped when the rules already found danger, and for very short texts`() =
        runBlocking {
            check.check("Your parcel is waiting, pay at https://evil.example/x", ai = ai)
            check.check("hi", ai = ai)
            assertEquals(0, aiCalls)
        }

    @Test
    fun `AI can raise a message that asks for something`() =
        runBlocking {
            val r = check.check("Hello, please reply to me as soon as you can today", ai = ai)
            assertEquals(1, aiCalls)
            assertEquals(RiskLevel.CAUTION, r.verdict.level)
        }
}
