package com.ahmedmoubasher.privacydisplay

import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/**
 * Keeps the overlay alive as a foreground service and decides when it should be visible:
 * always, or only over the apps the user picked (per-app mode).
 */
class OverlayService : Service() {

    private lateinit var prefs: Prefs
    private lateinit var windowManager: WindowManager
    private var overlay: View? = null
    private var foregrounded = false
    private var polling = false

    private val handler = Handler(Looper.getMainLooper())

    private val poller = object : Runnable {
        override fun run() {
            if (!polling) return
            updateVisibility()
            handler.postDelayed(this, POLL_MS)
        }
    }

    private val configCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            // Rotation or size change: re-add so the overlay matches the new screen.
            if (overlay != null) {
                detach()
                updateVisibility()
            }
        }

        override fun onLowMemory() {}
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        registerComponentCallbacks(configCallbacks)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action

        if (action == ACTION_STOP) {
            prefs.enabled = false
            prefs.serviceRunning = false
            prefs.uiVisible = false
            detach()
            if (!foregrounded) ensureForeground()
            stopSelf()
            return START_NOT_STICKY
        }

        if (action == ACTION_START) prefs.enabled = true

        if (!prefs.enabled) {
            prefs.serviceRunning = false
            detach()
            stopSelf()
            return START_NOT_STICKY
        }

        ensureForeground()
        prefs.serviceRunning = true

        when (action) {
            ACTION_UI_VISIBLE -> prefs.uiVisible = true
            ACTION_UI_HIDDEN -> prefs.uiVisible = false
        }

        if (!polling) {
            polling = true
            handler.post(poller)
        }
        updateVisibility()
        return START_STICKY
    }

    override fun onDestroy() {
        polling = false
        handler.removeCallbacksAndMessages(null)
        detach()
        try {
            unregisterComponentCallbacks(configCallbacks)
        } catch (t: Throwable) {
            // already unregistered
        }
        prefs.serviceRunning = false
        prefs.uiVisible = false
        super.onDestroy()
    }

    // --- overlay -------------------------------------------------------------------------

    private fun updateVisibility() {
        if (shouldShow()) attach() else detach()
    }

    private fun attach() {
        if (overlay != null) return
        if (!Settings.canDrawOverlays(this)) return

        val view = OverlayView(this, prefs)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.screenOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

        try {
            windowManager.addView(view, params)
            overlay = view
        } catch (t: Throwable) {
            overlay = null
        }
    }

    private fun detach() {
        val view = overlay ?: return
        overlay = null
        try {
            windowManager.removeView(view)
        } catch (t: Throwable) {
            // view was already gone
        }
    }

    private fun shouldShow(): Boolean {
        if (!prefs.enabled) return false
        if (prefs.uiVisible) return false
        if (!Settings.canDrawOverlays(this)) return false

        val foreground = foregroundPackage()
        if (foreground != null && foreground == packageName) return false
        if (foreground != null && SYSTEM_DIALOG_PACKAGES.contains(foreground)) return false

        if (prefs.perAppEnabled) {
            if (!hasUsageAccess()) return false
            val selected = prefs.selectedPackages
            if (selected.isEmpty()) return false
            if (foreground == null) return false
            return selected.contains(foreground)
        }
        return true
    }

    // --- foreground app detection ---------------------------------------------------------

    private fun foregroundPackage(): String? {
        if (!hasUsageAccess()) return null
        return try {
            val manager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val now = System.currentTimeMillis()
            val events = manager.queryEvents(now - 60_000L, now)
            var lastPackage: String? = null
            var lastStamp = 0L
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                val type = event.eventType
                if (type == UsageEvents.Event.MOVE_TO_FOREGROUND || type == UsageEvents.Event.ACTIVITY_RESUMED) {
                    if (event.timeStamp >= lastStamp) {
                        lastStamp = event.timeStamp
                        lastPackage = event.packageName
                    }
                }
            }
            lastPackage
        } catch (t: Throwable) {
            null
        }
    }

    private fun hasUsageAccess(): Boolean {
        return try {
            val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    android.os.Process.myUid(),
                    packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    android.os.Process.myUid(),
                    packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (t: Throwable) {
            false
        }
    }

    // --- notification ---------------------------------------------------------------------

    private fun ensureForeground() {
        createChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
        foregrounded = true
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Overlay status",
                    NotificationManager.IMPORTANCE_LOW
                )
                channel.setShowBadge(false)
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIcon = Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel)

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        return builder
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("Overlay is on. Touch still works.")
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(openIntent)
            .addAction(Notification.Action.Builder(stopIcon, "Stop", stopIntent).build())
            .build()
    }

    companion object {
        private const val ACTION_START = "com.ahmedmoubasher.privacydisplay.action.START"
        private const val ACTION_STOP = "com.ahmedmoubasher.privacydisplay.action.STOP"
        private const val ACTION_REFRESH = "com.ahmedmoubasher.privacydisplay.action.REFRESH"
        private const val ACTION_UI_VISIBLE = "com.ahmedmoubasher.privacydisplay.action.UI_VISIBLE"
        private const val ACTION_UI_HIDDEN = "com.ahmedmoubasher.privacydisplay.action.UI_HIDDEN"

        private const val CHANNEL_ID = "overlay_status"
        private const val NOTIF_ID = 41
        private const val POLL_MS = 700L

        private val SYSTEM_DIALOG_PACKAGES = setOf(
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.settings",
            "com.google.android.settings"
        )

        fun start(context: Context) {
            val intent = Intent(context, OverlayService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            dispatch(context, ACTION_STOP)
        }

        fun refresh(context: Context) {
            dispatch(context, ACTION_REFRESH)
        }

        fun setUiVisible(context: Context, visible: Boolean) {
            dispatch(context, if (visible) ACTION_UI_VISIBLE else ACTION_UI_HIDDEN)
        }

        private fun dispatch(context: Context, action: String) {
            val intent = Intent(context, OverlayService::class.java).setAction(action)
            try {
                context.startService(intent)
            } catch (e: IllegalStateException) {
                context.startForegroundService(intent)
            }
        }
    }
}
