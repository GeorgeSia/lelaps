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
        CountryChoice(
            countries = viewModel.countries.mapNotNull { c -> countryNames[c]?.let { c to it } },
            selected = settings.countryOverride,
            onSelect = { c -> viewModel.update { it.copy(countryOverride = c) } },
        )
        HorizontalDivider()
        Text(stringResource(R.string.onb_choices_title), style = MaterialTheme.typography.titleLarge)
        ResponseChoices(settings.responses, viewModel::updateResponses)
        HorizontalDivider()
        Text(stringResource(R.string.onb_setup_title), style = MaterialTheme.typography.titleLarge)
        SetupStepList(viewModel.steps)
        HorizontalDivider()
        FeatureRoutes.SettingsEntries(nav)
        VersionLine()
    }
}

/** Country names as string resources (Greek and English). */
internal val countryNames: Map<String, Int> =
    mapOf(
        "AT" to R.string.country_at,
        "BE" to R.string.country_be,
        "BG" to R.string.country_bg,
        "CY" to R.string.country_cy,
        "CZ" to R.string.country_cz,
        "DE" to R.string.country_de,
        "DK" to R.string.country_dk,
        "EE" to R.string.country_ee,
        "ES" to R.string.country_es,
        "FI" to R.string.country_fi,
        "FR" to R.string.country_fr,
        "GB" to R.string.country_gb,
        "GR" to R.string.country_gr,
        "HR" to R.string.country_hr,
        "HU" to R.string.country_hu,
        "IE" to R.string.country_ie,
        "IT" to R.string.country_it,
        "LT" to R.string.country_lt,
        "LU" to R.string.country_lu,
        "LV" to R.string.country_lv,
        "MT" to R.string.country_mt,
        "NL" to R.string.country_nl,
        "PL" to R.string.country_pl,
        "PT" to R.string.country_pt,
        "RO" to R.string.country_ro,
        "SE" to R.string.country_se,
        "SI" to R.string.country_si,
        "SK" to R.string.country_sk,
    )
