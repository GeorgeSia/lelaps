package eu.lelaps.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import dagger.hilt.android.AndroidEntryPoint
import eu.lelaps.app.ui.LelapsRoot
import eu.lelaps.core.ui.DeepLink
import eu.lelaps.core.ui.status.StatusRefresh
import eu.lelaps.core.ui.theme.LelapsTheme
import eu.lelaps.feature.dns.service.DnsController
import eu.lelaps.feature.dns.service.VpnSetupStep
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject lateinit var dnsController: DnsController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) takeRoute(intent)
        enableEdgeToEdge()
        setContent {
            LelapsTheme {
                Surface(Modifier.fillMaxSize().safeDrawingPadding()) {
                    LelapsRoot()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeRoute(intent)
    }

    /** A notification asked for a screen (QA N1). Only allowed routes; the extra is used once. */
    private fun takeRoute(intent: Intent?) {
        DeepLink.accept(intent?.getStringExtra(DeepLink.EXTRA_ROUTE))?.let { DeepLink.pending.value = it }
        intent?.removeExtra(DeepLink.EXTRA_ROUTE)
    }

    override fun onResume() {
        super.onResume()
        // Foreground start is always allowed: restart protection if it stopped.
        dnsController.ensureRunning()
        // The user may have fixed something in Android settings: show it now, not at the next poll (QA H9).
        StatusRefresh.request()
    }

    @Deprecated("Needed for VpnService.prepare(), which has no Activity Result API.")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
    ) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == VpnSetupStep.REQUEST_VPN && resultCode == RESULT_OK) dnsController.ensureRunning()
    }
}
