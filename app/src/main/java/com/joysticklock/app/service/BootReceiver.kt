package com.joysticklock.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.joysticklock.app.input.SequencePreferences

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        if (SequencePreferences.isAutoLockEnabled(context)) {
            LockForegroundService.startWatching(context)
        }
    }
}
