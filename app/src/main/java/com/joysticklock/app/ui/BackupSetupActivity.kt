package com.joysticklock.app.ui

import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.joysticklock.app.R
import com.joysticklock.app.input.BackupCredentials
import com.joysticklock.app.lock.PatternLockView

class BackupSetupActivity : AppCompatActivity() {

    private enum class PinPhase { ENTER, CONFIRM }
    private enum class PatternPhase { DRAW, CONFIRM }

    private lateinit var statusPin: TextView
    private lateinit var statusPattern: TextView
    private lateinit var pinPhaseLabel: TextView
    private lateinit var patternPhaseLabel: TextView
    private lateinit var pinInput: TextInputEditText
    private lateinit var patternView: PatternLockView

    private var pinPhase = PinPhase.ENTER
    private var pendingPin: String? = null

    private var patternPhase = PatternPhase.DRAW
    private var pendingPattern: List<Int>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_backup_setup)

        statusPin = findViewById(R.id.statusPin)
        statusPattern = findViewById(R.id.statusPattern)
        pinPhaseLabel = findViewById(R.id.pinPhase)
        patternPhaseLabel = findViewById(R.id.patternPhase)
        pinInput = findViewById(R.id.pinInput)
        patternView = findViewById(R.id.setupPattern)
        patternView.useLightTheme(true)

        findViewById<MaterialButton>(R.id.btnPinNext).setOnClickListener { onPinNext() }
        findViewById<MaterialButton>(R.id.btnPinClear).setOnClickListener {
            BackupCredentials.clearPin(this)
            resetPinFlow()
            refreshStatus()
            Toast.makeText(this, R.string.backup_pin_removed, Toast.LENGTH_SHORT).show()
        }
        findViewById<MaterialButton>(R.id.btnPatternClear).setOnClickListener {
            BackupCredentials.clearPattern(this)
            resetPatternFlow()
            refreshStatus()
            Toast.makeText(this, R.string.backup_pattern_removed, Toast.LENGTH_SHORT).show()
        }

        patternView.listener = object : PatternLockView.Listener {
            override fun onPatternComplete(cells: List<Int>) {
                onPatternDrawn(cells)
            }
        }

        refreshStatus()
    }

    private fun onPinNext() {
        val value = pinInput.text?.toString().orEmpty()
        when (pinPhase) {
            PinPhase.ENTER -> {
                if (!BackupCredentials.isValidPin(value)) {
                    Toast.makeText(this, R.string.backup_pin_invalid, Toast.LENGTH_SHORT).show()
                    return
                }
                pendingPin = value
                pinPhase = PinPhase.CONFIRM
                pinInput.setText("")
                pinPhaseLabel.setText(R.string.backup_pin_confirm)
            }
            PinPhase.CONFIRM -> {
                if (value != pendingPin) {
                    Toast.makeText(this, R.string.backup_pin_mismatch, Toast.LENGTH_SHORT).show()
                    resetPinFlow()
                    return
                }
                BackupCredentials.savePin(this, value)
                Toast.makeText(this, R.string.backup_pin_saved, Toast.LENGTH_SHORT).show()
                resetPinFlow()
                refreshStatus()
            }
        }
    }

    private fun onPatternDrawn(cells: List<Int>) {
        when (patternPhase) {
            PatternPhase.DRAW -> {
                if (!BackupCredentials.isValidPattern(cells)) {
                    Toast.makeText(this, R.string.backup_pattern_short, Toast.LENGTH_SHORT).show()
                    patternView.postDelayed({ patternView.clear() }, 400)
                    return
                }
                pendingPattern = cells
                patternPhase = PatternPhase.CONFIRM
                patternPhaseLabel.setText(R.string.backup_pattern_confirm)
                patternView.postDelayed({ patternView.clear() }, 350)
            }
            PatternPhase.CONFIRM -> {
                if (cells != pendingPattern) {
                    Toast.makeText(this, R.string.backup_pattern_mismatch, Toast.LENGTH_SHORT).show()
                    resetPatternFlow()
                    return
                }
                BackupCredentials.savePattern(this, cells)
                Toast.makeText(this, R.string.backup_pattern_saved, Toast.LENGTH_SHORT).show()
                resetPatternFlow()
                refreshStatus()
            }
        }
    }

    private fun resetPinFlow() {
        pinPhase = PinPhase.ENTER
        pendingPin = null
        pinInput.setText("")
        pinPhaseLabel.setText(R.string.backup_pin_enter)
    }

    private fun resetPatternFlow() {
        patternPhase = PatternPhase.DRAW
        pendingPattern = null
        patternPhaseLabel.setText(R.string.backup_pattern_draw)
        patternView.clear()
    }

    private fun refreshStatus() {
        statusPin.setText(
            if (BackupCredentials.hasPin(this)) R.string.backup_pin_set
            else R.string.backup_pin_missing,
        )
        statusPattern.setText(
            if (BackupCredentials.hasPattern(this)) R.string.backup_pattern_set
            else R.string.backup_pattern_missing,
        )
    }
}
