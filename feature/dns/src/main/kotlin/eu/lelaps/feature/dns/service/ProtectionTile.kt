package eu.lelaps.feature.dns.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dagger.hilt.android.AndroidEntryPoint
import eu.lelaps.core.common.Clock
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.feature.dns.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Quick Settings tile (development-steps 3.18). Tap: pause website protection for 5 minutes, or resume.
 */
@AndroidEntryPoint
class ProtectionTile : TileService() {
    @Inject lateinit var settings: SettingsRepository

    @Inject lateinit var clock: Clock

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        scope.launch { render() }
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            settings.update { s ->
                val paused = s.pausedUntil > clock.nowMillis()
                s.copy(pausedUntil = if (paused) 0 else clock.nowMillis() + PAUSE_MS, webProtection = true)
            }
            render()
        }
    }

    private suspend fun render() {
        val tile = qsTile ?: return
        val s = settings.current()
        val paused = s.pausedUntil > clock.nowMillis()
        tile.state = if (s.webProtection && !paused) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.dns_tile_label)
        tile.subtitle = getString(if (paused) R.string.dns_tile_paused else R.string.dns_tile_on)
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val PAUSE_MS = 5 * 60 * 1000L
    }
}
