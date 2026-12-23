package com.personal.albumvault

import com.personal.albumvault.core.model.VaultHeader
import com.personal.albumvault.core.security.LockoutManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LockoutManagerTest {

    private fun baseHeader(
        failedAttempts: Int = 0,
        lockoutUntilWallMs: Long = 0L,
        lockoutRemainingMsAtStart: Long = 0L,
        lockoutStartElapsedMs: Long? = null,
    ): VaultHeader = VaultHeader(
        kdfIterations = 210_000,
        saltB64 = "c2FsdA==",
        pinWrapIvB64 = "aXY=",
        pinWrapCiphertextB64 = "Y2lwaGVydGV4dA==",
        failedAttempts = failedAttempts,
        lockoutUntilWallMs = lockoutUntilWallMs,
        lockoutRemainingMsAtStart = lockoutRemainingMsAtStart,
        lockoutStartElapsedMs = lockoutStartElapsedMs,
    )

    @Test
    fun escalatesCooldownAfterFiveFailuresAndCapsAtFifteenMinutes() {
        assertEquals(0L, LockoutManager.cooldownDurationMs(0))
        assertEquals(0L, LockoutManager.cooldownDurationMs(1))
        assertEquals(0L, LockoutManager.cooldownDurationMs(4))
        assertEquals(30_000L, LockoutManager.cooldownDurationMs(5))
        assertEquals(60_000L, LockoutManager.cooldownDurationMs(6))
        assertEquals(120_000L, LockoutManager.cooldownDurationMs(7))
        assertEquals(300_000L, LockoutManager.cooldownDurationMs(8))
        assertEquals(900_000L, LockoutManager.cooldownDurationMs(9))
        assertEquals(900_000L, LockoutManager.cooldownDurationMs(20))

        var header = baseHeader()
        val startWall = 1_700_000_000_000L
        val startElapsed = 500_000L

        // Failures 1..4 produce no cooldown
        for (attempt in 1..4) {
            header = LockoutManager.recordFailure(header, nowWallMs = startWall, nowElapsedMs = startElapsed)
            assertEquals(attempt, header.failedAttempts)
            assertEquals(0L, header.lockoutUntilWallMs)
            assertEquals(0L, header.lockoutRemainingMsAtStart)
            assertNull(header.lockoutStartElapsedMs)
            assertEquals(0L, LockoutManager.remainingCooldownMs(header, startWall, startElapsed))
        }

        val expectedByAttempt = listOf(
            5 to 30_000L,
            6 to 60_000L,
            7 to 120_000L,
            8 to 300_000L,
            9 to 900_000L,
            10 to 900_000L,
        )
        for ((attempt, expectedMs) in expectedByAttempt) {
            header = LockoutManager.recordFailure(header, nowWallMs = startWall, nowElapsedMs = startElapsed)
            assertEquals(attempt, header.failedAttempts)
            assertEquals(startWall + expectedMs, header.lockoutUntilWallMs)
            assertEquals(expectedMs, header.lockoutRemainingMsAtStart)
            assertEquals(startElapsed, header.lockoutStartElapsedMs)
            assertEquals(expectedMs, LockoutManager.remainingCooldownMs(header, startWall, startElapsed))
            assertEquals(
                expectedMs - 5_000L,
                LockoutManager.remainingCooldownMs(header, startWall + 5_000L, startElapsed + 5_000L),
            )
            assertEquals(
                0L,
                LockoutManager.remainingCooldownMs(header, startWall + expectedMs, startElapsed + expectedMs),
            )
        }
    }

    @Test
    fun recordSuccessClearsFailuresAndCooldown() {
        val startWall = 1_700_000_000_000L
        val startElapsed = 100_000L
        var header = baseHeader(failedAttempts = 5)
        header = LockoutManager.recordFailure(header, nowWallMs = startWall, nowElapsedMs = startElapsed)
        assertEquals(6, header.failedAttempts)
        assertEquals(60_000L, LockoutManager.remainingCooldownMs(header, startWall, startElapsed))

        val cleared = LockoutManager.recordSuccess(header)
        assertEquals(0, cleared.failedAttempts)
        assertEquals(0L, cleared.lockoutUntilWallMs)
        assertEquals(0L, cleared.lockoutRemainingMsAtStart)
        assertNull(cleared.lockoutStartElapsedMs)
        assertEquals(0L, LockoutManager.remainingCooldownMs(cleared, startWall, startElapsed))
    }

    @Test
    fun lockoutResistsBackwardClockJump() {
        val startWall = 1_700_000_000_000L
        val startElapsed = 200_000L
        val oneHourMs = 3_600_000L
        val fiveSecondsMs = 5_000L

        // Case 1: With monotonic elapsed time available (same boot session)
        val lockedWithElapsed = LockoutManager.recordFailure(
            header = baseHeader(failedAttempts = 4),
            nowWallMs = startWall,
            nowElapsedMs = startElapsed,
        )
        assertEquals(30_000L, lockedWithElapsed.lockoutRemainingMsAtStart)

        // Wall clock jumps back 1 hour while monotonic clock moves forward by 5s
        assertEquals(
            25_000L,
            LockoutManager.remainingCooldownMs(
                header = lockedWithElapsed,
                nowWallMs = startWall - oneHourMs,
                nowElapsedMs = startElapsed + fiveSecondsMs,
            ),
        )

        // Wall clock jumps back 1 hour right at start of lockout
        assertEquals(
            30_000L,
            LockoutManager.remainingCooldownMs(
                header = lockedWithElapsed,
                nowWallMs = startWall - oneHourMs,
                nowElapsedMs = startElapsed,
            ),
        )

        // Monotonic elapsed clock reset (e.g. device reboot) while wall clock also jumped back 1 hour
        assertEquals(
            30_000L,
            LockoutManager.remainingCooldownMs(
                header = lockedWithElapsed,
                nowWallMs = startWall - oneHourMs,
                nowElapsedMs = 1_000L,
            ),
        )

        // Case 2: Without monotonic elapsed time (null)
        val lockedWithoutElapsed = LockoutManager.recordFailure(
            header = baseHeader(failedAttempts = 4),
            nowWallMs = startWall,
            nowElapsedMs = null,
        )
        assertNull(lockedWithoutElapsed.lockoutStartElapsedMs)
        assertEquals(
            30_000L,
            LockoutManager.remainingCooldownMs(
                header = lockedWithoutElapsed,
                nowWallMs = startWall - oneHourMs,
                nowElapsedMs = null,
            ),
        )
        // Normal forward wall clock progression when elapsed is null
        assertEquals(
            20_000L,
            LockoutManager.remainingCooldownMs(
                header = lockedWithoutElapsed,
                nowWallMs = startWall + 10_000L,
                nowElapsedMs = null,
            ),
        )
    }
}
