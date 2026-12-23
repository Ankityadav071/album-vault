package com.personal.albumvault.core.security

import com.personal.albumvault.core.model.VaultHeader

object LockoutManager {
    private const val COOLDOWN_5_MS = 30_000L
    private const val COOLDOWN_6_MS = 60_000L
    private const val COOLDOWN_7_MS = 120_000L
    private const val COOLDOWN_8_MS = 300_000L
    private const val COOLDOWN_MAX_MS = 900_000L

    fun cooldownDurationMs(consecutiveFailures: Int): Long = when {
        consecutiveFailures < 5 -> 0L
        consecutiveFailures == 5 -> COOLDOWN_5_MS
        consecutiveFailures == 6 -> COOLDOWN_6_MS
        consecutiveFailures == 7 -> COOLDOWN_7_MS
        consecutiveFailures == 8 -> COOLDOWN_8_MS
        else -> COOLDOWN_MAX_MS
    }

    fun recordFailure(
        header: VaultHeader,
        nowWallMs: Long,
        nowElapsedMs: Long?,
    ): VaultHeader {
        val nextAttempts = header.failedAttempts + 1
        val durationMs = cooldownDurationMs(nextAttempts)
        return if (durationMs <= 0L) {
            header.copy(
                failedAttempts = nextAttempts,
                lockoutUntilWallMs = 0L,
                lockoutRemainingMsAtStart = 0L,
                lockoutStartElapsedMs = null,
            )
        } else {
            header.copy(
                failedAttempts = nextAttempts,
                lockoutUntilWallMs = nowWallMs + durationMs,
                lockoutRemainingMsAtStart = durationMs,
                lockoutStartElapsedMs = nowElapsedMs,
            )
        }
    }

    fun recordSuccess(header: VaultHeader): VaultHeader = header.copy(
        failedAttempts = 0,
        lockoutUntilWallMs = 0L,
        lockoutRemainingMsAtStart = 0L,
        lockoutStartElapsedMs = null,
    )

    fun remainingCooldownMs(
        header: VaultHeader,
        nowWallMs: Long,
        nowElapsedMs: Long?,
    ): Long {
        if (header.lockoutRemainingMsAtStart <= 0L && header.lockoutUntilWallMs <= 0L) {
            return 0L
        }

        val startElapsed = header.lockoutStartElapsedMs
        if (startElapsed != null && nowElapsedMs != null && nowElapsedMs >= startElapsed) {
            val elapsedSinceStart = nowElapsedMs - startElapsed
            return (header.lockoutRemainingMsAtStart - elapsedSinceStart).coerceAtLeast(0L)
        }

        val wallStartMs = header.lockoutUntilWallMs - header.lockoutRemainingMsAtStart
        return if (header.lockoutRemainingMsAtStart > 0L && nowWallMs < wallStartMs) {
            // Wall clock moved backward relative to lockout start; keep full cooldown.
            header.lockoutRemainingMsAtStart
        } else {
            (header.lockoutUntilWallMs - nowWallMs).coerceAtLeast(0L)
        }
    }
}
