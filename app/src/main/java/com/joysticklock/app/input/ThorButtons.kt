package com.joysticklock.app.input

import android.view.KeyEvent

object ThorButtons {

    data class ButtonDef(
        val keyCode: Int,
        val label: String,
    )

    /** Face / shoulder / system face buttons only — no D-pad or stick clicks. */
    val SEQUENCE_BUTTONS: List<ButtonDef> = listOf(
        ButtonDef(KeyEvent.KEYCODE_BUTTON_A, "A"),
        ButtonDef(KeyEvent.KEYCODE_BUTTON_B, "B"),
        ButtonDef(KeyEvent.KEYCODE_BUTTON_X, "X"),
        ButtonDef(KeyEvent.KEYCODE_BUTTON_Y, "Y"),
        ButtonDef(KeyEvent.KEYCODE_BUTTON_L1, "L1"),
        ButtonDef(KeyEvent.KEYCODE_BUTTON_R1, "R1"),
        ButtonDef(KeyEvent.KEYCODE_BUTTON_L2, "L2"),
        ButtonDef(KeyEvent.KEYCODE_BUTTON_R2, "R2"),
        ButtonDef(KeyEvent.KEYCODE_BUTTON_START, "Start"),
        ButtonDef(KeyEvent.KEYCODE_BUTTON_SELECT, "Select"),
        ButtonDef(KeyEvent.KEYCODE_BUTTON_MODE, "Mode"),
    )

    private val allowedCodes = SEQUENCE_BUTTONS.map { it.keyCode }.toSet()
    private val labelByCode = SEQUENCE_BUTTONS.associate { it.keyCode to it.label }

    fun isSequenceButton(keyCode: Int): Boolean = keyCode in allowedCodes

    fun labelFor(keyCode: Int): String = labelByCode[keyCode] ?: "Key $keyCode"

    fun formatSequence(keyCodes: List<Int>): String {
        return keyCodes.joinToString(" → ") { labelFor(it) }
    }
}
