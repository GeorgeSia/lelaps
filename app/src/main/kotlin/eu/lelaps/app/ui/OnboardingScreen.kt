package eu.lelaps.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.lelaps.app.R
import eu.lelaps.feature.calls.RepeatCallSection
import eu.lelaps.core.ui.R as UiR

private const val PAGES = 6

@Composable
fun OnboardingScreen(viewModel: SettingsViewModel = hiltViewModel()) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    val settings by viewModel.state.collectAsStateWithLifecycle()
    BackHandler(enabled = page > 0) { page-- }
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (page) {
                0 -> {
                    Text(stringResource(R.string.onb_welcome_title), style = MaterialTheme.typography.headlineMedium)
                    Text(stringResource(R.string.onb_welcome_body), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.onb_welcome_privacy), style = MaterialTheme.typography.bodyLarge)
                }
                1 -> {
                    Text(stringResource(R.string.onb_language_title), style = MaterialTheme.typography.headlineSmall)
                    LanguageChoice(settings.language, viewModel::setLanguage)
                }
                2 -> {
                    Text(stringResource(R.string.onb_choices_title), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.onb_choices_body), style = MaterialTheme.typography.bodyMedium)
                    ResponseChoices(settings.responses, viewModel::updateResponses)
                }
                3 -> {
                    Text(stringResource(R.string.onb_setup_title), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.onb_setup_body), style = MaterialTheme.typography.bodyMedium)
                    SetupStepList(viewModel.steps)
                }
                4 -> RepeatCallSection()
                else -> {
                    Text(stringResource(R.string.onb_done_title), style = MaterialTheme.typography.headlineMedium)
                    Text(stringResource(R.string.onb_done_body), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (page > 0) {
                OutlinedButton(onClick = { page-- }) { Text(stringResource(UiR.string.common_back)) }
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = { if (page < PAGES - 1) page++ else viewModel.finishOnboarding() }) {
                Text(stringResource(if (page < PAGES - 1) UiR.string.common_next else UiR.string.common_done))
            }
        }
    }
}
