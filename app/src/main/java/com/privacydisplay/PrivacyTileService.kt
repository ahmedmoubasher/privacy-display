package com.privacydisplay
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
class PrivacyTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        updateTileUi()
    }
    override fun onClick() {
        super.onClick()
        if (!Settings.canDrawOverlays(this)) {
            openMainActivity()
            return
        }
        OverlayService.toggleOverlay(this)
        // Update tile immediately for responsive feedback; service also triggers a refresh.
        val tile = qsTile ?: return
        val nextActive = !OverlayService.isOverlayCurrentlyVisible
        tile.state = if (nextActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = getString(
                if (nextActive) R.string.tile_subtitle_on else R.string.tile_subtitle_off
            )
        }
        tile.updateTile()
    }
    private fun updateTileUi() {
        val tile = qsTile ?: return
        val hasPermission = Settings.canDrawOverlays(this)
        val isActive = hasPermission && OverlayService.isOverlayCurrentlyVisible
        tile.state = if (isActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                !hasPermission -> getString(R.string.tile_subtitle_no_perm)
                isActive -> getString(R.string.tile_subtitle_on)
                else -> getString(R.string.tile_subtitle_off)
            }
        }
        tile.updateTile()
    }
    private fun openMainActivity() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
