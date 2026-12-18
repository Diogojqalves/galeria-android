package com.galeria.app.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class EditorGeometryTest {

    private val eps = 1e-3f

    private fun assertRect(expected: RectF2, actual: RectF2) {
        assertEquals("left", expected.left, actual.left, eps)
        assertEquals("top", expected.top, actual.top, eps)
        assertEquals("right", expected.right, actual.right, eps)
        assertEquals("bottom", expected.bottom, actual.bottom, eps)
    }

    @Test fun targetDecodeSize_keepsSmallImages() {
        assertEquals(IntSize2(4000, 3000), EditorGeometry.targetDecodeSize(4000, 3000))
    }

    @Test fun targetDecodeSize_downsamplesLongEdge() {
        assertEquals(IntSize2(4096, 3072), EditorGeometry.targetDecodeSize(12000, 9000))
        assertEquals(IntSize2(3072, 4096), EditorGeometry.targetDecodeSize(9000, 12000))
    }

    @Test fun fitContain_centersAndRoundTrips() {
        val t = EditorGeometry.fitContain(2000f, 1000f, 400f, 800f)
        assertEquals(0.2f, t.scale, eps)
        assertEquals(0f, t.tx, eps)
        assertEquals(300f, t.ty, eps)
        val s = t.toScreen(1000f, 500f)
        assertEquals(200f, s.x, eps); assertEquals(400f, s.y, eps)
        val i = t.toImage(s.x, s.y)
        assertEquals(1000f, i.x, eps); assertEquals(500f, i.y, eps)
    }

    @Test fun fitContain_withPadding() {
        val t = EditorGeometry.fitContain(100f, 100f, 200f, 300f, padding = 20f)
        assertEquals(1.6f, t.scale, eps)
        assertEquals(20f, t.tx, eps)
        assertEquals(70f, t.ty, eps)
    }

    @Test fun zoomPan_keepsFocusPointFixed() {
        val fit = EditorGeometry.fitContain(1000f, 1000f, 500f, 500f)
        val z = EditorGeometry.zoomPan(fit, fit, 2f, 250f, 250f, 0f, 0f, 1000f, 1000f, 500f, 500f)
        assertEquals(1f, z.scale, eps)
        val p = z.toImage(250f, 250f)
        assertEquals(500f, p.x, eps); assertEquals(500f, p.y, eps)
    }

    @Test fun zoomPan_clampsScaleAndPosition() {
        val fit = EditorGeometry.fitContain(1000f, 1000f, 500f, 500f)
        val out = EditorGeometry.zoomPan(fit, fit, 0.1f, 0f, 0f, 1000f, 1000f, 1000f, 1000f, 500f, 500f)
        assertEquals(fit, out)
        val zoomed = EditorGeometry.zoomPan(fit, fit, 2f, 250f, 250f, 10000f, 0f, 1000f, 1000f, 500f, 500f)
        assertEquals(0f, zoomed.tx, eps)
    }

    @Test fun orientation_rotateAndFlipCompose() {
        val w = 40f; val h = 30f
        // rotate CCW: (x, y) -> (y, W - x) in the currently oriented space
        fun ccw(p: Pt, curW: Float) = Pt(p.y, curW - p.x)
        val orientations = listOf(
            Orientation(), Orientation(1), Orientation(2), Orientation(3),
            Orientation(0, true), Orientation(1, true), Orientation(2, true), Orientation(3, true),
        )
        val pts = listOf(Pt(0f, 0f), Pt(10f, 5f), Pt(40f, 30f), Pt(3f, 27f))
        for (o in orientations) {
            val curW = o.orientedSize(w, h).first
            for (p in pts) {
                val expected = ccw(o.mapPoint(p.x, p.y, w, h), curW)
                val actual = o.rotateCcw().mapPoint(p.x, p.y, w, h)
                assertEquals("$o $p", expected, actual)
                val flipExpected = o.mapPoint(p.x, p.y, w, h).let { Pt(curW - it.x, it.y) }
                assertEquals(flipExpected, o.flipHorizontal().mapPoint(p.x, p.y, w, h))
            }
            assertEquals(o, o.rotateCcw().rotateCw())
            assertEquals(o, o.rotateCw().rotateCcw())
        }
        assertTrue(Orientation().rotateCcw().rotateCcw().rotateCcw().rotateCcw().isIdentity)
    }

    @Test fun orientation_mapPointCw() {
        // 90° CW: top-left goes to top-right
        assertEquals(Pt(30f, 0f), Orientation(1).mapPoint(0f, 0f, 40f, 30f))
        assertEquals(30f to 40f, Orientation(1).orientedSize(40f, 30f))
    }

    @Test fun rotateAndFlipRect() {
        val r = RectF2(10f, 20f, 30f, 25f)
        assertRect(RectF2(20f, 70f, 25f, 90f), EditorGeometry.rotateRectCcw(r, 100f))
        assertRect(RectF2(70f, 20f, 90f, 25f), EditorGeometry.flipRectHorizontal(r, 100f))
    }

    @Test fun centeredAspectRect_fits() {
        assertRect(RectF2(50f, 0f, 150f, 100f), EditorGeometry.centeredAspectRect(200f, 100f, 1f))
        assertRect(RectF2(0f, 12.5f, 100f, 87.5f), EditorGeometry.centeredAspectRect(100f, 100f, 4f / 3f))
    }

    @Test fun cropAspect_resolve() {
        assertNull(CropAspect.FREE.resolve(4f, 3f))
        assertEquals(4f / 3f, CropAspect.ORIGINAL.resolve(4f, 3f)!!, eps)
        assertEquals(9f / 16f, CropAspect.R9_16.resolve(4f, 3f)!!, eps)
    }

    @Test fun hitTest() {
        val r = RectF2(100f, 100f, 300f, 400f)
        assertEquals(CropHandle.TOP_LEFT, EditorGeometry.hitTestCropHandle(r, 95f, 110f, 20f))
        assertEquals(CropHandle.BOTTOM_RIGHT, EditorGeometry.hitTestCropHandle(r, 310f, 390f, 20f))
        assertEquals(CropHandle.TOP, EditorGeometry.hitTestCropHandle(r, 200f, 90f, 20f))
        assertEquals(CropHandle.LEFT, EditorGeometry.hitTestCropHandle(r, 105f, 250f, 20f))
        assertEquals(CropHandle.MOVE, EditorGeometry.hitTestCropHandle(r, 200f, 250f, 20f))
        assertNull(EditorGeometry.hitTestCropHandle(r, 10f, 10f, 20f))
    }

    @Test fun dragCrop_moveIsClamped() {
        val r = RectF2(10f, 10f, 50f, 50f)
        assertRect(RectF2(60f, 0f, 100f, 40f), EditorGeometry.dragCrop(r, CropHandle.MOVE, 500f, -500f, 100f, 100f, 10f, null))
    }

    @Test fun dragCrop_freeEdgesRespectBoundsAndMin() {
        val r = RectF2(10f, 10f, 50f, 50f)
        assertRect(RectF2(0f, 10f, 50f, 50f), EditorGeometry.dragCrop(r, CropHandle.LEFT, -100f, 0f, 100f, 100f, 10f, null))
        assertRect(RectF2(40f, 10f, 50f, 50f), EditorGeometry.dragCrop(r, CropHandle.LEFT, 100f, 0f, 100f, 100f, 10f, null))
        assertRect(RectF2(10f, 10f, 100f, 20f), EditorGeometry.dragCrop(r, CropHandle.BOTTOM_RIGHT, 80f, -60f, 100f, 100f, 10f, null))
    }

    @Test fun dragCrop_cornerKeepsAspect() {
        val r = RectF2(0f, 0f, 40f, 30f)
        val out = EditorGeometry.dragCrop(r, CropHandle.BOTTOM_RIGHT, 40f, 0f, 200f, 200f, 10f, 4f / 3f)
        assertRect(RectF2(0f, 0f, 80f, 60f), out)
        // clamped by the bottom bound: max height 90 -> width 120
        val big = EditorGeometry.dragCrop(r, CropHandle.BOTTOM_RIGHT, 1000f, 1000f, 200f, 90f, 10f, 4f / 3f)
        assertRect(RectF2(0f, 0f, 120f, 90f), big)
        // top-left anchored at bottom-right
        val tl = EditorGeometry.dragCrop(RectF2(100f, 100f, 140f, 130f), CropHandle.TOP_LEFT, -40f, -5f, 200f, 200f, 10f, 4f / 3f)
        assertRect(RectF2(60f, 70f, 140f, 130f), tl)
    }

    @Test fun orientation_allEightMappings() {
        // 4 x 2 bitmap; check where each corner goes. TL=(0,0) TR=(4,0) BL=(0,2) BR=(4,2)
        val w = 4f; val h = 2f
        fun corners(o: Orientation) = listOf(Pt(0f, 0f), Pt(4f, 0f), Pt(0f, 2f), Pt(4f, 2f)).map { o.mapPoint(it.x, it.y, w, h) }
        // identity
        assertEquals(listOf(Pt(0f, 0f), Pt(4f, 0f), Pt(0f, 2f), Pt(4f, 2f)), corners(Orientation(0, false)))
        // 90° CW -> 2 x 4: TL->TR, TR->BR, BL->TL, BR->BL
        assertEquals(listOf(Pt(2f, 0f), Pt(2f, 4f), Pt(0f, 0f), Pt(0f, 4f)), corners(Orientation(1, false)))
        // 180°
        assertEquals(listOf(Pt(4f, 2f), Pt(0f, 2f), Pt(4f, 0f), Pt(0f, 0f)), corners(Orientation(2, false)))
        // 270° CW -> 2 x 4: TL->BL, TR->TL, BL->BR, BR->TR
        assertEquals(listOf(Pt(0f, 4f), Pt(0f, 0f), Pt(2f, 4f), Pt(2f, 0f)), corners(Orientation(3, false)))
        // flipped variants: mirror x in the oriented space
        assertEquals(listOf(Pt(4f, 0f), Pt(0f, 0f), Pt(4f, 2f), Pt(0f, 2f)), corners(Orientation(0, true)))
        assertEquals(listOf(Pt(0f, 0f), Pt(0f, 4f), Pt(2f, 0f), Pt(2f, 4f)), corners(Orientation(1, true)))
        assertEquals(listOf(Pt(0f, 2f), Pt(4f, 2f), Pt(0f, 0f), Pt(4f, 0f)), corners(Orientation(2, true)))
        assertEquals(listOf(Pt(2f, 4f), Pt(2f, 0f), Pt(0f, 4f), Pt(0f, 0f)), corners(Orientation(3, true)))
        // all 8 distinct
        val all = (0..3).flatMap { q -> listOf(Orientation(q, false), Orientation(q, true)) }.map { corners(it) }
        assertEquals(8, all.toSet().size)
    }

    @Test fun orientation_rotateCwMatchesRect() {
        val w = 40f; val h = 30f
        val r = RectF2(5f, 6f, 20f, 25f)
        val o = Orientation()
        val rotated = EditorGeometry.rotateRectCw(r, h)
        val p = o.rotateCw().mapPoint(r.left, r.top, w, h) // TL of rect -> top-right of rotated rect
        assertEquals(rotated.right, p.x, eps)
        assertEquals(rotated.top, p.y, eps)
        // CW then CCW returns the original rect
        assertRect(r, EditorGeometry.rotateRectCcw(rotated, h))
    }

    @Test fun straightenScale_values() {
        assertEquals(1f, EditorGeometry.straightenScale(400f, 300f, 0f), eps)
        // square rotated 45° needs sqrt(2)
        assertEquals(Math.sqrt(2.0).toFloat(), EditorGeometry.straightenScale(100f, 100f, 45f), eps)
        // symmetric in sign
        assertEquals(
            EditorGeometry.straightenScale(400f, 300f, 10f),
            EditorGeometry.straightenScale(400f, 300f, -10f), eps,
        )
        // 4:3 at 10°: max((4c+3s)/4, (4s+3c)/3)
        val c = Math.cos(Math.toRadians(10.0)).toFloat(); val s = Math.sin(Math.toRadians(10.0)).toFloat()
        assertEquals(maxOf((4 * c + 3 * s) / 4, (4 * s + 3 * c) / 3), EditorGeometry.straightenScale(400f, 300f, 10f), eps)
    }

    @Test fun straightenScale_coversFrame() {
        // Every corner of the w x h frame must lie inside the rotated + scaled image.
        val w = 400f; val h = 300f
        for (deg in listOf(-45f, -20f, -3.5f, 0.5f, 7f, 30f, 45f)) {
            val k = EditorGeometry.straightenScale(w, h, deg)
            val rad = Math.toRadians(deg.toDouble())
            for ((x, y) in listOf(-w / 2 to -h / 2, w / 2 to -h / 2, -w / 2 to h / 2, w / 2 to h / 2)) {
                // inverse-rotate the frame corner into the image's axes
                val ix = (x * Math.cos(rad) + y * Math.sin(rad)).toFloat()
                val iy = (-x * Math.sin(rad) + y * Math.cos(rad)).toFloat()
                assertTrue("deg=$deg", abs(ix) <= k * w / 2 + 0.01f && abs(iy) <= k * h / 2 + 0.01f)
            }
        }
    }

    @Test fun snapStraighten_roundsAndClamps() {
        assertEquals(1.5f, EditorGeometry.snapStraighten(1.3f), eps)
        assertEquals(-45f, EditorGeometry.snapStraighten(-80f), eps)
        assertEquals(0f, EditorGeometry.snapStraighten(0.2f), eps)
    }

    @Test fun dragCrop_edgeKeepsAspectCentered() {
        val r = RectF2(50f, 50f, 90f, 90f)
        val out = EditorGeometry.dragCrop(r, CropHandle.RIGHT, 20f, 0f, 200f, 200f, 10f, 1f)
        assertRect(RectF2(50f, 40f, 110f, 100f), out)
        val tall = EditorGeometry.dragCrop(r, CropHandle.TOP, 0f, -1000f, 200f, 200f, 10f, 1f)
        // limited by width: centre x = 70 -> max width 140
        assertRect(RectF2(25f, 0f, 115f, 90f), tall)
    }

    @Test fun dragCrop_minSize() {
        val r = RectF2(0f, 0f, 100f, 100f)
        val out = EditorGeometry.dragCrop(r, CropHandle.BOTTOM_RIGHT, -1000f, -1000f, 100f, 100f, 20f, 1f)
        assertRect(RectF2(0f, 0f, 20f, 20f), out)
    }

    @Test fun toPixelRect_clamps() {
        assertEquals(IntRect2(0, 0, 100, 50), EditorGeometry.toPixelRect(RectF2(-3f, -0.2f, 100.4f, 70f), 100, 50))
        val tiny = EditorGeometry.toPixelRect(RectF2(10f, 10f, 10.1f, 10.1f), 100, 50)
        assertEquals(1, tiny.width); assertEquals(1, tiny.height)
    }

    @Test fun editedDisplayName() {
        assertEquals("IMG_1234_editado_20261217_101010.jpg", EditorGeometry.editedDisplayName("IMG_1234.jpg", "20261217_101010", false))
        assertEquals("a.b_editado_ts.png", EditorGeometry.editedDisplayName("a.b.png", "ts", true))
        assertEquals("IMG_editado_ts.jpg", EditorGeometry.editedDisplayName(null, "ts", false))
    }

    @Test fun farEnough() {
        assertTrue(EditorGeometry.farEnough(null, Pt(0f, 0f), 5f))
        assertTrue(!EditorGeometry.farEnough(Pt(0f, 0f), Pt(1f, 1f), 5f))
        assertTrue(EditorGeometry.farEnough(Pt(0f, 0f), Pt(3f, 4f), 5f))
    }
}
