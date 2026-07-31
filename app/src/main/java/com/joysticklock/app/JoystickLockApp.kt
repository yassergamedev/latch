package com.joysticklock.app

import android.app.Application
import com.joysticklock.app.lock.LockController
import com.joysticklock.app.service.LockForegroundService

class JoystickLockApp : Application() {
    override fun onCreate() {
        super.onCreate()
        LockController.init(this)
        LockForegroundService.ensureWatchingIfNeeded(this)
    }
}
