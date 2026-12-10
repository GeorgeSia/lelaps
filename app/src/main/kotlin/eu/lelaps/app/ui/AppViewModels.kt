package eu.lelaps.app.ui

import android.app.Activity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.data.country.CountryDetector
import eu.lelaps.core.data.country.SupportedCountries
import eu.lelaps.core.data.rules.RulesProvider
import eu.lelaps.core.data.settings.AppSettings
import eu.lelaps.core.data.settings.ResponseSettings
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.core.rules.NewsItem
import eu.lelaps.core.ui.status.ComponentStatus
import eu.lelaps.core.ui.status.Finding
import eu.lelaps.core.ui.status.FindingAction
import eu.lelaps.core.ui.status.ProtectionComponent
import eu.lelaps.core.ui.status.SetupStep
import eu.lelaps.feature.help.DashboardRules
import eu.lelaps.feature.help.ScoreRules
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AppViewModel
    @Inject
    constructor(
        private val settings: SettingsRepository,
    ) : ViewModel() {
        /** Null while loading. */
        val onboardingDone: StateFlow<Boolean?> =
            settings.settings.map { it.onboardingDone }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    }

data class HomeItem(
    val component: ProtectionComponent,
    val status: ComponentStatus,
)

data class HomeState(
    val loading: Boolean = true,
    val overall: RiskLevel = RiskLevel.SAFE,
    val score: Int = 100,
    val scoreLevel: RiskLevel = RiskLevel.SAFE,
    val items: List<HomeItem> = emptyList(),
    val findings: List<Finding> = emptyList(),
    val news: NewsItem? = null,
)

@HiltViewModel
class HomeViewModel
    @Inject
    constructor(
        components: Set<@JvmSuppressWildcards ProtectionComponent>,
        rules: RulesProvider,
        private val review: eu.lelaps.feature.help.ReviewPrompt,
    ) : ViewModel() {
        private val sorted = components.sortedBy { it.order }

        private val itemsFlow =
            if (sorted.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(sorted.map { c -> c.status.map { HomeItem(c, it) } }) { it.toList() }
            }

        val state: StateFlow<HomeState> =
            combine(itemsFlow, rules.rules.map { r -> r?.region?.news?.maxByOrNull { it.date } }) { items, news ->
                val pairs = items.map { it.component to it.status }
                val score = ScoreRules.compute(pairs).score
                val gridKeys = DashboardRules.grid(pairs).map { it.first }.toSet()
                HomeState(
                    loading = false,
                    overall = items.maxOfOrNull { it.status.level } ?: RiskLevel.SAFE,
                    score = score,
                    scoreLevel = ScoreRules.level(score),
                    items = items.filter { it.component in gridKeys },
                    findings = DashboardRules.findings(pairs),
                    news = news,
                )
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

        /** Phase 25.3: Google's rating window, at most once (see ReviewRule). */
        fun maybeAskReview(activity: Activity) {
            viewModelScope.launch { review.maybeAsk(activity) }
        }

        /** Runs a finding's button (e.g. "Remove app", "I trust this app"). */
        fun run(
            action: FindingAction,
            activity: Activity,
        ) {
            viewModelScope.launch { action.run(activity) }
        }
    }

@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        private val settings: SettingsRepository,
        private val countryDetector: CountryDetector,
        setupSteps: Set<@JvmSuppressWildcards SetupStep>,
    ) : ViewModel() {
        val state: StateFlow<AppSettings> =
            settings.settings.stateIn(
                viewModelScope,
                SharingStarted.Eagerly,
                AppSettings(),
            )
        val steps: List<SetupStep> = setupSteps.sortedBy { it.order }
        val countries: List<String> = SupportedCountries.all

        fun detectedCountry(): String = countryDetector.packCountry(null)

        fun updateResponses(transform: (ResponseSettings) -> ResponseSettings) =
            viewModelScope.launch { settings.update { it.copy(responses = transform(it.responses)) } }

        fun update(transform: (AppSettings) -> AppSettings) = viewModelScope.launch { settings.update(transform) }

        fun setLanguage(tag: String?) {
            viewModelScope.launch { settings.update { it.copy(language = tag) } }
            AppCompatDelegate.setApplicationLocales(
                if (tag == null) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag),
            )
        }

        fun finishOnboarding() = viewModelScope.launch { settings.update { it.copy(onboardingDone = true) } }
    }

private fun Iterable<HomeItem>.maxOfOrNull(selector: (HomeItem) -> RiskLevel): RiskLevel? =
    map(selector).maxByOrNull { it.ordinal }
