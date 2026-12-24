package com.soumoster.stockai

import android.app.Application
import com.soumoster.stockai.data.Preferences
import com.soumoster.stockai.data.RankingsRepository
import java.io.File

class StockAiApp : Application() {
    val preferences by lazy { Preferences(this) }
    val repository by lazy {
        RankingsRepository(File(filesDir, "rankings"), BuildConfig.RANKINGS_URL)
    }
}
