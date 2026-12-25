package com.soumoster.stockai

import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.soumoster.stockai.data.BACKUP_MAX_BYTES
import com.soumoster.stockai.data.Backup
import com.soumoster.stockai.data.ThemeMode
import com.soumoster.stockai.data.parseBackup
import com.soumoster.stockai.data.profileName
import com.soumoster.stockai.data.readProfilePhoto
import com.soumoster.stockai.data.toJson
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Theme, profile and backups. The activity owns it, so it outlives the lock screen. */
class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as StockAiApp
    private val preferences = app.preferences

    var theme by mutableStateOf(preferences.theme)
        private set
    var name by mutableStateOf(preferences.name)
        private set
    var photo by mutableStateOf<ImageBitmap?>(null)
        private set
    var lastBackup by mutableLongStateOf(preferences.lastBackup)
        private set
    /** A backup the user picked, waiting for them to confirm. */
    var picked by mutableStateOf<Backup?>(null)
        private set

    init {
        viewModelScope.launch { loadPhoto() }
    }

    fun changeTheme(mode: ThemeMode) {
        preferences.theme = mode
        theme = mode
    }

    fun changeName(typed: String) {
        name = profileName(typed)
        preferences.name = name
    }

    fun setPhoto(uri: Uri) = work("Couldn't open that picture.") {
        app.profilePhoto.writeBytes(readProfilePhoto(app, uri))
    }

    fun removePhoto() = work("Couldn't remove the photo.") { app.profilePhoto.delete() }

    private suspend fun loadPhoto() {
        photo = withContext(Dispatchers.IO) {
            app.profilePhoto.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }?.asImageBitmap()
        }
    }

    fun saveBackup(uri: Uri) = work("Couldn't save the backup.", done = "Backup saved") {
        val json = Backup(
            watchlist = preferences.watchlist,
            filters = preferences.filters,
            sizing = preferences.sizing,
            notifications = preferences.notifications,
            theme = preferences.theme,
            name = preferences.name,
            photo = app.profilePhoto.takeIf { it.exists() }?.readBytes(),
        ).toJson()
        val out = app.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Couldn't write that file.")
        out.use { it.write(json.toByteArray()) }
        preferences.lastBackup = System.currentTimeMillis()
        lastBackup = preferences.lastBackup
    }

    fun openBackup(uri: Uri) = work("Couldn't read that file.") {
        val bytes = app.contentResolver.openInputStream(uri)?.use { input ->
            // Enough to tell a wrong file from a backup without loading all of it.
            val buffer = ByteArray(BACKUP_MAX_BYTES + 1)
            var size = 0
            while (size < buffer.size) {
                val n = input.read(buffer, size, buffer.size - size)
                if (n < 0) break
                size += n
            }
            buffer.copyOf(size)
        } ?: throw IOException("Couldn't read that file.")
        if (bytes.size > BACKUP_MAX_BYTES) throw IOException("That file is not a backup from this app.")
        picked = parseBackup(String(bytes))
    }

    fun forgetPicked() {
        picked = null
    }

    fun restorePicked(onRestored: () -> Unit) {
        val backup = picked ?: return
        picked = null
        preferences.watchlist = backup.watchlist
        preferences.filters = backup.filters
        preferences.sizing = backup.sizing
        preferences.notifications = backup.notifications
        preferences.name = backup.name
        name = backup.name
        changeTheme(backup.theme)
        onRestored()
        work("Couldn't restore the photo.", done = "Backup restored") {
            if (backup.photo != null) app.profilePhoto.writeBytes(backup.photo) else app.profilePhoto.delete()
        }
    }

    /** Size of the rankings kept for offline use, in bytes. */
    suspend fun savedSize(): Long = withContext(Dispatchers.IO) {
        app.savedRankings.listFiles().orEmpty().sumOf { it.length() }
    }

    /** Runs [block] off the main thread, then says how it went. */
    private fun work(problem: String, done: String? = null, block: () -> Unit) {
        viewModelScope.launch {
            val message = try {
                withContext(Dispatchers.IO) { block() }
                done
            } catch (e: IOException) {
                // Only our own messages are written for people.
                e.message?.takeIf { it.startsWith("That ") } ?: problem
            } catch (_: RuntimeException) {
                problem
            }
            loadPhoto()
            if (message != null) Toast.makeText(app, message, Toast.LENGTH_LONG).show()
        }
    }
}
