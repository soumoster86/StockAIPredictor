package com.soumoster.stockai.ui

import android.os.Build
import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.soumoster.stockai.BuildConfig
import com.soumoster.stockai.R
import com.soumoster.stockai.SettingsViewModel
import com.soumoster.stockai.StockAiApp
import com.soumoster.stockai.UiState
import com.soumoster.stockai.data.LockAction
import com.soumoster.stockai.data.LockDelay
import com.soumoster.stockai.data.NotificationSettings
import com.soumoster.stockai.data.PROFILE_NAME_MAX
import com.soumoster.stockai.data.Sizing
import com.soumoster.stockai.data.ThemeMode
import com.soumoster.stockai.data.initials
import com.soumoster.stockai.data.profileName
import java.time.Instant

/** Screens outside the app. The activity opens them, so their results survive the lock screen. */
class SettingsActions(val pickPhoto: () -> Unit, val saveBackup: () -> Unit, val openBackup: () -> Unit)

/** Cards that each sum up their setting in a line and open to change it, as in ExpensePocket. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: SettingsViewModel,
    actions: SettingsActions,
    state: UiState,
    onNotifications: (NotificationSettings) -> Unit,
    onSizing: (Sizing) -> Unit,
    onRestored: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()
                .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ProfileGroup(settings, actions.pickPhoto)
            SettingsGroup("Appearance", settings.theme.label, R.drawable.ic_palette) {
                ThemePicker(settings.theme, settings::changeTheme)
                SettingsNote("System follows your phone's dark theme setting.")
            }
            SecurityGroup()
            SettingsGroup("Notifications", notificationSummary(state.notifications), R.drawable.ic_notifications) {
                NotificationControls(state.notifications, state.filters.show, onNotifications)
            }
            SettingsGroup(
                "Trading capital",
                "${wholeRupees(state.sizing.capital.toDouble())} · risk ${decimal(state.sizing.riskPercent, 2)}% per trade",
                R.drawable.ic_wallet,
            ) {
                SizingInputs(state.sizing, onSizing)
                SettingsNote("Used to work out how many shares to buy on each stock's page.")
            }
            BackupGroup(settings, actions)
            StorageGroup(settings, state)
            SettingsGroup("Privacy", "On your phone. No account or ads", R.drawable.ic_privacy) {
                Text(
                    "Your watchlist, capital, profile and settings stay on this phone, in backups you save, and in " +
                        "your phone's own Google backup if that is on. There are no ads or analytics.\n\n" +
                        "The app downloads rankings from GitHub, and asks Yahoo Finance for prices of the stocks you look at.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            AboutGroup()
        }
    }
    val picked = settings.picked
    if (picked != null) {
        AlertDialog(
            onDismissRequest = settings::forgetPicked,
            title = { Text("Restore this backup?") },
            text = {
                val stocks = if (picked.watchlist.size == 1) "1 starred stock" else "${picked.watchlist.size} starred stocks"
                Text("It has $stocks. It replaces your watchlist, filters, capital, notifications, theme and profile.")
            },
            confirmButton = { TextButton(onClick = { settings.restorePicked(onRestored) }) { Text("Restore") } },
            dismissButton = { TextButton(onClick = settings::forgetPicked) { Text("Cancel") } },
        )
    }
}

private fun notificationSummary(n: NotificationSettings): String = when {
    n.picks && n.watchlist -> "New top picks and watchlist changes"
    n.picks -> "New top picks"
    n.watchlist -> "Watchlist changes"
    else -> "Off"
}

@Composable
private fun ProfileGroup(settings: SettingsViewModel, onPickPhoto: () -> Unit) {
    val saved = settings.name
    val photo = settings.photo
    var typed by rememberSaveable(saved) { mutableStateOf(saved.orEmpty()) }
    val changed = profileName(typed) != saved
    val focus = LocalFocusManager.current
    fun save() {
        focus.clearFocus()
        settings.changeName(typed)
    }
    SettingsGroup(
        "Profile",
        saved ?: if (photo == null) "Add your name and photo" else "Add your name",
        R.drawable.ic_person,
        leading = if (saved == null && photo == null) null else ({ Avatar(saved, photo, 44.dp) }),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Avatar(saved, photo, 72.dp)
            Column(Modifier.weight(1f)) {
                OutlinedButton(onClick = onPickPhoto, modifier = Modifier.fillMaxWidth()) {
                    Text(if (photo == null) "Choose photo" else "Change photo")
                }
                if (photo != null) {
                    TextButton(onClick = settings::removePhoto, modifier = Modifier.fillMaxWidth()) {
                        Text("Remove photo", color = Loss)
                    }
                }
            }
        }
        OutlinedTextField(
            value = typed,
            onValueChange = { typed = it.take(PROFILE_NAME_MAX) },
            label = { Text("Name") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }),
            trailingIcon = if (changed) ({ TextButton(onClick = ::save) { Text("Save") } }) else null,
            modifier = Modifier.fillMaxWidth(),
        )
        SettingsNote("Shown at the top of the app. Never sent anywhere.")
    }
}

@Composable
private fun SecurityGroup() {
    val lock = (LocalContext.current.applicationContext as StockAiApp).lock
    val ask = LocalLockPrompt.current
    SettingsGroup(
        "Security",
        if (lock.enabled) "App lock on · ${lock.delay.label.lowercase()}" else "App lock is off",
        R.drawable.ic_fingerprint,
    ) {
        LabeledSwitch(
            label = "App lock",
            detail = "Ask for your fingerprint or phone PIN to open the app.",
            checked = lock.enabled,
            onChange = { ask(if (it) LockAction.TURN_ON else LockAction.TURN_OFF) },
        )
        lock.problem?.let { SettingsNote(it, Loss) }
        if (lock.enabled) {
            Text("Lock again when you leave", style = MaterialTheme.typography.titleSmall)
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LockDelay.entries.forEach {
                    FilterChip(selected = lock.delay == it, onClick = { lock.changeDelay(it) }, label = { Text(it.label) })
                }
            }
            SettingsNote("Screenshots are blocked while app lock is on.")
        }
    }
}

@Composable
private fun BackupGroup(settings: SettingsViewModel, actions: SettingsActions) {
    SettingsGroup(
        "Backup & restore",
        if (settings.lastBackup == 0L) "No backup saved yet"
        else "Last backup: ${timestamp(Instant.ofEpochMilli(settings.lastBackup))}",
        R.drawable.ic_backup,
    ) {
        SettingsNote(
            "A backup is one file with your watchlist, filters, capital, notifications, theme and profile. " +
                "It isn't encrypted. App lock isn't included.",
        )
        Button(onClick = actions.saveBackup, modifier = Modifier.fillMaxWidth()) { Text("Save a backup") }
        OutlinedButton(onClick = actions.openBackup, modifier = Modifier.fillMaxWidth()) { Text("Restore from a file") }
    }
}

@Composable
private fun StorageGroup(settings: SettingsViewModel, state: UiState) {
    val context = LocalContext.current
    val bytes by produceState<Long?>(null, state.rankings) { value = settings.savedSize() }
    val size = bytes?.let { Formatter.formatShortFileSize(context, it) } ?: MISSING
    SettingsGroup("Storage", "$size on this phone", R.drawable.ic_storage) {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val fill = Modifier.weight(1f).fillMaxHeight()
            Surface(fill, RoundedCornerShape(12.dp), MaterialTheme.colorScheme.surfaceContainerHigh) {
                Stat(wholeNumber((state.rankings?.stocks?.size ?: 0).toDouble()), "stocks")
            }
            Surface(fill, RoundedCornerShape(12.dp), MaterialTheme.colorScheme.surfaceContainerHigh) {
                Stat(size, "space used")
            }
        }
        SettingsNote(
            state.rankings?.let { "Rankings made ${timestamp(it.meta.generatedAt)}, kept so the app works offline." }
                ?: "Rankings are kept here once downloaded, so the app works offline.",
        )
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column(Modifier.padding(14.dp).semantics(mergeDescendants = true) {}) {
        Text(value, style = MaterialTheme.typography.titleLarge.tabular, color = Gain)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AboutGroup() {
    val context = LocalContext.current
    val updated by produceState(MISSING) {
        value = fullDate(Instant.ofEpochMilli(context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime))
    }
    SettingsGroup("About", "Version ${BuildConfig.VERSION_NAME}", R.drawable.ic_info) {
        AboutRow("Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        AboutRow("Updated", updated)
        AboutRow("Android", Build.VERSION.RELEASE)
        SettingsNote("For education and research only. Not investment advice.")
        Credit()
    }
}

@Composable
private fun AboutRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

/** The photo, or initials, or a plain figure when there is neither. */
@Composable
fun Avatar(name: String?, photo: ImageBitmap?, size: Dp, description: String? = null) {
    Box(
        Modifier.size(size).clip(CircleShape).background(Gain.copy(alpha = 0.16f))
            .clearAndSetSemantics { if (description != null) contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        when {
            photo != null -> Image(photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
            name != null -> Text(
                initials(name),
                color = Gain,
                fontWeight = FontWeight.SemiBold,
                // The circle doesn't grow with the text size setting, so neither do the letters.
                fontSize = with(LocalDensity.current) { (size * 0.36f).toSp() },
            )
            else -> Icon(painterResource(R.drawable.ic_person), contentDescription = null, tint = Gain, modifier = Modifier.size(size * 0.5f))
        }
    }
}

/** A card whose header is one large button; the controls appear when it is open. */
@Composable
private fun SettingsGroup(
    title: String,
    summary: String,
    icon: Int,
    leading: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column {
            Surface(
                onClick = { open = !open },
                color = Color.Transparent,
                modifier = Modifier.fillMaxWidth().semantics {
                    heading()
                    stateDescription = if (open) "Expanded" else "Collapsed"
                },
            ) {
                Row(
                    Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (leading != null) leading() else Box(
                        Modifier.size(44.dp).background(Gain.copy(alpha = 0.16f), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(icon), contentDescription = null, tint = Gain, modifier = Modifier.size(22.dp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        Text(summary, style = MaterialTheme.typography.bodySmall, color = muted)
                    }
                    Icon(
                        painterResource(R.drawable.ic_expand),
                        contentDescription = null,
                        tint = muted,
                        modifier = Modifier.rotate(if (open) 180f else 0f),
                    )
                }
            }
            AnimatedVisibility(open) {
                Column(
                    Modifier.padding(horizontal = 16.dp).padding(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    content()
                }
            }
        }
    }
}

@Composable
internal fun SettingsNote(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color)
}

/** System, Light and Dark as small pictures of the Top picks list. */
@Composable
private fun ThemePicker(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    FlowRow(
        Modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ThemeMode.entries.forEach { mode ->
            val active = mode == selected
            val shape = RoundedCornerShape(16.dp)
            Column(
                Modifier.clip(shape)
                    .background(if (active) Gain.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHigh)
                    .selectable(active, role = Role.RadioButton, onClick = { onSelect(mode) })
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.size(68.dp, 52.dp).clip(RoundedCornerShape(9.dp))) {
                    val palettes = when (mode) {
                        ThemeMode.SYSTEM -> listOf(LightPalette, DarkPalette)
                        ThemeMode.LIGHT -> listOf(LightPalette)
                        ThemeMode.DARK -> listOf(DarkPalette)
                    }
                    palettes.forEach { TinyList(it, Modifier.weight(1f)) }
                }
                Text(
                    mode.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (active) Gain else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/** A chart card and two stock rows. */
@Composable
private fun TinyList(palette: Palette, modifier: Modifier) {
    val round = RoundedCornerShape(2.dp)
    Column(
        modifier.fillMaxHeight().background(palette.background).padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(14.dp).background(palette.surfaceHigh, round), Alignment.CenterStart) {
            Box(Modifier.padding(start = 3.dp).fillMaxWidth(0.6f).height(3.dp).background(palette.gain, round))
        }
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).background(palette.gain, CircleShape))
                Box(Modifier.weight(1f).height(3.dp).background(palette.mutedText, round))
            }
        }
    }
}
