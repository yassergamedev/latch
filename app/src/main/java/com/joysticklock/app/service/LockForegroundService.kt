package com.joysticklock.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.joysticklock.app.R
import com.joysticklock.app.input.SequencePreferences
import com.joysticklock.app.lock.LockController
import com.joysticklock.app.ui.MainActivity

class LockForegroundService : Service() {

    private var screenReceiver: BroadcastReceiver? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        when (intent?.action) {
            ACTION_LOCK -> {
                startForeground(NOTIFICATION_ID, buildNotification(getString(R.string.notification_locked)))
                registerScreenReceiver()
            }
            ACTION_WATCH -> {
                if (!SequencePreferences.isAutoLockEnabled(this)) {
                    stopSelfSafely()
                    return START_NOT_STICKY
                }
                startForeground(NOTIFICATION_ID, buildNotification(getString(R.string.notification_watching)))
                registerScreenReceiver()
            }
            ACTION_UNLOCKED -> {
                if (SequencePreferences.isAutoLockEnabled(this)) {
                    startForeground(NOTIFICATION_ID, buildNotification(getString(R.string.notification_watching)))
                    registerScreenReceiver()
                } else {
                    stopSelfSafely()
                }
            }
            else -> {
                if (LockController.isLocked) {
                    startForeground(NOTIFICATION_ID, buildNotification(getString(R.string.notification_locked)))
                    registerScreenReceiver()
                } else if (SequencePreferences.isAutoLockEnabled(this)) {
                    startForeground(NOTIFICATION_ID, buildNotification(getString(R.string.notification_watching)))
                    registerScreenReceiver()
                } else {
                    stopSelfSafely()
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        unregisterScreenReceiver()
        super.onDestroy()
    }

    private fun registerScreenReceiver() {
        if (screenReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        if (SequencePreferences.isAutoLockEnabled(this@LockForegroundService) &&
                            !LockController.isLocked
                        ) {
                            LockController.requestLock(
                                this@LockForegroundService,
                                LockController.LockReason.SCREEN_OFF,
                            )
                        }
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
        screenReceiver = receiver
    }

    private fun unregisterScreenReceiver() {
        screenReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (_: Throwable) {
            }
        }
        screenReceiver = null
    }

    private fun stopSelfSafely() {
        unregisterScreenReceiver()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        )
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_lock)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "joystick_lock"
        private const val NOTIFICATION_ID = 2001
        const val ACTION_LOCK = "com.joysticklock.app.action.LOCK"
        const val ACTION_WATCH = "com.joysticklock.app.action.WATCH"
        const val ACTION_UNLOCKED = "com.joysticklock.app.action.UNLOCKED"

        fun startLocked(context: Context) {
            start(context, ACTION_LOCK)
        }

        fun startWatching(context: Context) {
            start(context, ACTION_WATCH)
        }

        fun onUnlocked(context: Context) {
            start(context, ACTION_UNLOCKED)
        }

        fun ensureWatchingIfNeeded(context: Context) {
            if (SequencePreferences.isAutoLockEnabled(context) && !LockController.isLocked) {
                startWatching(context)
            }
        }

        private fun start(context: Context, action: String) {
            val intent = Intent(context, LockForegroundService::class.java).setAction(action)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
