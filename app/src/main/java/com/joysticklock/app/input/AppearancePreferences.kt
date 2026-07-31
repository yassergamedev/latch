package com.joysticklock.app.input

import android.content.Context
import android.net.Uri

object AppearancePreferences {

    enum class BackgroundMode {
        WALLPAPER,
        SOLID,
        CUSTOM,
    }

    enum class FontStyle {
        DEFAULT,
        LIGHT,
        SERIF,
        MONO,
    }

    enum class ScreenSlot {
        TOP,
        BOTTOM,
    }

    enum class IconPosition {
        CENTER,
        TOP,
        BOTTOM,
        START,
        END,
        TOP_START,
        TOP_END,
        BOTTOM_START,
        BOTTOM_END,
    }

    private const val PREFS = "joystick_lock"
    private const val KEY_BG_MODE = "appear_bg_mode"
    private const val KEY_SOLID_COLOR = "appear_solid_color"
    private const val KEY_TOP_URI = "appear_top_uri"
    private const val KEY_BOTTOM_URI = "appear_bottom_uri"
    private const val KEY_BOTTOM_SAME = "appear_bottom_same_as_top"
    private const val KEY_SHOW_CLOCK = "appear_show_clock"
    private const val KEY_SHOW_ICON = "appear_show_icon"
    private const val KEY_SHOW_TITLE = "appear_show_title"
    private const val KEY_SHOW_HINT = "appear_show_hint"
    private const val KEY_SHOW_DOTS = "appear_show_dots"
    private const val KEY_FONT = "appear_font"
    private const val KEY_SCRIM = "appear_scrim"
    private const val KEY_CLOCK_SIZE = "appear_clock_size"
    private const val KEY_ICON_POSITION = "appear_icon_position"
    private const val KEY_ICON_ALPHA = "appear_icon_alpha"

    fun getBackgroundMode(context: Context): BackgroundMode {
        val raw = prefs(context).getString(KEY_BG_MODE, BackgroundMode.WALLPAPER.name)
        return runCatching { BackgroundMode.valueOf(raw!!) }.getOrDefault(BackgroundMode.WALLPAPER)
    }

    fun setBackgroundMode(context: Context, mode: BackgroundMode) {
        prefs(context).edit().putString(KEY_BG_MODE, mode.name).apply()
    }

    fun getSolidColor(context: Context): Int {
        return prefs(context).getInt(KEY_SOLID_COLOR, 0xFF0B0D10.toInt())
    }

    fun setSolidColor(context: Context, color: Int) {
        prefs(context).edit().putInt(KEY_SOLID_COLOR, color).apply()
    }

    fun getTopImageUri(context: Context): Uri? {
        return prefs(context).getString(KEY_TOP_URI, null)?.let(Uri::parse)
    }

    fun setTopImageUri(context: Context, uri: Uri?) {
        prefs(context).edit().putString(KEY_TOP_URI, uri?.toString()).apply()
    }

    fun getBottomImageUri(context: Context): Uri? {
        return prefs(context).getString(KEY_BOTTOM_URI, null)?.let(Uri::parse)
    }

    fun setBottomImageUri(context: Context, uri: Uri?) {
        prefs(context).edit().putString(KEY_BOTTOM_URI, uri?.toString()).apply()
    }

    fun isBottomSameAsTop(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_BOTTOM_SAME, true)
    }

    fun setBottomSameAsTop(context: Context, same: Boolean) {
        prefs(context).edit().putBoolean(KEY_BOTTOM_SAME, same).apply()
    }

    fun imageUriFor(context: Context, slot: ScreenSlot): Uri? {
        return when (slot) {
            ScreenSlot.TOP -> getTopImageUri(context)
            ScreenSlot.BOTTOM -> {
                if (isBottomSameAsTop(context)) getTopImageUri(context) else getBottomImageUri(context)
            }
        }
    }

    fun showClock(context: Context) = prefs(context).getBoolean(KEY_SHOW_CLOCK, true)
    fun setShowClock(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_SHOW_CLOCK, value).apply()

    fun showIcon(context: Context) = prefs(context).getBoolean(KEY_SHOW_ICON, true)
    fun setShowIcon(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_SHOW_ICON, value).apply()

    fun showTitle(context: Context) = prefs(context).getBoolean(KEY_SHOW_TITLE, true)
    fun setShowTitle(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_SHOW_TITLE, value).apply()

    fun showHint(context: Context) = prefs(context).getBoolean(KEY_SHOW_HINT, true)
    fun setShowHint(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_SHOW_HINT, value).apply()

    fun showDots(context: Context) = prefs(context).getBoolean(KEY_SHOW_DOTS, true)
    fun setShowDots(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_SHOW_DOTS, value).apply()

    fun getFontStyle(context: Context): FontStyle {
        val raw = prefs(context).getString(KEY_FONT, FontStyle.DEFAULT.name)
        return runCatching { FontStyle.valueOf(raw!!) }.getOrDefault(FontStyle.DEFAULT)
    }

    fun setFontStyle(context: Context, style: FontStyle) {
        prefs(context).edit().putString(KEY_FONT, style.name).apply()
    }

    fun getScrimPercent(context: Context): Int =
        prefs(context).getInt(KEY_SCRIM, 60).coerceIn(0, 90)

    fun setScrimPercent(context: Context, percent: Int) {
        prefs(context).edit().putInt(KEY_SCRIM, percent.coerceIn(0, 90)).apply()
    }

    fun getClockSizeSp(context: Context): Int =
        prefs(context).getInt(KEY_CLOCK_SIZE, 48).coerceIn(28, 72)

    fun setClockSizeSp(context: Context, size: Int) {
        prefs(context).edit().putInt(KEY_CLOCK_SIZE, size.coerceIn(28, 72)).apply()
    }

    fun getIconPosition(context: Context): IconPosition {
        val raw = prefs(context).getString(KEY_ICON_POSITION, IconPosition.CENTER.name)
        return runCatching { IconPosition.valueOf(raw!!) }.getOrDefault(IconPosition.CENTER)
    }

    fun setIconPosition(context: Context, position: IconPosition) {
        prefs(context).edit().putString(KEY_ICON_POSITION, position.name).apply()
    }

    /** 0..100, default ~72 (slightly transparent). */
    fun getIconAlphaPercent(context: Context): Int =
        prefs(context).getInt(KEY_ICON_ALPHA, 72).coerceIn(30, 100)

    fun setIconAlphaPercent(context: Context, percent: Int) {
        prefs(context).edit().putInt(KEY_ICON_ALPHA, percent.coerceIn(30, 100)).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
