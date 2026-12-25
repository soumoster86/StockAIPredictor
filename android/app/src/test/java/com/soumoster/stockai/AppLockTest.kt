package com.soumoster.stockai

import com.soumoster.stockai.data.AppLock
import com.soumoster.stockai.data.LockAction
import com.soumoster.stockai.data.LockDelay
import com.soumoster.stockai.data.LockStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockTest {
    private class Store(override var enabled: Boolean, override var delay: LockDelay = LockDelay.IMMEDIATELY) : LockStore

    private var time = 1_000_000L

    private fun lock(store: Store = Store(true)) = AppLock(store) { time }

    private fun opened(delay: LockDelay = LockDelay.IMMEDIATELY) = lock(Store(true, delay)).apply {
        assertTrue(ask(LockAction.UNLOCK))
        confirmed()
        assertFalse(locked)
    }

    private fun AppLock.awayFor(millis: Long) {
        left()
        time += millis
        returned()
    }

    @Test
    fun `starts locked only when the lock is on`() {
        assertTrue(lock().locked)
        assertFalse(lock(Store(false)).locked)
    }

    @Test
    fun `turning it on and off needs a confirmed prompt`() {
        val store = Store(false)
        val lock = lock(store)
        assertTrue(lock.ask(LockAction.TURN_ON))
        lock.refused(null)
        assertFalse(store.enabled)
        lock.ask(LockAction.TURN_ON)
        lock.confirmed()
        assertTrue(store.enabled && lock.enabled)
        assertFalse("the user just proved who they are", lock.locked)
        lock.ask(LockAction.TURN_OFF)
        lock.refused("Too many attempts")
        assertTrue(store.enabled)
        assertEquals("Too many attempts", lock.problem)
        lock.ask(LockAction.TURN_OFF)
        assertNull(lock.problem)
        lock.confirmed()
        assertFalse(store.enabled || lock.locked)
    }

    @Test
    fun `it cannot be turned off while locked`() {
        val lock = lock()
        assertFalse(lock.ask(LockAction.TURN_OFF))
        lock.confirmed()
        assertTrue(lock.locked && lock.enabled)
    }

    @Test
    fun `one prompt at a time`() {
        val lock = lock()
        assertTrue(lock.ask(LockAction.UNLOCK))
        assertFalse(lock.ask(LockAction.UNLOCK))
    }

    @Test
    fun `locks as soon as it is left, or after the chosen delay`() {
        opened().run { left(); assertTrue(locked) }
        opened(LockDelay.ONE_MINUTE).run {
            awayFor(59_999); assertFalse(locked)
            awayFor(59_999); assertFalse(locked)
            awayFor(60_000); assertTrue(locked)
        }
    }

    @Test
    fun `never locks when it is off`() {
        lock(Store(false)).run { awayFor(10_000_000); assertFalse(locked) }
    }

    @Test
    fun `the phone's PIN screen hiding the app does not lock it again`() {
        val lock = lock()
        lock.ask(LockAction.UNLOCK)
        lock.awayFor(5_000)
        lock.confirmed()
        assertFalse(lock.locked)
        lock.ask(LockAction.TURN_OFF)
        lock.awayFor(5_000)
        assertFalse(lock.locked)
    }

    @Test
    fun `leaving during a prompt still locks`() {
        val lock = opened()
        lock.ask(LockAction.TURN_OFF)
        lock.left()
        lock.refused(null) // Android closes the prompt
        lock.returned()
        assertTrue(lock.locked)
    }

    @Test
    fun `picking a photo or file does not lock unless it takes long`() {
        opened().run { openingPicker(); awayFor(30_000); assertFalse(locked) }
        opened().run { openingPicker(); awayFor(60_000); assertTrue(locked) }
        opened().run { openingPicker(); awayFor(1_000); left(); assertTrue("only that one trip", locked) }
    }
}
