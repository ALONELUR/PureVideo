package dev.njzy.purevideo.player

import androidx.media3.common.text.Cue

/**
 * Lightweight bounded PGS graphics subtitle cache that recovers active PGS bitmap cues after
 * Media3 seeks into the middle of an already-observed PGS dialogue interval.
 *
 * Why needed: Blu-ray PGS packets only emit display sets at dialogue start/clear boundaries,
 * so seeking into the middle of a sentence jumps past the start DisplaySet and leaves the screen
 * blank until the next line. Caching recently seen `(startMs, endMs, cues)` spans (bounded by entry
 * count and pixel memory) restores the subtitle instantaneously when scrubbing back/forth.
 */
class PgsCueCache(
    private val maxEntries: Int = 36,
    private val maxPixelBytes: Long = 16L * 1024L * 1024L,
    private val defaultSpanMs: Long = 8_000L,
) {
    private data class Span(
        val startMs: Long,
        var endMs: Long,
        val cues: List<Cue>,
        val bytes: Long,
    )

    private val spans = ArrayDeque<Span>()
    private var totalBytes = 0L
    private var activeSpan: Span? = null
    private var pendingSeekRecoveryUntilMs = 0L

    @Synchronized
    fun reset() {
        spans.clear()
        totalBytes = 0L
        activeSpan = null
        pendingSeekRecoveryUntilMs = 0L
    }

    @Synchronized
    fun onSeekStarted(targetMs: Long, nowRealtimeMs: Long) {
        activeSpan?.let { cur ->
            if (cur.endMs == Long.MAX_VALUE) {
                cur.endMs = (cur.startMs + defaultSpanMs).coerceAtLeast(cur.startMs + 500L)
            }
        }
        activeSpan = null
        pendingSeekRecoveryUntilMs = nowRealtimeMs + 1_800L
    }

    /**
     * Records a Media3 `onCues` emission and returns the effective cues to display (recovering from
     * cache if Media3 flushed empty cues right after a seek into a cached PGS interval).
     */
    @Synchronized
    fun onCues(
        cues: List<Cue>,
        mediaPositionMs: Long,
        nowRealtimeMs: Long,
    ): List<Cue> {
        val bitmapCues = cues.filter { it.bitmap != null }
        if (bitmapCues.isNotEmpty()) {
            pendingSeekRecoveryUntilMs = 0L
            // Close previous open span
            activeSpan?.let { prev ->
                if (prev.endMs == Long.MAX_VALUE && mediaPositionMs >= prev.startMs) {
                    prev.endMs = mediaPositionMs
                }
            }
            val bytes = estimateBytes(bitmapCues)
            val existing = spans.lastOrNull { kotlin.math.abs(it.startMs - mediaPositionMs) <= 250L }
            if (existing == null) {
                val span =
                    Span(
                        startMs = mediaPositionMs,
                        endMs = Long.MAX_VALUE,
                        cues = bitmapCues,
                        bytes = bytes,
                    )
                spans.addLast(span)
                totalBytes += bytes
                activeSpan = span
                evictIfNeeded()
            } else {
                activeSpan = existing
            }
            return cues
        }

        // Empty or text-only cues arrived
        if (cues.isEmpty()) {
            if (nowRealtimeMs <= pendingSeekRecoveryUntilMs) {
                val recovered = lookupLocked(mediaPositionMs)
                if (recovered != null) {
                    return recovered
                }
            }
            activeSpan?.let { prev ->
                if (prev.endMs == Long.MAX_VALUE && mediaPositionMs > prev.startMs) {
                    prev.endMs = mediaPositionMs
                }
            }
            activeSpan = null
        }
        return cues
    }

    @Synchronized
    fun lookup(mediaPositionMs: Long): List<Cue>? = lookupLocked(mediaPositionMs)

    private fun lookupLocked(mediaPositionMs: Long): List<Cue>? {
        for (i in spans.size - 1 downTo 0) {
            val s = spans[i]
            val effEnd = if (s.endMs == Long.MAX_VALUE) s.startMs + defaultSpanMs else s.endMs
            if (mediaPositionMs in s.startMs until effEnd) {
                return s.cues
            }
        }
        return null
    }

    private fun estimateBytes(cues: List<Cue>): Long =
        cues.sumOf { c ->
            val bmp = c.bitmap
            if (bmp != null) bmp.byteCount.toLong().coerceAtLeast(1024L) else 0L
        }

    private fun evictIfNeeded() {
        while (spans.size > maxEntries || (totalBytes > maxPixelBytes && spans.size > 1)) {
            val removed = spans.removeFirst()
            totalBytes = (totalBytes - removed.bytes).coerceAtLeast(0L)
            if (activeSpan === removed) activeSpan = null
        }
    }
}
