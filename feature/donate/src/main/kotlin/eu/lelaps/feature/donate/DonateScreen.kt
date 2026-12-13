package eu.lelaps.feature.donate

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.ui.components.FindingCard

/** Donate tab (GitHub build): everything is free; donations are optional and go through GitHub Sponsors. */
@Composable
fun DonateScreen() {
    val uriHandler = LocalUriHandler.current
    var openFailed by rememberSaveable { mutableStateOf(false) }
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
        Button(
            onClick = {
                openFailed =
                    try {
                        uriHandler.openUri(SupportLink.URL)
                        false
                    } catch (e: IllegalStateException) {
                        // No browser on the phone (Compose wraps ActivityNotFoundException).
                        Log.w(TAG, "support page not opened: ${e.javaClass.simpleName}")
                        true
                    }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.donate_github_button), style = MaterialTheme.typography.titleMedium)
        }
        if (openFailed) FindingCard(RiskLevel.CAUTION, stringResource(R.string.donate_open_failed), emptyList())
        Text(stringResource(R.string.donate_note), style = MaterialTheme.typography.bodySmall)
    }
}

private const val TAG = "Donate"
