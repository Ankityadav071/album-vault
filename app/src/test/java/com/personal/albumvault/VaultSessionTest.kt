package com.personal.albumvault

import com.personal.albumvault.core.model.AutoLockTimeout
import com.personal.albumvault.core.security.VaultSession
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class VaultSessionTest {

    @Test
    fun lockZeroizesDekAndNotifiesListeners() {
        var now = 1_000L
        val session = VaultSession(nowElapsedMs = { now })
        val originalDek = ByteArray(32) { (it + 1).toByte() }
        val expectedDek = originalDek.copyOf()

        var lockNotifications = 0
        var unlockedDuringListener = true
        session.addOnLockListener {
            lockNotifications += 1
            unlockedDuringListener = session.isUnlocked
        }

        assertFalse(session.isUnlocked)
        session.unlock(originalDek)
        assertTrue(session.isUnlocked)

        // Mutating caller buffer must not affect session's defensive copy.
        originalDek.fill(0x5A)

        var capturedCopy: ByteArray? = null
        val computed = session.withDekCopy { copy ->
            assertArrayEquals(expectedDek, copy)
            capturedCopy = copy
            42
        }
        assertEquals(42, computed)
        // Temporary copy passed into block must be zeroized on exit.
        assertArrayEquals(ByteArray(32), capturedCopy)

        session.lock()
        assertFalse(session.isUnlocked)
        assertEquals(1, lockNotifications)
        assertFalse(unlockedDuringListener)

        try {
            session.withDekCopy { it.size }
            fail("Expected IllegalStateException when reading DEK from locked session")
        } catch (_: IllegalStateException) {
            // Expected
        }
    }

    @Test
    fun immediateTimeoutLocksOnForegroundReturn() {
        var now = 10_000L
        val session = VaultSession(nowElapsedMs = { now })
        session.unlock(ByteArray(32) { 7 })

        session.onBackgrounded()
        now += 1L
        session.onForegrounded(AutoLockTimeout.IMMEDIATE)

        assertFalse(session.isUnlocked)
    }

    @Test
    fun gracePeriodPreservesUnlockWithinWindowAndLocksAfter() {
        var now = 5_000L
        val session = VaultSession(nowElapsedMs = { now })
        session.unlock(ByteArray(32) { 9 })

        // Within 30s window -> stays unlocked
        session.onBackgrounded()
        now += 29_999L
        session.onForegrounded(AutoLockTimeout.SECONDS_30)
        assertTrue(session.isUnlocked)

        // Exactly at 30s window -> locks
        session.onBackgrounded()
        now += 30_000L
        session.onForegrounded(AutoLockTimeout.SECONDS_30)
        assertFalse(session.isUnlocked)

        // Re-unlock and verify MINUTE_1 / MINUTES_5 boundary
        session.unlock(ByteArray(32) { 9 })
        session.onBackgrounded()
        now += 59_000L
        session.onForegrounded(AutoLockTimeout.MINUTE_1)
        assertTrue(session.isUnlocked)

        session.onBackgrounded()
        now += 300_001L
        session.onForegrounded(AutoLockTimeout.MINUTES_5)
        assertFalse(session.isUnlocked)
    }

    @Test
    fun externalIntentSuppressesAutoLockOnce() {
        var now = 1_000L
        val session = VaultSession(nowElapsedMs = { now })
        session.unlock(ByteArray(32) { 3 })

        // Case 1: begin -> background -> foreground -> end
        session.beginExternalIntent()
        session.onBackgrounded()
        now += 120_000L
        session.onForegrounded(AutoLockTimeout.IMMEDIATE)
        assertTrue("External intent should suppress auto-lock once", session.isUnlocked)
        session.endExternalIntent()

        // Second normal backgrounding MUST lock.
        session.onBackgrounded()
        now += 1L
        session.onForegrounded(AutoLockTimeout.IMMEDIATE)
        assertFalse("Second normal backgrounding must lock", session.isUnlocked)

        // Case 2: begin -> background -> end -> foreground (e.g. activity result fires first)
        session.unlock(ByteArray(32) { 4 })
        session.beginExternalIntent()
        session.onBackgrounded()
        now += 120_000L
        session.endExternalIntent()
        session.onForegrounded(AutoLockTimeout.IMMEDIATE)
        assertTrue("External intent should still suppress lock when endExternalIntent runs before onForegrounded", session.isUnlocked)

        // Following normal backgrounding MUST lock.
        session.onBackgrounded()
        now += 1L
        session.onForegrounded(AutoLockTimeout.IMMEDIATE)
        assertFalse("Subsequent normal backgrounding must lock", session.isUnlocked)
    }
}
