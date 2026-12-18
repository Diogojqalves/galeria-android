package com.galeria.app.editor

import com.galeria.app.editor.ExifMath.URational
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExifMathTest {

    @Test fun rationalRoundTripBothOrders() {
        val r = URational(1, 120)
        for (be in listOf(true, false)) {
            val bytes = ExifMath.encodeURational(r, be)
            assertEquals(r, ExifMath.decodeURational(bytes, be))
        }
        assertArrayEquals(byteArrayOf(0, 0, 0, 1, 0, 0, 0, 120), ExifMath.encodeURational(r, true))
        assertArrayEquals(byteArrayOf(1, 0, 0, 0, 120, 0, 0, 0), ExifMath.encodeURational(r, false))
    }

    @Test fun detectByteOrder() {
        val be = ExifMath.encodeURational(URational(18, 10), true)
        assertEquals(true, ExifMath.detectByteOrder(be, 1.8))
        val le = ExifMath.encodeURational(URational(83, 10000), false)
        assertEquals(false, ExifMath.detectByteOrder(le, 0.0083))
        assertNull(ExifMath.detectByteOrder(le, 5.0))
    }

    @Test fun exposureRational() {
        assertEquals(URational(1, 120), ExifMath.exposureRational(0.008333333))
        assertEquals(URational(1, 120), ExifMath.exposureRational(0.0083)) // degraded value still recovers 1/120
        assertEquals(URational(1, 2), ExifMath.exposureRational(0.5))
        assertEquals(URational(2_000_000, 1_000_000), ExifMath.exposureRational(2.0))
        assertNull(ExifMath.exposureRational(0.0))
    }

    @Test fun offsets() {
        assertEquals("+01:00", ExifMath.formatOffset(60))
        assertEquals("-03:30", ExifMath.formatOffset(-210))
        assertEquals("+00:00", ExifMath.formatOffset(0))
    }

    @Test fun dates() {
        val utc = ExifMath.parseExifDateAsUtc("2026:12:10 18:30:00")!!
        assertEquals(1796927400000L, utc)
        assertEquals("2026:12:10 18:30:00", ExifMath.formatExifDate(utc, 0))
        assertEquals("2026:12:10 19:30:00", ExifMath.formatExifDate(utc, 60))
        assertNull(ExifMath.parseExifDateAsUtc("garbage"))
        // local 18:30 in UTC+1 -> instant 17:30Z
        assertEquals(60, ExifMath.inferOffsetMinutes(utc, utc - 3_600_000))
        assertEquals(0, ExifMath.inferOffsetMinutes(utc, utc + 20_000)) // seconds of skew round to 0
        assertNull(ExifMath.inferOffsetMinutes(utc, utc - 3L * 24 * 3_600_000))
    }

    @Test fun gpsUsable() {
        assertTrue(ExifMath.isUsableGps("38/1,42/1,30/1", "N", "9/1,8/1,20/1", "W"))
        assertFalse(ExifMath.isUsableGps("0/1,0/1,0/1", "", "0/1,0/1,0/1", ""))
        assertFalse(ExifMath.isUsableGps("0/1,0/1,0/1", "N", "0/1,0/1,0/1", "E"))
        assertFalse(ExifMath.isUsableGps(null, "N", "9/1,8/1,20/1", "W"))
    }
}
