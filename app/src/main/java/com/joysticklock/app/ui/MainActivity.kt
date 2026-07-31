package com.joysticklock.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial
import com.joysticklock.app.R
import com.joysticklock.app.input.AppLockPreferences
import com.joysticklock.app.input.BackupCredentials
import com.joysticklock.app.input.SequencePreferences
import com.joysticklock.app.input.ThorButtons
import com.joysticklock.app.lock.LockAccessibilityService
import com.joysticklock.app.lock.LockController
import com.joysticklock.app.service.LockForegroundService

class MainActivity : AppCompatActivity() {

    private lateinit var statusAccessibility: TextView
    private lateinit var statusSequence: TextView
    private lateinit var statusBackup: TextView
    private lateinit var statusAppLock: TextView
    private lateinit var switchAutoLock: SwitchMaterial
    private lateinit var btnLockNow: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusAccessibility = findViewById(R.id.statusAccessibility)
        statusSequence = findViewById(R.id.statusSequence)
        statusBackup = findViewById(R.id.statusBackup)
        statusAppLock = findViewById(R.id.statusAppLock)
        switchAutoLock = findViewById(R.id.switchAutoLock)
        btnLockNow = findViewById(R.id.btnLockNow)

        findViewById<MaterialButton>(R.id.btnEnableAccessibility).setOnClickListener {
            LockAccessibilityService.openSettings(this)
        }
        findViewById<MaterialButton>(R.id.btnSetSequence).setOnClickListener {
            startActivity(Intent(this, SequenceSetupActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnSetBackup).setOnClickListener {
            startActivity(Intent(this, BackupSetupActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnManageAppLock).setOnClickListener {
            startActivity(Intent(this, AppLockActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnCustomizeLook).setOnClickListener {
            startActivity(Intent(this, AppearanceActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnBattery).setOnClickListener {
            requestBatteryExemption()
        }
        btnLockNow.setOnClickListener { lockNow() }
        findViewById<MaterialButton>(R.id.btnSupportMe).setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.support_url))))
        }

        switchAutoLock.isChecked = SequencePreferences.isAutoLockEnabled(this)
        switchAutoLock.setOnCheckedChangeListener { _, checked ->
            SequencePreferences.setAutoLockEnabled(this, checked)
            if (checked) {
                LockForegroundService.startWatching(this)
            } else if (!LockController.isLocked) {
                LockForegroundService.onUnlocked(this)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        statusAccessibility.text = if (LockAccessibilityService.isEnabled(this)) {
            getString(R.string.setup_accessibility_ready)
        } else {
            getString(R.string.setup_accessibility_needed)
        }

        val sequence = SequencePreferences.getSequence(this)
        statusSequence.text = if (sequence == null) {
            getString(R.string.setup_sequence_missing)
        } else {
            getString(R.string.setup_sequence_set, ThorButtons.formatSequence(sequence))
        }

        val hasPin = BackupCredentials.hasPin(this)
        val hasPattern = BackupCredentials.hasPattern(this)
        statusBackup.text = when {
            hasPin && hasPattern -> getString(R.string.setup_backup_both)
            hasPin -> getString(R.string.setup_backup_pin_only)
            hasPattern -> getString(R.string.setup_backup_pattern_only)
            else -> getString(R.string.setup_backup_missing)
        }

        val count = AppLockPreferences.lockedAppCount(this)
        statusAppLock.text = if (count == 0) {
            getString(R.string.setup_app_lock_none)
        } else {
            getString(R.string.setup_app_lock_count, count)
        }

        btnLockNow.isEnabled = !LockController.isLocked
    }

    private fun lockNow() {
        when (LockController.canLock(this)) {
            LockController.LockBlockReason.NEED_ACCESSIBILITY -> {
                Toast.makeText(this, R.string.lock_need_accessibility, Toast.LENGTH_SHORT).show()
            }
            LockController.LockBlockReason.NEED_SEQUENCE -> {
                Toast.makeText(this, R.string.lock_need_sequence, Toast.LENGTH_SHORT).show()
            }
            null -> {
                if (LockController.requestLock(this, LockController.LockReason.MANUAL)) {
                    moveTaskToBack(true)
                }
            }
        }
    }

    private fun requestBatteryExemption() {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:$packageName")
        }
        startActivity(intent)
    }
}
