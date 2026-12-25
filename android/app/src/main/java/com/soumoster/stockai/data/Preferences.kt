package com.soumoster.stockai.data

import android.content.Context
import androidx.core.content.edit

data class NotificationSettings(val picks: Boolean = false, val watchlist: Boolean = false) {
    val any: Boolean get() = picks || watchlist
}

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

/** Watchlist, filter, position size and notification settings, stored on the phone. */
class Preferences(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var theme: ThemeMode
        get() = ThemeMode.entries.find { it.name == prefs.getString("theme", null) } ?: ThemeMode.DARK
        set(value) = prefs.edit { putString("theme", value.name) }

    var name: String?
        get() = prefs.getString("profile_name", null)
        set(value) = prefs.edit { putString("profile_name", value) }

    /** Epoch milliseconds; 0 when no backup has been saved. */
    var lastBackup: Long
        get() = prefs.getLong("last_backup", 0)
        set(value) = prefs.edit { putLong("last_backup", value) }

    var watchlist: Set<String>
        get() = prefs.getStringSet("watchlist", null)?.toSet().orEmpty()
        set(value) = prefs.edit { putStringSet("watchlist", value) }

    var notifications: NotificationSettings
        get() = NotificationSettings(
            picks = prefs.getBoolean("notify_picks", false),
            watchlist = prefs.getBoolean("notify_watchlist", false),
        )
        set(value) = prefs.edit {
            putBoolean("notify_picks", value.picks)
            putBoolean("notify_watchlist", value.watchlist)
        }

    var sizing: Sizing
        get() {
            val d = Sizing()
            return Sizing(
                capital = prefs.getLong("capital", d.capital),
                riskPercent = prefs.getFloat("risk_percent", d.riskPercent.toFloat()).toDouble(),
            )
        }
        set(value) = prefs.edit {
            putLong("capital", value.capital)
            putFloat("risk_percent", value.riskPercent.toFloat())
        }

    var filters: Filters
        get() {
            val d = Filters()
            return Filters(
                topPercent = prefs.getInt("top_percent", d.topPercent),
                maxRisk = prefs.getFloat("max_risk", d.maxRisk.toFloat()).toDouble(),
                minTurnoverCr = prefs.getFloat("min_turnover_cr", d.minTurnoverCr.toFloat()).toDouble(),
                skipTightBand = prefs.getBoolean("skip_tight_band", d.skipTightBand),
                requireEdge = prefs.getBoolean("require_edge", d.requireEdge),
                show = prefs.getInt("show", d.show),
            )
        }
        set(value) = prefs.edit {
            putInt("top_percent", value.topPercent)
            putFloat("max_risk", value.maxRisk.toFloat())
            putFloat("min_turnover_cr", value.minTurnoverCr.toFloat())
            putBoolean("skip_tight_band", value.skipTightBand)
            putBoolean("require_edge", value.requireEdge)
            putInt("show", value.show)
        }
}
