package com.soumoster.stockai.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.soumoster.stockai.data.BIG_MOVE
import com.soumoster.stockai.data.NotificationSettings
import com.soumoster.stockai.notificationsAllowed
import com.soumoster.stockai.notifyTest

@Composable
fun NotificationControls(settings: NotificationSettings, topPicks: Int, onChange: (NotificationSettings) -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(notificationsAllowed(context)) }
    var refused by rememberSaveable { mutableStateOf(false) }
    // The settings to apply if the user allows notifications. Saved, because Android can restart
    // the app while its permission dialog is up.
    var waitingForPicks by rememberSaveable { mutableStateOf(false) }
    var waitingForWatchlist by rememberSaveable { mutableStateOf(false) }
    // Permission can also change in Android's settings while this is open.
    LifecycleResumeEffect(Unit) {
        allowed = notificationsAllowed(context)
        onPauseOrDispose { }
    }
    val permission = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        allowed = granted
        refused = !granted
        if (granted) onChange(NotificationSettings(waitingForPicks, waitingForWatchlist))
    }

    fun change(new: NotificationSettings) {
        val turningOn = (new.picks && !settings.picks) || (new.watchlist && !settings.watchlist)
        when {
            !turningOn || allowed -> onChange(new)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                waitingForPicks = new.picks
                waitingForWatchlist = new.watchlist
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            else -> refused = true
        }
    }

    if (!allowed && (refused || settings.any)) {
        Text(
            "Android is blocking notifications for this app.",
            style = MaterialTheme.typography.bodyLarge,
            color = Amber,
        )
        Button(onClick = {
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
            )
        }) { Text("Open Android settings") }
    }
    LabeledSwitch(
        label = "New top picks",
        detail = "When a stock enters your top $topPicks. Expect this most trading days: " +
            "the list often changes overnight.",
        checked = settings.picks,
        onChange = { change(settings.copy(picks = it)) },
    )
    LabeledSwitch(
        label = "Watchlist changes",
        detail = "When a starred stock joins or leaves the shortlist, or moves " +
            "${percent(BIG_MOVE, 0)} or more in a day.",
        checked = settings.watchlist,
        onChange = { change(settings.copy(watchlist = it)) },
    )
    if (allowed) {
        OutlinedButton(onClick = { notifyTest(context) }, modifier = Modifier.fillMaxWidth()) {
            Text("Send a test notification")
        }
    }
    SettingsNote("The app looks for new rankings about every three hours. Battery saver can delay this.")
}
