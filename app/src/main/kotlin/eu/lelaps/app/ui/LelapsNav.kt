package eu.lelaps.app.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import eu.lelaps.app.R
import eu.lelaps.feature.donate.DonateScreen

object Routes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val CHECK = "check"
    const val PRIVACY = "privacy"
    const val SETTINGS = "settings"
    const val DONATE = "donate"
}

private data class Tab(
    val route: String,
    @param:StringRes val label: Int,
    val icon: ImageVector,
)

private val tabs =
    listOf(
        Tab(Routes.HOME, R.string.tab_home, Icons.Filled.Home),
        Tab(Routes.CHECK, R.string.tab_check, Icons.Filled.Search),
        Tab(Routes.PRIVACY, R.string.tab_privacy, Icons.Filled.PrivacyTip),
        Tab(Routes.DONATE, R.string.tab_donate, Icons.Filled.Favorite),
    )

/** Extra screens contributed by features. Filled in [FeatureRoutes]. */
typealias ScreenRegistry = Map<String, @Composable (NavHostController) -> Unit>

@Composable
fun LelapsRoot(
    appViewModel: AppViewModel = hiltViewModel(),
    featureScreens: ScreenRegistry = FeatureRoutes.screens,
) {
    val done by appViewModel.onboardingDone.collectAsStateWithLifecycle()
    when (done) {
        null ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        false -> OnboardingScreen()
        true -> MainScaffold(featureScreens)
    }
}

@Composable
private fun MainScaffold(featureScreens: ScreenRegistry) {
    val nav = rememberNavController()
    val pendingRoute by eu.lelaps.core.ui.DeepLink.pending
        .collectAsStateWithLifecycle()
    LaunchedEffect(pendingRoute) {
        pendingRoute?.let {
            nav.navigate(it) { launchSingleTop = true }
            eu.lelaps.core.ui.DeepLink.pending.value = null
        }
    }
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination?.route
    Scaffold(
        bottomBar = {
            if (tabs.any { it.route == current }) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = current == tab.route,
                            onClick = {
                                nav.navigate(tab.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.label)) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = Routes.HOME, modifier = Modifier.padding(padding)) {
            composable(Routes.HOME) { HomeScreen(nav) }
            composable(Routes.CHECK) { FeatureRoutes.CheckTab(nav) }
            composable(Routes.PRIVACY) { FeatureRoutes.PrivacyTab(nav) }
            composable(Routes.SETTINGS) { SettingsScreen(nav) }
            composable(Routes.DONATE) { DonateScreen() }
            featureScreens.forEach { (route, screen) -> composable(route) { screen(nav) } }
        }
    }
}
