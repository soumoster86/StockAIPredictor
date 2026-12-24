package com.soumoster.stockai

import android.app.Application
import com.soumoster.stockai.data.Preferences
import com.soumoster.stockai.data.RankingsRepository
import com.soumoster.stockai.data.TrackRecordRepository
import java.io.File

class StockAiApp : Application() {
    val preferences by lazy { Preferences(this) }
    private val savedRankings by lazy { File(filesDir, "rankings") }
    val repository by lazy { RankingsRepository(savedRankings, BuildConfig.RANKINGS_URL) }
    val trackRecord by lazy { TrackRecordRepository(savedRankings, BuildConfig.RANKINGS_URL) }
}
