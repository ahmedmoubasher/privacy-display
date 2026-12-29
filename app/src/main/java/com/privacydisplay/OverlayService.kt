package com.privacydisplay
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.service.quicksettings.TileService
import android.util.DisplayMetrics
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
class OverlayService : Service() {
    private lateinit var windowManager: WindowManager
    private lateinit var notificationManager: NotificationManager
    private lateinit var displayManager: DisplayManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var overlayView: OverlayView? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private var isOverlayAttached: Boolean = false
    private var hiddenByActivityDialog: Boolean = false
    private var hiddenBySystemDialog: Boolean = false
    private var perAppShouldShow: Boolean = false
    private var lastForegroundPackage: String? = null
    private var isFirstPollTick: Boolean = true
    private var isPolling: Boolean = false
    private var isScreenReceiverRegistered: Boolean = false
    private var isDisplayListenerRegistered: Boolean = false
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> stopPolling()
                Intent.ACTION_SCREEN_ON -> evaluatePollingState()
            }
        }
    }
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY && isOverlayAttached) {
                updateOverlayLayoutBounds()
            }
        }
    }
    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!isPolling) return
            pollForegroundApp()
            mainHandler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }
    override fun onCreate() {
        super.onCreate()
        Prefs.applyDefaultMigrationIfNeeded(this)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        createNotificationChannel()
        registerScreenReceiver()
        registerDisplayListener()
        isServiceRunning = true
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START_MANUAL
        when (action) {
            ACTION_START_MANUAL -> {
                if (!Settings.canDrawOverlays(this)) {
                    Prefs.setOverlayEnabled(this, false)
                    stopSelfSafely()
                    return START_NOT_STICKY
                }
                Prefs.setOverlayEnabled(this, true)
                startAsForeground()
                syncState()
            }
            ACTION_START_BOOT -> {
                if (!Settings.canDrawOverlays(this) || !Prefs.isStartOnBootEnabled(this)) {
                    stopSelfSafely()
                    return START_NOT_STICKY
                }
                if (!Prefs.isPerAppEnabled(this)) {
                    Prefs.setOverlayEnabled(this, true)
                }
                startAsForeground()
                syncState()
            }
            ACTION_STOP -> {
                val disablePerApp = intent?.getBooleanExtra(EXTRA_DISABLE_PER_APP, false) ?: false
                Prefs.setOverlayEnabled(this, false)
                if (disablePerApp) {
                    Prefs.setPerAppEnabled(this, false)
                }
                perAppShouldShow = false
                if (!Prefs.isPerAppEnabled(this)) {
                    stopSelfSafely()
                    return START_NOT_STICKY
                }
                startAsForeground()
                syncState()
            }
            ACTION_TOGGLE -> {
                if (!Settings.canDrawOverlays(this)) {
                    stopSelfSafely()
                    return START_NOT_STICKY
                }
                val newState = !isOverlayCurrentlyVisible
                Prefs.setOverlayEnabled(this, newState)
                if (!newState && !Prefs.isPerAppEnabled(this)) {
                    stopSelfSafely()
                    return START_NOT_STICKY
                }
                startAsForeground()
                syncState()
            }
            ACTION_REFRESH_PER_APP -> {
                val manualOn = Prefs.isOverlayEnabled(this)
                val perAppOn = Prefs.isPerAppEnabled(this)
                if (!manualOn && !perAppOn) {
                    stopSelfSafely()
                    return START_NOT_STICKY
                }
                isFirstPollTick = true
                startAsForeground()
                syncState()
            }
            ACTION_UPDATE_STYLE -> {
                if (!Prefs.isOverlayEnabled(this) && !Prefs.isPerAppEnabled(this)) {
                    stopSelfSafely()
                    return START_NOT_STICKY
                }
                startAsForeground()
                applyStyleToView()
            }
            ACTION_SET_TEMP_HIDDEN -> {
                hiddenByActivityDialog = intent?.getBooleanExtra(EXTRA_TEMP_HIDDEN, false) ?: false
                if (isServiceRunning && (Prefs.isOverlayEnabled(this) || Prefs.isPerAppEnabled(this))) {
                    startAsForeground()
                    syncState()
                } else {
                    detachOverlay()
                    broadcastState()
                }
            }
        }
        return if (Prefs.isOverlayEnabled(this) || Prefs.isPerAppEnabled(this)) {
            START_STICKY
        } else {
            START_NOT_STICKY
        }
    }
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (isOverlayAttached) {
            updateOverlayLayoutBounds()
        }
    }
    override fun onDestroy() {
        isServiceRunning = false
        isOverlayCurrentlyVisible = false
        isPausedForDialog = false
        stopPolling()
        detachOverlay()
        unregisterScreenReceiver()
        unregisterDisplayListener()
        broadcastState()
        requestTileRefresh()
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
    private fun startAsForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }
    private fun stopSelfSafely() {
        stopPolling()
        detachOverlay()
        isOverlayCurrentlyVisible = false
        isPausedForDialog = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        broadcastState()
        requestTileRefresh()
        stopSelf()
    }
    private fun syncState() {
        if (!Settings.canDrawOverlays(this)) {
            Prefs.setOverlayEnabled(this, false)
            detachOverlay()
            isOverlayCurrentlyVisible = false
            stopSelfSafely()
            return
        }
        evaluatePollingState()
        val manualOn = Prefs.isOverlayEnabled(this)
        val perAppOn = Prefs.isPerAppEnabled(this)
        val pausedForDialog = hiddenByActivityDialog || hiddenBySystemDialog
        val wantsOverlay = (manualOn || (perAppOn && perAppShouldShow)) && !pausedForDialog
        isPausedForDialog = pausedForDialog && (manualOn || (perAppOn && perAppShouldShow))
        if (wantsOverlay) {
            attachOverlayIfNeeded()
            applyStyleToView()
        } else {
            detachOverlay()
        }
        isOverlayCurrentlyVisible = isOverlayAttached
        updateNotification()
        broadcastState()
        requestTileRefresh()
    }
    private fun evaluatePollingState() {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isInteractive = pm?.isInteractive ?: true
        val needPerAppPolling = Prefs.isPerAppEnabled(this)
        val needDialogPolling = Prefs.isOverlayEnabled(this) && UsageAccessHelper.hasUsageStatsPermission(this)
        val shouldPoll = isInteractive && (needPerAppPolling || needDialogPolling)
        if (shouldPoll && !isPolling) {
            isPolling = true
            isFirstPollTick = true
            mainHandler.removeCallbacks(pollRunnable)
            mainHandler.post(pollRunnable)
        } else if (!shouldPoll && isPolling) {
            stopPolling()
        }
    }
    private fun stopPolling() {
        isPolling = false
        mainHandler.removeCallbacks(pollRunnable)
    }
    private fun pollForegroundApp() {
        if (!UsageAccessHelper.hasUsageStatsPermission(this)) {
            if (perAppShouldShow || hiddenBySystemDialog) {
                perAppShouldShow = false
                hiddenBySystemDialog = false
                syncState()
            }
            return
        }
        val lookbackMs = if (isFirstPollTick) 60_000L else 3_500L
        isFirstPollTick = false
        val detected = UsageAccessHelper.getForegroundPackage(this, lookbackMs)
        if (!detected.isNullOrEmpty()) {
            lastForegroundPackage = detected
        }
        val currentPkg = lastForegroundPackage ?: return
        val isDialog = UsageAccessHelper.isPermissionDialogPackage(currentPkg)
        var changed = false
        if (isDialog != hiddenBySystemDialog) {
            hiddenBySystemDialog = isDialog
            changed = true
        }
        // Only update per-app match when not inside a transient system permission dialog.
        if (Prefs.isPerAppEnabled(this) && !isDialog) {
            val shouldShow = currentPkg in Prefs.getSelectedPackages(this)
            if (shouldShow != perAppShouldShow) {
                perAppShouldShow = shouldShow
                changed = true
            }
        } else if (!Prefs.isPerAppEnabled(this) && perAppShouldShow) {
            perAppShouldShow = false
            changed = true
        }
        if (changed) {
            syncState()
        }
    }
    private fun getMaxAllowedWindowAlpha(): Float {
        // Android 12+ blocks touches through overlays whose opacity is above the system cap
        // (0.8 by default), so stay just below it.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return 0.79f
        }
        return 1.0f
    }
    private fun computeRealScreenSize(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.maximumWindowMetrics.bounds
            Pair(bounds.width(), bounds.height())
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            Pair(metrics.widthPixels, metrics.heightPixels)
        }
    }
    private fun buildLayoutParams(): WindowManager.LayoutParams {
        val (screenW, screenH) = computeRealScreenSize()
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        val params = WindowManager.LayoutParams(
            screenW,
            screenH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            alpha = getMaxAllowedWindowAlpha()
            title = "PrivacyDisplayOverlay"
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            // Cover the whole display, status bar and navigation bar included, instead of
            // being inset by the system bars.
            params.fitInsetsTypes = 0
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        return params
    }
    private fun attachOverlayIfNeeded() {
        if (isOverlayAttached) return
        val view = overlayView ?: OverlayView(this).also { overlayView = it }
        val params = buildLayoutParams().also { overlayParams = it }
        try {
            windowManager.addView(view, params)
            isOverlayAttached = true
        } catch (_: SecurityException) {
            isOverlayAttached = false
        } catch (_: WindowManager.BadTokenException) {
            isOverlayAttached = false
        } catch (_: IllegalStateException) {
            isOverlayAttached = true
        }
    }
    private fun detachOverlay() {
        val view = overlayView ?: run {
            isOverlayAttached = false
            return
        }
        if (isOverlayAttached) {
            try {
                windowManager.removeViewImmediate(view)
            } catch (_: IllegalArgumentException) {
                // Already detached.
            }
        }
        isOverlayAttached = false
        overlayView = null
        overlayParams = null
    }
    private fun updateOverlayLayoutBounds() {
        val view = overlayView ?: return
        val params = overlayParams ?: return
        val (screenW, screenH) = computeRealScreenSize()
        params.width = screenW
        params.height = screenH
        params.alpha = getMaxAllowedWindowAlpha()
        try {
            windowManager.updateViewLayout(view, params)
            applyStyleToView()
        } catch (_: IllegalArgumentException) {
            isOverlayAttached = false
        }
    }
    private fun applyStyleToView() {
        val windowAlpha = overlayParams?.alpha ?: getMaxAllowedWindowAlpha()
        overlayView?.updateStyle(
            dimPercent = Prefs.getDimPercent(this),
            pattern = Prefs.getPattern(this),
            density = Prefs.getPatternDensity(this),
            windowAlpha = windowAlpha
        )
    }
    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notif_channel_desc)
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
            setSound(null, null)
        }
        notificationManager.createNotificationChannel(channel)
    }
    private fun buildNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, OverlayService::class.java).apply {
            action = ACTION_STOP
            putExtra(EXTRA_DISABLE_PER_APP, true)
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            REQ_STOP_ACTION,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val selectedCount = Prefs.getSelectedPackages(this).size
        val isActive = isOverlayAttached
        val title = if (isActive) {
            getString(R.string.notif_title_active)
        } else {
            getString(R.string.notif_title_monitoring)
        }
        val text = if (isActive) {
            getString(R.string.notif_text_active)
        } else {
            getString(R.string.notif_text_monitoring, selectedCount)
        }
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_privacy)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(contentPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .addAction(
                Notification.Action.Builder(
                    null,
                    getString(R.string.notif_action_stop),
                    stopPendingIntent
                ).build()
            )
            .build()
    }
    private fun updateNotification() {
        notificationManager.notify(NOTIFICATION_ID, buildNotification())
    }
    private fun broadcastState() {
        val intent = Intent(ACTION_STATE_CHANGED).apply {
            setPackage(packageName)
        }
        sendBroadcast(intent)
    }
    private fun requestTileRefresh() {
        try {
            TileService.requestListeningState(
                this,
                ComponentName(this, PrivacyTileService::class.java)
            )
        } catch (_: Exception) {
            // Safe to ignore if tile is not yet added.
        }
    }
    private fun registerScreenReceiver() {
        if (isScreenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenReceiver, filter)
        }
        isScreenReceiverRegistered = true
    }
    private fun unregisterScreenReceiver() {
        if (!isScreenReceiverRegistered) return
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: IllegalArgumentException) {
            // Ignore if already unregistered.
        }
        isScreenReceiverRegistered = false
    }
    private fun registerDisplayListener() {
        if (isDisplayListenerRegistered) return
        displayManager.registerDisplayListener(displayListener, mainHandler)
        isDisplayListenerRegistered = true
    }
    private fun unregisterDisplayListener() {
        if (!isDisplayListenerRegistered) return
        displayManager.unregisterDisplayListener(displayListener)
        isDisplayListenerRegistered = false
    }
    companion object {
        private const val CHANNEL_ID = "privacy_display_channel"
        private const val NOTIFICATION_ID = 1001
        private const val REQ_OPEN_APP = 100
        private const val REQ_STOP_ACTION = 101
        private const val POLL_INTERVAL_MS = 700L
        const val ACTION_START_MANUAL = "com.privacydisplay.action.START_MANUAL"
        const val ACTION_START_BOOT = "com.privacydisplay.action.START_BOOT"
        const val ACTION_STOP = "com.privacydisplay.action.STOP"
        const val ACTION_TOGGLE = "com.privacydisplay.action.TOGGLE"
        const val ACTION_REFRESH_PER_APP = "com.privacydisplay.action.REFRESH_PER_APP"
        const val ACTION_UPDATE_STYLE = "com.privacydisplay.action.UPDATE_STYLE"
        const val ACTION_SET_TEMP_HIDDEN = "com.privacydisplay.action.SET_TEMP_HIDDEN"
        const val ACTION_STATE_CHANGED = "com.privacydisplay.action.STATE_CHANGED"
        const val EXTRA_TEMP_HIDDEN = "extra_temp_hidden"
        const val EXTRA_DISABLE_PER_APP = "extra_disable_per_app"
        @Volatile
        var isServiceRunning: Boolean = false
            private set
        @Volatile
        var isOverlayCurrentlyVisible: Boolean = false
            private set
        @Volatile
        var isPausedForDialog: Boolean = false
            private set
        private fun sendServiceCommand(context: Context, intent: Intent): Boolean {
            return try {
                context.startForegroundService(intent)
                true
            } catch (_: IllegalStateException) {
                false
            } catch (e: Exception) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    e is ForegroundServiceStartNotAllowedException
                ) {
                    false
                } else {
                    throw e
                }
            }
        }
        fun startOverlay(context: Context) {
            val intent = Intent(context, OverlayService::class.java).apply {
                action = ACTION_START_MANUAL
            }
            sendServiceCommand(context, intent)
        }
        fun startForBoot(context: Context) {
            val intent = Intent(context, OverlayService::class.java).apply {
                action = ACTION_START_BOOT
            }
            sendServiceCommand(context, intent)
        }
        fun stopOverlay(context: Context, disablePerApp: Boolean = false) {
            Prefs.setOverlayEnabled(context, false)
            if (disablePerApp) {
                Prefs.setPerAppEnabled(context, false)
            }
            if (!isServiceRunning) return
            val intent = Intent(context, OverlayService::class.java).apply {
                action = ACTION_STOP
                putExtra(EXTRA_DISABLE_PER_APP, disablePerApp)
            }
            context.startService(intent)
        }
        fun toggleOverlay(context: Context) {
            val intent = Intent(context, OverlayService::class.java).apply {
                action = ACTION_TOGGLE
            }
            if (isServiceRunning) {
                context.startService(intent)
            } else {
                sendServiceCommand(context, intent)
            }
        }
        fun updateStyle(context: Context) {
            if (!isServiceRunning) return
            val intent = Intent(context, OverlayService::class.java).apply {
                action = ACTION_UPDATE_STYLE
            }
            context.startService(intent)
        }
        fun refreshPerAppMode(context: Context) {
            val intent = Intent(context, OverlayService::class.java).apply {
                action = ACTION_REFRESH_PER_APP
            }
            if (Prefs.isPerAppEnabled(context) || Prefs.isOverlayEnabled(context)) {
                if (Settings.canDrawOverlays(context)) {
                    if (isServiceRunning) {
                        context.startService(intent)
                    } else {
                        sendServiceCommand(context, intent)
                    }
                }
            } else if (isServiceRunning) {
                context.startService(intent)
            }
        }
        fun setPermissionDialogShowing(context: Context, showing: Boolean) {
            if (!isServiceRunning) return
            val intent = Intent(context, OverlayService::class.java).apply {
                action = ACTION_SET_TEMP_HIDDEN
                putExtra(EXTRA_TEMP_HIDDEN, showing)
            }
            context.startService(intent)
        }
    }
}
