package com.privacydisplay
import android.content.Context
import android.content.SharedPreferences
object Prefs {
    private const val PREFS_NAME = "privacy_display_prefs"
    private const val KEY_OVERLAY_ENABLED = "overlay_enabled"
    private const val KEY_DIM_PERCENT = "dim_percent"
    private const val KEY_PATTERN = "pattern"
    private const val KEY_PATTERN_DENSITY = "pattern_density"
    private const val KEY_START_ON_BOOT = "start_on_boot"
    private const val KEY_PER_APP_ENABLED = "per_app_enabled"
    private const val KEY_SELECTED_PACKAGES = "selected_packages"
    const val MIN_DIM_PERCENT = 0
    const val MAX_DIM_PERCENT = 70
    const val DEFAULT_DIM_PERCENT = 12
    const val MIN_DENSITY = 0
    const val MAX_DENSITY = 100
    const val DEFAULT_DENSITY = 50
    private const val KEY_DEFAULTS_VERSION = "defaults_version"
    private const val DEFAULTS_VERSION = 2
    /**
     * One-time move to the new defaults (12% dim, Fine lines). Without this, a device that already
     * stored the old defaults would keep showing 40% with the coarse grid.
     */
    fun applyDefaultMigrationIfNeeded(context: Context) {
        val stored = prefs(context)
        if (stored.getInt(KEY_DEFAULTS_VERSION, 1) >= DEFAULTS_VERSION) return
        stored.edit()
            .putInt(KEY_DIM_PERCENT, DEFAULT_DIM_PERCENT)
            .putString(KEY_PATTERN, OverlayPattern.FINE_LINES.name)
            .putInt(KEY_DEFAULTS_VERSION, DEFAULTS_VERSION)
            .apply()
    }
    private fun prefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    fun isOverlayEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_OVERLAY_ENABLED, false)
    }
    fun setOverlayEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_OVERLAY_ENABLED, enabled).apply()
    }
    fun getDimPercent(context: Context): Int {
        return prefs(context).getInt(KEY_DIM_PERCENT, DEFAULT_DIM_PERCENT)
            .coerceIn(MIN_DIM_PERCENT, MAX_DIM_PERCENT)
    }
    fun setDimPercent(context: Context, percent: Int) {
        val clamped = percent.coerceIn(MIN_DIM_PERCENT, MAX_DIM_PERCENT)
        prefs(context).edit().putInt(KEY_DIM_PERCENT, clamped).apply()
    }
    fun getPattern(context: Context): OverlayPattern {
        return OverlayPattern.fromName(prefs(context).getString(KEY_PATTERN, OverlayPattern.FINE_LINES.name))
    }
    fun setPattern(context: Context, pattern: OverlayPattern) {
        prefs(context).edit().putString(KEY_PATTERN, pattern.name).apply()
    }
    fun getPatternDensity(context: Context): Int {
        return prefs(context).getInt(KEY_PATTERN_DENSITY, DEFAULT_DENSITY)
            .coerceIn(MIN_DENSITY, MAX_DENSITY)
    }
    fun setPatternDensity(context: Context, density: Int) {
        val clamped = density.coerceIn(MIN_DENSITY, MAX_DENSITY)
        prefs(context).edit().putInt(KEY_PATTERN_DENSITY, clamped).apply()
    }
    fun isStartOnBootEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_START_ON_BOOT, false)
    }
    fun setStartOnBootEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_START_ON_BOOT, enabled).apply()
    }
    fun isPerAppEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_PER_APP_ENABLED, false)
    }
    fun setPerAppEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_PER_APP_ENABLED, enabled).apply()
    }
    fun getSelectedPackages(context: Context): Set<String> {
        // Always return a defensive copy so callers never mutate SharedPreferences' cached set.
        val stored = prefs(context).getStringSet(KEY_SELECTED_PACKAGES, null)
        return if (stored == null) emptySet() else HashSet(stored)
    }
    fun setSelectedPackages(context: Context, packages: Set<String>) {
        prefs(context).edit().putStringSet(KEY_SELECTED_PACKAGES, HashSet(packages)).apply()
    }
}
