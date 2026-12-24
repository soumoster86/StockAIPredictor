package com.soumoster.stockai.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.soumoster.stockai.data.BIG_MOVE
import com.soumoster.stockai.data.NotificationSettings
import com.soumoster.stockai.notificationsAllowed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationSheet(
    settings: NotificationSettings,
    topPicks: Int,
    onChange: (NotificationSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(notificationsAllowed(context)) }
    var refused by rememberSaveable { mutableStateOf(false) }
    // The settings to apply if the user allows notifications. Saved, because Android can restart
    // the app while its permission dialog is up.
    var waitingForPicks by rememberSaveable { mutableStateOf(false) }
    var waitingForWatchlist by rememberSaveable { mutableStateOf(false) }
    // Permission can also change in Android's settings while the sheet is open.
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

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Notifications", style = MaterialTheme.typography.titleLarge)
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
            Text(
                "The app looks for new rankings about every three hours. Battery saver can delay this.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
