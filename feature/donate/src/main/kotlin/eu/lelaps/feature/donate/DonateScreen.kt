package eu.lelaps.feature.donate

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.ui.components.FindingCard

/** Donate tab: everything is free; donations are optional and go through Google Play. */
@Composable
fun DonateScreen(viewModel: DonateViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .widthIn(max = 640.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(R.string.donate_title),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Filled.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.donate_message), style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (s.thanked && s.message == null) Text(stringResource(R.string.donate_thanked_before))
        Text(stringResource(R.string.donate_choose), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DonationAmounts.presets.forEach { a ->
                FilterChip(
                    selected = s.amount == a,
                    onClick = { viewModel.choose(a) },
                    label = { Text(stringResource(R.string.donate_preset, a)) },
                )
            }
        }
        OutlinedTextField(
            value = s.input,
            onValueChange = viewModel::setInput,
            label = { Text(stringResource(R.string.donate_amount_label)) },
            suffix = { Text("€") },
            singleLine = true,
            isError = s.amount == null,
            supportingText = {
                when {
                    s.amount == null -> Text(stringResource(R.string.donate_amount_error))
                    s.price != null -> Text(stringResource(R.string.donate_price, s.price!!))
                }
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { activity?.let(viewModel::donate) },
            enabled = s.amount != null && !s.busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (s.busy) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
                // QA M2: never "0 €"; without a valid amount the button asks for one.
                Text(
                    s.amount?.let { stringResource(R.string.donate_button, it) }
                        ?: stringResource(R.string.donate_choose),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
        s.message?.let { m -> ResultCard(m) }
        Text(stringResource(R.string.donate_note), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ResultCard(m: DonateMessage) {
    val (level, text) =
        when (m) {
            DonateMessage.THANKS -> RiskLevel.SAFE to R.string.donate_thanks
            DonateMessage.PENDING -> RiskLevel.SAFE to R.string.donate_pending
            DonateMessage.CANCELLED -> RiskLevel.CAUTION to R.string.donate_cancelled
            DonateMessage.FAILED -> RiskLevel.CAUTION to R.string.donate_failed
            DonateMessage.UNAVAILABLE -> RiskLevel.CAUTION to R.string.donate_unavailable
        }
    FindingCard(level, stringResource(text), emptyList())
}
