package com.galeria.app.editor

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayAndAdjustTest {

    private val eps = 1e-3f

    private fun item(id: Long = 1, cx: Float = 100f, cy: Float = 100f, scale: Float = 1f, rot: Float = 0f) =
        OverlayItem(id, "Olá", false, 0, TextLook.PLAIN, cx, cy, scale, rot, 40f, 80f, 40f)

    // ------------------------------------------------------------------ overlay items

    @Test fun hit_axisAligned() {
        val it = item()
        assertTrue(OverlayMath.hit(it, 100f, 100f))
        assertTrue(OverlayMath.hit(it, 139f, 119f))
        assertFalse(OverlayMath.hit(it, 141f, 100f))
        assertTrue(OverlayMath.hit(it, 141f, 100f, slop = 2f))
    }

    @Test fun hit_scaledAndRotated() {
        val r = item(scale = 2f, rot = 90f) // 80x40 scaled 2x -> 160x80, rotated 90° -> 80 wide, 160 tall
        assertTrue(OverlayMath.hit(r, 100f, 175f))
        assertFalse(OverlayMath.hit(r, 175f, 100f))
        val local = OverlayMath.toLocal(r, 100f, 180f)
        assertEquals(40f, local.x, eps) // 80 px down / scale 2 = 40 along the item's x axis
        assertEquals(0f, local.y, eps)
    }

    @Test fun topHit_returnsLastDrawn() {
        val a = item(1)
        val b = item(2)
        assertEquals(2L, OverlayMath.topHit(listOf(a, b), 100f, 100f)?.id)
        assertNull(OverlayMath.topHit(listOf(a, b), 500f, 500f))
    }

    @Test fun transform_appliesAndClamps() {
        val t = OverlayMath.transform(item(), 10f, -5f, 2f, 30f)
        assertEquals(110f, t.cx, eps); assertEquals(95f, t.cy, eps)
        assertEquals(2f, t.scale, eps); assertEquals(30f, t.rotation, eps)
        assertEquals(OverlayMath.MAX_SCALE, OverlayMath.transform(item(), 0f, 0f, 100f, 0f).scale, eps)
        assertEquals(OverlayMath.MIN_SCALE, OverlayMath.transform(item(), 0f, 0f, 0.001f, 0f).scale, eps)
        assertEquals(-170f, OverlayMath.transform(item(rot = 170f), 0f, 0f, 1f, 20f).rotation, eps)
    }

    @Test fun emoji_isOpaque() {
        val e = OverlayMath.newEmoji(7, "😀", Pt(10f, 20f), 50f, 60f, 60f)
        assertTrue(e.emoji)
        assertEquals(0xFF, (e.color ushr 24) and 0xFF)
        // even an item stored with colour 0 (old bug) is painted opaque
        val legacy = e.copy(color = 0)
        assertEquals(0xFF, (OverlayMath.paintColor(legacy) ushr 24) and 0xFF)
        // text keeps its own colour
        assertEquals(0x12345678, OverlayMath.paintColor(item().copy(color = 0x12345678)))
        assertEquals(10f, e.cx, eps); assertEquals(20f, e.cy, eps); assertEquals(1f, e.scale, eps)
    }

    @Test fun textLook_cycles() {
        assertEquals(TextLook.BOX, TextLook.PLAIN.next())
        assertEquals(TextLook.PLAIN, TextLook.OUTLINE.next())
    }

    // ------------------------------------------------------------------ adjustments

    @Test fun matrix_nullWhenNeutral() {
        assertNull(AdjustMath.matrix(0f, 0f, 0f, 0f))
    }

    @Test fun concat_withIdentity() {
        val m = AdjustMath.saturation(0.3f)
        assertArrayEquals(m, AdjustMath.concat(AdjustMath.identity(), m), eps)
        assertArrayEquals(m, AdjustMath.concat(m, AdjustMath.identity()), eps)
    }

    @Test fun concat_matchesSequentialApply() {
        val a = AdjustMath.contrast(0.5f)
        val b = AdjustMath.brightness(0.2f)
        val seq = AdjustMath.apply(a, *AdjustMath.apply(b, 100f, 50f, 20f).let { floatArrayOf(it[0], it[1], it[2]) })
        val combined = AdjustMath.apply(AdjustMath.concat(a, b), 100f, 50f, 20f)
        for (i in 0 until 3) assertEquals(seq[i], combined[i], 0.01f)
    }

    private fun AdjustMath.apply(m: FloatArray, vararg rgb: Float) = apply(m, rgb[0], rgb[1], rgb[2])

    @Test fun brightness_offsets() {
        val out = AdjustMath.apply(AdjustMath.matrix(50f, 0f, 0f, 0f)!!, 100f, 100f, 100f)
        assertEquals(151f, out[0], 0.01f) // +0.5 * 0.4 * 255 = 51
        assertEquals(255f, out[3], 0.01f) // alpha untouched
    }

    @Test fun saturation_minusHundredIsGrey() {
        val out = AdjustMath.apply(AdjustMath.matrix(0f, 0f, -100f, 0f)!!, 200f, 50f, 10f)
        assertEquals(out[0], out[1], 0.01f)
        assertEquals(out[1], out[2], 0.01f)
        assertEquals(0.2126f * 200 + 0.7152f * 50 + 0.0722f * 10, out[0], 0.01f)
    }

    @Test fun contrast_keepsMidGrey() {
        for (c in listOf(-100f, -30f, 40f, 100f)) {
            val out = AdjustMath.apply(AdjustMath.matrix(0f, c, 0f, 0f)!!, 128f, 128f, 128f)
            assertEquals(128f, out[0], 0.01f)
        }
        val hi = AdjustMath.apply(AdjustMath.matrix(0f, 100f, 0f, 0f)!!, 200f, 200f, 200f)
        assertEquals(255f, hi[0], 0.01f) // clamped
    }

    @Test fun warmth_shiftsRedAndBlue() {
        val out = AdjustMath.apply(AdjustMath.matrix(0f, 0f, 0f, 100f)!!, 100f, 100f, 100f)
        assertTrue(out[0] > 100f && out[2] < 100f)
        val cool = AdjustMath.apply(AdjustMath.matrix(0f, 0f, 0f, -100f)!!, 100f, 100f, 100f)
        assertTrue(cool[0] < 100f && cool[2] > 100f)
    }

    // ------------------------------------------------------------------ EXIF date helpers

    @Test fun parseOffset() {
        assertEquals(60, ExifMath.parseOffset("+01:00"))
        assertEquals(-210, ExifMath.parseOffset("-03:30"))
        assertEquals(330, ExifMath.parseOffset("+0530"))
        assertNull(ExifMath.parseOffset("garbage"))
        assertNull(ExifMath.parseOffset(null))
    }

    @Test fun exifDateToEpoch() {
        val utc = ExifMath.parseExifDateAsUtc("2026:12:10 18:30:00")!!
        assertEquals(utc - 3_600_000L, ExifMath.exifDateToEpoch("2026:12:10 18:30:00", 60))
        assertNull(ExifMath.exifDateToEpoch("x", 0))
    }
}
