package com.joysticklock.app.input

/**
 * Tracks progress through an ordered unlock sequence.
 * Correct next key advances; wrong key resets to empty.
 */
class SequenceMatcher(private val expected: List<Int>) {

    private val entered = mutableListOf<Int>()

    val progress: Int get() = entered.size
    val length: Int get() = expected.size
    val isComplete: Boolean get() = entered.size == expected.size && entered == expected

    sealed class Result {
        data object Advanced : Result()
        data object Unlocked : Result()
        data object Reset : Result()
        data object Ignored : Result()
    }

    fun onKeyDown(keyCode: Int): Result {
        if (!ThorButtons.isSequenceButton(keyCode)) {
            return Result.Ignored
        }
        if (entered.size >= expected.size) {
            clear()
        }
        if (expected[entered.size] == keyCode) {
            entered.add(keyCode)
            return if (isComplete) Result.Unlocked else Result.Advanced
        }
        clear()
        // If the wrong key is actually the start of the sequence, count it
        if (expected.isNotEmpty() && expected[0] == keyCode) {
            entered.add(keyCode)
            return if (isComplete) Result.Unlocked else Result.Advanced
        }
        return Result.Reset
    }

    fun clear() {
        entered.clear()
    }
}
