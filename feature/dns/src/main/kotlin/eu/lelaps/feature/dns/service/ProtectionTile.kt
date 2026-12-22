package eu.lelaps.feature.dns.service

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dagger.hilt.android.AndroidEntryPoint
import eu.lelaps.core.common.Clock
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.feature.dns.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Quick Settings tile (development-steps 3.18). Tap: pause website protection for 5 minutes, or resume.
 * If protection is not really running (another app took the slot, no permission), the tile shows "Off"
 * and a tap opens Lelaps, where Home shows what to do (QA B21).
 * Security check M6: on a locked phone Android asks for the PIN before the tap counts, and the tile is
 * redrawn on every change while it is shown (it kept saying "Protected" while paused).
 */
@AndroidEntryPoint
class ProtectionTile : TileService() {
    @Inject lateinit var settings: SettingsRepository

    @Inject lateinit var clock: Clock

    @Inject lateinit var status: DnsStatusHolder

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        watching?.cancel()
        watching = scope.launch { combine(status.status, settings.settings) { _, _ -> }.collect { render() } }
    }

    override fun onStopListening() {
        watching?.cancel()
        watching = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun { toggle() } else toggle()
    }

    private fun toggle() {
        scope.launch {
            if (view() == ProtectionView.NEEDS_ACTION || view() == ProtectionView.OFF) {
                openApp()
                return@launch
            }
            settings.update { s ->
                val paused = s.pausedUntil > clock.nowMillis()
                s.copy(
                    pausedUntil = if (paused) 0 else clock.nowMillis() + PAUSE_MS,
                    pausedNetwork = null,
                    webProtection = true,
                )
            }
            render()
        }
    }

    private suspend fun view(): ProtectionView {
        val s = settings.current()
        return ProtectionView.of(status.status.value, s.webProtection, s.pausedUntil, clock.nowMillis())
    }

    private suspend fun render() {
        val tile = qsTile ?: return
        val v = view()
        tile.state = if (v == ProtectionView.ON) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.dns_tile_label)
        tile.subtitle =
            getString(
                when (v) {
                    ProtectionView.ON -> R.string.dns_tile_on
                    ProtectionView.PAUSED -> R.string.dns_tile_paused
                    ProtectionView.OFF, ProtectionView.NEEDS_ACTION -> R.string.dns_tile_off
                },
            )
        tile.updateTile()
    }

    private fun openApp() {
        val launch = packageManager.getLaunchIntentForPackage(packageName) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val PAUSE_MS = 5 * 60 * 1000L

        /** Ask Android to redraw the tile now (status changed). */
        fun refresh(context: Context) {
            requestListeningState(context, ComponentName(context, ProtectionTile::class.java))
        }
    }
}
