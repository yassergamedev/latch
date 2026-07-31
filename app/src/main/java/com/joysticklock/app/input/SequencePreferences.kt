package com.joysticklock.app.input

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import java.security.MessageDigest

object SequencePreferences {

    private const val PREFS = "joystick_lock"
    private const val KEY_SEQUENCE = "sequence_codes"
    private const val KEY_SEQUENCE_HASH = "sequence_hash"
    private const val KEY_AUTO_LOCK = "auto_lock_screen_off"
    private const val KEY_FAIL_COUNT = "fail_count"
    private const val KEY_LOCKOUT_UNTIL = "lockout_until_ms"

    const val MIN_LENGTH = 4
    const val MAX_LENGTH = 12
    const val MAX_FAILS_BEFORE_LOCKOUT = 5
    const val LOCKOUT_MS = 30_000L

    fun hasSequence(context: Context): Boolean {
        return !getSequence(context).isNullOrEmpty()
    }

    fun getSequence(context: Context): List<Int>? {
        val raw = prefs(context).getString(KEY_SEQUENCE, null) ?: return null
        return parseSequence(raw)
            .filter { ThorButtons.isSequenceButton(it) }
            .takeIf { it.size >= MIN_LENGTH }
    }

    fun saveSequence(context: Context, sequence: List<Int>) {
        require(sequence.size in MIN_LENGTH..MAX_LENGTH)
        require(sequence.all { ThorButtons.isSequenceButton(it) })
        val outer = JSONArray()
        sequence.forEach { outer.put(it) }
        val encoded = Base64.encodeToString(outer.toString().toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        prefs(context).edit()
            .putString(KEY_SEQUENCE, encoded)
            .putString(KEY_SEQUENCE_HASH, sha256(sequence.joinToString(",")))
            .putInt(KEY_FAIL_COUNT, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .apply()
    }

    fun matches(context: Context, attempt: List<Int>): Boolean {
        val expected = getSequence(context) ?: return false
        if (attempt.size != expected.size) return false
        return attempt == expected
    }

    fun isAutoLockEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_AUTO_LOCK, false)
    }

    fun setAutoLockEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_LOCK, enabled).apply()
    }

    fun isLockedOut(context: Context): Boolean {
        val until = prefs(context).getLong(KEY_LOCKOUT_UNTIL, 0L)
        return System.currentTimeMillis() < until
    }

    fun lockoutRemainingSeconds(context: Context): Int {
        val until = prefs(context).getLong(KEY_LOCKOUT_UNTIL, 0L)
        val remaining = until - System.currentTimeMillis()
        return if (remaining > 0) ((remaining + 999) / 1000).toInt() else 0
    }

    fun recordFailedAttempt(context: Context) {
        val fails = prefs(context).getInt(KEY_FAIL_COUNT, 0) + 1
        val editor = prefs(context).edit().putInt(KEY_FAIL_COUNT, fails)
        if (fails >= MAX_FAILS_BEFORE_LOCKOUT) {
            editor.putInt(KEY_FAIL_COUNT, 0)
            editor.putLong(KEY_LOCKOUT_UNTIL, System.currentTimeMillis() + LOCKOUT_MS)
        }
        editor.apply()
    }

    fun clearFailState(context: Context) {
        prefs(context).edit()
            .putInt(KEY_FAIL_COUNT, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .apply()
    }

    private fun parseSequence(encoded: String): List<Int> {
        return try {
            val json = String(Base64.decode(encoded, Base64.NO_WRAP), Charsets.UTF_8)
            val array = JSONArray(json)
            buildList {
                for (i in 0 until array.length()) {
                    add(array.getInt(i))
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
