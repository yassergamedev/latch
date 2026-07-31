package com.joysticklock.app.lock

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.joysticklock.app.R
import com.joysticklock.app.input.AppearancePreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object LockStyleApplier {

    fun apply(
        root: View,
        context: Context,
        slot: AppearancePreferences.ScreenSlot,
        appLock: Boolean,
        sequenceLength: Int = 4,
        filledDots: Int = 0,
    ) {
        LockBackgroundBinder.bind(root, context, slot)

        val scrim = root.findViewById<View>(R.id.lockScrim)
        val hero = root.findViewById<View>(R.id.lockHero)
        val ui = root.findViewById<View>(R.id.lockUi)
        val icon = root.findViewById<ImageView>(R.id.lockIcon)
        val wallpaper = root.findViewById<ImageView>(R.id.lockWallpaper)

        val scrimAlpha = (AppearancePreferences.getScrimPercent(context) * 255 / 100).coerceIn(0, 230)
        scrim.setBackgroundColor(Color.argb(scrimAlpha, 0, 0, 0))
        scrim.alpha = 1f
        wallpaper.colorFilter = null

        icon.setImageResource(R.drawable.ic_lock)
        icon.rotation = 0f
        icon.scaleX = 1f
        icon.scaleY = 1f
        icon.alpha = AppearancePreferences.getIconAlphaPercent(context) / 100f
        applyIconPosition(icon, AppearancePreferences.getIconPosition(context))

        when (slot) {
            AppearancePreferences.ScreenSlot.TOP -> {
                hero.visibility = View.VISIBLE
                ui.visibility = View.GONE
                icon.visibility = View.VISIBLE
            }
            AppearancePreferences.ScreenSlot.BOTTOM -> {
                hero.visibility = View.GONE
                ui.visibility = View.VISIBLE
                applyBottomUi(root, context, appLock, sequenceLength, filledDots)
            }
        }
    }

    fun applyIconPosition(icon: ImageView, position: AppearancePreferences.IconPosition) {
        val lp = icon.layoutParams as? FrameLayout.LayoutParams ?: return
        lp.gravity = when (position) {
            AppearancePreferences.IconPosition.CENTER -> Gravity.CENTER
            AppearancePreferences.IconPosition.TOP -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
            AppearancePreferences.IconPosition.BOTTOM -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            AppearancePreferences.IconPosition.START -> Gravity.START or Gravity.CENTER_VERTICAL
            AppearancePreferences.IconPosition.END -> Gravity.END or Gravity.CENTER_VERTICAL
            AppearancePreferences.IconPosition.TOP_START -> Gravity.TOP or Gravity.START
            AppearancePreferences.IconPosition.TOP_END -> Gravity.TOP or Gravity.END
            AppearancePreferences.IconPosition.BOTTOM_START -> Gravity.BOTTOM or Gravity.START
            AppearancePreferences.IconPosition.BOTTOM_END -> Gravity.BOTTOM or Gravity.END
        }
        icon.layoutParams = lp
    }

    /** amount 0 = normal, 1 = brighter (lift midtones without washing to white). */
    fun applyWallpaperBrightness(imageView: ImageView, amount: Float) {
        val a = amount.coerceIn(0f, 1f)
        if (a <= 0.001f) {
            imageView.colorFilter = null
            return
        }
        val scale = 1f + a * 0.45f
        val translate = a * 28f
        val matrix = ColorMatrix(
            floatArrayOf(
                scale, 0f, 0f, 0f, translate,
                0f, scale, 0f, 0f, translate,
                0f, 0f, scale, 0f, translate,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        imageView.colorFilter = ColorMatrixColorFilter(matrix)
    }

    private fun applyBottomUi(
        root: View,
        context: Context,
        appLock: Boolean,
        sequenceLength: Int,
        filledDots: Int,
    ) {
        val clock = root.findViewById<TextView>(R.id.lockClock)
        val title = root.findViewById<TextView>(R.id.lockTitle)
        val hint = root.findViewById<TextView>(R.id.lockHint)
        val dots = root.findViewById<LinearLayout>(R.id.progressDots)
        val status = root.findViewById<TextView>(R.id.lockStatus)

        val typeface = typefaceFor(AppearancePreferences.getFontStyle(context))
        clock.typeface = Typeface.create(typeface, Typeface.BOLD)
        title.typeface = Typeface.create(typeface, Typeface.BOLD)
        hint.typeface = typeface
        status.typeface = typeface

        clock.setTextSize(
            TypedValue.COMPLEX_UNIT_SP,
            AppearancePreferences.getClockSizeSp(context).toFloat(),
        )
        clock.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        clock.visibility = visible(AppearancePreferences.showClock(context))

        title.setText(if (appLock) R.string.lock_title_app else R.string.lock_title)
        title.visibility = visible(AppearancePreferences.showTitle(context))

        hint.setText(R.string.lock_hint)
        hint.visibility = visible(AppearancePreferences.showHint(context))

        if (AppearancePreferences.showDots(context)) {
            dots.visibility = View.VISIBLE
            buildDots(dots, sequenceLength, filledDots)
        } else {
            dots.visibility = View.GONE
        }
    }

    fun applyStaticWallpaper(imageView: ImageView, context: Context) {
        val wallpaper = loadWallpaper(context)
        if (wallpaper != null) {
            imageView.setImageDrawable(wallpaper)
            imageView.scaleType = ImageView.ScaleType.CENTER_CROP
        } else {
            imageView.setImageDrawable(
                ColorDrawable(ContextCompat.getColor(context, R.color.background)),
            )
        }
    }

    fun buildDots(container: LinearLayout, total: Int, filled: Int) {
        container.removeAllViews()
        val density = container.resources.displayMetrics.density
        val size = (14 * density).toInt()
        val margin = (6 * density).toInt()
        repeat(total.coerceAtLeast(0)) { index ->
            val dot = ImageView(container.context).apply {
                setImageResource(if (index < filled) R.drawable.dot_filled else R.drawable.dot_empty)
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    leftMargin = margin
                    rightMargin = margin
                }
            }
            container.addView(dot)
        }
    }

    private fun visible(show: Boolean): Int = if (show) View.VISIBLE else View.GONE

    private fun typefaceFor(style: AppearancePreferences.FontStyle): Typeface {
        return when (style) {
            AppearancePreferences.FontStyle.DEFAULT -> Typeface.DEFAULT
            AppearancePreferences.FontStyle.LIGHT -> Typeface.create("sans-serif-light", Typeface.NORMAL)
            AppearancePreferences.FontStyle.SERIF -> Typeface.SERIF
            AppearancePreferences.FontStyle.MONO -> Typeface.MONOSPACE
        }
    }

    private fun loadWallpaper(context: Context): Drawable? {
        return try {
            val wm = WallpaperManager.getInstance(context)
            @Suppress("DEPRECATION")
            val drawable = wm.fastDrawable ?: wm.drawable
            when (drawable) {
                is BitmapDrawable -> drawable.constantState?.newDrawable()?.mutate() ?: drawable
                else -> drawable?.constantState?.newDrawable()?.mutate() ?: drawable
            }
        } catch (_: Throwable) {
            null
        }
    }
}
