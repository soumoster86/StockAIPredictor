package com.soumoster.stockai

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.soumoster.stockai.ui.StockAiTheme
import com.soumoster.stockai.ui.StockAiUi
import com.soumoster.stockai.ui.Tab

class MainActivity : ComponentActivity() {
    /** Tab a tapped notification asked for, until the UI has switched to it. */
    private var requestedTab by mutableStateOf<Tab?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val dark = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = dark, navigationBarStyle = dark)
        super.onCreate(savedInstanceState)
        // After a rotation the same intent is delivered again; the user may have moved on.
        if (savedInstanceState == null) requestedTab = tabFrom(intent)
        setContent {
            StockAiTheme { StockAiUi(requestedTab, onTabOpened = { requestedTab = null }) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        requestedTab = tabFrom(intent)
    }

    private fun tabFrom(intent: Intent): Tab? {
        val name = intent.getStringExtra(EXTRA_TAB)
        return Tab.entries.find { it.name == name }
    }

    companion object {
        const val EXTRA_TAB = "tab"
    }
}
