package eu.lelaps.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.ui.theme.LelapsTheme

/** A button on a [FindingCard]. */
data class CardButton(
    val label: String,
    val onClick: () -> Unit,
)

/**
 * A precise finding: what (e.g. the app name), why (reasons), and what to do.
 * One main action (plan §3) plus optional calm secondary choices ("I trust this app").
 * Buttons wrap to the next line on narrow screens or with large text.
 */
@Composable
fun FindingCard(
    level: RiskLevel,
    title: String,
    reasons: List<String>,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    primary: CardButton? = null,
    secondary: List<CardButton> = emptyList(),
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val risk = LelapsTheme.risk
    val levelLabel = level.label()
    Card(
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = false) { contentDescription = levelLabel },
        colors =
            CardDefaults.cardColors(
                containerColor = risk.container(level),
                contentColor = risk.onContainer(level),
            ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(level.icon(), contentDescription = null, tint = risk.main(level), modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall)
                }
            }
            reasons.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
            content()
            if (primary != null || secondary.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    primary?.let {
                        Button(
                            onClick = it.onClick,
                            // Security check L7: "I trust this app" and similar choices ignore taps through overlays.
                            modifier = Modifier.ignoreObscuredTouches(),
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = risk.main(level),
                                    contentColor = risk.onMain(level),
                                ),
                        ) { Text(it.label) }
                    }
                    secondary.forEach {
                        OutlinedButton(onClick = it.onClick, modifier = Modifier.ignoreObscuredTouches()) {
                            Text(it.label)
                        }
                    }
                }
            }
        }
    }
}
