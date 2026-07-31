package com.joysticklock.app.ui

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.ListView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.joysticklock.app.R
import com.joysticklock.app.input.AppLockPreferences

class AppLockActivity : AppCompatActivity() {

    private data class AppRow(
        val packageName: String,
        val label: String,
        val info: ApplicationInfo,
    )

    private lateinit var listView: ListView
    private lateinit var searchView: SearchView
    private lateinit var durationRow: View
    private val selected = mutableSetOf<String>()
    private var allApps: List<AppRow> = emptyList()
    private var filtered: List<AppRow> = emptyList()

    private val durationOptions = listOf(5, 15, 30, 60, 120)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_app_lock)

        listView = findViewById(R.id.appList)
        searchView = findViewById(R.id.searchApps)
        durationRow = findViewById(R.id.durationRow)
        selected.addAll(AppLockPreferences.getLockedPackages(this))

        setupUnlockModeControls()

        findViewById<MaterialButton>(R.id.btnSaveApps).setOnClickListener {
            AppLockPreferences.setLockedPackages(this, selected.toSet())
            Toast.makeText(this, R.string.app_lock_saved, Toast.LENGTH_SHORT).show()
            finish()
        }

        searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean = false
            override fun onQueryTextChange(newText: String?): Boolean {
                applyFilter(newText.orEmpty())
                return true
            }
        })

        loadApps()
    }

    private fun setupUnlockModeControls() {
        val modes = AppLockPreferences.UnlockMode.entries
        val spinnerMode = findViewById<Spinner>(R.id.spinnerUnlockMode)
        spinnerMode.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            listOf(
                getString(R.string.app_unlock_relock),
                getString(R.string.app_unlock_keep),
                getString(R.string.app_unlock_timed),
            ),
        )
        spinnerMode.setSelection(modes.indexOf(AppLockPreferences.getUnlockMode(this)).coerceAtLeast(0))
        spinnerMode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                AppLockPreferences.setUnlockMode(this@AppLockActivity, modes[position])
                durationRow.visibility =
                    if (modes[position] == AppLockPreferences.UnlockMode.TIMED) View.VISIBLE else View.GONE
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        durationRow.visibility =
            if (AppLockPreferences.getUnlockMode(this) == AppLockPreferences.UnlockMode.TIMED) {
                View.VISIBLE
            } else {
                View.GONE
            }

        val spinnerDuration = findViewById<Spinner>(R.id.spinnerDuration)
        spinnerDuration.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            durationOptions.map { getString(R.string.app_unlock_minutes, it) },
        )
        val current = AppLockPreferences.getUnlockDurationMinutes(this)
        spinnerDuration.setSelection(
            durationOptions.indexOf(current).takeIf { it >= 0 }
                ?: durationOptions.indexOf(15).coerceAtLeast(0),
        )
        spinnerDuration.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                AppLockPreferences.setUnlockDurationMinutes(
                    this@AppLockActivity,
                    durationOptions[position],
                )
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    private fun loadApps() {
        val pm = packageManager
        val launchIntent = android.content.Intent(android.content.Intent.ACTION_MAIN).apply {
            addCategory(android.content.Intent.CATEGORY_LAUNCHER)
        }
        val resolved = pm.queryIntentActivities(launchIntent, PackageManager.MATCH_ALL)
        allApps = resolved
            .mapNotNull { info ->
                val pkg = info.activityInfo.packageName
                if (pkg == packageName) return@mapNotNull null
                val appInfo = try {
                    pm.getApplicationInfo(pkg, 0)
                } catch (_: Throwable) {
                    return@mapNotNull null
                }
                AppRow(
                    packageName = pkg,
                    label = info.loadLabel(pm).toString(),
                    info = appInfo,
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }

        applyFilter("")
    }

    private fun applyFilter(query: String) {
        filtered = if (query.isBlank()) {
            allApps
        } else {
            val q = query.lowercase()
            allApps.filter { it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
        }
        listView.adapter = AppAdapter()
    }

    private inner class AppAdapter : BaseAdapter() {
        override fun getCount(): Int = filtered.size
        override fun getItem(position: Int): AppRow = filtered[position]
        override fun getItemId(position: Int): Long = filtered[position].packageName.hashCode().toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val view = convertView ?: LayoutInflater.from(this@AppLockActivity)
                .inflate(R.layout.item_locked_app, parent, false)
            val row = getItem(position)
            val icon = view.findViewById<ImageView>(R.id.appIcon)
            val label = view.findViewById<TextView>(R.id.appLabel)
            val check = view.findViewById<MaterialCheckBox>(R.id.appLocked)

            label.text = row.label
            icon.setImageDrawable(packageManager.getApplicationIcon(row.info))

            check.setOnCheckedChangeListener(null)
            check.isChecked = row.packageName in selected
            check.setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) selected.add(row.packageName) else selected.remove(row.packageName)
            }
            view.setOnClickListener { check.isChecked = !check.isChecked }
            return view
        }
    }
}
