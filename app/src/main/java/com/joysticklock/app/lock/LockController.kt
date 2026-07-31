package com.joysticklock.app.lock

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import com.joysticklock.app.input.AppLockPreferences
import com.joysticklock.app.input.SequencePreferences
import com.joysticklock.app.service.LockForegroundService
import java.util.concurrent.CopyOnWriteArraySet

object LockController {

    enum class LockReason {
        MANUAL,
        SCREEN_OFF,
        APP,
    }

    interface Listener {
        fun onLockStateChanged(locked: Boolean)
    }

    @Volatile
    private var appContext: Context? = null

    @Volatile
    var isLocked: Boolean = false
        private set

    @Volatile
    var lockReason: LockReason = LockReason.MANUAL
        private set

    @Volatile
    var lockedAppPackage: String? = null
        private set

    /** Display that showed the locked app (app-lock overlays only this screen). */
    @Volatile
    var lockedAppDisplayId: Int = Display.DEFAULT_DISPLAY
        private set

    /** Soft unlock pass for RELOCK_ON_LEAVE / KEEP_UNLOCKED modes. */
    private val sessionUnlockedApps = mutableSetOf<String>()

    /**
     * After a full device unlock, window events for the app underneath must not
     * immediately re-trigger app lock — grant a short grace and pass for apps seen then.
     */
    @Volatile
    private var appLockGraceUntilElapsed: Long = 0L

    /** True while the swipe-out animation is running (still visually locked). */
    @Volatile
    private var isDismissing: Boolean = false

    private var pendingLeaveRunnable: Runnable? = null

    private val listeners = CopyOnWriteArraySet<Listener>()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    fun canLock(context: Context): LockBlockReason? {
        if (!LockAccessibilityService.isEnabled(context)) {
            return LockBlockReason.NEED_ACCESSIBILITY
        }
        if (!SequencePreferences.hasSequence(context)) {
            return LockBlockReason.NEED_SEQUENCE
        }
        return null
    }

    fun requestLock(
        context: Context,
        reason: LockReason = LockReason.MANUAL,
        appPackage: String? = null,
        displayId: Int = Display.DEFAULT_DISPLAY,
    ): Boolean {
        val block = canLock(context)
        if (block != null) return false
        if (isLocked || isDismissing) return true

        if (reason == LockReason.APP) {
            val pkg = appPackage ?: return false
            if (!AppLockPreferences.isAppLocked(context, pkg)) return false
            if (isAppCurrentlyUnlocked(context, pkg)) return false
            lockedAppPackage = pkg
            lockedAppDisplayId = displayId
        } else {
            lockedAppPackage = null
            lockedAppDisplayId = Display.DEFAULT_DISPLAY
            // Full device lock clears temporary app unlocks.
            sessionUnlockedApps.clear()
            AppLockPreferences.clearAllTimedUnlocks(context)
        }

        lockReason = reason
        isLocked = true
        notifyLocked(true)
        LockForegroundService.startLocked(context.applicationContext)
        LockAccessibilityService.showLockOverlay()
        return true
    }

    fun requestUnlock() {
        if (!isLocked || isDismissing) return
        val ctx = appContext
        val appPkg = lockedAppPackage
        val reason = lockReason

        isDismissing = true
        if (ctx != null) {
            SequencePreferences.clearFailState(ctx)
            if (reason == LockReason.APP && appPkg != null) {
                grantAppUnlock(ctx, appPkg)
            }
        }

        // Keep isLocked true until the swipe finishes so window events can't
        // briefly spawn a new overlay and flash the app underneath mid-dismiss.
        LockAccessibilityService.hideLockOverlay(animated = true) {
            finishUnlockedState(ctx, reason)
        }
    }

    /**
     * User navigated away from the locked app without unlocking.
     * Drops the app-lock overlay; opening the app again will lock again
     * (unless KEEP_UNLOCKED / timed pass already applies — it doesn't here).
     */
    fun dismissAppLockByLeaving() {
        if (!isLocked || isDismissing) return
        if (lockReason != LockReason.APP) return
        cancelPendingLeave()
        val ctx = appContext
        isDismissing = true
        LockAccessibilityService.hideLockOverlay(animated = false) {
            finishUnlockedState(ctx, LockReason.APP, grantUnlock = false)
        }
    }

    private fun finishUnlockedState(
        ctx: Context?,
        reason: LockReason,
        grantUnlock: Boolean = true,
    ) {
        isLocked = false
        lockedAppPackage = null
        lockedAppDisplayId = Display.DEFAULT_DISPLAY
        isDismissing = false
        if (ctx != null && reason != LockReason.APP) {
            appLockGraceUntilElapsed = SystemClock.elapsedRealtime() + APP_LOCK_GRACE_MS
        } else if (ctx != null && grantUnlock) {
            appLockGraceUntilElapsed = SystemClock.elapsedRealtime() + 800L
        }
        notifyLocked(false)
        ctx?.let { LockForegroundService.onUnlocked(it) }
    }

