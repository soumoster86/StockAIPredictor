package com.soumoster.stockai

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.soumoster.stockai.data.ChartRange
import com.soumoster.stockai.data.Filters
import com.soumoster.stockai.data.MismatchedRankingsException
import com.soumoster.stockai.data.NotificationSettings
import com.soumoster.stockai.data.PriceHistory
import com.soumoster.stockai.data.Quote
import com.soumoster.stockai.data.Rankings
import com.soumoster.stockai.data.Screen
import com.soumoster.stockai.data.Sizing
import com.soumoster.stockai.data.TrackRecord
import com.soumoster.stockai.data.isMarketOpen
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class LoadError { OFFLINE, UPDATING, UNREADABLE }

data class UiState(
    val rankings: Rankings? = null,
    val screen: Screen? = null,
    /** Null until one has been downloaded; the app works without it. */
    val trackRecord: TrackRecord? = null,
    val filters: Filters = Filters(),
    val sizing: Sizing = Sizing(),
    val watchlist: Set<String> = emptySet(),
    val notifications: NotificationSettings = NotificationSettings(),
    /** Latest prices of stocks that have been on screen, by symbol. */
    val quotes: Map<String, Quote> = emptyMap(),
    val loading: Boolean = true,
    val error: LoadError? = null,
)

private const val RECHECK_AFTER_MS = 30 * 60 * 1000L

private const val QUOTES_EVERY_MS = 60 * 1000L
/** While the market is closed, or after Yahoo refused or couldn't be reached. */
private const val QUOTES_EVERY_IDLE_MS = 10 * 60 * 1000L
private const val QUOTES_RETRY_MS = 2 * 60 * 1000L
/** Wait for scrolling to pause before asking for prices. */
private const val SCROLL_PAUSE_MS = 400L

class ScreenerViewModel(app: Application) : AndroidViewModel(app) {
    private val preferences = (app as StockAiApp).preferences
    private val repository = (app as StockAiApp).repository
    private val trackRecord = (app as StockAiApp).trackRecord
    private val market = (app as StockAiApp).market

    private val onScreen = MutableStateFlow<List<String>>(emptyList())
    private val quotedAt = HashMap<String, Long>()
    private var quotesFailedAt: Long? = null

    private val _state = MutableStateFlow(
        UiState(
            filters = preferences.filters,
            sizing = preferences.sizing,
            watchlist = preferences.watchlist,
            notifications = preferences.notifications,
        ),
    )
    val state = _state.asStateFlow()

    private var lastSuccess: Long? = null
    private var busy = true

    init {
        RankingsWorker.sync(app, preferences.notifications.any)
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repository.loadCached()
                trackRecord.loadCached()
            }
            repository.rankings.value?.let(::show)
            download()
        }
        // The background check can download newer rankings while the app is open.
        viewModelScope.launch { repository.rankings.collect { if (it != null) show(it) } }
        viewModelScope.launch {
            trackRecord.record.collect { record -> _state.update { it.copy(trackRecord = record) } }
        }
    }

    fun refresh() {
        if (busy) return
        busy = true
        viewModelScope.launch { download() }
    }

    /** The user asked: get prices again too, however recent they are. */
    fun refreshAll() {
        refresh()
        quotedAt.clear()
        quotesFailedAt = null
        viewModelScope.launch { updateQuotes(onScreen.value) }
    }

    /** Called whenever the app comes to the foreground. */
    fun refreshIfOld() {
        val last = lastSuccess
        if (last == null || SystemClock.elapsedRealtime() - last > RECHECK_AFTER_MS) refresh()
    }

    private suspend fun download() {
        _state.update { it.copy(loading = true) }
        val error = try {
            show(withContext(Dispatchers.IO) { repository.refresh() }.current)
            lastSuccess = SystemClock.elapsedRealtime()
            null
        } catch (_: MismatchedRankingsException) {
            LoadError.UPDATING
        } catch (_: IOException) {
            LoadError.OFFLINE
        } catch (_: RuntimeException) { // JSON or number format changed
            LoadError.UNREADABLE
        } catch (_: org.json.JSONException) {
            LoadError.UNREADABLE
        }
        _state.update { it.copy(loading = false, error = error) }
        busy = false
        if (error == null) downloadTrackRecord()
    }

    /** An extra: if it fails, the saved record stays and the next refresh tries again. */
    private fun downloadTrackRecord() {
        val rankings = repository.rankings.value ?: return
        viewModelScope.launch(Dispatchers.IO) { runCatching { trackRecord.refresh(rankings) } }
    }

    private fun show(rankings: Rankings) = _state.update {
        if (it.rankings === rankings) it
        else it.copy(rankings = rankings, screen = Screen(rankings.stocks, it.filters))
    }

    fun setFilters(filters: Filters) {
        preferences.filters = filters
        _state.update { state ->
            state.copy(
                filters = filters,
                screen = state.rankings?.let { Screen(it.stocks, filters) },
            )
        }
    }

    fun setSizing(sizing: Sizing) {
        preferences.sizing = sizing
        _state.update { it.copy(sizing = sizing) }
    }

    fun setNotifications(settings: NotificationSettings) {
        preferences.notifications = settings
        _state.update { it.copy(notifications = settings) }
        RankingsWorker.sync(getApplication(), settings.any)
    }

    /** A backup was restored: take everything from the saved settings again. */
    fun reloadPreferences() {
        _state.update { it.copy(watchlist = preferences.watchlist, sizing = preferences.sizing) }
        setFilters(preferences.filters)
        setNotifications(preferences.notifications)
    }

    fun setOnScreen(symbols: List<String>) {
        onScreen.value = symbols
    }

    /** Keeps the prices of the stocks on screen up to date. Runs until cancelled. */
    suspend fun followQuotes() = onScreen.collectLatest { symbols ->
        delay(SCROLL_PAUSE_MS)
        while (symbols.isNotEmpty()) {
            updateQuotes(symbols)
            delay(QUOTES_EVERY_MS)
        }
    }

    private suspend fun updateQuotes(symbols: List<String>) {
        val now = SystemClock.elapsedRealtime()
        quotesFailedAt?.let { if (now - it < QUOTES_RETRY_MS) return }
        val every = if (isMarketOpen(Instant.now())) QUOTES_EVERY_MS else QUOTES_EVERY_IDLE_MS
        // The check runs on the same rhythm as the limit, so allow for it firing a moment early.
        val due = symbols.filter { s -> quotedAt[s].let { it == null || now - it > every - 5_000 } }
        if (due.isEmpty()) return
        val quotes = withContext(Dispatchers.IO) { runCatching { market.quotes(due) }.getOrNull() }
        if (quotes == null) {
            quotesFailedAt = now
            return
        }
        quotesFailedAt = null
        due.forEach { quotedAt[it] = now }
        _state.update { it.copy(quotes = it.quotes + quotes) }
    }

    /** Null when Yahoo can't be reached or has no history for the stock. */
    suspend fun history(symbol: String, range: ChartRange): PriceHistory? =
        withContext(Dispatchers.IO) { runCatching { market.history(symbol, range) }.getOrNull() }

    fun toggleWatch(symbol: String) {
        _state.update {
            it.copy(watchlist = if (symbol in it.watchlist) it.watchlist - symbol else it.watchlist + symbol)
        }
        preferences.watchlist = _state.value.watchlist
    }
}
