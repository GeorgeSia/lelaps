package eu.lelaps.app.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import eu.lelaps.app.R
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.rules.NewsItem
import eu.lelaps.core.rules.localized
import eu.lelaps.core.ui.components.CardButton
import eu.lelaps.core.ui.components.FindingCard
import eu.lelaps.core.ui.components.ScoreRing
import eu.lelaps.core.ui.components.icon
import eu.lelaps.core.ui.status.Finding
import eu.lelaps.core.ui.status.FindingAction
import eu.lelaps.core.ui.status.resolve
import eu.lelaps.core.ui.theme.LelapsTheme
import eu.lelaps.feature.help.DashboardRules
import eu.lelaps.feature.help.HelpRoutes
import eu.lelaps.feature.privacy.PrivacyRoutes
import eu.lelaps.feature.privacy.WhoCanSeeCard
import eu.lelaps.feature.help.R as HelpR
import eu.lelaps.feature.privacy.R as PrivacyR

private const val FIRST_FINDINGS = 3

/** Font size (Android setting) from which two tiles side by side get too narrow. */
private const val LARGE_FONT = 1.5f
private val MAX_CONTENT_WIDTH = 840.dp

/** v1.1 dashboard: score ring, precise things to fix, all protections, help. */
@Composable
fun HomeScreen(
    nav: NavHostController,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val run: (FindingAction) -> Unit = { a -> activity?.let { viewModel.run(a, it) } }
    androidx.compose.runtime.LaunchedEffect(Unit) { activity?.let(viewModel::maybeAskReview) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
        val columns =
            when {
                maxWidth > 600.dp -> if (fontScale >= LARGE_FONT) 2 else 3
                fontScale >= LARGE_FONT -> 1
                else -> 2
            }
        LazyColumn(
            Modifier.fillMaxSize().widthIn(max = MAX_CONTENT_WIDTH),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                TopRow(
                    onFeedback = { nav.navigate(HelpRoutes.FEEDBACK) },
                    onSettings = { nav.navigate(Routes.SETTINGS) },
                )
            }
            if (state.loading) {
                item { CircularProgressIndicator() }
                return@LazyColumn
            }
            item { ScoreCard(state) }
            item { SectionTitle(R.string.home_attention_title) }
            val shown = if (showAll) state.findings else state.findings.take(FIRST_FINDINGS)
            if (state.findings.isEmpty()) {
                item {
                    FindingCard(RiskLevel.SAFE, stringResource(R.string.home_attention_none), emptyList())
                }
            }
            items(shown, key = { it.id }) { f -> FindingItem(f, run) }
            if (state.findings.size > FIRST_FINDINGS) {
                item {
                    TextButton(onClick = { showAll = !showAll }) {
                        Text(
                            if (showAll) {
                                stringResource(R.string.home_show_less)
                            } else {
                                stringResource(R.string.home_show_all, state.findings.size)
                            },
                        )
                    }
                }
            }
            item { SectionTitle(R.string.home_protection_title) }
            item {
                ProtectionGrid(state.items, columns) { item ->
                    val route = item.component.route
                    val fix = item.status.fix
                    when (tileAction(item)) {
                        DashboardRules.TileAction.FIX -> if (fix != null && activity != null) fix(activity)
                        DashboardRules.TileAction.OPEN -> route?.let { nav.navigate(it) }
                        DashboardRules.TileAction.NONE -> Unit
                    }
                }
            }
            item { SectionTitle(PrivacyR.string.access_section_title) }
            item { WhoCanSeeCard(onOpen = { group -> nav.navigate(PrivacyRoutes.access(group)) }) }
            item { SectionTitle(R.string.home_help_title) }
            item { ScammedCard { nav.navigate(HelpRoutes.SCAMMED) } }
            state.news?.let { news -> item { NewsCard(news) { nav.navigate(HelpRoutes.NEWS) } } }
            item { VersionLine() }
        }
    }
}

@Composable
private fun TopRow(
    onFeedback: () -> Unit,
    onSettings: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        // User request 2026-12-14: feedback in reach on Home, so users can report a wrong number or warning.
        IconButton(onClick = onFeedback) {
            Icon(Icons.Filled.Feedback, contentDescription = stringResource(HelpR.string.feedback_title))
        }
        IconButton(onClick = onSettings) {
            Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings_title))
        }
    }
}

