package com.ahmedmoubasher.privacydisplay

import android.content.Context
import android.content.SharedPreferences

/**
 * All app settings live in one SharedPreferences file. Nothing leaves the device.
 */
class Prefs(context: Context) {

    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = sp.getBoolean(KEY_ENABLED, false)
        set(value) = sp.edit().putBoolean(KEY_ENABLED, value).apply()

    var serviceRunning: Boolean
        get() = sp.getBoolean(KEY_RUNNING, false)
        set(value) = sp.edit().putBoolean(KEY_RUNNING, value).apply()

    var uiVisible: Boolean
        get() = sp.getBoolean(KEY_UI, false)
        set(value) = sp.edit().putBoolean(KEY_UI, value).apply()

    var dimPercent: Int
        get() = sp.getInt(KEY_DIM, 35).coerceIn(0, 70)
        set(value) = sp.edit().putInt(KEY_DIM, value.coerceIn(0, 70)).apply()

    var pattern: Int
        get() = sp.getInt(KEY_PATTERN, PATTERN_GRID).coerceIn(0, PATTERN_COUNT - 1)
        set(value) = sp.edit().putInt(KEY_PATTERN, value.coerceIn(0, PATTERN_COUNT - 1)).apply()

    var density: Int
        get() = sp.getInt(KEY_DENSITY, 5).coerceIn(1, 10)
        set(value) = sp.edit().putInt(KEY_DENSITY, value.coerceIn(1, 10)).apply()

    var perAppEnabled: Boolean
        get() = sp.getBoolean(KEY_PER_APP, false)
        set(value) = sp.edit().putBoolean(KEY_PER_APP, value).apply()

    var autoStart: Boolean
        get() = sp.getBoolean(KEY_AUTO_START, false)
        set(value) = sp.edit().putBoolean(KEY_AUTO_START, value).apply()

    val selectedPackages: Set<String>
        get() = sp.getStringSet(KEY_APPS, emptySet())?.toHashSet() ?: HashSet()

    fun setPackageSelected(pkg: String, selected: Boolean) {
        val current = selectedPackages.toMutableSet()
        if (selected) current.add(pkg) else current.remove(pkg)
        sp.edit().putStringSet(KEY_APPS, current).apply()
    }

    companion object {
        const val FILE = "privacy_display"

        private const val KEY_ENABLED = "enabled"
        private const val KEY_RUNNING = "service_running"
        private const val KEY_UI = "ui_visible"
        private const val KEY_DIM = "dim_percent"
        private const val KEY_PATTERN = "pattern"
        private const val KEY_DENSITY = "density"
        private const val KEY_PER_APP = "per_app"
        private const val KEY_AUTO_START = "auto_start"
        private const val KEY_APPS = "selected_apps"

        const val PATTERN_NONE = 0
        const val PATTERN_GRID = 1
        const val PATTERN_DOTS = 2
        const val PATTERN_DIAGONAL = 3
        const val PATTERN_HEXAGON = 4
        const val PATTERN_COUNT = 5
    }
}
