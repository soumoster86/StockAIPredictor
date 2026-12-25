package com.soumoster.stockai.data

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The two rankings files are from different nightly runs: GitHub is mid-update. */
class MismatchedRankingsException : IOException("Rankings are being updated")

class Update(val previous: Rankings?, val current: Rankings) {
    val isNew: Boolean get() = previous?.meta != current.meta
}

/**
 * Downloads the nightly rankings and keeps the last good copy for offline use. One instance is
 * shared by the screens and the background check. The functions block, so call them off the main
 * thread.
 */
class RankingsRepository(
    cacheDir: File,
    private val baseUrl: String,
    private val fetch: (String) -> String = { httpGet(it) },
) {
    private val csvFile = File(cacheDir, "rankings_latest.csv")
    private val metaFile = File(cacheDir, "rankings_meta.json")

    private val _rankings = MutableStateFlow<Rankings?>(null)

    /** Newest rankings loaded so far; null until [loadCached] or [refresh] finds some. */
    val rankings: StateFlow<Rankings?> = _rankings.asStateFlow()

    /** Reads the saved copy, if there is a readable one and nothing is loaded yet. */
    @Synchronized
    fun loadCached() {
        if (_rankings.value != null || !csvFile.exists() || !metaFile.exists()) return
        try {
            _rankings.value = rankings(parseMeta(metaFile.readText()), parseRankings(csvFile.readText()))
        } catch (_: Exception) {
            // Damaged copy: carry on as if there were none, and download again.
        }
    }

    /** Gets the rankings from GitHub, skipping the large CSV when there is nothing newer. */
    @Synchronized
    fun refresh(): Update {
        loadCached()
        val previous = _rankings.value
        val metaText = fetch("$baseUrl/${metaFile.name}")
        val meta = parseMeta(metaText)
        if (previous != null && meta == previous.meta) return Update(previous, previous)

        val csvText = fetch("$baseUrl/${csvFile.name}")
        val stocks = parseRankings(csvText)
        if (stocks.isEmpty() || stocks.size != meta.scored) throw MismatchedRankingsException()

        // Metadata last: an interrupted save leaves old metadata, so the next refresh retries.
        replaceFile(csvFile, csvText)
        replaceFile(metaFile, metaText)
        val current = rankings(meta, stocks)
        _rankings.value = current
        return Update(previous, current)
    }

    private fun rankings(meta: RankingsMeta, rows: List<Stock>) =
        Rankings(meta, rows.distinctBy { it.symbol })
}

/** Writes [text] to [target] in one step, so a crash can't leave half a file. */
internal fun replaceFile(target: File, text: String) {
    target.parentFile?.mkdirs()
    val temp = File(target.path + ".tmp")
    temp.writeText(text)
    Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
}

internal fun httpGet(url: String, userAgent: String? = null): String {
    val connection = URL(url).openConnection() as HttpURLConnection
    // Applies to each of the server's addresses in turn. Some networks can't reach all of them,
    // so give up on a dead one quickly.
    connection.connectTimeout = 4_000
    connection.readTimeout = 30_000
    if (userAgent != null) connection.setRequestProperty("User-Agent", userAgent)
    try {
        val code = connection.responseCode
        if (code != HttpURLConnection.HTTP_OK) throw IOException("Server returned HTTP $code")
        return connection.inputStream.bufferedReader().use { it.readText() }
    } finally {
        connection.disconnect()
    }
}