@Composable
private fun SectionTitle(title: Int) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(top = 8.dp).semantics { heading() },
    )
}

@Composable
private fun ScoreCard(state: HomeState) {
    val fine = state.items.count { it.status.level == RiskLevel.SAFE }
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            ScoreRing(
                score = state.score,
                segments = state.items.map { it.status.level },
                caption = stringResource(R.string.home_of_100),
                description = stringResource(R.string.home_score_a11y, state.score, fine, state.items.size),
            )
            Spacer(Modifier.width(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(HelpR.string.score_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(
                        when (state.scoreLevel) {
                            RiskLevel.SAFE -> R.string.home_score_good
                            RiskLevel.CAUTION -> R.string.home_score_ok
                            RiskLevel.DANGER -> R.string.home_score_low
                        },
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

@Composable
private fun FindingItem(
    f: Finding,
    run: (FindingAction) -> Unit,
) {
    FindingCard(
        level = f.level,
        title = f.title.resolve(),
        reasons = f.reasons.map { it.resolve() },
        primary = f.action?.let { a -> CardButton(stringResource(a.label)) { run(a) } },
        secondary = f.more.map { a -> CardButton(stringResource(a.label)) { run(a) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProtectionGrid(
    items: List<HomeItem>,
    columns: Int,
    onOpen: (HomeItem) -> Unit,
) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        maxItemsInEachRow = columns,
    ) {
        items.forEach { item -> ProtectionTile(item, Modifier.weight(1f).fillMaxRowHeight()) { onOpen(item) } }
        // Fill the last row so tiles keep the same width.
        repeat((columns - items.size % columns) % columns) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun ProtectionTile(
    item: HomeItem,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val risk = LelapsTheme.risk
    val level = item.status.level
    Card(
        if (tileAction(item) != DashboardRules.TileAction.NONE) {
            modifier.clickable(role = Role.Button, onClick = onClick)
        } else {
            modifier
        },
        colors =
            CardDefaults.cardColors(
                containerColor = risk.container(level),
                contentColor = risk.onContainer(level),
            ),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val action = tileAction(item)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(level.icon(), contentDescription = null, tint = risk.main(level), modifier = Modifier.size(24.dp))
                Spacer(Modifier.weight(1f))
                if (action != DashboardRules.TileAction.NONE) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Text(stringResource(item.component.title), style = MaterialTheme.typography.titleSmall)
            // QA N4: never cut the text; at large font sizes the grid uses one column instead.
            Text(stringResource(item.status.text), style = MaterialTheme.typography.bodySmall)
            // User feedback: tiles looked like labels. A real button shows they can be tapped.
            if (action != DashboardRules.TileAction.NONE) {
                Spacer(Modifier.weight(1f))
                FilledTonalButton(
                    onClick = onClick,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    colors =
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor = risk.main(level),
                            contentColor = risk.onMain(level),
                        ),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    Text(
                        stringResource(
                            if (action == DashboardRules.TileAction.FIX) {
                                item.status.fixLabel ?: HelpR.string.dashboard_fix
                            } else {
                                R.string.home_tile_open
                            },
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun ScammedCard(onClick: () -> Unit) {
    val risk = LelapsTheme.risk
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.home_scammed_body), style = MaterialTheme.typography.bodyLarge)
            Button(
                onClick = onClick,
                colors = ButtonDefaults.buttonColors(containerColor = risk.danger, contentColor = risk.onDanger),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(HelpR.string.scammed_button), style = MaterialTheme.typography.titleMedium) }
        }
    }
}

@Composable
private fun NewsCard(
    news: NewsItem,
    onAll: () -> Unit,
) {
    val lang =
        ConfigurationCompat.getLocales(androidx.compose.ui.platform.LocalConfiguration.current)[0]?.language ?: "en"
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Campaign, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.home_news_title), style = MaterialTheme.typography.labelLarge)
            }
            Text(news.title.localized(lang), style = MaterialTheme.typography.titleMedium)
            Text(
                news.body.localized(lang),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            TextButton(onClick = onAll) { Text(stringResource(R.string.home_news_all)) }
        }
    }
}

private fun tileAction(item: HomeItem): DashboardRules.TileAction =
    DashboardRules.tileAction(
        item.status.level,
        hasFix = item.status.fix != null,
        hasRoute =
            item.component.route != null,
    )
