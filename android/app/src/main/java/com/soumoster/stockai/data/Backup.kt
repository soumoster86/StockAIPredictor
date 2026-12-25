package com.soumoster.stockai.data

import java.io.IOException
import java.util.Base64
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Larger than any backup this app makes. */
const val BACKUP_MAX_BYTES = 1_000_000

private const val APP = "stockai-screener"
private const val VERSION = 1

/** Everything the user has set, except the app lock: that belongs to one phone. */
class Backup(
    val watchlist: Set<String>,
    val filters: Filters,
    val sizing: Sizing,
    val notifications: NotificationSettings,
    val theme: ThemeMode,
    val name: String?,
    val photo: ByteArray?,
)

fun Backup.toJson(): String = JSONObject()
    .put("app", APP)
    .put("version", VERSION)
    .put("watchlist", JSONArray(watchlist.sorted()))
    .put(
        "filters",
        JSONObject()
            .put("topPercent", filters.topPercent)
            .put("maxRisk", filters.maxRisk)
            .put("minTurnoverCr", filters.minTurnoverCr)
            .put("skipTightBand", filters.skipTightBand)
            .put("requireEdge", filters.requireEdge)
            .put("show", filters.show),
    )
    .put("sizing", JSONObject().put("capital", sizing.capital).put("riskPercent", sizing.riskPercent))
    .put("notifications", JSONObject().put("picks", notifications.picks).put("watchlist", notifications.watchlist))
    .put("theme", theme.name)
    .put(
        "profile",
        JSONObject().put("name", name).put("photo", photo?.let { Base64.getEncoder().encodeToString(it) }),
    )
    .toString(2)

/** Fails on a file this app didn't write. Values out of range are pulled back into it. */
fun parseBackup(text: String): Backup {
    val root = try {
        JSONObject(text)
    } catch (_: JSONException) {
        throw IOException("That file is not a backup from this app.")
    }
    if (root.optString("app") != APP) throw IOException("That file is not a backup from this app.")
    if (root.optInt("version") > VERSION) throw IOException("That backup is from a newer version of the app.")
    fun part(name: String) = root.optJSONObject(name) ?: JSONObject()
    fun JSONObject.number(name: String, default: Double, range: ClosedFloatingPointRange<Double>) =
        optDouble(name, default).let { if (it.isFinite()) it.coerceIn(range) else default }

    val f = part("filters")
    val s = part("sizing")
    val n = part("notifications")
    val p = part("profile")
    val filters = Filters()
    val sizing = Sizing()
    return Backup(
        watchlist = root.optJSONArray("watchlist")?.let { list ->
            (0 until list.length()).mapNotNull { (list.opt(it) as? String)?.trim()?.ifEmpty { null } }.toSet()
        }.orEmpty(),
        filters = Filters(
            topPercent = f.optInt("topPercent", filters.topPercent).coerceIn(1, 20),
            maxRisk = f.number("maxRisk", filters.maxRisk, 3.0..10.0),
            minTurnoverCr = f.number("minTurnoverCr", filters.minTurnoverCr, 0.0..100.0),
            skipTightBand = f.optBoolean("skipTightBand", filters.skipTightBand),
            requireEdge = f.optBoolean("requireEdge", filters.requireEdge),
            show = f.optInt("show", filters.show).coerceIn(3, 20),
        ),
        sizing = Sizing(
            capital = s.optLong("capital", sizing.capital).coerceIn(1, MAX_CAPITAL),
            riskPercent = s.number("riskPercent", sizing.riskPercent, 0.25..3.0),
        ),
        notifications = NotificationSettings(n.optBoolean("picks"), n.optBoolean("watchlist")),
        theme = ThemeMode.entries.find { it.name == root.optString("theme") } ?: ThemeMode.DARK,
        name = if (p.isNull("name")) null else profileName(p.optString("name")),
        photo = if (p.isNull("photo")) null else {
            runCatching { Base64.getDecoder().decode(p.optString("photo")) }.getOrNull()?.takeIf { it.isNotEmpty() }
        },
    )
}
