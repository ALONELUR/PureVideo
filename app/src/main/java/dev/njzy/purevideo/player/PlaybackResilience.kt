package dev.njzy.purevideo.player

import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/**
 * Thread-safe 1-second sliding-window network throughput meter (real bytes/sec, zero fabrication).
 */
class TransferSpeedMeter(
    private val windowMs: Long = 1000L,
    private val bucketMs: Long = 50L,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    private val bucketCount = ((windowMs / bucketMs).toInt()).coerceAtLeast(1)
    private val bucketStart = LongArray(bucketCount) { Long.MIN_VALUE }
    private val bucketBytes = LongArray(bucketCount)
    private val total = AtomicLong(0L)
    private val lock = Any()

    fun onBytes(count: Int, nowMs: Long = clockMs()) {
        if (count <= 0) return
        total.addAndGet(count.toLong())
        val start = nowMs - Math.floorMod(nowMs, bucketMs)
        val idx = Math.floorMod(start / bucketMs, bucketCount.toLong()).toInt()
        synchronized(lock) {
            if (bucketStart[idx] != start) {
                bucketStart[idx] = start
                bucketBytes[idx] = count.toLong()
            } else {
                bucketBytes[idx] += count.toLong()
            }
        }
    }

    fun bytesPerSec(nowMs: Long = clockMs()): Long {
        val cutoff = nowMs - windowMs
        var sum = 0L
        synchronized(lock) {
            for (i in 0 until bucketCount) {
                val ts = bucketStart[i]
                if (ts != Long.MIN_VALUE && ts > cutoff && ts <= nowMs) {
                    sum += bucketBytes[i]
                }
            }
        }
        return if (windowMs == 1000L) sum else (sum * 1000L) / windowMs
    }

    fun totalBytes(): Long = total.get()

    fun reset() {
        total.set(0L)
        synchronized(lock) {
            bucketStart.fill(Long.MIN_VALUE)
            bucketBytes.fill(0L)
        }
    }
}

/**
 * Unified transfer speed formatter:
 * - < 1 KiB/s: "0 KB/s" (or "连接中…" when [showConnectingWhenZero] is true)
 * - 1 KiB/s .. 1023 KiB/s: "XXX KB/s"
 * - >= 1 MiB/s: "XX.X MB/s"
 */
fun formatSpeed(bytesPerSec: Long, showConnectingWhenZero: Boolean = false): String {
    val bps = bytesPerSec.coerceAtLeast(0L)
    return when {
        bps < 1024L -> if (showConnectingWhenZero) "连接中…" else "0 KB/s"
        bps < 1024L * 1024L -> "${bps / 1024L} KB/s"
        else -> String.format(Locale.US, "%.1f MB/s", bps / (1024.0 * 1024.0))
    }
}

enum class RetryPhase {
    IDLE,
    WAITING_BACKOFF,
    REFRESHING_LINK,
    RECONNECTING,
    EXHAUSTED,
}

sealed interface RetryDecision {
    data class Retry(
        val attempt: Int,
        val maxAttempts: Int,
        val delayMs: Long,
        val resumePosMs: Long,
    ) : RetryDecision

    data class Exhausted(
        val errorMessage: String,
        val resumePosMs: Long,
    ) : RetryDecision
}

/**
 * Unified recoverable playback error auto-retry state machine:
 * - Up to 3 exponential backoff retries: 800 ms, 1600 ms, 3000 ms
 * - Preserves furthest known resume position across failures
 * - Resets retry counter after >5 seconds of stable active playback post-first-frame
 * - Transitions to EXHAUSTED only after 3 consecutive failed recovery attempts
 */
class PlaybackRetryController(
    val maxAttempts: Int = 3,
    private val backoffScheduleMs: LongArray = longArrayOf(800L, 1600L, 3000L),
    private val stableResetMs: Long = 5000L,
) {
    var attempts: Int = 0
        private set
    var phase: RetryPhase = RetryPhase.IDLE
        private set
    var resumePosMs: Long = 0L
        private set
    var lastError: String = ""
        private set
    private var stableSinceMs: Long? = null

    fun notePosition(posMs: Long) {
        if (posMs > resumePosMs) resumePosMs = posMs
    }

    fun setSeekPosition(posMs: Long) {
        resumePosMs = posMs.coerceAtLeast(0L)
    }

    fun onFailure(errorMessage: String, currentPosMs: Long): RetryDecision {
        resumePosMs = maxOf(resumePosMs, currentPosMs.coerceAtLeast(0L))
        lastError = errorMessage
        stableSinceMs = null
        return if (attempts < maxAttempts) {
            attempts++
            val idx = (attempts - 1).coerceIn(0, backoffScheduleMs.lastIndex)
            phase = RetryPhase.WAITING_BACKOFF
            RetryDecision.Retry(
                attempt = attempts,
                maxAttempts = maxAttempts,
                delayMs = backoffScheduleMs[idx],
                resumePosMs = resumePosMs,
            )
        } else {
            phase = RetryPhase.EXHAUSTED
            RetryDecision.Exhausted(errorMessage = errorMessage, resumePosMs = resumePosMs)
        }
    }

    fun markRefreshingLink() {
        phase = RetryPhase.REFRESHING_LINK
    }

    fun markReconnecting() {
        phase = RetryPhase.RECONNECTING
    }

    fun onFirstFrame(nowMs: Long) {
        phase = RetryPhase.IDLE
        if (stableSinceMs == null) stableSinceMs = nowMs
    }

    /** Returns true if retry counter was reset after >5s stable playback. */
    fun onPlaybackTick(nowMs: Long, isActivelyPlaying: Boolean): Boolean {
        if (!isActivelyPlaying) {
            stableSinceMs = null
            return false
        }
        val since = stableSinceMs
        if (since == null) {
            stableSinceMs = nowMs
            return false
        }
        if (attempts > 0 && nowMs - since >= stableResetMs) {
            attempts = 0
            phase = RetryPhase.IDLE
            lastError = ""
            return true
        }
        return false
    }

    fun resetForManualRetry(currentPosMs: Long = resumePosMs) {
        attempts = 0
        phase = RetryPhase.IDLE
        lastError = ""
        stableSinceMs = null
        resumePosMs = maxOf(resumePosMs, currentPosMs.coerceAtLeast(0L))
    }
}
