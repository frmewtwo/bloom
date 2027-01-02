package com.frmewtwo.bloom.engine

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.frmewtwo.bloom.BloomApp
import com.frmewtwo.bloom.data.prefs.RpcMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Android Quick Settings Tile allowing one-tap toggling of Bloom RPC from the notification shade.
 */
class BloomTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            val currentMode = RpcCoordinator.state.value.mode
            if (currentMode != RpcMode.NONE) {
                BloomService.pause(this@BloomTileService)
            } else {
                val app = application as? BloomApp
                val preferred = runCatching {
                    app?.preferences?.settings?.first()?.let { settings ->
                        ActivityFormatter.parsePriorityOrder(settings.sourcePriorityOrder).firstOrNull()
                    }
                }.getOrNull() ?: RpcMode.MEDIA
                BloomService.setMode(this@BloomTileService, preferred)
            }
            withTimeoutOrNull(5_000L) { RpcCoordinator.state.first { it.mode != currentMode } }
            refreshTile()
        }
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val mode = RpcCoordinator.state.value.mode
        val active = mode != RpcMode.NONE
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = if (active) "Bloom · ${mode.label}" else "Bloom"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (active) "Tap to pause" else "Tap to start"
        }
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
