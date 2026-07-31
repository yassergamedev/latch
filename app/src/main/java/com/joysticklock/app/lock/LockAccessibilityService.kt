package com.joysticklock.app.lock

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Display
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

class LockAccessibilityService : AccessibilityService() {

    private var overlay: LockOverlayController? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        overlay = LockOverlayController(this)
        if (LockController.isLocked) {
            overlay?.show()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            return
        }
        val pkg = event.packageName?.toString() ?: return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val displayId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                event.displayId
            } else {
                Display.DEFAULT_DISPLAY
            }
            mainHandler.post {
                LockController.onForegroundPackageChanged(pkg, displayId)
            }
        }
    }

    override fun onInterrupt() {
        // no-op
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (!LockController.isLocked) {
            return super.onKeyEvent(event)
        }

        // App lock: let Home / Back / Recents through so the user can leave
        // without entering the sequence.
        if (LockController.lockReason == LockController.LockReason.APP &&
            isLeaveKey(event.keyCode)
        ) {
            return super.onKeyEvent(event)
        }

        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            overlay?.onKeyDown(event.keyCode)
        }
        return true
    }

    override fun onDestroy() {
        overlay?.hide(animated = false)
        overlay = null
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    fun showOverlayInternal() {
        overlay?.show()
    }

    fun hideOverlayInternal(animated: Boolean, onFinished: (() -> Unit)?) {
        overlay?.hide(animated = animated, onFinished = onFinished)
            ?: onFinished?.invoke()
    }

    companion object {
        @Volatile
        private var instance: LockAccessibilityService? = null

        fun showLockOverlay() {
            instance?.showOverlayInternal()
        }

        fun hideLockOverlay(animated: Boolean = false, onFinished: (() -> Unit)? = null) {
            val service = instance
            if (service == null) {
                onFinished?.invoke()
                return
            }
            service.hideOverlayInternal(animated, onFinished)
        }

        fun isEnabled(context: android.content.Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            val expected = "${context.packageName}/${LockAccessibilityService::class.java.name}"
            return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
        }

        fun openSettings(context: android.content.Context) {
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
        }

        private fun isLeaveKey(keyCode: Int): Boolean {
            return keyCode == KeyEvent.KEYCODE_HOME ||
                keyCode == KeyEvent.KEYCODE_BACK ||
                keyCode == KeyEvent.KEYCODE_APP_SWITCH ||
                keyCode == KeyEvent.KEYCODE_ESCAPE
        }
    }
}
