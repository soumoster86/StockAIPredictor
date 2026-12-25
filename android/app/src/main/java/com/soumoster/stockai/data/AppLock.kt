package com.soumoster.stockai.data

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/** How long the app can be out of sight before it locks. */
enum class LockDelay(val label: String, val millis: Long) {
    IMMEDIATELY("Immediately", 0),
    ONE_MINUTE("After 1 minute", 60_000),
    FIVE_MINUTES("After 5 minutes", 300_000),
}

enum class LockAction { UNLOCK, TURN_ON, TURN_OFF }

interface LockStore {
    var enabled: Boolean
    var delay: LockDelay
}

/** Kept apart from the other settings so it is never copied to another phone. */
class SavedLock(context: Context) : LockStore {
    private val prefs = context.getSharedPreferences("lock", Context.MODE_PRIVATE)

    override var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        // Written at once: a lock that was turned on must survive the app being closed.
        set(value) = prefs.edit(commit = true) { putBoolean("enabled", value) }

    override var delay: LockDelay
        get() = LockDelay.entries.find { it.name == prefs.getString("delay", null) } ?: LockDelay.IMMEDIATELY
        set(value) = prefs.edit { putString("delay", value.name) }
}

/** A trip to the photo or file picker shouldn't lock the app, unless it takes this long. */
private const val PICKER_GRACE_MS = 60_000L

/**
 * Whether the app is locked. One instance lives as long as the app's process, so a rotation
 * doesn't lock it and a restart always does.
 */
class AppLock(private val store: LockStore, private val now: () -> Long = SystemClock::elapsedRealtime) {
    var enabled by mutableStateOf(store.enabled)
        private set
    var delay by mutableStateOf(store.delay)
        private set
    var locked by mutableStateOf(store.enabled)
        private set
    /** What the fingerprint prompt on screen is for; null when there is none. */
    var asking by mutableStateOf<LockAction?>(null)
        private set
    /** Why the last attempt to unlock failed. */
    var problem by mutableStateOf<String?>(null)
        private set

    private var leftAt: Long? = null
    private var openingPicker = false

    fun changeDelay(value: LockDelay) {
        store.delay = value
        delay = value
    }

    /** False when a prompt is already showing or there is nothing to do. */
    fun ask(action: LockAction): Boolean {
        val pointless = when (action) {
            LockAction.UNLOCK -> !locked
            LockAction.TURN_ON -> enabled
            LockAction.TURN_OFF -> !enabled || locked
        }
        if (asking != null || pointless) return false
        asking = action
        problem = null
        return true
    }

    fun confirmed() {
        when (asking ?: return) {
            LockAction.UNLOCK -> locked = false
            LockAction.TURN_ON -> turn(true)
            LockAction.TURN_OFF -> turn(false)
        }
        asking = null
    }

    private fun turn(on: Boolean) {
        store.enabled = on
        enabled = on
        locked = false
    }

    /** [reason] is null when the user just closed the prompt. */
    fun refused(reason: String?) {
        asking = null
        problem = reason
    }

    fun openingPicker() {
        openingPicker = true
    }

    /** The app went out of sight. */
    fun left() {
        if (!enabled || locked) return
        // The phone's own PIN screen also hides the app, so with a prompt open, decide on return.
        if (delay == LockDelay.IMMEDIATELY && !openingPicker && asking == null) locked = true else leftAt = now()
    }

    fun returned() {
        val away = leftAt?.let { now() - it }
        val allowed = if (openingPicker) maxOf(delay.millis, PICKER_GRACE_MS) else delay.millis
        if (enabled && asking == null && away != null && away >= allowed) locked = true
        leftAt = null
        openingPicker = false
    }
}
