package com.soumoster.stockai

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import com.soumoster.stockai.ui.LockHost
import com.soumoster.stockai.ui.SettingsActions
import com.soumoster.stockai.ui.StockAiTheme
import com.soumoster.stockai.ui.StockAiUi
import com.soumoster.stockai.ui.Tab
import com.soumoster.stockai.ui.isDark
import java.time.LocalDate

/** A FragmentActivity because the fingerprint prompt needs one. */
class MainActivity : FragmentActivity() {
    /** Tab a tapped notification asked for, until the UI has switched to it. */
    private var requestedTab by mutableStateOf<Tab?>(null)
    private val lock get() = (application as StockAiApp).lock

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // After a rotation the same intent is delivered again, but the user may have moved on. Only
        // a tab still waiting for the app to be unlocked counts.
        requestedTab = if (savedInstanceState == null) tabFrom(intent.getStringExtra(EXTRA_TAB))
        else tabFrom(savedInstanceState.getString(EXTRA_TAB))
        setContent {
            val settings: SettingsViewModel = viewModel()
            // Above the lock, which removes the screens under it: the app can lock while a picker
            // is open, and the result still has to arrive.
            val photo = rememberLauncherForActivityResult(PickVisualMedia()) { if (it != null) settings.setPhoto(it) }
            val save = rememberLauncherForActivityResult(CreateDocument("application/json")) {
                if (it != null) settings.saveBackup(it)
            }
            val open = rememberLauncherForActivityResult(OpenDocument()) { if (it != null) settings.openBackup(it) }
            fun launch(start: () -> Unit) = try {
                lock.openingPicker()
                start()
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(this, "No app on this phone can do that.", Toast.LENGTH_LONG).show()
            }
            val actions = SettingsActions(
                pickPhoto = { launch { photo.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) } },
                saveBackup = { launch { save.launch("stockai-backup-${LocalDate.now()}.json") } },
                // Some file apps label JSON as something else.
                openBackup = { launch { open.launch(arrayOf("*/*")) } },
            )

            val dark = isDark(settings.theme)
            LaunchedEffect(dark) {
                val bars = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }
            StockAiTheme(dark) {
                LockHost(lock, this) {
                    StockAiUi(requestedTab, onTabOpened = { requestedTab = null }, settings, actions)
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(EXTRA_TAB, requestedTab?.name)
    }

    override fun onStart() {
        super.onStart()
        lock.returned()
    }

    override fun onStop() {
        super.onStop()
        // Turning the phone restarts the activity without leaving the app.
        if (!isChangingConfigurations) lock.left()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        requestedTab = tabFrom(intent.getStringExtra(EXTRA_TAB))
    }

    private fun tabFrom(name: String?): Tab? = Tab.entries.find { it.name == name }

    companion object {
        const val EXTRA_TAB = "tab"
    }
}
