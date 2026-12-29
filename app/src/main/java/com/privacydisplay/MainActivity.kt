package com.privacydisplay
import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.WindowInsets
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
class MainActivity : Activity() {
    private lateinit var rootContainer: View
    private lateinit var statusPill: TextView
    private lateinit var btnOverlayPermission: Button
    private lateinit var btnNotificationPermission: Button
    private lateinit var switchOverlay: Switch
    private lateinit var tvDimmingLabel: TextView
    private lateinit var seekBarDimming: SeekBar
    private lateinit var spinnerPattern: Spinner
    private lateinit var tvDensityLabel: TextView
    private lateinit var seekBarDensity: SeekBar
    private lateinit var switchStartOnBoot: Switch
    private lateinit var switchPerApp: Switch
    private lateinit var btnSelectApps: Button
    private lateinit var btnUsagePermission: Button
    private var updatingUiProgrammatically = false
    private var hiddenForSystemDialog = false
    private var isStateReceiverRegistered = false
    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == OverlayService.ACTION_STATE_CHANGED) {
                refreshUiState()
            }
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.applyDefaultMigrationIfNeeded(this)
        setContentView(R.layout.activity_main)
        bindViews()
        applyEdgeToEdgeInsets()
        setupControls()
        refreshUiState()
    }
    override fun onStart() {
        super.onStart()
        registerStateReceiver()
    }
    override fun onResume() {
        super.onResume()
        if (hiddenForSystemDialog) {
            hiddenForSystemDialog = false
            OverlayService.setPermissionDialogShowing(this, false)
        }
        refreshUiState()
    }
    override fun onStop() {
        unregisterStateReceiver()
        super.onStop()
    }
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (hiddenForSystemDialog) {
            hiddenForSystemDialog = false
            OverlayService.setPermissionDialogShowing(this, false)
        }
        if (requestCode == REQ_POST_NOTIFICATIONS) {
            refreshUiState()
        }
    }
    private fun bindViews() {
        rootContainer = findViewById(R.id.rootContainer)
        statusPill = findViewById(R.id.statusPill)
        btnOverlayPermission = findViewById(R.id.btnOverlayPermission)
        btnNotificationPermission = findViewById(R.id.btnNotificationPermission)
        switchOverlay = findViewById(R.id.switchOverlay)
        tvDimmingLabel = findViewById(R.id.tvDimmingLabel)
        seekBarDimming = findViewById(R.id.seekBarDimming)
        spinnerPattern = findViewById(R.id.spinnerPattern)
        tvDensityLabel = findViewById(R.id.tvDensityLabel)
        seekBarDensity = findViewById(R.id.seekBarDensity)
        switchStartOnBoot = findViewById(R.id.switchStartOnBoot)
        switchPerApp = findViewById(R.id.switchPerApp)
        btnSelectApps = findViewById(R.id.btnSelectApps)
        btnUsagePermission = findViewById(R.id.btnUsagePermission)
    }
    private fun applyEdgeToEdgeInsets() {
        val basePad = (20 * resources.displayMetrics.density).toInt()
        rootContainer.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val sysBars = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                )
                view.setPadding(
                    basePad + sysBars.left,
                    basePad + sysBars.top,
                    basePad + sysBars.right,
                    basePad + sysBars.bottom
                )
            } else {
                @Suppress("DEPRECATION")
                view.setPadding(
                    basePad + insets.systemWindowInsetLeft,
                    basePad + insets.systemWindowInsetTop,
                    basePad + insets.systemWindowInsetRight,
                    basePad + insets.systemWindowInsetBottom
                )
            }
            insets
        }
    }
    private fun setupControls() {
        // Overlay permission button
        btnOverlayPermission.setOnClickListener {
            openOverlayPermissionSettings()
        }
        // Notification permission button (Android 13+)
        btnNotificationPermission.setOnClickListener {
            requestNotificationPermissionWithOverlayHidden()
        }
        // Main overlay toggle switch
        switchOverlay.setOnCheckedChangeListener { _, isChecked ->
            if (updatingUiProgrammatically) return@setOnCheckedChangeListener
            if (isChecked) {
                if (!Settings.canDrawOverlays(this)) {
                    Toast.makeText(this, R.string.toast_overlay_perm_required, Toast.LENGTH_SHORT).show()
                    updatingUiProgrammatically = true
                    switchOverlay.isChecked = false
                    updatingUiProgrammatically = false
                    openOverlayPermissionSettings()
                    return@setOnCheckedChangeListener
                }
                OverlayService.startOverlay(this)
                if (needsNotificationPermission()) {
                    requestNotificationPermissionWithOverlayHidden()
                }
            } else {
                OverlayService.stopOverlay(this, disablePerApp = false)
            }
            refreshUiState()
        }
        // Dimming SeekBar (0-70%)
        seekBarDimming.max = Prefs.MAX_DIM_PERCENT
        seekBarDimming.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                tvDimmingLabel.text = getString(R.string.label_dimming, progress)
                if (fromUser) {
                    Prefs.setDimPercent(this@MainActivity, progress)
                    OverlayService.updateStyle(this@MainActivity)
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
        })
        // Pattern Spinner
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            OverlayPattern.displayNames()
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerPattern.adapter = adapter
        spinnerPattern.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                if (updatingUiProgrammatically) return
                val selected = OverlayPattern.fromIndex(position)
                Prefs.setPattern(this@MainActivity, selected)
                OverlayService.updateStyle(this@MainActivity)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        // Pattern density SeekBar (0-100%)
        seekBarDensity.max = Prefs.MAX_DENSITY
        seekBarDensity.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                tvDensityLabel.text = getString(R.string.label_density, progress)
                if (fromUser) {
                    Prefs.setPatternDensity(this@MainActivity, progress)
                    OverlayService.updateStyle(this@MainActivity)
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
        })
        // Auto-start on boot switch (off by default)
        switchStartOnBoot.setOnCheckedChangeListener { _, isChecked ->
            if (updatingUiProgrammatically) return@setOnCheckedChangeListener
            Prefs.setStartOnBootEnabled(this, isChecked)
        }
        // Per-app mode switch
        switchPerApp.setOnCheckedChangeListener { _, isChecked ->
            if (updatingUiProgrammatically) return@setOnCheckedChangeListener
            if (isChecked) {
                if (!Settings.canDrawOverlays(this)) {
                    Toast.makeText(this, R.string.toast_overlay_perm_required, Toast.LENGTH_SHORT).show()
                    updatingUiProgrammatically = true
                    switchPerApp.isChecked = false
                    updatingUiProgrammatically = false
                    openOverlayPermissionSettings()
                    return@setOnCheckedChangeListener
                }
                if (!UsageAccessHelper.hasUsageStatsPermission(this)) {
                    Toast.makeText(this, R.string.toast_usage_perm_required, Toast.LENGTH_LONG).show()
                    updatingUiProgrammatically = true
                    switchPerApp.isChecked = false
                    updatingUiProgrammatically = false
                    openUsageAccessSettings()
                    return@setOnCheckedChangeListener
                }
            }
            Prefs.setPerAppEnabled(this, isChecked)
            OverlayService.refreshPerAppMode(this)
            refreshUiState()
        }
        // Open Per-App selection screen
        btnSelectApps.setOnClickListener {
            startActivity(Intent(this, PerAppActivity::class.java))
        }
        // Usage access settings button
        btnUsagePermission.setOnClickListener {
            openUsageAccessSettings()
        }
    }
    private fun refreshUiState() {
        updatingUiProgrammatically = true
        val hasOverlayPerm = Settings.canDrawOverlays(this)
        val hasUsagePerm = UsageAccessHelper.hasUsageStatsPermission(this)
        val manualEnabled = Prefs.isOverlayEnabled(this) && hasOverlayPerm
        val perAppEnabled = Prefs.isPerAppEnabled(this) && hasOverlayPerm
        val dim = Prefs.getDimPercent(this)
        val pattern = Prefs.getPattern(this)
        val density = Prefs.getPatternDensity(this)
        val selectedCount = Prefs.getSelectedPackages(this).size
        // Status pill
        when {
            OverlayService.isPausedForDialog -> {
                statusPill.setText(R.string.status_paused_dialog)
                statusPill.setBackgroundResource(R.drawable.bg_status_pill_off)
                statusPill.setTextColor(getColor(R.color.warning_fg))
            }
            OverlayService.isOverlayCurrentlyVisible -> {
                statusPill.setText(R.string.status_active)
                statusPill.setBackgroundResource(R.drawable.bg_status_pill_on)
                statusPill.setTextColor(getColor(R.color.status_on_fg))
            }
            perAppEnabled && OverlayService.isServiceRunning -> {
                statusPill.setText(R.string.status_monitoring)
                statusPill.setBackgroundResource(R.drawable.bg_status_pill_on)
                statusPill.setTextColor(getColor(R.color.status_on_fg))
            }
            else -> {
                statusPill.setText(R.string.status_inactive)
                statusPill.setBackgroundResource(R.drawable.bg_status_pill_off)
                statusPill.setTextColor(getColor(R.color.status_off_fg))
            }
        }
        // Permission buttons
        if (hasOverlayPerm) {
            btnOverlayPermission.setText(R.string.btn_overlay_permission_granted)
            btnOverlayPermission.setBackgroundResource(R.drawable.bg_button_secondary)
            btnOverlayPermission.setTextColor(getColor(R.color.status_on_fg))
        } else {
            btnOverlayPermission.setText(R.string.btn_overlay_permission)
            btnOverlayPermission.setBackgroundResource(R.drawable.bg_button_primary)
            btnOverlayPermission.setTextColor(getColor(android.R.color.white))
        }
        btnNotificationPermission.visibility = if (needsNotificationPermission()) {
            View.VISIBLE
        } else {
            View.GONE
        }
        if (hasUsagePerm) {
            btnUsagePermission.setText(R.string.btn_usage_permission_granted)
            btnUsagePermission.setTextColor(getColor(R.color.status_on_fg))
        } else {
            btnUsagePermission.setText(R.string.btn_usage_permission)
            btnUsagePermission.setTextColor(getColor(R.color.warning_fg))
        }
        // Controls
        switchOverlay.isChecked = manualEnabled
        seekBarDimming.progress = dim
        tvDimmingLabel.text = getString(R.string.label_dimming, dim)
        spinnerPattern.setSelection(pattern.ordinal, false)
        seekBarDensity.progress = density
        tvDensityLabel.text = getString(R.string.label_density, density)
        switchStartOnBoot.isChecked = Prefs.isStartOnBootEnabled(this)
        switchPerApp.isChecked = perAppEnabled
        btnSelectApps.text = getString(R.string.btn_select_apps, selectedCount)
        updatingUiProgrammatically = false
    }
    private fun needsNotificationPermission(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    }
    private fun requestNotificationPermissionWithOverlayHidden() {
        if (!needsNotificationPermission()) return
        hiddenForSystemDialog = true
        OverlayService.setPermissionDialogShowing(this, true)
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_POST_NOTIFICATIONS)
    }
    private fun openOverlayPermissionSettings() {
        hiddenForSystemDialog = true
        OverlayService.setPermissionDialogShowing(this, true)
        val packageUri = Uri.parse("package:$packageName")
        val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
            } catch (_: ActivityNotFoundException) {
                hiddenForSystemDialog = false
                OverlayService.setPermissionDialogShowing(this, false)
                Toast.makeText(this, R.string.toast_settings_unavailable, Toast.LENGTH_SHORT).show()
            }
        }
    }
    private fun openUsageAccessSettings() {
        hiddenForSystemDialog = true
        OverlayService.setPermissionDialogShowing(this, true)
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            hiddenForSystemDialog = false
            OverlayService.setPermissionDialogShowing(this, false)
            Toast.makeText(this, R.string.toast_settings_unavailable, Toast.LENGTH_SHORT).show()
        }
    }
    private fun registerStateReceiver() {
        if (isStateReceiverRegistered) return
        val filter = IntentFilter(OverlayService.ACTION_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(stateReceiver, filter)
        }
        isStateReceiverRegistered = true
    }
    private fun unregisterStateReceiver() {
        if (!isStateReceiverRegistered) return
        try {
            unregisterReceiver(stateReceiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered.
        }
        isStateReceiverRegistered = false
    }
    companion object {
        private const val REQ_POST_NOTIFICATIONS = 2001
    }
}
