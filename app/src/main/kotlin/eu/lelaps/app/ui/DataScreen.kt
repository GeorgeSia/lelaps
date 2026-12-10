package eu.lelaps.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.lelaps.app.R

const val DATA_ROUTE = "data"

/** development-steps 11.5: "What leaves my phone" (must match §2 and the privacy policy). */
@Composable
fun DataScreen() {
    val rows =
        listOf(
            R.string.data_dns_title to R.string.data_dns_text,
            R.string.data_pw_title to R.string.data_pw_text,
            R.string.data_short_title to R.string.data_short_text,
            R.string.data_lists_title to R.string.data_lists_text,
            R.string.data_community_title to R.string.data_community_text,
            R.string.data_feedback_title to R.string.data_feedback_text,
        )
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.data_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.data_stays), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(R.string.data_leaves), style = MaterialTheme.typography.titleMedium)
        rows.forEach { (title, text) ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Text(stringResource(R.string.data_none), style = MaterialTheme.typography.bodyMedium)
        // Credits for the data Lelaps is built with (CC BY needs them; Phase 22.10).
        Text(stringResource(R.string.data_sources_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.data_sources_text), style = MaterialTheme.typography.bodySmall)
    }
}
