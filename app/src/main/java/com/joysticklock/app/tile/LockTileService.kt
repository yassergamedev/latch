package com.joysticklock.app.tile

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.joysticklock.app.R
import com.joysticklock.app.input.SequencePreferences
import com.joysticklock.app.lock.LockAccessibilityService
import com.joysticklock.app.lock.LockController

class LockTileService : TileService() {

    private val lockListener = object : LockController.Listener {
        override fun onLockStateChanged(locked: Boolean) {
            refreshTile()
        }
    }

    override fun onStartListening() {
        LockController.addListener(lockListener)
        refreshTile()
    }

    override fun onStopListening() {
        LockController.removeListener(lockListener)
    }

    override fun onClick() {
        if (LockController.isLocked) {
            // Unlock only via button sequence — tile just shows status.
            Toast.makeText(this, R.string.lock_hint, Toast.LENGTH_SHORT).show()
            return
        }
        when (LockController.canLock(this)) {
            LockController.LockBlockReason.NEED_ACCESSIBILITY -> {
                Toast.makeText(this, R.string.lock_need_accessibility, Toast.LENGTH_SHORT).show()
            }
            LockController.LockBlockReason.NEED_SEQUENCE -> {
                Toast.makeText(this, R.string.lock_need_sequence, Toast.LENGTH_SHORT).show()
            }
            null -> {
                LockController.requestLock(this, LockController.LockReason.MANUAL)
                refreshTile()
            }
        }
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        when {
            LockController.isLocked -> {
                tile.state = Tile.STATE_ACTIVE
                tile.label = getString(R.string.tile_locked)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = getString(R.string.lock_hint)
                }
            }
            !LockAccessibilityService.isEnabled(this) || !SequencePreferences.hasSequence(this) -> {
                tile.state = Tile.STATE_INACTIVE
                tile.label = getString(R.string.tile_label)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = getString(R.string.tile_setup_required)
                }
            }
            else -> {
                tile.state = Tile.STATE_INACTIVE
                tile.label = getString(R.string.tile_label)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = getString(R.string.tile_ready)
                }
            }
        }
        tile.updateTile()
    }
}
