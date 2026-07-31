package com.joysticklock.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.SeekBar
import android.widget.Spinner
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.switchmaterial.SwitchMaterial
import com.joysticklock.app.R
import com.joysticklock.app.input.AppearancePreferences
import com.joysticklock.app.input.SequencePreferences
import com.joysticklock.app.lock.LockBackgroundBinder
import com.joysticklock.app.lock.LockStyleApplier

class AppearanceActivity : AppCompatActivity() {

    private lateinit var previewContainer: FrameLayout
    private lateinit var previewRoot: View
    private var previewSlot = AppearancePreferences.ScreenSlot.TOP
    private var pickingTop = true

    private val solidColors = listOf(
        0xFF0B0D10.toInt() to "Near black",
        0xFF1A2744.toInt() to "Navy",
        0xFF2C1810.toInt() to "Warm dark",
        0xFF102418.toInt() to "Forest",
        0xFF3A1C4A.toInt() to "Purple",
        0xFF111827.toInt() to "Slate",
    )

    private val pickMedia = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
        if (pickingTop) {
            AppearancePreferences.setTopImageUri(this, uri)
        } else {
            AppearancePreferences.setBottomImageUri(this, uri)
        }
        refreshPreview()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_appearance)

        previewContainer = findViewById(R.id.previewContainer)
        previewRoot = LayoutInflater.from(this).inflate(R.layout.overlay_lock, previewContainer, false)
        previewContainer.addView(previewRoot)
        previewRoot.findViewById<View>(R.id.backupModes).visibility = View.GONE
        previewRoot.findViewById<View>(R.id.panelPin).visibility = View.GONE
        previewRoot.findViewById<View>(R.id.panelPattern).visibility = View.GONE

        setupPreviewToggle()
        setupBackgroundControls()
        setupElementToggles()
        setupFontAndSize()
        refreshModeVisibility()
        refreshPreview()
    }

    private fun setupPreviewToggle() {
        val group = findViewById<MaterialButtonToggleGroup>(R.id.previewScreenToggle)
        group.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            previewSlot = if (checkedId == R.id.btnPreviewBottom) {
                AppearancePreferences.ScreenSlot.BOTTOM
            } else {
                AppearancePreferences.ScreenSlot.TOP
            }
            refreshPreview()
        }
    }

    private fun setupBackgroundControls() {
        val spinnerBg = findViewById<Spinner>(R.id.spinnerBgMode)
        val modes = AppearancePreferences.BackgroundMode.entries
        spinnerBg.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            listOf(
                getString(R.string.appear_bg_wallpaper),
                getString(R.string.appear_bg_solid),
                getString(R.string.appear_bg_custom),
            ),
        )
        spinnerBg.setSelection(modes.indexOf(AppearancePreferences.getBackgroundMode(this)).coerceAtLeast(0))
        spinnerBg.onItemSelectedListener = simpleListener {
            AppearancePreferences.setBackgroundMode(this, modes[it])
            refreshModeVisibility()
            refreshPreview()
        }

        val spinnerColor = findViewById<Spinner>(R.id.spinnerSolidColor)
        spinnerColor.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            solidColors.map { it.second },
        )
        val currentColor = AppearancePreferences.getSolidColor(this)
        spinnerColor.setSelection(solidColors.indexOfFirst { it.first == currentColor }.coerceAtLeast(0))
        spinnerColor.onItemSelectedListener = simpleListener {
            AppearancePreferences.setSolidColor(this, solidColors[it].first)
            refreshPreview()
        }

        findViewById<MaterialButton>(R.id.btnPickTopImage).setOnClickListener {
            pickingTop = true
            pickMedia.launch(arrayOf("image/*", "video/*"))
        }
        findViewById<MaterialButton>(R.id.btnPickBottomImage).setOnClickListener {
            pickingTop = false
            pickMedia.launch(arrayOf("image/*", "video/*"))
        }

        val switchSame = findViewById<SwitchMaterial>(R.id.switchBottomSame)
        switchSame.isChecked = AppearancePreferences.isBottomSameAsTop(this)
        switchSame.setOnCheckedChangeListener { _, checked ->
            AppearancePreferences.setBottomSameAsTop(this, checked)
            findViewById<MaterialButton>(R.id.btnPickBottomImage).isEnabled = !checked
            refreshPreview()
        }
        findViewById<MaterialButton>(R.id.btnPickBottomImage).isEnabled = !switchSame.isChecked

        val seekScrim = findViewById<SeekBar>(R.id.seekScrim)
        seekScrim.progress = AppearancePreferences.getScrimPercent(this)
        seekScrim.setOnSeekBarChangeListener(simpleSeek {
            AppearancePreferences.setScrimPercent(this, it)
            refreshPreview()
        })
    }

    private fun setupElementToggles() {
        bindSwitch(R.id.switchShowClock, AppearancePreferences.showClock(this)) {
            AppearancePreferences.setShowClock(this, it)
        }
        findViewById<SwitchMaterial>(R.id.switchShowIcon).visibility = View.GONE
        bindSwitch(R.id.switchShowTitle, AppearancePreferences.showTitle(this)) {
            AppearancePreferences.setShowTitle(this, it)
        }
        bindSwitch(R.id.switchShowHint, AppearancePreferences.showHint(this)) {
            AppearancePreferences.setShowHint(this, it)
        }
        bindSwitch(R.id.switchShowDots, AppearancePreferences.showDots(this)) {
            AppearancePreferences.setShowDots(this, it)
        }

        val positions = AppearancePreferences.IconPosition.entries
        val spinnerPos = findViewById<Spinner>(R.id.spinnerIconPosition)
        spinnerPos.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            listOf(
                getString(R.string.appear_icon_pos_center),
                getString(R.string.appear_icon_pos_top),
                getString(R.string.appear_icon_pos_bottom),
                getString(R.string.appear_icon_pos_start),
                getString(R.string.appear_icon_pos_end),
                getString(R.string.appear_icon_pos_top_start),
                getString(R.string.appear_icon_pos_top_end),
                getString(R.string.appear_icon_pos_bottom_start),
                getString(R.string.appear_icon_pos_bottom_end),
            ),
        )
        spinnerPos.setSelection(
            positions.indexOf(AppearancePreferences.getIconPosition(this)).coerceAtLeast(0),
        )
        spinnerPos.onItemSelectedListener = simpleListener {
            AppearancePreferences.setIconPosition(this, positions[it])
            refreshPreview()
        }

        val seekAlpha = findViewById<SeekBar>(R.id.seekIconAlpha)
        // Map 30..100 -> 0..70
        seekAlpha.progress = AppearancePreferences.getIconAlphaPercent(this) - 30
        seekAlpha.setOnSeekBarChangeListener(simpleSeek {
            AppearancePreferences.setIconAlphaPercent(this, it + 30)
            refreshPreview()
        })
    }

    private fun setupFontAndSize() {
        val fonts = AppearancePreferences.FontStyle.entries
        val spinnerFont = findViewById<Spinner>(R.id.spinnerFont)
        spinnerFont.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            listOf(
                getString(R.string.appear_font_default),
                getString(R.string.appear_font_light),
                getString(R.string.appear_font_serif),
                getString(R.string.appear_font_mono),
            ),
        )
        spinnerFont.setSelection(fonts.indexOf(AppearancePreferences.getFontStyle(this)).coerceAtLeast(0))
        spinnerFont.onItemSelectedListener = simpleListener {
            AppearancePreferences.setFontStyle(this, fonts[it])
            refreshPreview()
        }

        val seekClock = findViewById<SeekBar>(R.id.seekClockSize)
        // Map 28..72 -> 0..44
        seekClock.progress = AppearancePreferences.getClockSizeSp(this) - 28
        seekClock.setOnSeekBarChangeListener(simpleSeek {
            AppearancePreferences.setClockSizeSp(this, it + 28)
            refreshPreview()
        })
    }

    private fun refreshModeVisibility() {
        val mode = AppearancePreferences.getBackgroundMode(this)
        findViewById<View>(R.id.solidColorRow).visibility =
            if (mode == AppearancePreferences.BackgroundMode.SOLID) View.VISIBLE else View.GONE
        findViewById<View>(R.id.customImageRow).visibility =
            if (mode == AppearancePreferences.BackgroundMode.CUSTOM) View.VISIBLE else View.GONE
    }

    private fun refreshPreview() {
        val length = SequencePreferences.getSequence(this)?.size ?: 4
        LockStyleApplier.apply(
            root = previewRoot,
            context = this,
            slot = previewSlot,
            appLock = false,
            sequenceLength = length,
            filledDots = (length / 2).coerceAtLeast(1),
        )
    }

    override fun onDestroy() {
        LockBackgroundBinder.release(previewRoot)
        super.onDestroy()
    }

    private fun bindSwitch(id: Int, initial: Boolean, onChange: (Boolean) -> Unit) {
        val sw = findViewById<SwitchMaterial>(id)
        sw.isChecked = initial
        sw.setOnCheckedChangeListener { _, checked ->
            onChange(checked)
            refreshPreview()
        }
    }

    private fun simpleListener(onSelected: (Int) -> Unit): AdapterView.OnItemSelectedListener {
        return object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                onSelected(position)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    private fun simpleSeek(onChange: (Int) -> Unit): SeekBar.OnSeekBarChangeListener {
        return object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) onChange(progress)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        }
    }
}
