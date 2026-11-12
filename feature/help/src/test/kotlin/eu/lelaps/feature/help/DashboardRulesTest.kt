package eu.lelaps.feature.help

import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.ui.status.ComponentStatus
import eu.lelaps.core.ui.status.Finding
import eu.lelaps.core.ui.status.ProtectionComponent
import eu.lelaps.core.ui.status.UiText
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DashboardRulesTest {
    private fun item(
        order: Int,
        status: ComponentStatus,
        inGrid: Boolean = true,
    ): Pair<ProtectionComponent, ComponentStatus> =
        object : ProtectionComponent {
            override val order = order
            override val title = 1000 + order
            override val status: Flow<ComponentStatus> = flowOf(status)
            override val showInGrid = inGrid
        } to status

    @Test
    fun `hidden component (alerts off) still gives a home finding but no tile`() {
        val hidden = item(0, ComponentStatus(RiskLevel.CAUTION, 9), inGrid = false)
        val web = item(10, ComponentStatus(RiskLevel.SAFE, 3))
        assertEquals(UiText.Res(1000), DashboardRules.findings(listOf(hidden, web)).single().title)
        assertEquals(listOf(web), DashboardRules.grid(listOf(hidden, web)))
    }

    @Test
    fun `precise findings of a component are used as they are`() {
        val app = Finding("app:x", RiskLevel.DANGER, UiText.Plain("X"))
        val f = DashboardRules.findings(listOf(item(1, ComponentStatus(RiskLevel.DANGER, 5, findings = listOf(app)))))
        assertEquals(listOf(app), f)
    }

    @Test
    fun `component without findings gives one finding from its status`() {
        val f = DashboardRules.findings(listOf(item(2, ComponentStatus(RiskLevel.CAUTION, 7)))).single()
        assertEquals(UiText.Res(1002), f.title)
        assertEquals(listOf(UiText.Res(7)), f.reasons)
        assertNull(f.action)
    }

    @Test
    fun `safe components give nothing and danger comes first`() {
        val f =
            DashboardRules.findings(
                listOf(
                    item(1, ComponentStatus(RiskLevel.CAUTION, 1)),
                    item(2, ComponentStatus(RiskLevel.SAFE, 2)),
                    item(3, ComponentStatus(RiskLevel.DANGER, 3)),
                ),
            )
        assertEquals(listOf(RiskLevel.DANGER, RiskLevel.CAUTION), f.map { it.level })
    }

    @Test
    fun `score level bands`() {
        assertEquals(RiskLevel.SAFE, ScoreRules.level(90))
        assertEquals(RiskLevel.CAUTION, ScoreRules.level(60))
        assertEquals(RiskLevel.DANGER, ScoreRules.level(59))
    }

    @Test
    fun `tile button - fix when something is wrong and there is a fix, else open the screen`() {
        assertEquals(
            DashboardRules.TileAction.FIX,
            DashboardRules.tileAction(RiskLevel.CAUTION, hasFix = true, hasRoute = true),
        )
        assertEquals(
            DashboardRules.TileAction.OPEN,
            DashboardRules.tileAction(RiskLevel.SAFE, hasFix = true, hasRoute = true),
        )
        assertEquals(
            DashboardRules.TileAction.OPEN,
            DashboardRules.tileAction(RiskLevel.DANGER, hasFix = false, hasRoute = true),
        )
        assertEquals(
            DashboardRules.TileAction.NONE,
            DashboardRules.tileAction(RiskLevel.SAFE, hasFix = false, hasRoute = false),
        )
    }
}
