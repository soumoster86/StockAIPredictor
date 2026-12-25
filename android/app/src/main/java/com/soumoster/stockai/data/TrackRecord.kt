package com.soumoster.stockai.data

import java.io.File
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class Verdict { AHEAD, BEHIND, TOO_EARLY }

/** Value of ₹100 at the end of [day], following the picks and in the Nifty 500. */
data class CurvePoint(val day: LocalDate, val picks: Double, val nifty: Double)

data class PastPick(
    val symbol: String,
    val name: String,
    val bought: LocalDate,
    /** The day it was sold, or the latest price while [closed] is false. */
    val last: LocalDate,
    val closed: Boolean,
    val result: Double,
    /** The Nifty 500 over the same days. */
    val nifty: Double,
) {
    val ticker: String get() = symbol.substringBeforeLast('.')
}

/** The same result for only the picks one ranking method made. */
data class MethodResult(
    val method: String,
    val firstBuy: LocalDate,
    val last: LocalDate,
    val closed: Int,
    val totalReturn: Double,
    val totalNifty: Double,
)

/** rankings/track_record.json: how past top picks did. Written by track_record.py. */
data class TrackRecord(
    val updatedAt: Instant,
    val firstBuy: LocalDate,
    val topN: Int,
    val holdSessions: Int,
    val totalReturn: Double,
    val totalNifty: Double,
    val verdict: Verdict,
    val closed: Int,
    val open: Int,
    val couldNotBuy: Int,
    val noPrice: Int,
    /** Averages over finished picks; null until one has finished. */
    val averageReturn: Double?,
    val averageNifty: Double?,
    val beatNifty: Double?,
    /** Newest method first. Empty in files made before the ranking changed. */
    val methods: List<MethodResult>,
    val curve: List<CurvePoint>,
    /** Newest first. The oldest may be left out, so this can be shorter than closed + open. */
    val picks: List<PastPick>,
)

fun parseTrackRecord(json: String): TrackRecord {
    val root = JSONObject(json)
    val s = root.getJSONObject("summary")
    fun average(name: String) = s.optDouble(name).takeUnless { it.isNaN() }
    return TrackRecord(
        updatedAt = Instant.parse(root.getString("updated_at")),
        firstBuy = LocalDate.parse(root.getString("first_buy")),
        topN = root.getInt("top_n"),
        holdSessions = root.getInt("hold_sessions"),
        totalReturn = s.getDouble("total_return"),
        totalNifty = s.getDouble("total_nifty"),
        verdict = Verdict.valueOf(s.getString("verdict").uppercase()),
        closed = s.getInt("closed"),
        open = s.getInt("open"),
        couldNotBuy = s.optInt("could_not_buy"),
        noPrice = s.optInt("no_price"),
        averageReturn = average("avg_return"),
        averageNifty = average("avg_nifty"),
        beatNifty = average("beat_nifty"),
        methods = root.optJSONArray("methods")?.let { methods ->
            List(methods.length()) {
                val m = methods.getJSONObject(it)
                MethodResult(
                    method = m.getString("method"),
                    firstBuy = LocalDate.parse(m.getString("first_buy")),
                    last = LocalDate.parse(m.getString("last")),
                    closed = m.getInt("closed"),
                    totalReturn = m.getDouble("total_return"),
                    totalNifty = m.getDouble("total_nifty"),
                )
            }
        }.orEmpty(),
        curve = root.getJSONArray("curve").let { points ->
            require(points.length() > 0) { "empty curve" }
            List(points.length()) {
                val p: JSONArray = points.getJSONArray(it)
                CurvePoint(LocalDate.parse(p.getString(0)), p.getDouble(1), p.getDouble(2))
            }
        },
        picks = root.getJSONArray("picks").let { picks ->
            List(picks.length()) {
                val p = picks.getJSONObject(it)
                PastPick(
                    symbol = p.getString("symbol"),
                    name = p.getString("name"),
                    bought = LocalDate.parse(p.getString("bought")),
                    last = LocalDate.parse(p.getString("last")),
                    closed = p.getBoolean("closed"),
                    result = p.getDouble("return"),
                    nifty = p.getDouble("nifty"),
                )
            }
        },
    )
}

/** Downloads the track record and keeps the last good copy. The functions block. */
class TrackRecordRepository(
    cacheDir: File,
    private val baseUrl: String,
    private val fetch: (String) -> String = { httpGet(it) },
) {
    private val file = File(cacheDir, "track_record.json")
    private val _record = MutableStateFlow<TrackRecord?>(null)
    val record: StateFlow<TrackRecord?> = _record.asStateFlow()

    @Synchronized
    fun loadCached() {
        if (_record.value == null && file.exists()) {
            _record.value = runCatching { parseTrackRecord(file.readText()) }.getOrNull()
        }
    }

    /** Downloads a newer record unless the saved one already covers the [rankings]. */
    @Synchronized
    fun refresh(rankings: Rankings) {
        loadCached()
        val saved = _record.value
        if (saved != null && saved.updatedAt >= rankings.meta.generatedAt) return
        val text = fetch("$baseUrl/${file.name}")
        _record.value = parseTrackRecord(text)
        replaceFile(file, text)
    }
}
