package eu.lelaps.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import eu.lelaps.app.R

@Composable
fun SettingsScreen(
    nav: NavHostController,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.state.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineSmall)
        LanguageChoice(settings.language, viewModel::setLanguage)
        HorizontalDivider()
        RadioGroup(
            title = R.string.settings_country,
            options =
                listOf<Pair<String?, Int>>(null to R.string.country_auto) +
                    viewModel.countries.map { it to countryName(it) },
            selected = settings.countryOverride,
            onSelect = { c -> viewModel.update { it.copy(countryOverride = c) } },
        )
        HorizontalDivider()
        Text(stringResource(R.string.onb_choices_title), style = MaterialTheme.typography.titleLarge)
        ResponseChoices(settings.responses, viewModel::updateResponses)
        HorizontalDivider()
        Text(stringResource(R.string.onb_setup_title), style = MaterialTheme.typography.titleLarge)
        SetupStepList(viewModel.steps)
        FeatureSettings.Content(nav)
    }
}

private fun countryName(code: String): Int =
    when (code) {
        "GR" -> R.string.country_gr
        else -> R.string.country_auto
    }

/** Feature settings sections (advanced DNS settings etc.) are added here per phase. */
object FeatureSettings {
    @Composable
    fun Content(nav: NavHostController) = Unit
}
