package eu.lelaps.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dangerous
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.ui.R
import eu.lelaps.core.ui.theme.LelapsTheme

fun RiskLevel.icon(): ImageVector =
    when (this) {
        RiskLevel.SAFE -> Icons.Filled.CheckCircle
        RiskLevel.CAUTION -> Icons.Filled.Warning
        RiskLevel.DANGER -> Icons.Filled.Dangerous
    }

@Composable
fun RiskLevel.label(): String =
    stringResource(
        when (this) {
            RiskLevel.SAFE -> R.string.level_safe
            RiskLevel.CAUTION -> R.string.level_caution
            RiskLevel.DANGER -> R.string.level_danger
        },
    )

/**
 * Standard alert: level, title, short text, one main action (plan §3).
 */
@Composable
fun AlertCard(
    level: RiskLevel,
    title: String,
    body: String?,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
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
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            if (!body.isNullOrBlank()) Text(body, style = MaterialTheme.typography.bodyMedium)
            if (actionLabel != null && onAction != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = onAction,
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = risk.main(level),
                                contentColor = risk.onMain(level),
                            ),
                    ) { Text(actionLabel) }
                    if (secondaryLabel != null && onSecondary != null) {
                        TextButton(onClick = onSecondary) { Text(secondaryLabel) }
                    }
                }
            }
        }
    }
}

/** Big status at the top of the home screen. */
@Composable
fun StatusHeader(
    level: RiskLevel,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    val risk = LelapsTheme.risk
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = risk.main(level), contentColor = risk.onMain(level)),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(level.icon(), contentDescription = level.label(), modifier = Modifier.size(48.dp))
            Spacer(Modifier.width(16.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
