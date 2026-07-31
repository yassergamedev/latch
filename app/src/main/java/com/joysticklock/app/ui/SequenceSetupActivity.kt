package com.joysticklock.app.ui

import android.os.Bundle
import android.view.KeyEvent
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.joysticklock.app.R
import com.joysticklock.app.input.SequencePreferences
import com.joysticklock.app.input.ThorButtons

class SequenceSetupActivity : AppCompatActivity() {

    private enum class Phase { RECORD, CONFIRM }

    private lateinit var phaseLabel: TextView
    private lateinit var sequenceDisplay: TextView
    private lateinit var btnDone: MaterialButton

    private var phase = Phase.RECORD
    private val recorded = mutableListOf<Int>()
    private val confirmed = mutableListOf<Int>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_sequence_setup)

        phaseLabel = findViewById(R.id.sequencePhase)
        sequenceDisplay = findViewById(R.id.sequenceDisplay)
        btnDone = findViewById(R.id.btnDone)

        findViewById<MaterialButton>(R.id.btnClear).setOnClickListener { clearCurrent() }
        btnDone.setOnClickListener { onDone() }

        refreshUi()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            if (ThorButtons.isSequenceButton(event.keyCode)) {
                appendKey(event.keyCode)
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun appendKey(keyCode: Int) {
        if (!ThorButtons.isSequenceButton(keyCode)) return
        val list = currentList()
        if (list.size >= SequencePreferences.MAX_LENGTH) return
        list.add(keyCode)
        refreshUi()
    }

    private fun currentList(): MutableList<Int> {
        return if (phase == Phase.RECORD) recorded else confirmed
    }

    private fun clearCurrent() {
        currentList().clear()
        refreshUi()
    }

    private fun onDone() {
        when (phase) {
            Phase.RECORD -> {
                if (recorded.size < SequencePreferences.MIN_LENGTH) {
                    Toast.makeText(this, R.string.sequence_too_short, Toast.LENGTH_SHORT).show()
                    return
                }
                phase = Phase.CONFIRM
                confirmed.clear()
                btnDone.setText(R.string.btn_sequence_save)
                refreshUi()
            }
            Phase.CONFIRM -> {
                if (confirmed.size < SequencePreferences.MIN_LENGTH) {
                    Toast.makeText(this, R.string.sequence_too_short, Toast.LENGTH_SHORT).show()
                    return
                }
                if (confirmed != recorded) {
                    Toast.makeText(this, R.string.sequence_mismatch, Toast.LENGTH_SHORT).show()
                    confirmed.clear()
                    refreshUi()
                    return
                }
                SequencePreferences.saveSequence(this, recorded.toList())
                Toast.makeText(this, R.string.sequence_saved, Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    private fun refreshUi() {
        phaseLabel.setText(
            if (phase == Phase.RECORD) R.string.sequence_recording else R.string.sequence_confirm,
        )
        val list = currentList()
        sequenceDisplay.text = if (list.isEmpty()) {
            getString(R.string.sequence_empty)
        } else {
            getString(R.string.sequence_current, ThorButtons.formatSequence(list))
        }
    }
}
