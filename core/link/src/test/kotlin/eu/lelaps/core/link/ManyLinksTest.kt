package eu.lelaps.core.link

import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.lists.DomainSet
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Security check M4: only the first 10 links were checked, so the 11th could be a scam. */
class ManyLinksTest {
    private val checker = LinkChecker({ LinkContext(threats = DomainSet.of(setOf("known-scam.example"))) })

    @Test
    fun `a scam link after many harmless links is still checked`() =
        runTest {
            val text = (1..60).joinToString(" ") { "https://shop$it.gr/a" } + " https://known-scam.example/pay"
            val scam = checker.checkText(text).single { it.url.host == "known-scam.example" }
            assertEquals(RiskLevel.DANGER, scam.verdict.level)
        }

    @Test
    fun `links past the limit make the message a caution`() =
        runTest {
            val results = checker.checkText((1..150).joinToString(" ") { "https://shop$it.gr/a" })
            assertTrue(results.size <= 101)
            val rest = results.last()
            assertEquals(RiskLevel.CAUTION, rest.verdict.level)
            assertEquals(listOf(ReasonCode.LINK_TOO_MANY), rest.verdict.reasons)
            assertTrue(results.dropLast(1).all { it.verdict.level == RiskLevel.SAFE })
        }

    @Test
    fun `only the first short links are opened`() =
        runTest {
            var opened = 0
            val c =
                LinkChecker({ LinkContext(shortenerNames = setOf("bit.ly")) }) {
                    opened++
                    null
                }
            val results = c.checkText((1..30).joinToString(" ") { "https://bit.ly/x$it" })
            assertEquals(10, opened)
            assertEquals(30, results.size)
            assertTrue(results.all { it.verdict.level == RiskLevel.CAUTION })
        }
}
