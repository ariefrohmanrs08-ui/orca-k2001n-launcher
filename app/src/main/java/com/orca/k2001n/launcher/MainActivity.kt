package com.orca.k2001n.launcher

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.orca.k2001n.launcher.helper.DockPreferences
import com.orca.k2001n.launcher.helper.MediaControlHelper
import com.orca.k2001n.launcher.helper.SpeedometerManager
import com.orca.k2001n.launcher.model.AppInfo
import com.orca.k2001n.launcher.ui.AppGridAdapter
import com.orca.k2001n.launcher.ui.AppPickerAdapter
import com.orca.k2001n.launcher.ui.SquircleOutlineProvider
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity(), SpeedometerManager.Callback {

    private data class DockPreset(
        val labelRes: Int,
        val bgRes: Int,
        val iconRes: Int,
        val defaultPackageName: String? = null
    )

    // Top Quick Connectivity Bar views
    private lateinit var btnQuickWifi: View
    private lateinit var btnQuickBluetooth: View
    private lateinit var btnQuickSettings: View

    // Clock & Date views
    private lateinit var tvClockTime: TextView
    private lateinit var tvClockSeconds: TextView
    private lateinit var tvDateIndonesian: TextView

    // Speedometer views
    private lateinit var cardSpeedometer: View
    private lateinit var tvSpeedValue: TextView
    private lateinit var progressSpeed: ProgressBar
    private lateinit var tvGpsStatus: TextView

    // Media widget views
    private lateinit var tvMediaAccessBadge: TextView
    private lateinit var layoutMediaInfo: View
    private lateinit var tvTrackTitle: TextView
    private lateinit var tvTrackArtist: TextView
    private lateinit var btnMediaPrev: ImageButton
    private lateinit var btnMediaPlayPause: ImageButton
    private lateinit var btnMediaNext: ImageButton

    // Quick Dock views (4 Apple Squircle slots)
    private lateinit var dockSlotContainers: List<LinearLayout>
    private lateinit var dockIconWrappers: List<FrameLayout>
    private lateinit var dockSlotIcons: List<ImageView>
    private lateinit var dockSlotLabels: List<TextView>

    // App Drawer views
    private lateinit var btnAppDrawer: View
    private lateinit var layoutAppDrawer: View
    private lateinit var btnToggleSquircle: TextView
    private lateinit var btnCloseDrawer: View
    private lateinit var tvDrawerCount: TextView
    private lateinit var tvDrawerLoading: TextView
    private lateinit var rvAppDrawer: RecyclerView
    private lateinit var appGridAdapter: AppGridAdapter

    // Helpers & Managers
    private lateinit var dockPreferences: DockPreferences
    private lateinit var speedometerManager: SpeedometerManager
    private lateinit var mediaControlHelper: MediaControlHelper

    private val mainHandler = Handler(Looper.getMainLooper())
    private val appLoaderExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    private var installedApps: List<AppInfo> = emptyList()
    private var isLoadingApps = false
    private var currentGpsState: SpeedometerManager.GpsState = SpeedometerManager.GpsState.SEARCHING
    private var hasRequestedLocationOnce = false
    private var activePickerDialog: AlertDialog? = null

    private val dockPresets = listOf(
        DockPreset(R.string.dock_preset_radio, R.drawable.bg_squircle_radio, R.drawable.ic_ios_radio),
        DockPreset(R.string.dock_preset_dsp, R.drawable.bg_squircle_dsp, R.drawable.ic_ios_dsp),
        DockPreset(R.string.dock_preset_phone, R.drawable.bg_squircle_phone, R.drawable.ic_ios_phone),
        DockPreset(
            R.string.dock_preset_ytmusic,
            R.drawable.bg_squircle_ytmusic,
            R.drawable.ic_ios_ytmusic,
            YOUTUBE_MUSIC_PACKAGE
        )
    )

    private val fileManagerPreset = DockPreset(
        R.string.dock_preset_files,
        R.drawable.bg_squircle_files,
        R.drawable.ic_ios_files
    )

    private val clockRunnable = object : Runnable {
        override fun run() {
            updateClockAndDate()
            val delayMs = 1000L - (System.currentTimeMillis() % 1000L)
            mainHandler.postDelayed(this, delayMs.coerceAtLeast(100L))
        }
    }

    private val packageChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            loadInstalledApps()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        dockPreferences = DockPreferences(this)
        speedometerManager = SpeedometerManager(this, this)
        mediaControlHelper = MediaControlHelper(this) { state ->
            renderMediaState(state)
        }

        bindViews()
        setupListeners()
        setupBackNavigation()
        registerPackageReceiver()

        updateSquircleToggleUi()
        updateClockAndDate()
        refreshQuickDockViews()
        loadInstalledApps()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (isAppDrawerOpen()) {
            closeAppDrawer()
        }
    }

    override fun onResume() {
        super.onResume()
        startClockUpdates()
        mediaControlHelper.start()

        if (!speedometerManager.hasLocationPermission() && !hasRequestedLocationOnce) {
            hasRequestedLocationOnce = true
            requestLocationPermissions()
        } else {
            speedometerManager.start()
        }

        refreshQuickDockViews()
    }

    override fun onPause() {
        super.onPause()
        stopClockUpdates()
        speedometerManager.stop()
        mediaControlHelper.stop()
    }

    override fun onDestroy() {
        activePickerDialog?.dismiss()
        activePickerDialog = null
        try {
            unregisterReceiver(packageChangeReceiver)
        } catch (_: IllegalArgumentException) {
            // Receiver sudah tidak terdaftar
        }
        appLoaderExecutor.shutdownNow()
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_LOCATION_PERMISSION) {
            speedometerManager.start()
        }
    }

    override fun onSpeedUpdated(
        speedKmh: Int,
        accuracyMeters: Int?,
        state: SpeedometerManager.GpsState
    ) {
        currentGpsState = state
        tvSpeedValue.text = speedKmh.toString()
        progressSpeed.progress = speedKmh.coerceIn(0, progressSpeed.max)

        when (state) {
            SpeedometerManager.GpsState.ACTIVE -> {
                tvGpsStatus.text = if (accuracyMeters != null && accuracyMeters > 0) {
                    getString(R.string.gps_status_active_accuracy, accuracyMeters)
                } else {
                    getString(R.string.gps_status_active)
                }
                tvGpsStatus.setTextColor(ContextCompat.getColor(this, R.color.status_active))
            }
            SpeedometerManager.GpsState.SEARCHING -> {
                tvGpsStatus.setText(R.string.gps_status_searching)
                tvGpsStatus.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            }
            SpeedometerManager.GpsState.GPS_DISABLED -> {
                tvGpsStatus.setText(R.string.gps_status_disabled)
                tvGpsStatus.setTextColor(ContextCompat.getColor(this, R.color.status_warning))
            }
            SpeedometerManager.GpsState.PERMISSION_NEEDED -> {
                tvGpsStatus.setText(R.string.gps_status_permission_needed)
                tvGpsStatus.setTextColor(ContextCompat.getColor(this, R.color.status_warning))
            }
            SpeedometerManager.GpsState.PROVIDER_UNAVAILABLE -> {
                tvGpsStatus.setText(R.string.gps_status_unavailable)
                tvGpsStatus.setTextColor(ContextCompat.getColor(this, R.color.text_muted))
            }
        }
    }

    private fun bindViews() {
        btnQuickWifi = findViewById(R.id.btnQuickWifi)
        btnQuickBluetooth = findViewById(R.id.btnQuickBluetooth)
        btnQuickSettings = findViewById(R.id.btnQuickSettings)

        tvClockTime = findViewById(R.id.tvClockTime)
        tvClockSeconds = findViewById(R.id.tvClockSeconds)
        tvDateIndonesian = findViewById(R.id.tvDateIndonesian)

        cardSpeedometer = findViewById(R.id.cardSpeedometer)
        tvSpeedValue = findViewById(R.id.tvSpeedValue)
        progressSpeed = findViewById(R.id.progressSpeed)
        tvGpsStatus = findViewById(R.id.tvGpsStatus)

        tvMediaAccessBadge = findViewById(R.id.tvMediaAccessBadge)
        layoutMediaInfo = findViewById(R.id.layoutMediaInfo)
        tvTrackTitle = findViewById(R.id.tvTrackTitle)
        tvTrackArtist = findViewById(R.id.tvTrackArtist)
        btnMediaPrev = findViewById(R.id.btnMediaPrev)
        btnMediaPlayPause = findViewById(R.id.btnMediaPlayPause)
        btnMediaNext = findViewById(R.id.btnMediaNext)

        tvTrackTitle.isSelected = true

        dockSlotContainers = listOf(
            findViewById(R.id.dockSlot0),
            findViewById(R.id.dockSlot1),
            findViewById(R.id.dockSlot2),
            findViewById(R.id.dockSlot3)
        )
        dockIconWrappers = listOf(
            findViewById(R.id.dockIconWrap0),
            findViewById(R.id.dockIconWrap1),
            findViewById(R.id.dockIconWrap2),
            findViewById(R.id.dockIconWrap3)
        )
        dockSlotIcons = listOf(
            findViewById(R.id.ivDockIcon0),
            findViewById(R.id.ivDockIcon1),
            findViewById(R.id.ivDockIcon2),
            findViewById(R.id.ivDockIcon3)
        )
        dockSlotLabels = listOf(
            findViewById(R.id.tvDockLabel0),
            findViewById(R.id.tvDockLabel1),
            findViewById(R.id.tvDockLabel2),
            findViewById(R.id.tvDockLabel3)
        )

        btnAppDrawer = findViewById(R.id.btnAppDrawer)
        layoutAppDrawer = findViewById(R.id.layoutAppDrawer)
        btnToggleSquircle = findViewById(R.id.btnToggleSquircle)
        btnCloseDrawer = findViewById(R.id.btnCloseDrawer)
        tvDrawerCount = findViewById(R.id.tvDrawerCount)
        tvDrawerLoading = findViewById(R.id.tvDrawerLoading)
        rvAppDrawer = findViewById(R.id.rvAppDrawer)

        appGridAdapter = AppGridAdapter(
            onAppClick = { app ->
                closeAppDrawer()
                launchAppInfo(app)
            },
            onAppLongClick = { app ->
                showQuickPinSlotChooser(app)
            }
        )
        appGridAdapter.setSquircleMaskEnabled(dockPreferences.isSquircleMaskEnabled())
        rvAppDrawer.layoutManager = GridLayoutManager(this, APP_DRAWER_COLUMNS)
        rvAppDrawer.setHasFixedSize(true)
        rvAppDrawer.adapter = appGridAdapter
    }

    private fun setupListeners() {
        // Top Quick Connectivity Bar (Wi-Fi, Bluetooth, Settings) dengan fallback khusus K2001N_NWD
        btnQuickWifi.setOnClickListener { openWifiSettings() }
        btnQuickBluetooth.setOnClickListener { openBluetoothSettings() }
        btnQuickSettings.setOnClickListener { openGeneralSettings() }

        cardSpeedometer.setOnClickListener {
            when (currentGpsState) {
                SpeedometerManager.GpsState.PERMISSION_NEEDED -> requestLocationPermissions()
                SpeedometerManager.GpsState.GPS_DISABLED -> {
                    if (!tryLaunchSettingsIntent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) {
                        openGeneralSettings()
                    }
                }
                else -> {
                    speedometerManager.stop()
                    speedometerManager.start()
                }
            }
        }

        btnMediaPrev.setOnClickListener { mediaControlHelper.previous() }
        btnMediaPlayPause.setOnClickListener { mediaControlHelper.playPause() }
        btnMediaNext.setOnClickListener { mediaControlHelper.next() }

        tvMediaAccessBadge.setOnClickListener {
            mediaControlHelper.openNotificationListenerSettings()
        }

        layoutMediaInfo.setOnClickListener {
            if (!mediaControlHelper.isNotificationListenerEnabled()) {
                mediaControlHelper.openNotificationListenerSettings()
            } else {
                val activePkg = mediaControlHelper.getActiveMediaPackage()
                if (!activePkg.isNullOrBlank()) {
                    launchPackage(activePkg)
                } else if (!launchPackage(YOUTUBE_MUSIC_PACKAGE)) {
                    Toast.makeText(this, R.string.dock_ytmusic_not_installed, Toast.LENGTH_SHORT).show()
                }
            }
        }

        for (slotIndex in 0 until DockPreferences.SLOT_COUNT) {
            dockSlotContainers[slotIndex].setOnClickListener {
                val savedPackage = dockPreferences.getPackageName(slotIndex)
                val presetPkg = dockPresets[slotIndex].defaultPackageName
                when {
                    savedPackage != null -> {
                        if (!launchPackage(savedPackage)) {
                            val msgRes = if (savedPackage == YOUTUBE_MUSIC_PACKAGE) {
                                R.string.dock_ytmusic_not_installed
                            } else {
                                R.string.dock_app_not_found
                            }
                            Toast.makeText(this, msgRes, Toast.LENGTH_SHORT).show()
                            if (savedPackage != YOUTUBE_MUSIC_PACKAGE) {
                                showAppPickerDialog(slotIndex)
                            }
                        }
                    }
                    presetPkg != null -> {
                        if (!launchPackage(presetPkg)) {
                            Toast.makeText(
                                this,
                                R.string.dock_ytmusic_not_installed,
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                    else -> showAppPickerDialog(slotIndex)
                }
            }

            dockSlotContainers[slotIndex].setOnLongClickListener {
                showAppPickerDialog(slotIndex)
                true
            }
        }

        btnAppDrawer.setOnClickListener { openAppDrawer() }
        btnCloseDrawer.setOnClickListener { closeAppDrawer() }

        btnToggleSquircle.setOnClickListener {
            val nextEnabled = !dockPreferences.isSquircleMaskEnabled()
            dockPreferences.setSquircleMaskEnabled(nextEnabled)
            appGridAdapter.setSquircleMaskEnabled(nextEnabled)
            updateSquircleToggleUi()
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isAppDrawerOpen()) {
                    closeAppDrawer()
                }
            }
        })
    }

    private fun registerPackageReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(
            this,
            packageChangeReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
    }

    private fun startClockUpdates() {
        mainHandler.removeCallbacks(clockRunnable)
        clockRunnable.run()
    }

    private fun stopClockUpdates() {
        mainHandler.removeCallbacks(clockRunnable)
    }

    private fun updateClockAndDate() {
        val now = Calendar.getInstance()
        val hour = now.get(Calendar.HOUR_OF_DAY)
        val minute = now.get(Calendar.MINUTE)
        val second = now.get(Calendar.SECOND)

        tvClockTime.text = String.format(Locale.US, "%02d:%02d", hour, minute)
        tvClockSeconds.text = String.format(Locale.US, ":%02d", second)

        val dayName = DAYS_ID[(now.get(Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)]
        val dayOfMonth = now.get(Calendar.DAY_OF_MONTH)
        val monthName = MONTHS_ID[now.get(Calendar.MONTH).coerceIn(0, 11)]
        val year = now.get(Calendar.YEAR)
        tvDateIndonesian.text = "$dayName, $dayOfMonth $monthName $year"
    }

    private fun renderMediaState(state: MediaControlHelper.MediaUiState) {
        if (tvTrackTitle.text.toString() != state.title) {
            tvTrackTitle.text = state.title
            tvTrackTitle.isSelected = true
        }
        tvTrackArtist.text = state.artist
        tvMediaAccessBadge.visibility = if (state.hasListenerPermission) View.GONE else View.VISIBLE
        btnMediaPlayPause.setImageResource(
            if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play
        )
    }

    private fun updateSquircleToggleUi() {
        val enabled = dockPreferences.isSquircleMaskEnabled()
        btnToggleSquircle.setText(
            if (enabled) R.string.drawer_squircle_on else R.string.drawer_squircle_off
        )
        btnToggleSquircle.setTextColor(
            ContextCompat.getColor(
                this,
                if (enabled) R.color.accent_cyan else R.color.text_secondary
            )
        )
    }

    private fun loadInstalledApps() {
        if (isLoadingApps) return
        isLoadingApps = true

        if (installedApps.isEmpty()) {
            tvDrawerLoading.visibility = View.VISIBLE
        }

        // Muat seluruh aplikasi yang memiliki launcher activity (termasuk aplikasi bawaan NWD
        // seperti Radio, DSP, Camera, AV-IN, dan Reverse) tanpa memfilter paket sistem.
        appLoaderExecutor.execute {
            val pm = packageManager
            val queryIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfos = pm.queryIntentActivities(queryIntent, 0)
            val apps = ArrayList<AppInfo>(resolveInfos.size)

            for (ri in resolveInfos) {
                val activityInfo = ri.activityInfo ?: continue
                val pkgName = activityInfo.packageName ?: continue
                if (pkgName == packageName) continue

                val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkgName }
                val icon = try {
                    ri.loadIcon(pm)
                } catch (_: Exception) {
                    pm.defaultActivityIcon
                }

                apps.add(
                    AppInfo(
                        label = label,
                        packageName = pkgName,
                        activityName = activityInfo.name,
                        icon = icon
                    )
                )
            }

            apps.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })

            mainHandler.post {
                isLoadingApps = false
                if (isFinishing || isDestroyed) return@post
                installedApps = apps
                tvDrawerLoading.visibility = View.GONE
                tvDrawerCount.text = getString(R.string.drawer_app_count, apps.size)
                appGridAdapter.submitList(apps)
                refreshQuickDockViews()
            }
        }
    }

    private fun refreshQuickDockViews() {
        val pm = packageManager
        val vectorPadPx = dpToPx(12)
        val appPadPx = dpToPx(4)

        for (slotIndex in 0 until DockPreferences.SLOT_COUNT) {
            val iconWrap = dockIconWrappers[slotIndex]
            val iconView = dockSlotIcons[slotIndex]
            val labelView = dockSlotLabels[slotIndex]
            val savedPkg = dockPreferences.getPackageName(slotIndex)

            if (savedPkg == null) {
                bindApplePresetSlot(slotIndex, iconWrap, iconView, labelView, vectorPadPx)
                continue
            }

            val cachedApp = installedApps.firstOrNull { it.packageName == savedPkg }
            val resolvedLabel: String
            val resolvedIcon = if (cachedApp != null) {
                resolvedLabel = cachedApp.label
                cachedApp.icon
            } else {
                try {
                    val appInfo = pm.getApplicationInfo(savedPkg, 0)
                    resolvedLabel = pm.getApplicationLabel(appInfo).toString()
                    pm.getApplicationIcon(appInfo)
                } catch (_: PackageManager.NameNotFoundException) {
                    bindApplePresetSlot(slotIndex, iconWrap, iconView, labelView, vectorPadPx)
                    continue
                }
            }

            // Jika paket/label cocok dengan 4 kategori khas CarPlay (Radio, DSP, BT Phone, File Manager),
            // tampilkan ikon gradien squircle Apple agar tetap seragam dan tajam di head unit Allwinner T3.
            val matchedApplePreset = matchAppleStylePreset(savedPkg, resolvedLabel)
            if (matchedApplePreset != null) {
                iconWrap.setBackgroundResource(matchedApplePreset.bgRes)
                SquircleOutlineProvider.applyMask(iconWrap, enabled = true, useCardBackground = false)
                iconView.setPadding(vectorPadPx, vectorPadPx, vectorPadPx, vectorPadPx)
                iconView.setImageResource(matchedApplePreset.iconRes)
            } else {
                SquircleOutlineProvider.applyMask(iconWrap, enabled = true, useCardBackground = true)
                iconView.setPadding(appPadPx, appPadPx, appPadPx, appPadPx)
                iconView.setImageDrawable(resolvedIcon)
            }

            labelView.text = resolvedLabel
            labelView.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
        }
    }

    private fun bindApplePresetSlot(
        slotIndex: Int,
        iconWrap: FrameLayout,
        iconView: ImageView,
        labelView: TextView,
        vectorPadPx: Int
    ) {
        val preset = dockPresets[slotIndex.coerceIn(0, dockPresets.lastIndex)]
        iconWrap.setBackgroundResource(preset.bgRes)
        SquircleOutlineProvider.applyMask(iconWrap, enabled = true, useCardBackground = false)
        iconView.setPadding(vectorPadPx, vectorPadPx, vectorPadPx, vectorPadPx)
        iconView.setImageResource(preset.iconRes)
        labelView.setText(preset.labelRes)
        labelView.setTextColor(
            ContextCompat.getColor(
                this,
                if (preset.defaultPackageName != null) R.color.text_primary else R.color.text_secondary
            )
        )
    }

    private fun matchAppleStylePreset(packageName: String, label: String): DockPreset? {
        val hay = "${packageName.lowercase(Locale.US)} ${label.lowercase(Locale.US)}"
        return when {
            packageName == YOUTUBE_MUSIC_PACKAGE || hay.contains("youtube music") || hay.contains("yt music") -> dockPresets[3]
            hay.contains("radio") || hay.contains("fm") -> dockPresets[0]
            hay.contains("dsp") || hay.contains("equalizer") || hay.contains("eq") -> dockPresets[1]
            hay.contains("phone") || hay.contains("dialer") || hay.contains("bluetooth") || hay.contains("btcall") -> dockPresets[2]
            hay.contains("file") || hay.contains("explorer") || hay.contains("documentsui") -> fileManagerPreset
            else -> null
        }
    }

    private fun showAppPickerDialog(slotIndex: Int) {
        if (installedApps.isEmpty()) {
            loadInstalledApps()
            Toast.makeText(this, R.string.drawer_loading, Toast.LENGTH_SHORT).show()
            return
        }

        activePickerDialog?.dismiss()

        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_app_picker, null)
        val tvTitle = dialogView.findViewById<TextView>(R.id.tvPickerTitle)
        val btnClear = dialogView.findViewById<TextView>(R.id.btnClearSlot)
        val rvPicker = dialogView.findViewById<RecyclerView>(R.id.rvAppPicker)

        tvTitle.text = getString(R.string.dock_slot_title, slotIndex + 1)

        val currentPkg = dockPreferences.getPackageName(slotIndex)
        btnClear.visibility = if (currentPkg != null) View.VISIBLE else View.GONE

        val dialog = AlertDialog.Builder(this, R.style.Theme_OrcaDialog)
            .setView(dialogView)
            .setNegativeButton(R.string.cancel, null)
            .create()

        btnClear.setOnClickListener {
            dockPreferences.clearSlot(slotIndex)
            refreshQuickDockViews()
            Toast.makeText(
                this,
                getString(R.string.dock_slot_cleared, slotIndex + 1),
                Toast.LENGTH_SHORT
            ).show()
            dialog.dismiss()
        }

        rvPicker.layoutManager = LinearLayoutManager(this)
        rvPicker.adapter = AppPickerAdapter(installedApps) { selectedApp ->
            dockPreferences.setPackageName(slotIndex, selectedApp.packageName)
            refreshQuickDockViews()
            Toast.makeText(
                this,
                getString(R.string.dock_app_pinned, selectedApp.label, slotIndex + 1),
                Toast.LENGTH_SHORT
            ).show()
            dialog.dismiss()
        }

        activePickerDialog = dialog
        dialog.show()
    }

    private fun showQuickPinSlotChooser(app: AppInfo) {
        val labels = Array(DockPreferences.SLOT_COUNT) { idx ->
            val pkg = dockPreferences.getPackageName(idx)
            val currentName = installedApps.firstOrNull { it.packageName == pkg }?.label
                ?: pkg
                ?: getString(dockPresets[idx].labelRes)
            getString(R.string.drawer_pin_slot_option, idx + 1, currentName)
        }

        AlertDialog.Builder(this, R.style.Theme_OrcaDialog)
            .setTitle(getString(R.string.drawer_pin_dialog_title, app.label))
            .setItems(labels) { _, which ->
                dockPreferences.setPackageName(which, app.packageName)
                refreshQuickDockViews()
                Toast.makeText(
                    this,
                    getString(R.string.dock_app_pinned, app.label, which + 1),
                    Toast.LENGTH_SHORT
                ).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun openAppDrawer() {
        layoutAppDrawer.visibility = View.VISIBLE
        if (installedApps.isEmpty()) {
            loadInstalledApps()
        }
    }

    private fun closeAppDrawer() {
        layoutAppDrawer.visibility = View.GONE
    }

    private fun isAppDrawerOpen(): Boolean = layoutAppDrawer.visibility == View.VISIBLE

    private fun launchAppInfo(app: AppInfo) {
        val componentIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            component = ComponentName(app.packageName, app.activityName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        }
        try {
            startActivity(componentIntent)
        } catch (_: Exception) {
            if (!launchPackage(app.packageName)) {
                Toast.makeText(this, R.string.dock_app_not_found, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun launchPackage(targetPackage: String): Boolean {
        val launchIntent = packageManager.getLaunchIntentForPackage(targetPackage)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return try {
                startActivity(launchIntent)
                true
            } catch (_: Exception) {
                false
            }
        }

        val fallbackApp = installedApps.firstOrNull { it.packageName == targetPackage }
        if (fallbackApp != null) {
            val componentIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                component = ComponentName(fallbackApp.packageName, fallbackApp.activityName)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            }
            return try {
                startActivity(componentIntent)
                true
            } catch (_: Exception) {
                false
            }
        }
        return false
    }

    private fun requestLocationPermissions() {
        ActivityCompat.requestPermissions(
            this,
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ),
            REQ_LOCATION_PERMISSION
        )
    }

    private fun openWifiSettings() {
        if (tryLaunchSettingsIntent(Settings.ACTION_WIFI_SETTINGS)) return
        if (tryLaunchSettingsIntent(Settings.ACTION_WIRELESS_SETTINGS)) return
        Toast.makeText(this, R.string.settings_wifi_unavailable, Toast.LENGTH_SHORT).show()
    }

    private fun openBluetoothSettings() {
        if (tryLaunchSettingsIntent(Settings.ACTION_BLUETOOTH_SETTINGS)) return
        if (tryLaunchSettingsIntent(Settings.ACTION_SETTINGS)) return
        if (tryLaunchNwdSettingsPackage()) return
        Toast.makeText(this, R.string.settings_bluetooth_unavailable, Toast.LENGTH_SHORT).show()
    }

    private fun openGeneralSettings() {
        if (tryLaunchSettingsIntent(Settings.ACTION_SETTINGS)) return
        if (tryLaunchSettingsIntent(Settings.ACTION_DEVICE_INFO_SETTINGS)) return
        if (tryLaunchNwdSettingsPackage()) return
        Toast.makeText(this, R.string.settings_general_unavailable, Toast.LENGTH_SHORT).show()
    }

    private fun tryLaunchSettingsIntent(action: String): Boolean {
        val intent = Intent(action).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Fallback khusus head unit K2001N_NWD (Allwinner T3):
     * Mencari paket pengaturan bawaan NWD melalui PackageManager yang mengandung
     * kata "carsetting" atau "setting" jika Intent Settings standar Android tidak merespons.
     */
    private fun tryLaunchNwdSettingsPackage(): Boolean {
        val pm = packageManager

        // 1. Cek aplikasi launcher yang sudah dimuat (prioritaskan "carsetting", lalu "setting")
        val cachedCandidates = installedApps.filter { app ->
            val hay = "${app.packageName.lowercase(Locale.US)} ${app.label.lowercase(Locale.US)}"
            hay.contains("carsetting") || hay.contains("setting")
        }.sortedByDescending { app ->
            val pkg = app.packageName.lowercase(Locale.US)
            when {
                pkg.contains("carsetting") -> 3
                pkg == "com.android.settings" -> 2
                else -> 1
            }
        }

        for (candidate in cachedCandidates) {
            val componentIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                component = ComponentName(candidate.packageName, candidate.activityName)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            }
            try {
                startActivity(componentIntent)
                return true
            } catch (_: Exception) {
                if (launchPackage(candidate.packageName)) return true
            }
        }

        // 2. Jika daftar launcher belum selesai dimuat atau aplikasi tidak punya CATEGORY_LAUNCHER,
        // pindai seluruh paket terinstal dari PackageManager.
        return try {
            val packages = pm.getInstalledApplications(0)
                .filter { info ->
                    val pkg = info.packageName.lowercase(Locale.US)
                    pkg != packageName.lowercase(Locale.US) &&
                        (pkg.contains("carsetting") || pkg.contains("setting"))
                }
                .sortedByDescending { info ->
                    val pkg = info.packageName.lowercase(Locale.US)
                    when {
                        pkg.contains("carsetting") -> 3
                        pkg == "com.android.settings" -> 2
                        else -> 1
                    }
                }

            for (appInfo in packages) {
                val launchIntent = pm.getLaunchIntentForPackage(appInfo.packageName) ?: continue
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    startActivity(launchIntent)
                    return true
                } catch (_: Exception) {
                    // Lanjut ke kandidat berikutnya
                }
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQ_LOCATION_PERMISSION = 1001
        private const val APP_DRAWER_COLUMNS = 5
        private const val YOUTUBE_MUSIC_PACKAGE = "com.google.android.apps.youtube.music"

        private val DAYS_ID = arrayOf(
            "Minggu",
            "Senin",
            "Selasa",
            "Rabu",
            "Kamis",
            "Jumat",
            "Sabtu"
        )

        private val MONTHS_ID = arrayOf(
            "Januari",
            "Februari",
            "Maret",
            "April",
            "Mei",
            "Juni",
            "Juli",
            "Agustus",
            "September",
            "Oktober",
            "November",
            "Desember"
        )
    }
}
