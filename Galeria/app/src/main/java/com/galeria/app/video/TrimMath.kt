package com.galeria.app.video

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/** Which trim handle a gesture is moving. */
enum class TrimHandle { START, END }

/** Pure, Android-free logic for the video trimmer (unit tested). All times in milliseconds. */
object TrimMath {
    /** Minimum length of the trimmed clip. */
    const val MIN_LENGTH_MS = 1_000L

    /** Below this difference a handle is considered "not moved" (frame-accurate players report ±a few ms). */
    const val TRIM_TOLERANCE_MS = 50L

    /** Effective minimum length: 1 s, or the whole video if it is shorter than that. */
    fun minLength(durationMs: Long): Long = min(MIN_LENGTH_MS, max(0L, durationMs))

    /** Clamps a requested start so that 0 ≤ start ≤ end − minLength. */
    fun clampStart(requestedMs: Long, endMs: Long, durationMs: Long): Long {
        val hi = max(0L, min(endMs, durationMs) - minLength(durationMs))
        return requestedMs.coerceIn(0L, hi)
    }

    /** Clamps a requested end so that start + minLength ≤ end ≤ duration. */
    fun clampEnd(requestedMs: Long, startMs: Long, durationMs: Long): Long {
        val dur = max(0L, durationMs)
        val lo = min(dur, max(0L, startMs) + minLength(dur))
        return requestedMs.coerceIn(lo, max(lo, dur))
    }

    /** Clamps a playback position into the selected range [start, end]. */
    fun clampPosition(positionMs: Long, startMs: Long, endMs: Long): Long =
        positionMs.coerceIn(startMs, max(startMs, endMs))

    /** True when playback reached the end of the selection and must loop back to the start. */
    fun shouldLoop(positionMs: Long, endMs: Long): Boolean = positionMs >= endMs

    /** Maps an x offset inside the track (0..trackWidth) to a time. */
    fun pxToMs(px: Float, trackWidthPx: Float, durationMs: Long): Long {
        if (trackWidthPx <= 0f || durationMs <= 0L) return 0L
        val fraction = (px / trackWidthPx).coerceIn(0f, 1f)
        return (fraction.toDouble() * durationMs).roundToLong().coerceIn(0L, durationMs)
    }

    /** Maps a time to an x offset inside the track (0..trackWidth). */
    fun msToPx(ms: Long, trackWidthPx: Float, durationMs: Long): Float {
        if (trackWidthPx <= 0f || durationMs <= 0L) return 0f
        val fraction = (ms.toDouble() / durationMs).coerceIn(0.0, 1.0)
        return (fraction * trackWidthPx).toFloat()
    }

    /**
     * Picks the handle closest to [touchX] (handle centres given in the same coordinate space) if it is within
     * [slopPx]. When both handles overlap, the side of the touch decides (left → start, right → end).
     */
    fun pickHandle(touchX: Float, startCenterX: Float, endCenterX: Float, slopPx: Float): TrimHandle? {
        val dS = abs(touchX - startCenterX)
        val dE = abs(touchX - endCenterX)
        val best = when {
            dS < dE -> TrimHandle.START
            dE < dS -> TrimHandle.END
            else -> if (touchX <= (startCenterX + endCenterX) / 2f && touchX < endCenterX) TrimHandle.START else TrimHandle.END
        }
        val d = if (best == TrimHandle.START) dS else dE
        return if (d <= slopPx) best else null
    }

    /** "m:ss.d" (tenths truncated). Minutes are not wrapped into hours (e.g. 75:00.0). */
    fun formatTime(ms: Long): String {
        val v = max(0L, ms)
        val tenths = (v % 1000) / 100
        val totalSec = v / 1000
        val sec = totalSec % 60
        val min = totalSec / 60
        return "$min:${sec.toString().padStart(2, '0')}.$tenths"
    }

    /** True when the selection differs from the full video. */
    fun isTrimmed(startMs: Long, endMs: Long, durationMs: Long): Boolean =
        durationMs > 0 && (startMs > TRIM_TOLERANCE_MS || endMs < durationMs - TRIM_TOLERANCE_MS)

    /** Frame times (µs) for [count] filmstrip thumbnails, each at the centre of its cell. */
    fun thumbnailTimesUs(durationMs: Long, count: Int): List<Long> {
        if (count <= 0 || durationMs <= 0) return emptyList()
        return List(count) { i -> ((i + 0.5) * durationMs * 1000.0 / count).roundToLong() }
    }

    /** "<original name without extension>_cortado_<timestamp>.mp4". */
    fun trimmedDisplayName(originalName: String?, timestamp: String): String {
        val base = originalName
            ?.substringAfterLast('/')
            ?.let { n -> val dot = n.lastIndexOf('.'); if (dot > 0) n.substring(0, dot) else n }
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: "video"
        return "${base}_cortado_$timestamp.mp4"
    }
}
