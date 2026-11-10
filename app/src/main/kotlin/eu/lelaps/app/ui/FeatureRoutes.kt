package eu.lelaps.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import eu.lelaps.app.R

/**
 * Wires feature screens into the app. Each phase adds its screens here.
 */
object FeatureRoutes {
    val screens: ScreenRegistry = emptyMap()

    @Composable
    fun CheckTab(nav: NavHostController) {
        TabPage(R.string.tab_check) {}
    }

    @Composable
    fun PrivacyTab(nav: NavHostController) {
        TabPage(R.string.tab_privacy) {}
    }

    @Composable
    fun HelpTab(nav: NavHostController) {
        TabPage(R.string.tab_help) {}
    }
}

@Composable
fun TabPage(
    title: Int,
    content: @Composable () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.headlineSmall)
        content()
    }
}
