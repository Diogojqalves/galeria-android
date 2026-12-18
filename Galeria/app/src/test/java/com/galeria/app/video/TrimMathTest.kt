package com.galeria.app.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrimMathTest {

    @Test fun clampStart_respectsMinLength() {
        assertEquals(9_000L, TrimMath.clampStart(9_800L, 10_000L, 20_000L))
        assertEquals(0L, TrimMath.clampStart(-500L, 10_000L, 20_000L))
        assertEquals(3_000L, TrimMath.clampStart(3_000L, 10_000L, 20_000L))
    }

    @Test fun clampEnd_respectsMinLengthAndDuration() {
        assertEquals(6_000L, TrimMath.clampEnd(5_200L, 5_000L, 20_000L))
        assertEquals(20_000L, TrimMath.clampEnd(25_000L, 5_000L, 20_000L))
        assertEquals(12_000L, TrimMath.clampEnd(12_000L, 5_000L, 20_000L))
    }

    @Test fun shortVideo_minLengthIsWholeVideo() {
        assertEquals(600L, TrimMath.minLength(600L))
        assertEquals(0L, TrimMath.clampStart(300L, 600L, 600L))
        assertEquals(600L, TrimMath.clampEnd(100L, 0L, 600L))
    }

    @Test fun pxMsRoundTrip() {
        assertEquals(5_000L, TrimMath.pxToMs(50f, 100f, 10_000L))
        assertEquals(0L, TrimMath.pxToMs(-20f, 100f, 10_000L))
        assertEquals(10_000L, TrimMath.pxToMs(150f, 100f, 10_000L))
        assertEquals(25f, TrimMath.msToPx(2_500L, 100f, 10_000L), 0.001f)
        assertEquals(0L, TrimMath.pxToMs(10f, 0f, 10_000L))
        assertEquals(0f, TrimMath.msToPx(10L, 100f, 0L), 0f)
    }

    @Test fun formatTime() {
        assertEquals("0:00.0", TrimMath.formatTime(0))
        assertEquals("0:05.3", TrimMath.formatTime(5_399))
        assertEquals("1:02.5", TrimMath.formatTime(62_500))
        assertEquals("75:00.0", TrimMath.formatTime(4_500_000))
        assertEquals("0:00.0", TrimMath.formatTime(-10))
    }

    @Test fun pickHandle() {
        assertEquals(TrimHandle.START, TrimMath.pickHandle(12f, 10f, 200f, 40f))
        assertEquals(TrimHandle.END, TrimMath.pickHandle(190f, 10f, 200f, 40f))
        assertNull(TrimMath.pickHandle(100f, 10f, 200f, 40f))
        // Overlapping handles: side of the touch decides.
        assertEquals(TrimHandle.START, TrimMath.pickHandle(95f, 100f, 100f, 40f))
        assertEquals(TrimHandle.END, TrimMath.pickHandle(105f, 100f, 100f, 40f))
    }

    @Test fun isTrimmedAndLoop() {
        assertFalse(TrimMath.isTrimmed(0, 10_000, 10_000))
        assertFalse(TrimMath.isTrimmed(30, 9_980, 10_000))
        assertTrue(TrimMath.isTrimmed(1_000, 10_000, 10_000))
        assertTrue(TrimMath.isTrimmed(0, 8_000, 10_000))
        assertTrue(TrimMath.shouldLoop(8_000, 8_000))
        assertFalse(TrimMath.shouldLoop(7_999, 8_000))
        assertEquals(2_000L, TrimMath.clampPosition(500, 2_000, 8_000))
        assertEquals(8_000L, TrimMath.clampPosition(9_000, 2_000, 8_000))
    }

    @Test fun thumbnailTimes() {
        val t = TrimMath.thumbnailTimesUs(10_000, 10)
        assertEquals(10, t.size)
        assertEquals(500_000L, t.first())
        assertEquals(9_500_000L, t.last())
        assertTrue(TrimMath.thumbnailTimesUs(0, 10).isEmpty())
    }

    @Test fun displayName() {
        assertEquals("VID_1_cortado_20261217_120000.mp4", TrimMath.trimmedDisplayName("VID_1.mp4", "20261217_120000"))
        assertEquals("clip.v2_cortado_X.mp4", TrimMath.trimmedDisplayName("clip.v2.mkv", "X"))
        assertEquals("video_cortado_X.mp4", TrimMath.trimmedDisplayName(null, "X"))
        assertEquals(".hidden_cortado_X.mp4", TrimMath.trimmedDisplayName(".hidden", "X"))
    }
}
