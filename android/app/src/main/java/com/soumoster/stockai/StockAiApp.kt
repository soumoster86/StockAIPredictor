package com.soumoster.stockai

import android.app.Application
import com.soumoster.stockai.data.AppLock
import com.soumoster.stockai.data.MarketData
import com.soumoster.stockai.data.Preferences
import com.soumoster.stockai.data.RankingsRepository
import com.soumoster.stockai.data.SavedLock
import com.soumoster.stockai.data.TrackRecordRepository
import com.soumoster.stockai.data.httpGet
import java.io.File

class StockAiApp : Application() {
    val preferences by lazy { Preferences(this) }
    val lock by lazy { AppLock(SavedLock(this)) }
    val profilePhoto by lazy { File(filesDir, "profile.jpg") }
    val savedRankings by lazy { File(filesDir, "rankings") }
    val repository by lazy { RankingsRepository(savedRankings, BuildConfig.RANKINGS_URL) }
    val trackRecord by lazy { TrackRecordRepository(savedRankings, BuildConfig.RANKINGS_URL) }
    val market by lazy {
        MarketData(fetch = { httpGet(it, userAgent = "StockAI-Screener/${BuildConfig.VERSION_NAME} (Android)") })
    }
}
