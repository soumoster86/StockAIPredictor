package com.soumoster.stockai

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.soumoster.stockai.data.ShortlistChange
import com.soumoster.stockai.data.Stock
import com.soumoster.stockai.data.WatchlistChange
import com.soumoster.stockai.ui.Gain
import com.soumoster.stockai.ui.Tab
import com.soumoster.stockai.ui.money
import com.soumoster.stockai.ui.decimal
import com.soumoster.stockai.ui.percent
import kotlin.math.abs

private enum class Channel(val id: String, val label: String, val tab: Tab) {
    PICKS("top_picks", "New top picks", Tab.PICKS),
    WATCHLIST("watchlist", "Watchlist changes", Tab.WATCHLIST),
}

fun notificationsAllowed(context: Context): Boolean =
    NotificationManagerCompat.from(context).areNotificationsEnabled()

fun notifyNewPicks(context: Context, picks: List<Stock>) {
    if (picks.isEmpty()) return
    post(
        context, Channel.PICKS,
        title = if (picks.size == 1) "New top pick: ${picks[0].ticker}" else "${picks.size} new top picks",
        summary = picks.joinToString { it.ticker },
        lines = picks.map { "${it.ticker}: ${it.money(it.price)}, " +
            (it.momentum?.let { m -> "momentum ${decimal(m, 0)}" } ?: "${percent(it.probability)} chance") +
            (if (it.sellFlag) ", SELL flag" else "") },
    )
}

fun notifyTest(context: Context) = post(
    context, Channel.PICKS,
    title = "Notifications are working",
    summary = "New top picks will look like this.",
    lines = listOf("New top picks will look like this."),
)

fun notifyWatchlist(context: Context, changes: List<WatchlistChange>) {
    if (changes.isEmpty()) return
    val lines = changes.map(WatchlistChange::describe)
    post(
        context, Channel.WATCHLIST,
        title = if (changes.size == 1) "Watchlist change" else "${changes.size} watchlist changes",
        summary = if (changes.size == 1) lines[0] else changes.joinToString { it.stock.ticker },
        lines = lines,
    )
}

/** "SUZLON: joined the shortlist, down 5.2% to ₹31.30" */
internal fun WatchlistChange.describe(): String = stock.ticker + ": " + listOfNotNull(
    when (shortlist) {
        ShortlistChange.JOINED -> "joined the shortlist"
        ShortlistChange.LEFT -> "left the shortlist"
        null -> null
    },
    bigMove?.let { "${if (it > 0) "up" else "down"} ${percent(abs(it))} to ${stock.money(stock.price)}" },
).joinToString()

@SuppressLint("MissingPermission") // notificationsAllowed covers the Android 13+ permission
private fun post(context: Context, channel: Channel, title: String, summary: String, lines: List<String>) {
    if (!notificationsAllowed(context)) return
    val manager = NotificationManagerCompat.from(context)
    manager.createNotificationChannel(
        NotificationChannelCompat.Builder(channel.id, NotificationManagerCompat.IMPORTANCE_DEFAULT)
            .setName(channel.label)
            .build(),
    )
    val open = Intent(context, MainActivity::class.java)
        .putExtra(MainActivity.EXTRA_TAB, channel.tab.name)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    val notification = NotificationCompat.Builder(context, channel.id)
        .setSmallIcon(R.drawable.ic_trending_up)
        .setColor(Gain.toArgb())
        .setContentTitle(title)
        .setContentText(summary)
        .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
        .setContentIntent(
            PendingIntent.getActivity(
                context, channel.ordinal, open,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
        .setAutoCancel(true)
        .build()
    manager.notify(channel.ordinal, notification)
}
