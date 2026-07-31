package com.joysticklock.app.display

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display

object DisplayHelper {

    /**
     * All built-in displays that should be covered by a full device lock
     * (top + bottom on AYN Thor). Falls back to the default display.
     */
    fun getLockTargetDisplays(context: Context): List<Display> {
        val displayManager = context.getSystemService(DisplayManager::class.java)
            ?: return emptyList()
        val targets = displayManager.displays
            .filter {
                it.state != Display.STATE_OFF && it.displayId != Display.INVALID_DISPLAY
            }
            .distinctBy { it.displayId }
            .sortedBy { it.displayId }

        if (targets.isNotEmpty()) return targets

        val default = displayManager.getDisplay(Display.DEFAULT_DISPLAY)
        return listOfNotNull(default)
    }

    fun getDisplay(context: Context, displayId: Int): Display? {
        val displayManager = context.getSystemService(DisplayManager::class.java) ?: return null
        return displayManager.getDisplay(displayId)
            ?: displayManager.getDisplay(Display.DEFAULT_DISPLAY)
    }
}