    fun onForegroundPackageChanged(packageName: String?, displayId: Int = Display.DEFAULT_DISPLAY) {
        if (packageName.isNullOrBlank()) return
        val ctx = appContext ?: return

        // App lock: only leave after a stable switch away from the locked app.
        // Ignoring SystemUI/IME avoids dismiss↔relock flicker from status bar / panels.
        if (isLocked && lockReason == LockReason.APP) {
            handleAppLockForeground(ctx, packageName)
            return
        }

        val inGrace = SystemClock.elapsedRealtime() < appLockGraceUntilElapsed
        if (!inGrace) {
            pruneSessionOnLeave(ctx, packageName)
        }

        if (isLocked) return
        if (packageName == ctx.packageName) return
        if (isIgnoredPackage(packageName)) return
        if (!AppLockPreferences.isAppLocked(ctx, packageName)) return

        if (inGrace) {
            if (!isAppCurrentlyUnlocked(ctx, packageName)) {
                grantAppUnlock(ctx, packageName)
            }
            return
        }

        if (isAppCurrentlyUnlocked(ctx, packageName)) return

        requestLock(ctx, LockReason.APP, packageName, displayId)
    }

    private fun handleAppLockForeground(ctx: Context, packageName: String) {
        val locked = lockedAppPackage ?: return
        if (packageName == locked) {
            cancelPendingLeave()
            return
        }
        if (packageName == ctx.packageName) return
        if (isTransientPackage(packageName)) return

        cancelPendingLeave()
        val expectedLocked = locked
        val runnable = Runnable {
            pendingLeaveRunnable = null
            if (isLocked &&
                lockReason == LockReason.APP &&
                lockedAppPackage == expectedLocked
            ) {
                dismissAppLockByLeaving()
            }
        }
        pendingLeaveRunnable = runnable
        mainHandler.postDelayed(runnable, APP_LEAVE_DEBOUNCE_MS)
    }

    private fun cancelPendingLeave() {
        pendingLeaveRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingLeaveRunnable = null
    }

    private fun grantAppUnlock(context: Context, packageName: String) {
        when (AppLockPreferences.getUnlockMode(context)) {
            AppLockPreferences.UnlockMode.RELOCK_ON_LEAVE,
            AppLockPreferences.UnlockMode.KEEP_UNLOCKED,
            -> sessionUnlockedApps.add(packageName)
            AppLockPreferences.UnlockMode.TIMED -> {
                AppLockPreferences.grantTimedUnlock(context, packageName)
                sessionUnlockedApps.remove(packageName)
            }
        }
    }

    private fun isAppCurrentlyUnlocked(context: Context, packageName: String): Boolean {
        if (packageName in sessionUnlockedApps) return true
        return AppLockPreferences.isTemporarilyUnlocked(context, packageName)
    }

    private fun pruneSessionOnLeave(context: Context, foregroundPackage: String) {
        when (AppLockPreferences.getUnlockMode(context)) {
            AppLockPreferences.UnlockMode.RELOCK_ON_LEAVE -> {
                sessionUnlockedApps.filter { it != foregroundPackage }.forEach {
                    sessionUnlockedApps.remove(it)
                }
            }
            AppLockPreferences.UnlockMode.KEEP_UNLOCKED -> {
                // Keep pass until device lock.
            }
            AppLockPreferences.UnlockMode.TIMED -> {
                sessionUnlockedApps.clear()
            }
        }
    }

    private fun isIgnoredPackage(packageName: String): Boolean {
        return isTransientPackage(packageName) ||
            packageName == "com.android.settings" ||
            packageName.contains("launcher", ignoreCase = true)
    }

    /** Status bar / IME / permission sheets — not a real app switch. */
    private fun isTransientPackage(packageName: String): Boolean {
        return packageName.startsWith("com.android.systemui") ||
            packageName == "android" ||
            packageName.contains("inputmethod", ignoreCase = true) ||
            packageName.contains("permissioncontroller", ignoreCase = true)
    }

    private fun notifyLocked(locked: Boolean) {
        mainHandler.post {
            listeners.forEach { it.onLockStateChanged(locked) }
        }
    }

    enum class LockBlockReason {
        NEED_ACCESSIBILITY,
        NEED_SEQUENCE,
    }

    private const val APP_LOCK_GRACE_MS = 2_500L
    private const val APP_LEAVE_DEBOUNCE_MS = 500L
}
