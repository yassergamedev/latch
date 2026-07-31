package com.joysticklock.app.input

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom

object BackupCredentials {

    private const val PREFS = "joystick_lock"
    private const val KEY_PIN_HASH = "backup_pin_hash"
    private const val KEY_PATTERN_HASH = "backup_pattern_hash"
    private const val KEY_SALT = "backup_salt"
    private const val MIN_PIN = 4
    private const val MAX_PIN = 8
    private const val MIN_PATTERN = 4

    fun hasPin(context: Context): Boolean =
        !prefs(context).getString(KEY_PIN_HASH, null).isNullOrBlank()

    fun hasPattern(context: Context): Boolean =
        !prefs(context).getString(KEY_PATTERN_HASH, null).isNullOrBlank()

    fun hasAny(context: Context): Boolean = hasPin(context) || hasPattern(context)

    fun clearPin(context: Context) {
        prefs(context).edit().remove(KEY_PIN_HASH).apply()
    }

    fun clearPattern(context: Context) {
        prefs(context).edit().remove(KEY_PATTERN_HASH).apply()
    }

    fun savePin(context: Context, pin: String): Boolean {
        if (!isValidPin(pin)) return false
        prefs(context).edit().putString(KEY_PIN_HASH, hash(context, pin)).apply()
        return true
    }

    fun verifyPin(context: Context, pin: String): Boolean {
        val stored = prefs(context).getString(KEY_PIN_HASH, null) ?: return false
        return stored == hash(context, pin)
    }

    fun savePattern(context: Context, cells: List<Int>): Boolean {
        if (!isValidPattern(cells)) return false
        prefs(context).edit().putString(KEY_PATTERN_HASH, hash(context, encodePattern(cells))).apply()
        return true
    }

    fun verifyPattern(context: Context, cells: List<Int>): Boolean {
        val stored = prefs(context).getString(KEY_PATTERN_HASH, null) ?: return false
        return stored == hash(context, encodePattern(cells))
    }

    fun isValidPin(pin: String): Boolean =
        pin.length in MIN_PIN..MAX_PIN && pin.all { it.isDigit() }

    fun isValidPattern(cells: List<Int>): Boolean {
        if (cells.size < MIN_PATTERN) return false
        if (cells.any { it !in 0..8 }) return false
        if (cells.distinct().size != cells.size) return false
        return true
    }

    fun encodePattern(cells: List<Int>): String = cells.joinToString("-")

    private fun hash(context: Context, value: String): String {
        val salt = getOrCreateSalt(context)
        val digest = MessageDigest.getInstance("SHA-256")
            .digest((salt + ":" + value).toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun getOrCreateSalt(context: Context): String {
        val existing = prefs(context).getString(KEY_SALT, null)
        if (!existing.isNullOrBlank()) return existing
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        val salt = Base64.encodeToString(bytes, Base64.NO_WRAP)
        prefs(context).edit().putString(KEY_SALT, salt).apply()
        return salt
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
