package com.joysticklock.app.lock

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Display
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import com.joysticklock.app.R
import com.joysticklock.app.display.DisplayHelper
import com.joysticklock.app.input.AppearancePreferences
import com.joysticklock.app.input.BackupCredentials
import com.joysticklock.app.input.SequenceMatcher
import com.joysticklock.app.input.SequencePreferences
import com.joysticklock.app.input.ThorButtons
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Full-screen lock overlay on every built-in display.
 * Unlock via joystick sequence or backup PIN / pattern. Fade-in on show; swipe dismiss on unlock.
 */
class LockOverlayController(
    private val context: Context,
) {

    private enum class UnlockMode { SEQUENCE, PIN, PATTERN }

    private data class OverlayHost(
        val displayId: Int,
        val slot: AppearancePreferences.ScreenSlot,
        val windowManager: WindowManager,
        val view: View,
        val layoutParams: WindowManager.LayoutParams,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val overlays = mutableListOf<OverlayHost>()
    private var matcher: SequenceMatcher? = null
    private var clockRunnable: Runnable? = null
    private var idleRunnable: Runnable? = null
    private var displayListener: DisplayManager.DisplayListener? = null
    private var animatingOut = false
    private var unlockMode = UnlockMode.SEQUENCE
    private val pinBuffer = StringBuilder()
    private var screenDozing = false

    val isShowing: Boolean get() = overlays.isNotEmpty()

    fun show() {
        if (overlays.isNotEmpty() || animatingOut) return
        val sequence = SequencePreferences.getSequence(context) ?: return
        matcher = SequenceMatcher(sequence)
        unlockMode = UnlockMode.SEQUENCE
        pinBuffer.clear()
        screenDozing = false

        val appLock = LockController.lockReason == LockController.LockReason.APP
        if (appLock) {
            // Only the display where the locked app is — full unlock UI on that screen.
            val display = DisplayHelper.getDisplay(context, LockController.lockedAppDisplayId)
                ?: return
            addOverlayOnDisplay(
                display = display,
                sequenceLength = sequence.size,
                slot = AppearancePreferences.ScreenSlot.BOTTOM,
                appLockSingle = true,
            )
        } else {
            for ((index, display) in DisplayHelper.getLockTargetDisplays(context).withIndex()) {
                val slot = if (index == 0) {
                    AppearancePreferences.ScreenSlot.TOP
                } else {
                    AppearancePreferences.ScreenSlot.BOTTOM
                }
                addOverlayOnDisplay(display, sequence.size, slot, appLockSingle = false)
            }
        }

        if (overlays.isEmpty()) return

        startClock()
        applyUnlockModeUi()
        refreshLockoutUi()
        registerDisplayListener()
        // Solid coverage immediately — fading the window exposes the app underneath.
        overlays.forEach { it.view.alpha = 1f }
        resetIdleTimer()
    }

    fun hide(animated: Boolean = false, onFinished: (() -> Unit)? = null) {
        if (overlays.isEmpty()) {
            animatingOut = false
            onFinished?.invoke()
            return
        }
        unregisterDisplayListener()
        stopClock()
        stopIdleTimer()
        matcher = null
        pinBuffer.clear()
        screenDozing = false

        if (!animated) {
            removeAllOverlaysNow()
            animatingOut = false
            onFinished?.invoke()
            return
        }

        animatingOut = true
        val hosts = overlays.toList()
        if (hosts.isEmpty()) {
            animatingOut = false
            onFinished?.invoke()
            return
        }

        val remaining = AtomicInteger(hosts.size)
        val finishedOnce = AtomicBoolean(false)

        val finishHost = { host: OverlayHost ->
            LockBackgroundBinder.release(host.view)
            host.view.visibility = View.INVISIBLE
            host.view.alpha = 0f
            host.view.post {
                try {
                    host.windowManager.removeView(host.view)
                } catch (_: Throwable) {
                }
                overlays.remove(host)
                if (remaining.decrementAndGet() <= 0 && finishedOnce.compareAndSet(false, true)) {
                    overlays.clear()
                    animatingOut = false
                    onFinished?.invoke()
                }
            }
        }

        // Unlock padlock + real brightness lift together, then swipe away
        animateUnlockAndBrighten(hosts) {
            hosts.forEach { host ->
                animateDismiss(host.view, host.slot) {
                    finishHost(host)
                }
            }
        }
    }

    private fun animateUnlockAndBrighten(hosts: List<OverlayHost>, onDone: () -> Unit) {
        val pending = AtomicInteger(hosts.size)
        val once = AtomicBoolean(false)
        val finish = {
            if (pending.decrementAndGet() <= 0 && once.compareAndSet(false, true)) {
                onDone()
            }
        }
        val duration = 580L

        hosts.forEach { host ->
            val scrim = host.view.findViewById<View>(R.id.lockScrim)
            val wallpaper = host.view.findViewById<ImageView>(R.id.lockWallpaper)
            val video = host.view.findViewById<View>(R.id.lockVideo)
            val icon = host.view.findViewById<ImageView>(R.id.lockIcon)
            val ui = host.view.findViewById<View>(R.id.lockUi)

            var swappedIcon = false
            val brighten = ValueAnimator.ofFloat(0f, 1f).apply {
                this.duration = duration
                interpolator = DecelerateInterpolator()
                addUpdateListener { anim ->
                    val t = anim.animatedValue as Float
                    scrim.alpha = 1f - t
                    LockStyleApplier.applyWallpaperBrightness(wallpaper, t)
                    // Video can't take a ColorMatrix easily — lift by fading any remaining dim.
                    if (video.visibility == View.VISIBLE) {
                        video.alpha = 0.82f + 0.18f * t
                    }
                    if (host.slot == AppearancePreferences.ScreenSlot.TOP &&
                        icon.visibility == View.VISIBLE
                    ) {
                        val pulse = if (t < 0.45f) 1f + t * 0.4f else 1.18f - (t - 0.45f) * 0.33f
                        icon.scaleX = pulse
                        icon.scaleY = pulse
                        icon.rotation = if (t < 0.55f) -t * 25f else -14f + (t - 0.55f) * 31f
                        if (!swappedIcon && t >= 0.38f) {
                            swappedIcon = true
                            icon.setImageResource(R.drawable.ic_lock_open)
                        }
                    }
                    if (host.slot == AppearancePreferences.ScreenSlot.BOTTOM) {
                        ui.alpha = 1f - t * 0.5f
                    }
                }
            }

            var reported = false
            brighten.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (!reported) {
                        reported = true
                        finish()
                    }
                }

                override fun onAnimationCancel(animation: Animator) {
                    if (!reported) {
                        reported = true
                        finish()
                    }
                }
            })
            brighten.start()
        }
    }

    fun onKeyDown(keyCode: Int): Boolean {
        if (overlays.isEmpty() || animatingOut) return false
        noteUserActivity()

        if (SequencePreferences.isLockedOut(context)) {
            refreshLockoutUi()
            return true
        }

        if (!ThorButtons.isSequenceButton(keyCode)) {
            return true
        }

        val activeMatcher = matcher ?: return true
        when (activeMatcher.onKeyDown(keyCode)) {
            is SequenceMatcher.Result.Advanced -> {
                vibrate(20)
                if (unlockMode == UnlockMode.SEQUENCE) {
                    updateProgress(activeMatcher.progress)
                    clearStatus()
                }
            }
            is SequenceMatcher.Result.Unlocked -> {
                vibrate(40)
                if (unlockMode == UnlockMode.SEQUENCE) {
                    updateProgress(activeMatcher.length)
                }
                LockController.requestUnlock()
            }
            is SequenceMatcher.Result.Reset -> {
                vibrate(60)
                SequencePreferences.recordFailedAttempt(context)
                updateProgress(0)
                showWrong(R.string.lock_wrong)
                if (SequencePreferences.isLockedOut(context)) {
                    refreshLockoutUi()
                }
            }
            is SequenceMatcher.Result.Ignored -> Unit
        }
        return true
    }

    private fun noteUserActivity() {
        if (animatingOut) return
        wakeOverlaysIfDozing()
        resetIdleTimer()
    }

    private fun resetIdleTimer() {
        stopIdleTimer()
        if (overlays.isEmpty() || animatingOut) return
        idleRunnable = Runnable { dozeOverlays() }
        mainHandler.postDelayed(idleRunnable!!, IDLE_SLEEP_MS)
    }

    private fun stopIdleTimer() {
        idleRunnable?.let { mainHandler.removeCallbacks(it) }
        idleRunnable = null
    }

    private fun dozeOverlays() {
        if (overlays.isEmpty() || animatingOut || screenDozing) return
        screenDozing = true
        overlays.forEach { host ->
            val lp = host.layoutParams
            lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON.inv()
            lp.screenBrightness = 0.01f
            try {
                host.windowManager.updateViewLayout(host.view, lp)
            } catch (_: Throwable) {
            }
        }
    }

    private fun wakeOverlaysIfDozing() {
        if (!screenDozing) return
        screenDozing = false
        overlays.forEach { host ->
            val lp = host.layoutParams
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            try {
                host.windowManager.updateViewLayout(host.view, lp)
            } catch (_: Throwable) {
            }
        }
    }

    private fun fadeInOverlays() {
        // Kept for compatibility; full-window fade reveals apps under the lock.
        overlays.forEach { host ->
            host.view.alpha = 1f
        }
    }

    private fun setUnlockMode(mode: UnlockMode) {
        if (unlockMode == mode) return
        unlockMode = mode
        pinBuffer.clear()
        matcher?.clear()
        updateProgress(0)
        clearStatus()
        applyUnlockModeUi()
    }

    private fun applyUnlockModeUi() {
        val hasPin = BackupCredentials.hasPin(context)
        val hasPattern = BackupCredentials.hasPattern(context)
        overlays.forEach { host ->
            val view = host.view
            view.findViewById<View>(R.id.panelSequence).visibility =
                if (unlockMode == UnlockMode.SEQUENCE) View.VISIBLE else View.GONE
            view.findViewById<View>(R.id.panelPin).visibility =
                if (unlockMode == UnlockMode.PIN) View.VISIBLE else View.GONE
            view.findViewById<View>(R.id.panelPattern).visibility =
                if (unlockMode == UnlockMode.PATTERN) View.VISIBLE else View.GONE

            val btnSeq = view.findViewById<TextView>(R.id.btnModeSequence)
            val btnPin = view.findViewById<TextView>(R.id.btnModePin)
            val btnPattern = view.findViewById<TextView>(R.id.btnModePattern)

            btnPin.visibility = if (hasPin) View.VISIBLE else View.GONE
            btnPattern.visibility = if (hasPattern) View.VISIBLE else View.GONE
            view.findViewById<View>(R.id.backupModes).visibility =
                if (hasPin || hasPattern) View.VISIBLE else View.GONE

            highlightModeButton(btnSeq, unlockMode == UnlockMode.SEQUENCE)
            highlightModeButton(btnPin, unlockMode == UnlockMode.PIN)
            highlightModeButton(btnPattern, unlockMode == UnlockMode.PATTERN)

            val hint = view.findViewById<TextView>(R.id.lockHint)
            if (!SequencePreferences.isLockedOut(context)) {
                hint.setText(
                    when (unlockMode) {
                        UnlockMode.SEQUENCE -> sequenceHintRes()
                        UnlockMode.PIN -> R.string.lock_hint_pin
                        UnlockMode.PATTERN -> R.string.lock_hint_pattern
                    },
                )
            }

            view.findViewById<TextView>(R.id.pinDisplay).text = pinDots()
            view.findViewById<PatternLockView>(R.id.patternView).clear()
        }
    }

    private fun highlightModeButton(button: TextView, active: Boolean) {
        button.alpha = if (active) 1f else 0.55f
        button.setTypeface(
            null,
            if (active) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL,
        )
    }

    private fun wireOverlayControls(view: View) {
        view.findViewById<TextView>(R.id.btnModeSequence).setOnClickListener {
            noteUserActivity()
            setUnlockMode(UnlockMode.SEQUENCE)
        }
        view.findViewById<TextView>(R.id.btnModePin).setOnClickListener {
            noteUserActivity()
            setUnlockMode(UnlockMode.PIN)
        }
        view.findViewById<TextView>(R.id.btnModePattern).setOnClickListener {
            noteUserActivity()
            setUnlockMode(UnlockMode.PATTERN)
        }

        val digitIds = listOf(
            R.id.pin0 to "0", R.id.pin1 to "1", R.id.pin2 to "2", R.id.pin3 to "3",
            R.id.pin4 to "4", R.id.pin5 to "5", R.id.pin6 to "6", R.id.pin7 to "7",
            R.id.pin8 to "8", R.id.pin9 to "9",
        )
        digitIds.forEach { (id, digit) ->
            view.findViewById<Button>(id).setOnClickListener {
                noteUserActivity()
                appendPinDigit(digit)
            }
        }
        view.findViewById<Button>(R.id.pinBack).setOnClickListener {
            noteUserActivity()
            if (pinBuffer.isNotEmpty()) {
                pinBuffer.deleteCharAt(pinBuffer.length - 1)
                refreshPinDisplays()
            }
        }
        view.findViewById<Button>(R.id.pinEnter).setOnClickListener {
            noteUserActivity()
            submitPin()
        }

        view.findViewById<PatternLockView>(R.id.patternView).listener =
            object : PatternLockView.Listener {
                override fun onPatternComplete(cells: List<Int>) {
                    noteUserActivity()
                    onPatternEntered(cells)
                }
            }
    }

    private fun appendPinDigit(digit: String) {
        if (unlockMode != UnlockMode.PIN || SequencePreferences.isLockedOut(context)) return
        if (pinBuffer.length >= 8) return
        pinBuffer.append(digit)
        refreshPinDisplays()
    }

    private fun submitPin() {
        if (unlockMode != UnlockMode.PIN || SequencePreferences.isLockedOut(context)) return
        val pin = pinBuffer.toString()
        if (!BackupCredentials.isValidPin(pin)) {
            showWrong(R.string.backup_pin_invalid)
            return
        }
        if (BackupCredentials.verifyPin(context, pin)) {
            vibrate(40)
            LockController.requestUnlock()
        } else {
            onBackupFailed()
            pinBuffer.clear()
            refreshPinDisplays()
        }
    }

    private fun onPatternEntered(cells: List<Int>) {
        if (unlockMode != UnlockMode.PATTERN || SequencePreferences.isLockedOut(context)) return
        if (BackupCredentials.verifyPattern(context, cells)) {
            vibrate(40)
            LockController.requestUnlock()
        } else {
            onBackupFailed()
            overlays.forEach { host ->
                val pattern = host.view.findViewById<PatternLockView>(R.id.patternView)
                pattern.postDelayed({ pattern.clear() }, 450)
            }
        }
    }

    private fun onBackupFailed() {
        vibrate(60)
        SequencePreferences.recordFailedAttempt(context)
        showWrong(R.string.lock_wrong_backup)
        if (SequencePreferences.isLockedOut(context)) {
            refreshLockoutUi()
        }
    }

    private fun refreshPinDisplays() {
        val dots = pinDots()
        overlays.forEach { it.view.findViewById<TextView>(R.id.pinDisplay).text = dots }
    }

    private fun pinDots(): String = "•".repeat(pinBuffer.length)

    private fun animateDismiss(
        view: View,
        slot: AppearancePreferences.ScreenSlot,
        onEnd: () -> Unit,
    ) {
        val height = view.height.takeIf { it > 0 } ?: view.resources.displayMetrics.heightPixels
        val endY = when (slot) {
            AppearancePreferences.ScreenSlot.TOP -> -height.toFloat()
            AppearancePreferences.ScreenSlot.BOTTOM -> height.toFloat()
        }
        val slide = ObjectAnimator.ofFloat(view, View.TRANSLATION_Y, 0f, endY)
        val fade = ObjectAnimator.ofFloat(view, View.ALPHA, 1f, 0f)
        var reported = false
        val finishOnce = {
            if (!reported) {
                reported = true
                onEnd()
            }
        }
        AnimatorSet().apply {
            playTogether(slide, fade)
            duration = 420L
            interpolator = DecelerateInterpolator()
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    finishOnce()
                }

                override fun onAnimationCancel(animation: Animator) {
                    finishOnce()
                }
            })
            start()
        }
    }

    private fun removeAllOverlaysNow() {
        overlays.toList().forEach { host ->
            LockBackgroundBinder.release(host.view)
            try {
                host.windowManager.removeView(host.view)
            } catch (_: Throwable) {
            }
        }
        overlays.clear()
    }

    private fun addOverlayOnDisplay(
        display: Display,
        sequenceLength: Int,
        slot: AppearancePreferences.ScreenSlot,
        appLockSingle: Boolean = false,
    ) {
        if (overlays.any { it.displayId == display.displayId }) return

        val displayContext = context.createDisplayContext(display)
        val wm = displayContext.getSystemService(WindowManager::class.java) ?: return
        val view = LayoutInflater.from(displayContext).inflate(R.layout.overlay_lock, null)
        view.isClickable = true
        view.isFocusable = true
        view.isFocusableInTouchMode = true
        view.alpha = 1f
        view.translationY = 0f
        // Full-screen blocker under the UI so wallpaper/video never leak touches.
        view.findViewById<View>(R.id.lockScrim).apply {
            isClickable = true
            isFocusable = true
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    noteUserActivity()
                }
                true
            }
        }
        view.findViewById<View>(R.id.lockHero).apply {
            isClickable = true
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    noteUserActivity()
                }
                true
            }
        }
        view.findViewById<View>(R.id.lockUi).apply {
            isClickable = true
        }
        // Root must consume any leftover touches so nothing reaches apps below.
        view.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN ||
                event.actionMasked == MotionEvent.ACTION_MOVE
            ) {
                noteUserActivity()
            }
            true
        }
        // Wallpaper / video must never be the touch target.
        view.findViewById<View>(R.id.lockWallpaper).isClickable = false
        view.findViewById<View>(R.id.lockVideo).isClickable = false
        view.findViewById<View>(R.id.lockVideo).isEnabled = false

        LockStyleApplier.apply(
            root = view,
            context = displayContext,
            slot = slot,
            appLock = appLockSingle || LockController.lockReason == LockController.LockReason.APP,
            sequenceLength = sequenceLength,
            filledDots = 0,
        )
        view.findViewById<TextView>(R.id.lockStatus).text = ""
        if (appLockSingle) {
            view.findViewById<TextView>(R.id.lockHint).setText(R.string.lock_hint_app)
        }
        wireOverlayControls(view)

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_SYSTEM_ALERT
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        try {
            wm.addView(view, params)
            overlays.add(OverlayHost(display.displayId, slot, wm, view, params))
        } catch (t: Throwable) {
            android.util.Log.e(TAG, "Failed to add lock overlay on display ${display.displayId}", t)
        }
    }

    private fun ensureOverlaysOnAllDisplays() {
        if (!isShowing || animatingOut) return
        // App lock stays on a single display — don't expand to both screens.
        if (LockController.lockReason == LockController.LockReason.APP) return
        val sequence = SequencePreferences.getSequence(context) ?: return
        val progress = matcher?.progress ?: 0
        for ((index, display) in DisplayHelper.getLockTargetDisplays(context).withIndex()) {
            if (overlays.none { it.displayId == display.displayId }) {
                val slot = if (index == 0) {
                    AppearancePreferences.ScreenSlot.TOP
                } else {
                    AppearancePreferences.ScreenSlot.BOTTOM
                }
                addOverlayOnDisplay(display, sequence.size, slot, appLockSingle = false)
                overlays.lastOrNull()?.view?.alpha = 1f
            }
        }
        applyUnlockModeUi()
        updateProgress(progress)
        refreshLockoutUi()
    }

    private fun registerDisplayListener() {
        if (displayListener != null) return
        val dm = context.getSystemService(DisplayManager::class.java) ?: return
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {
                mainHandler.post { ensureOverlaysOnAllDisplays() }
            }

            override fun onDisplayRemoved(displayId: Int) {
                mainHandler.post {
                    overlays.filter { it.displayId == displayId }.forEach { host ->
                        try {
                            host.windowManager.removeView(host.view)
                        } catch (_: Throwable) {
                        }
                        overlays.remove(host)
                    }
                }
            }

            override fun onDisplayChanged(displayId: Int) {
                mainHandler.post { ensureOverlaysOnAllDisplays() }
            }
        }
        dm.registerDisplayListener(listener, mainHandler)
        displayListener = listener
    }

    private fun unregisterDisplayListener() {
        val listener = displayListener ?: return
        context.getSystemService(DisplayManager::class.java)?.unregisterDisplayListener(listener)
        displayListener = null
    }

    private fun updateProgress(filled: Int) {
        val sequence = SequencePreferences.getSequence(context) ?: return
        overlays.forEach { host ->
            if (AppearancePreferences.showDots(context) && unlockMode == UnlockMode.SEQUENCE) {
                LockStyleApplier.buildDots(
                    host.view.findViewById(R.id.progressDots),
                    sequence.size,
                    filled,
                )
            }
        }
    }

    private fun showWrong(messageRes: Int) {
        overlays.forEach { host ->
            val status = host.view.findViewById<TextView>(R.id.lockStatus)
            status.setText(messageRes)
            mainHandler.postDelayed({
                if (status.text == context.getString(messageRes)) {
                    status.text = ""
                }
            }, 1200)
        }
    }

    private fun clearStatus() {
        overlays.forEach { it.view.findViewById<TextView>(R.id.lockStatus).text = "" }
    }

    private fun refreshLockoutUi() {
        if (overlays.isEmpty()) return
        if (SequencePreferences.isLockedOut(context)) {
            val seconds = SequencePreferences.lockoutRemainingSeconds(context)
            val text = context.getString(R.string.lock_locked_out, seconds)
            overlays.forEach { host ->
                host.view.findViewById<TextView>(R.id.lockHint).text = text
                host.view.findViewById<TextView>(R.id.lockStatus).text = ""
            }
            matcher?.clear()
            pinBuffer.clear()
            updateProgress(0)
            refreshPinDisplays()
            mainHandler.postDelayed({ refreshLockoutUi() }, 1000)
        } else {
            overlays.forEach { host ->
                host.view.findViewById<TextView>(R.id.lockHint).setText(
                    when (unlockMode) {
                        UnlockMode.SEQUENCE -> sequenceHintRes()
                        UnlockMode.PIN -> R.string.lock_hint_pin
                        UnlockMode.PATTERN -> R.string.lock_hint_pattern
                    },
                )
            }
        }
    }

    private fun sequenceHintRes(): Int {
        return if (LockController.lockReason == LockController.LockReason.APP) {
            R.string.lock_hint_app
        } else {
            R.string.lock_hint
        }
    }

    private fun startClock() {
        val runnable = object : Runnable {
            override fun run() {
                overlays.forEach { host ->
                    updateClock(host.view.findViewById(R.id.lockClock))
                }
                mainHandler.postDelayed(this, 30_000)
            }
        }
        clockRunnable = runnable
        mainHandler.post(runnable)
    }

    private fun stopClock() {
        clockRunnable?.let { mainHandler.removeCallbacks(it) }
        clockRunnable = null
    }

    private fun updateClock(view: TextView) {
        view.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    }

    private fun vibrate(ms: Long) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(VibratorManager::class.java) ?: return
                manager.defaultVibrator.vibrate(
                    VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE),
                )
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(ms)
                }
            }
        } catch (_: Throwable) {
            // ignore
        }
    }

    companion object {
        private const val TAG = "LockOverlayController"
        private const val IDLE_SLEEP_MS = 6_000L
    }
}
