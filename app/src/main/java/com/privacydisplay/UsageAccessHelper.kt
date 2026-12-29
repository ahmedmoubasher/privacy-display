package com.privacydisplay
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
object UsageAccessHelper {
    private val PERMISSION_DIALOG_PACKAGES = setOf(
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.samsung.android.permissioncontroller",
        "com.samsung.android.packageinstaller"
    )
    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return if (mode == AppOpsManager.MODE_DEFAULT) {
            // Fallback probe for devices that report MODE_DEFAULT instead of MODE_ALLOWED.
            try {
                val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                    ?: return false
                val now = System.currentTimeMillis()
                val events = usm.queryEvents(now - 60_000L, now)
                events != null
            } catch (_: SecurityException) {
                false
            }
        } else {
            mode == AppOpsManager.MODE_ALLOWED
        }
    }
    /**
     * Returns the most recently resumed package name within [lookbackMs],
     * or null if no activity transition event was found or permission is missing.
     */
    fun getForegroundPackage(context: Context, lookbackMs: Long): String? {
        if (!hasUsageStatsPermission(context)) return null
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return null
        val now = System.currentTimeMillis()
        val events = try {
            usm.queryEvents(now - lookbackMs, now)
        } catch (_: SecurityException) {
            return null
        } ?: return null
        val event = UsageEvents.Event()
        var latestPackage: String? = null
        var latestTime = -1L
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val isResumed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                event.eventType == UsageEvents.Event.ACTIVITY_RESUMED
            } else {
                @Suppress("DEPRECATION")
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            }
            if (isResumed && event.timeStamp >= latestTime && !event.packageName.isNullOrEmpty()) {
                latestTime = event.timeStamp
                latestPackage = event.packageName
            }
        }
        return latestPackage
    }
    fun isPermissionDialogPackage(packageName: String?): Boolean {
        if (packageName.isNullOrEmpty()) return false
        return packageName in PERMISSION_DIALOG_PACKAGES ||
            packageName.contains("permissioncontroller", ignoreCase = true)
    }
}
