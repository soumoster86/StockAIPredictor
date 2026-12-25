package com.soumoster.stockai.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.soumoster.stockai.R
import com.soumoster.stockai.ScreenerViewModel
import com.soumoster.stockai.SettingsViewModel

enum class Tab(val label: String, val title: String, @param:DrawableRes val icon: Int) {
    PICKS("Top picks", "Top picks", R.drawable.ic_trending_up),
    ALL("All stocks", "All stocks", R.drawable.ic_search),
    WATCHLIST("Watchlist", "Watchlist", R.drawable.ic_star),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StockAiUi(
    requestedTab: Tab?,
    onTabOpened: () -> Unit,
    settings: SettingsViewModel,
    settingsActions: SettingsActions,
    viewModel: ScreenerViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        viewModel.refreshIfOld()
        onPauseOrDispose { }
    }

    var tab by rememberSaveable { mutableStateOf(Tab.PICKS) }
    var openSymbol by rememberSaveable { mutableStateOf<String?>(null) }
    var showTrackRecord by rememberSaveable { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf<Sort?>(null) }
    // Held here so each list keeps its place while a stock is open.
    val picksList = rememberLazyListState()
    val allList = rememberLazyListState()
    val watchList = rememberLazyListState()
    val trackRecordList = rememberLazyListState()

    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            tab = requestedTab
            openSymbol = null
            showTrackRecord = false
            showFilters = false
            showSettings = false
            onTabOpened()
        }
    }

    val rankings = state.rankings
    val screen = state.screen
    val open = openSymbol?.let { rankings?.find(it) }
    // Prices older than the rankings would be a step back, so they are left out.
    val quotes = remember(rankings, state.quotes) {
        state.quotes.filterValues { rankings?.current(it) != null }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.followQuotes() } }
    LaunchedEffect(tab, openSymbol, showTrackRecord, showSettings) {
        val list = when (tab) {
            Tab.PICKS -> picksList
            Tab.ALL -> allList
            Tab.WATCHLIST -> watchList
        }
        when {
            openSymbol != null -> viewModel.setOnScreen(listOfNotNull(openSymbol))
            showTrackRecord || showSettings -> viewModel.setOnScreen(emptyList())
            // Rows are keyed by symbol; headings have other keys.
            else -> snapshotFlow { list.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String } }
                .collect(viewModel::setOnScreen)
        }
    }
    if (open != null && rankings != null && screen != null) {
        BackHandler { openSymbol = null }
        StockDetail(
            stock = open,
            quote = quotes[open.symbol],
            loadHistory = { viewModel.history(open.symbol, it) },
            rankings = rankings,
            screen = screen,
            filters = state.filters,
            watched = open.symbol in state.watchlist,
            onToggleWatch = { viewModel.toggleWatch(open.symbol) },
            sizing = state.sizing,
            onSizing = viewModel::setSizing,
            onBack = { openSymbol = null },
        )
        return
    }

    if (showSettings) {
        BackHandler { showSettings = false }
        SettingsScreen(
            settings = settings,
            actions = settingsActions,
            state = state,
            onNotifications = viewModel::setNotifications,
            onSizing = viewModel::setSizing,
            onRestored = viewModel::reloadPreferences,
            onBack = { showSettings = false },
        )
        return
    }

    val trackRecord = state.trackRecord
    if (showTrackRecord && trackRecord != null) {
        BackHandler { showTrackRecord = false }
        TrackRecordScreen(
            record = trackRecord,
            listState = trackRecordList,
            // A stock that is no longer scored has no page to open.
            onOpen = { if (rankings?.find(it) != null) openSymbol = it },
            onBack = { showTrackRecord = false },
        )
        return
    }

    BackHandler(enabled = tab != Tab.PICKS) { tab = Tab.PICKS }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (settings.name != null || settings.photo != null) {
                        IconButton(onClick = { showSettings = true }) {
                            Avatar(settings.name, settings.photo, 32.dp, description = "Profile and settings")
                        }
                    }
                },
                title = {
                    Column {
                        Text(tab.title)
                        if (rankings != null) {
                            val latest = quotes.values.maxOfOrNull { it.time }
                            Text(
                                "Ranked ${date(rankings.session)}" +
                                    (latest?.let { " · Prices ${timestamp(it)}" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                actions = {
                    if (tab == Tab.PICKS && rankings != null) {
                        IconButton(onClick = { showFilters = true }) {
                            Icon(painterResource(R.drawable.ic_tune), contentDescription = "Filters")
                        }
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(painterResource(R.drawable.ic_settings), contentDescription = "Settings")
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach {
                    NavigationBarItem(
                        selected = tab == it,
                        onClick = { tab = it },
                        icon = { Icon(painterResource(it.icon), contentDescription = null) },
                        label = { Text(it.label) },
                    )
                }
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.loading && rankings != null,
            onRefresh = viewModel::refreshAll,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            when {
                rankings != null && screen != null -> Column(Modifier.fillMaxSize()) {
                    StatusBanner(rankings, state.error)
                    val openStock = { symbol: String -> openSymbol = symbol }
                    when (tab) {
                        Tab.PICKS -> TopPicks(
                            screen, quotes, trackRecord, picksList, openStock,
                            onOpenTrackRecord = {
                                trackRecordList.requestScrollToItem(0)
                                showTrackRecord = true
                            },
                            onEditFilters = { showFilters = true },
                        )
                        Tab.ALL -> AllStocks(
                            rankings, quotes, query, { query = it }, sort ?: defaultSort(rankings), { sort = it }, allList, openStock,
                        )
                        Tab.WATCHLIST -> Watchlist(
                            rankings, quotes, state.watchlist, watchList, openStock, viewModel::toggleWatch,
                        )
                    }
                }
                state.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                else -> FirstLoadFailed(state.error, viewModel::refresh)
            }
        }
    }

    if (showFilters) {
        FilterSheet(
            filters = state.filters,
            matches = screen?.shortlist?.size ?: 0,
            byMomentum = screen?.byMomentum ?: true,
            onChange = viewModel::setFilters,
            onDismiss = { showFilters = false },
        )
    }
}
