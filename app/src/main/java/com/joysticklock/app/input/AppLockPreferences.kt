package com.joysticklock.app.input

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object AppLockPreferences {

    enum class UnlockMode {
        /** Unlock until you leave the app; next open requires sequence again. */
        RELOCK_ON_LEAVE,
        /** Once unlocked, stay unlocked until a full device lock. */
        KEEP_UNLOCKED,
        /** Stay unlocked for a timed duration, then require sequence again. */
        TIMED,
    }

    private const val PREFS = "joystick_lock"
    private const val KEY_LOCKED_APPS = "locked_apps"
    private const val KEY_UNLOCK_MODE = "app_unlock_mode"
    private const val KEY_UNLOCK_DURATION_MIN = "app_unlock_duration_min"
    private const val KEY_TIMED_UNLOCKS = "app_timed_unlocks"

    fun getLockedPackages(context: Context): Set<String> {
        val raw = prefs(context).getString(KEY_LOCKED_APPS, null) ?: return emptySet()
        return parsePackages(raw)
    }

    fun setLockedPackages(context: Context, packages: Set<String>) {
        val array = JSONArray()
        packages.sorted().forEach { array.put(it) }
        prefs(context).edit().putString(KEY_LOCKED_APPS, array.toString()).apply()
    }

    fun isAppLocked(context: Context, packageName: String): Boolean {
        return packageName in getLockedPackages(context)
    }

    fun lockedAppCount(context: Context): Int = getLockedPackages(context).size

    fun getUnlockMode(context: Context): UnlockMode {
        val raw = prefs(context).getString(KEY_UNLOCK_MODE, UnlockMode.RELOCK_ON_LEAVE.name)
        return runCatching { UnlockMode.valueOf(raw!!) }.getOrDefault(UnlockMode.RELOCK_ON_LEAVE)
    }

    fun setUnlockMode(context: Context, mode: UnlockMode) {
        prefs(context).edit().putString(KEY_UNLOCK_MODE, mode.name).apply()
    }

    fun getUnlockDurationMinutes(context: Context): Int {
        return prefs(context).getInt(KEY_UNLOCK_DURATION_MIN, 15).coerceIn(1, 24 * 60)
    }

    fun setUnlockDurationMinutes(context: Context, minutes: Int) {
        prefs(context).edit().putInt(KEY_UNLOCK_DURATION_MIN, minutes.coerceIn(1, 24 * 60)).apply()
    }

    fun grantTimedUnlock(context: Context, packageName: String) {
        val until = System.currentTimeMillis() + getUnlockDurationMinutes(context) * 60_000L
        val map = getTimedUnlocks(context).toMutableMap()
        map[packageName] = until
        saveTimedUnlocks(context, map)
    }

    fun isTemporarilyUnlocked(context: Context, packageName: String): Boolean {
        val until = getTimedUnlocks(context)[packageName] ?: return false
        if (System.currentTimeMillis() >= until) {
            clearTimedUnlock(context, packageName)
            return false
        }
        return true
    }

    fun clearTimedUnlock(context: Context, packageName: String) {
        val map = getTimedUnlocks(context).toMutableMap()
        if (map.remove(packageName) != null) {
            saveTimedUnlocks(context, map)
        }
    }

    fun clearAllTimedUnlocks(context: Context) {
        prefs(context).edit().remove(KEY_TIMED_UNLOCKS).apply()
    }

    private fun getTimedUnlocks(context: Context): Map<String, Long> {
        val raw = prefs(context).getString(KEY_TIMED_UNLOCKS, null) ?: return emptyMap()
        return try {
            val obj = JSONObject(raw)
            buildMap {
                obj.keys().forEach { key ->
                    put(key, obj.getLong(key))
                }
            }
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    private fun saveTimedUnlocks(context: Context, map: Map<String, Long>) {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        prefs(context).edit().putString(KEY_TIMED_UNLOCKS, obj.toString()).apply()
    }

    private fun parsePackages(raw: String): Set<String> {
        return try {
            val array = JSONArray(raw)
            buildSet {
                for (i in 0 until array.length()) {
                    val pkg = array.optString(i)
                    if (pkg.isNotBlank()) add(pkg)
                }
            }
        } catch (_: Throwable) {
            emptySet()
        }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
