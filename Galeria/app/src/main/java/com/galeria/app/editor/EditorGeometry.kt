package com.galeria.app.editor

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * Pure-Kotlin geometry for the photo editor (no Android dependencies, unit-tested).
 *
 * Coordinate spaces:
 *  - "bitmap" space: pixels of the current working bitmap.
 *  - "oriented" space: bitmap space after the pending crop-tool rotation/flip ([Orientation]).
 *  - "screen" space: pixels of the editor view; mapped from image space with [ViewTransform].
 */

data class Pt(val x: Float, val y: Float)

data class RectF2(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f

    fun contains(x: Float, y: Float): Boolean = x in left..right && y in top..bottom
    fun translate(dx: Float, dy: Float) = RectF2(left + dx, top + dy, right + dx, bottom + dy)

    companion object {
        fun ofSize(w: Float, h: Float) = RectF2(0f, 0f, w, h)
    }
}

data class IntRect2(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

data class IntSize2(val width: Int, val height: Int)

/** Aspect ratio presets for the crop tool; [ratio] is width / height. */
enum class CropAspect(val label: String, private val ratio: Float?) {
    FREE("Livre", null),
    ORIGINAL("Original", null),
    SQUARE("1:1", 1f),
    R4_3("4:3", 4f / 3f),
    R3_4("3:4", 3f / 4f),
    R16_9("16:9", 16f / 9f),
    R9_16("9:16", 9f / 16f);

    /** Resolved width/height ratio, or null for free cropping. */
    fun resolve(imageW: Float, imageH: Float): Float? = when (this) {
        FREE -> null
        ORIGINAL -> if (imageH > 0f) imageW / imageH else null
        else -> ratio
    }
}

enum class CropHandle { TOP_LEFT, TOP, TOP_RIGHT, RIGHT, BOTTOM_RIGHT, BOTTOM, BOTTOM_LEFT, LEFT, MOVE }

/**
 * Orientation applied by the crop tool: oriented = flipH^[flipped] ∘ rotCW^[quarterTurnsCw] (bitmap).
 * The flip is horizontal in the *displayed* (oriented) space.
 */
data class Orientation(val quarterTurnsCw: Int = 0, val flipped: Boolean = false) {
    val isIdentity: Boolean get() = quarterTurnsCw == 0 && !flipped

    /** Rotate the displayed image 90° counter-clockwise. (rotCCW ∘ flipH = flipH ∘ rotCW) */
    fun rotateCcw(): Orientation =
        if (!flipped) copy(quarterTurnsCw = (quarterTurnsCw + 3) % 4)
        else copy(quarterTurnsCw = (quarterTurnsCw + 1) % 4)

    /** Rotate the displayed image 90° clockwise. */
    fun rotateCw(): Orientation =
        if (!flipped) copy(quarterTurnsCw = (quarterTurnsCw + 1) % 4)
        else copy(quarterTurnsCw = (quarterTurnsCw + 3) % 4)

    /** Mirror the displayed image horizontally. */
    fun flipHorizontal(): Orientation = copy(flipped = !flipped)

    /** Size of the oriented image for a bitmap of [w] x [h]. */
    fun orientedSize(w: Float, h: Float): Pair<Float, Float> =
        if (quarterTurnsCw % 2 == 1) h to w else w to h

    /** Maps a bitmap-space point to oriented space for a bitmap of [w] x [h]. */
    fun mapPoint(x: Float, y: Float, w: Float, h: Float): Pt {
        val r = when (quarterTurnsCw % 4) {
            1 -> Pt(h - y, x)
            2 -> Pt(w - x, h - y)
            3 -> Pt(y, w - x)
            else -> Pt(x, y)
        }
        if (!flipped) return r
        val ow = orientedSize(w, h).first
        return Pt(ow - r.x, r.y)
    }
}

/** screen = image * scale + (tx, ty) */
data class ViewTransform(val scale: Float, val tx: Float, val ty: Float) {
    fun toScreen(x: Float, y: Float) = Pt(x * scale + tx, y * scale + ty)
    fun toImage(sx: Float, sy: Float) = Pt((sx - tx) / scale, (sy - ty) / scale)
    fun rectToScreen(r: RectF2) =
        RectF2(r.left * scale + tx, r.top * scale + ty, r.right * scale + tx, r.bottom * scale + ty)
    fun rectToImage(r: RectF2) =
        RectF2((r.left - tx) / scale, (r.top - ty) / scale, (r.right - tx) / scale, (r.bottom - ty) / scale)
}

object EditorGeometry {

    const val MAX_DECODE_EDGE = 4096

    /** Target decode size so that the long edge is at most [maxEdge], keeping the aspect ratio. */
    fun targetDecodeSize(w: Int, h: Int, maxEdge: Int = MAX_DECODE_EDGE): IntSize2 {
        val long = max(w, h)
        if (long <= maxEdge || long <= 0) return IntSize2(w, h)
        val s = maxEdge.toDouble() / long
        return IntSize2(max(1, (w * s).roundToInt()), max(1, (h * s).roundToInt()))
    }

    /** Fit (contain) a content of [cw] x [ch] centred in a view of [vw] x [vh] with [padding] on every side. */
    fun fitContain(cw: Float, ch: Float, vw: Float, vh: Float, padding: Float = 0f): ViewTransform {
        if (cw <= 0f || ch <= 0f) return ViewTransform(1f, 0f, 0f)
        val aw = max(1f, vw - 2 * padding)
        val ah = max(1f, vh - 2 * padding)
        val s = min(aw / cw, ah / ch)
        return ViewTransform(s, (vw - cw * s) / 2f, (vh - ch * s) / 2f)
    }

    /**
     * Applies a pinch/pan gesture: zoom by [zoom] around the screen point ([fx], [fy]) then pan by ([px], [py]).
     * The scale is kept within [fit].scale .. [fit].scale * [maxZoom] and the image is kept on screen.
     */
    fun zoomPan(
        current: ViewTransform, fit: ViewTransform, zoom: Float, fx: Float, fy: Float, px: Float, py: Float,
        imgW: Float, imgH: Float, viewW: Float, viewH: Float, maxZoom: Float = 6f,
    ): ViewTransform {
        val newScale = (current.scale * zoom).coerceIn(fit.scale, fit.scale * maxZoom)
        val z = newScale / current.scale
        val tx = fx - (fx - current.tx) * z + px
        val ty = fy - (fy - current.ty) * z + py
        return clampToView(ViewTransform(newScale, tx, ty), imgW, imgH, viewW, viewH)
    }

    /** Centres the image on an axis where it is smaller than the view, otherwise prevents empty gaps. */
    fun clampToView(t: ViewTransform, imgW: Float, imgH: Float, viewW: Float, viewH: Float): ViewTransform {
        val sw = imgW * t.scale
        val sh = imgH * t.scale
        val tx = if (sw <= viewW) (viewW - sw) / 2f else t.tx.coerceIn(viewW - sw, 0f)
        val ty = if (sh <= viewH) (viewH - sh) / 2f else t.ty.coerceIn(viewH - sh, 0f)
        return ViewTransform(t.scale, tx, ty)
    }

    /** Largest rect of [ratio] (w/h) centred inside a [w] x [h] image. */
    fun centeredAspectRect(w: Float, h: Float, ratio: Float): RectF2 {
        val (rw, rh) = if (w / h > ratio) (h * ratio) to h else w to (w / ratio)
        val l = (w - rw) / 2f
        val t = (h - rh) / 2f
        return RectF2(l, t, l + rw, t + rh)
    }

    /** Rect transform when the oriented image ([w] x [h]) is rotated 90° CCW: (x, y) -> (y, w - x). */
    fun rotateRectCcw(r: RectF2, w: Float): RectF2 = RectF2(r.top, w - r.right, r.bottom, w - r.left)

    /** Rect transform when the oriented image ([w] x [h]) is rotated 90° CW: (x, y) -> (h - y, x). */
    fun rotateRectCw(r: RectF2, h: Float): RectF2 = RectF2(h - r.bottom, r.left, h - r.top, r.right)

    const val MAX_STRAIGHTEN_DEG = 45f

    /** Rounds a straighten angle to [step] degrees and clamps it to ±[MAX_STRAIGHTEN_DEG]. */
    fun snapStraighten(deg: Float, step: Float = 0.5f): Float =
        ((deg / step).roundToInt() * step).coerceIn(-MAX_STRAIGHTEN_DEG, MAX_STRAIGHTEN_DEG)

    /**
     * Scale to apply to a [w] x [h] image rotated by [deg] (about its centre) so that it fully covers the
     * original axis-aligned [w] x [h] frame, i.e. no empty corners. The output keeps the [w] x [h] size.
     * Derivation: the frame, seen in the rotated image's axes, has half-extents
     * ((w·cos + h·sin)/2, (w·sin + h·cos)/2); both must fit within (s·w/2, s·h/2).
     */
    fun straightenScale(w: Float, h: Float, deg: Float): Float {
        if (w <= 0f || h <= 0f) return 1f
        val rad = Math.toRadians(abs(deg).toDouble())
        val c = kotlin.math.cos(rad).toFloat()
        val s = kotlin.math.sin(rad).toFloat()
        return max((w * c + h * s) / w, (w * s + h * c) / h)
    }

    /** Rect transform when the oriented image of width [w] is mirrored horizontally. */
    fun flipRectHorizontal(r: RectF2, w: Float): RectF2 = RectF2(w - r.right, r.top, w - r.left, r.bottom)

    /** Finds which crop handle (if any) is under the screen point, given the crop rect in screen space. */
    fun hitTestCropHandle(rect: RectF2, x: Float, y: Float, radius: Float): CropHandle? {
        if (x < rect.left - radius || x > rect.right + radius || y < rect.top - radius || y > rect.bottom + radius) {
            return null
        }
        val dl = abs(x - rect.left)
        val dr = abs(x - rect.right)
        val dt = abs(y - rect.top)
        val db = abs(y - rect.bottom)
        // -1 = left/top, 1 = right/bottom, 0 = none
        val hx = when {
            dl <= radius && dr <= radius -> if (dl <= dr) -1 else 1
            dl <= radius -> -1
            dr <= radius -> 1
            else -> 0
        }
        val hy = when {
            dt <= radius && db <= radius -> if (dt <= db) -1 else 1
            dt <= radius -> -1
            db <= radius -> 1
            else -> 0
        }
        return when {
            hx == -1 && hy == -1 -> CropHandle.TOP_LEFT
            hx == 1 && hy == -1 -> CropHandle.TOP_RIGHT
            hx == 1 && hy == 1 -> CropHandle.BOTTOM_RIGHT
            hx == -1 && hy == 1 -> CropHandle.BOTTOM_LEFT
            hx == -1 -> CropHandle.LEFT
            hx == 1 -> CropHandle.RIGHT
            hy == -1 -> CropHandle.TOP
            hy == 1 -> CropHandle.BOTTOM
            rect.contains(x, y) -> CropHandle.MOVE
            else -> null
        }
    }

    private fun clampLoHi(v: Float, lo: Float, hi: Float): Float = min(max(v, lo), hi)

    /**
     * Computes the new crop rect (image space) after dragging [handle] by ([dx], [dy]) (image space, total since
     * the gesture started) from [start]. Keeps the rect inside [bw] x [bh], at least [minSize] on each side and,
     * if [aspect] is not null, at the given width/height ratio.
     */
    fun dragCrop(
        start: RectF2, handle: CropHandle, dx: Float, dy: Float,
        bw: Float, bh: Float, minSize: Float, aspect: Float?,
    ): RectF2 {
        val m = min(minSize, min(bw, bh))
        if (handle == CropHandle.MOVE) {
            val cdx = clampLoHi(dx, -start.left, bw - start.right)
            val cdy = clampLoHi(dy, -start.top, bh - start.bottom)
            return start.translate(cdx, cdy)
        }
        val movesLeft = handle == CropHandle.LEFT || handle == CropHandle.TOP_LEFT || handle == CropHandle.BOTTOM_LEFT
        val movesRight = handle == CropHandle.RIGHT || handle == CropHandle.TOP_RIGHT || handle == CropHandle.BOTTOM_RIGHT
        val movesTop = handle == CropHandle.TOP || handle == CropHandle.TOP_LEFT || handle == CropHandle.TOP_RIGHT
        val movesBottom = handle == CropHandle.BOTTOM || handle == CropHandle.BOTTOM_LEFT || handle == CropHandle.BOTTOM_RIGHT

        if (aspect == null || aspect <= 0f) {
            var l = start.left
            var t = start.top
            var r = start.right
            var b = start.bottom
            if (movesLeft) l = min(max(start.left + dx, 0f), max(0f, start.right - m))
            if (movesRight) r = max(min(start.right + dx, bw), min(bw, start.left + m))
            if (movesTop) t = min(max(start.top + dy, 0f), max(0f, start.bottom - m))
            if (movesBottom) b = max(min(start.bottom + dy, bh), min(bh, start.top + m))
            return RectF2(l, t, r, b)
        }

        val a = aspect
        val minW = max(m, m * a)
        val isCorner = (movesLeft || movesRight) && (movesTop || movesBottom)
        if (isCorner) {
            val ax = if (movesLeft) start.right else start.left
            val ay = if (movesTop) start.bottom else start.top
            val px = (if (movesLeft) start.left else start.right) + dx
            val py = (if (movesTop) start.top else start.bottom) + dy
            val propW = if (movesLeft) ax - px else px - ax
            val propH = if (movesTop) ay - py else py - ay
            val maxW = min(if (movesLeft) ax else bw - ax, (if (movesTop) ay else bh - ay) * a)
            val w = clampLoHi(max(propW, propH * a), minW, maxW)
            val h = w / a
            val l = if (movesLeft) ax - w else ax
            val t = if (movesTop) ay - h else ay
            return RectF2(l, t, l + w, t + h)
        }
        if (movesLeft || movesRight) {
            val ax = if (movesLeft) start.right else start.left
            val propW = if (movesLeft) ax - (start.left + dx) else (start.right + dx) - ax
            val cy = start.centerY
            val maxH = 2f * min(cy, bh - cy)
            val maxW = min(if (movesLeft) ax else bw - ax, maxH * a)
            val w = clampLoHi(propW, minW, maxW)
            val h = w / a
            val l = if (movesLeft) ax - w else ax
            return RectF2(l, cy - h / 2f, l + w, cy + h / 2f)
        }
        // top / bottom
        val ay = if (movesTop) start.bottom else start.top
        val propH = if (movesTop) ay - (start.top + dy) else (start.bottom + dy) - ay
        val cx = start.centerX
        val maxW = 2f * min(cx, bw - cx)
        val maxH = min(if (movesTop) ay else bh - ay, maxW / a)
        val minH = minW / a
        val h = clampLoHi(propH, minH, maxH)
        val w = h * a
        val t = if (movesTop) ay - h else ay
        return RectF2(cx - w / 2f, t, cx + w / 2f, t + h)
    }

    /** Converts an image-space crop rect to whole pixels inside [w] x [h] (at least 1x1). */
    fun toPixelRect(r: RectF2, w: Int, h: Int): IntRect2 {
        val l = r.left.roundToInt().coerceIn(0, max(0, w - 1))
        val t = r.top.roundToInt().coerceIn(0, max(0, h - 1))
        val rr = r.right.roundToInt().coerceIn(l + 1, max(l + 1, w))
        val bb = r.bottom.roundToInt().coerceIn(t + 1, max(t + 1, h))
        return IntRect2(l, t, rr, bb)
    }

    /** "<name sem extensão>_editado_<timestamp>.jpg|png" */
    fun editedDisplayName(original: String?, timestamp: String, png: Boolean): String {
        val name = original?.trim().orEmpty()
        val dot = name.lastIndexOf('.')
        val base = (if (dot > 0) name.substring(0, dot) else name).ifBlank { "IMG" }
        return "${base}_editado_$timestamp.${if (png) "png" else "jpg"}"
    }

    /** Whether a new point is far enough from the previous one to be added to a stroke. */
    fun farEnough(prev: Pt?, next: Pt, minDistance: Float): Boolean {
        if (prev == null) return true
        val dx = next.x - prev.x
        val dy = next.y - prev.y
        return dx * dx + dy * dy >= minDistance * minDistance
    }
}
