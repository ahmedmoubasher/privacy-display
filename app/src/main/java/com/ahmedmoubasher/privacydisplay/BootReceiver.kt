package com.ahmedmoubasher.privacydisplay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * Optional auto-start after a reboot. Off by default; only runs when the user turned it on.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_LOCKED_BOOT_COMPLETED) {
            return
        }
        val prefs = Prefs(context)
        if (!prefs.autoStart || !prefs.enabled) return
        if (!Settings.canDrawOverlays(context)) return
        OverlayService.start(context)
    }
}
