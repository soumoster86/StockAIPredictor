package com.soumoster.stockai

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.soumoster.stockai.data.changesBetween
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException

private const val WORK_NAME = "check-rankings"
private const val MAX_ATTEMPTS = 3

/**
 * Looks for new rankings in the background and notifies about what changed since the copy on the
 * phone. Rankings the user has already seen in the app are the copy on the phone, so they never
 * trigger a notification.
 */
class RankingsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = applicationContext as StockAiApp
        val preferences = app.preferences
        try {
            val update = app.repository.refresh()
            if (update.previous != null && update.isNew) {
                val changes = changesBetween(
                    update.previous, update.current, preferences.filters, preferences.watchlist,
                )
                if (preferences.notifications.picks) notifyNewPicks(app, changes.newPicks)
                if (preferences.notifications.watchlist) notifyWatchlist(app, changes.watchlist)
            }
            Result.success()
        } catch (_: IOException) { // offline, or GitHub is mid-update
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.success()
        } catch (_: JSONException) { // file format changed; retrying soon won't help
            Result.success()
        } catch (_: RuntimeException) {
            Result.success()
        }
    }

    companion object {
        /** Starts, keeps or stops the background check to match the notification settings. */
        fun sync(context: Context, enabled: Boolean) {
            val manager = WorkManager.getInstance(context)
            if (!enabled) {
                manager.cancelUniqueWork(WORK_NAME)
                return
            }
            // Rankings arrive once a day at a varying time. A check is a 1 KB download.
            val request = PeriodicWorkRequestBuilder<RankingsWorker>(3, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .build()
            manager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}
