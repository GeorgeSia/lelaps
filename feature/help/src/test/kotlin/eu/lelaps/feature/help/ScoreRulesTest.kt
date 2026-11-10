package eu.lelaps.feature.help

import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.ui.status.ComponentStatus
import eu.lelaps.core.ui.status.ProtectionComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Test

class ScoreRulesTest {
    private fun component(
        order: Int,
        level: RiskLevel,
    ): Pair<ProtectionComponent, ComponentStatus> {
        val status = ComponentStatus(level, order)
        val c =
            object : ProtectionComponent {
                override val order = order
                override val title = order
                override val status: Flow<ComponentStatus> = flowOf(status)
            }
        return c to status
    }

    @Test
    fun `all safe is 100 with no fixes`() {
        val s = ScoreRules.compute(listOf(component(1, RiskLevel.SAFE), component(2, RiskLevel.SAFE)))
        assertEquals(100, s.score)
        assertEquals(0, s.fixes.size)
    }

    @Test
    fun `danger costs more and comes first`() {
        val s =
            ScoreRules.compute(
                listOf(
                    component(1, RiskLevel.CAUTION),
                    component(2, RiskLevel.DANGER),
                    component(3, RiskLevel.CAUTION),
                ),
            )
        assertEquals(100 - 10 - 25 - 10, s.score)
        assertEquals(listOf(2, 1), s.fixes.map { it.first.order })
    }

    @Test
    fun `score never below zero`() {
        assertEquals(0, ScoreRules.compute(List(10) { component(it, RiskLevel.DANGER) }).score)
    }
}
