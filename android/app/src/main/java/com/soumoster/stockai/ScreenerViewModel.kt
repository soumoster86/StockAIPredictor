package com.soumoster.stockai

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.soumoster.stockai.data.Filters
import com.soumoster.stockai.data.MismatchedRankingsException
import com.soumoster.stockai.data.NotificationSettings
import com.soumoster.stockai.data.Rankings
import com.soumoster.stockai.data.Screen
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class LoadError { OFFLINE, UPDATING, UNREADABLE }

data class UiState(
    val rankings: Rankings? = null,
    val screen: Screen? = null,
    val filters: Filters = Filters(),
    val watchlist: Set<String> = emptySet(),
    val notifications: NotificationSettings = NotificationSettings(),
    val loading: Boolean = true,
    val error: LoadError? = null,
)

private const val RECHECK_AFTER_MS = 30 * 60 * 1000L

class ScreenerViewModel(app: Application) : AndroidViewModel(app) {
    private val preferences = (app as StockAiApp).preferences
    private val repository = (app as StockAiApp).repository

    private val _state = MutableStateFlow(
        UiState(
            filters = preferences.filters,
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
            withContext(Dispatchers.IO) { repository.loadCached() }
            repository.rankings.value?.let(::show)
            download()
        }
        // The background check can download newer rankings while the app is open.
        viewModelScope.launch { repository.rankings.collect { if (it != null) show(it) } }
    }

    fun refresh() {
        if (busy) return
        busy = true
        viewModelScope.launch { download() }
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

    fun setNotifications(settings: NotificationSettings) {
        preferences.notifications = settings
        _state.update { it.copy(notifications = settings) }
        RankingsWorker.sync(getApplication(), settings.any)
    }

    fun toggleWatch(symbol: String) {
        _state.update {
            it.copy(watchlist = if (symbol in it.watchlist) it.watchlist - symbol else it.watchlist + symbol)
        }
        preferences.watchlist = _state.value.watchlist
    }
}
