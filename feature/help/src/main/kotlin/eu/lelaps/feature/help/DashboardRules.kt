package eu.lelaps.feature.help

import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.ui.status.ComponentStatus
import eu.lelaps.core.ui.status.Finding
import eu.lelaps.core.ui.status.FindingAction
import eu.lelaps.core.ui.status.ProtectionComponent
import eu.lelaps.core.ui.status.UiText

/** Home dashboard: all things that need attention, worst first (v1.1). */
object DashboardRules {
    fun findings(items: List<Pair<ProtectionComponent, ComponentStatus>>): List<Finding> =
        items
            .sortedBy { it.first.order }
            .filter { it.second.level != RiskLevel.SAFE }
            .flatMap { (c, s) -> s.findings.ifEmpty { listOf(fromStatus(c, s)) } }
            .sortedByDescending { it.level.ordinal }

    /** Tiles under "Your protection": hidden checks (e.g. alerts) only show up as findings. */
    fun grid(
        items: List<Pair<ProtectionComponent, ComponentStatus>>,
    ): List<Pair<ProtectionComponent, ComponentStatus>> =
        items.filter { it.first.showInGrid }

    private fun fromStatus(
        c: ProtectionComponent,
        s: ComponentStatus,
    ): Finding =
        Finding(
            id = "component:${c.title}",
            level = s.level,
            title = UiText.Res(c.title),
            reasons = listOf(UiText.Res(s.text)),
            action = s.fix?.let { fix -> FindingAction(s.fixLabel ?: R.string.dashboard_fix) { fix(it) } },
        )
}
