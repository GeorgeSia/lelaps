package eu.lelaps.app.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import eu.lelaps.app.R
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.ui.components.AlertCard
import eu.lelaps.core.ui.components.StatusHeader

@Composable
fun HomeScreen(
    nav: NavHostController,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { nav.navigate(Routes.SETTINGS) }) {
                    Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings_title))
                }
            }
        }
        item {
            val (title, subtitle) =
                when (state.overall) {
                    RiskLevel.SAFE -> R.string.home_status_safe to R.string.home_status_safe_sub
                    RiskLevel.CAUTION -> R.string.home_status_caution to R.string.home_status_caution_sub
                    RiskLevel.DANGER -> R.string.home_status_danger to R.string.home_status_danger_sub
                }
            StatusHeader(state.overall, stringResource(title), stringResource(subtitle))
        }
        items(state.items, key = { it.component.title }) { item ->
            AlertCard(
                level = item.status.level,
                title = stringResource(item.component.title),
                body = stringResource(item.status.text),
                actionLabel = item.status.fixLabel?.let { stringResource(it) },
                onAction = item.status.fix?.let { fix -> { activity?.let(fix) } },
            )
        }
    }
}
