package com.galeria.app.editor

import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Pure helpers for EXIF copying (no Android dependencies, unit-tested). */
object ExifMath {

    data class URational(val numerator: Long, val denominator: Long) {
        val value: Double get() = if (denominator == 0L) Double.NaN else numerator.toDouble() / denominator
        override fun toString() = "$numerator/$denominator"
    }

    private fun readU32(b: ByteArray, off: Int, bigEndian: Boolean): Long {
        var v = 0L
        for (i in 0 until 4) {
            val byte = b[off + (if (bigEndian) i else 3 - i)].toLong() and 0xFF
            v = (v shl 8) or byte
        }
        return v
    }

    /** Decodes the first unsigned rational of a raw EXIF value. */
    fun decodeURational(raw: ByteArray, bigEndian: Boolean): URational? {
        if (raw.size < 8) return null
        return URational(readU32(raw, 0, bigEndian), readU32(raw, 4, bigEndian))
    }

    fun encodeURational(r: URational, bigEndian: Boolean): ByteArray {
        val out = ByteArray(8)
        fun put(v: Long, off: Int) {
            for (i in 0 until 4) {
                val byte = ((v shr (8 * (3 - i))) and 0xFF).toByte()
                out[off + (if (bigEndian) i else 3 - i)] = byte
            }
        }
        put(r.numerator, 0)
        put(r.denominator, 4)
        return out
    }

    private fun close(a: Double, b: Double): Boolean =
        if (b == 0.0) abs(a) < 1e-9 else abs(a - b) / abs(b) < 1e-3

    /**
     * Finds the byte order in which [raw] decodes to approximately [expected] (the value ExifInterface reported).
     * Returns true = big endian, false = little endian, null = neither matches.
     */
    fun detectByteOrder(raw: ByteArray, expected: Double): Boolean? {
        val be = decodeURational(raw, true)
        val le = decodeURational(raw, false)
        return when {
            be != null && be.denominator != 0L && close(be.value, expected) -> true
            le != null && le.denominator != 0L && close(le.value, expected) -> false
            else -> null
        }
    }

    /** Best rational for an exposure time given as a decimal: "1/N" when within 1 % of 1/N. */
    fun exposureRational(seconds: Double): URational? {
        if (seconds.isNaN() || seconds <= 0.0) return null
        if (seconds < 1.0) {
            val n = (1.0 / seconds).roundToLong()
            if (n > 0 && abs(1.0 / n - seconds) / seconds < 0.01) return URational(1, n)
        }
        return URational((seconds * 1_000_000).roundToLong(), 1_000_000)
    }

    /** "+01:00" / "-03:30" for an UTC offset in minutes. */
    fun formatOffset(offsetMinutes: Int): String {
        val sign = if (offsetMinutes < 0) "-" else "+"
        val m = abs(offsetMinutes)
        return "%s%02d:%02d".format(sign, m / 60, m % 60)
    }

    /** Parses an EXIF offset "+01:00" / "-0330" into minutes, or null. */
    fun parseOffset(s: String?): Int? {
        val m = Regex("""^\s*([+-])(\d{2}):?(\d{2})\s*$""").find(s ?: return null) ?: return null
        val (sign, hh, mm) = m.destructured
        val total = hh.toInt() * 60 + mm.toInt()
        if (total > 14 * 60) return null
        return if (sign == "-") -total else total
    }

    /** Epoch millis of an EXIF local date with a known offset, or null if the date is unparsable. */
    fun exifDateToEpoch(date: String?, offsetMinutes: Int): Long? =
        parseExifDateAsUtc(date)?.let { it - offsetMinutes * 60_000L }

    private val EXIF_DATE =DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")

    /** Parses an EXIF "yyyy:MM:dd HH:mm:ss" as if it were UTC (epoch millis), or null. */
    fun parseExifDateAsUtc(s: String?): Long? {
        if (s.isNullOrBlank()) return null
        return runCatching {
            LocalDateTime.parse(s.trim().take(19), EXIF_DATE).toInstant(ZoneOffset.UTC).toEpochMilli()
        }.getOrNull()
    }

    fun formatExifDate(epochMillis: Long, offsetMinutes: Int): String =
        LocalDateTime.ofEpochSecond(Math.floorDiv(epochMillis, 1000L), 0, ZoneOffset.ofTotalSeconds(offsetMinutes * 60))
            .format(EXIF_DATE)

    /**
     * Infers the UTC offset (minutes, rounded to 15) of a local EXIF date given the real instant [dateTakenMillis].
     * Returns null when the difference is not a plausible time-zone offset (±14 h).
     */
    fun inferOffsetMinutes(localAsUtcMillis: Long, dateTakenMillis: Long): Int? {
        val diffMin = (localAsUtcMillis - dateTakenMillis) / 60_000.0
        if (abs(diffMin) > 14 * 60) return null
        return ((diffMin / 15.0).roundToInt() * 15)
    }

    /** True when GPS values are present and not the "redacted" 0,0 with empty refs. */
    fun isUsableGps(lat: String?, latRef: String?, lon: String?, lonRef: String?): Boolean {
        if (lat.isNullOrBlank() || lon.isNullOrBlank()) return false
        if (latRef.isNullOrBlank() || lonRef.isNullOrBlank()) return false
        fun allZero(v: String) = v.split(',').all { part ->
            val p = part.trim().split('/')
            val num = p.getOrNull(0)?.toDoubleOrNull() ?: return@all false
            num == 0.0
        }
        return !(allZero(lat) && allZero(lon))
    }
}
