package com.galeria.app.editor

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Text look (WhatsApp-like). */
enum class TextLook(val label: String) {
    PLAIN("Simples"),
    BOX("Fundo"),
    OUTLINE("Contorno");

    fun next(): TextLook = entries[(ordinal + 1) % entries.size]
}

/**
 * A text or emoji object placed on the photo, in bitmap coordinates of the current base:
 * centre ([cx], [cy]), uniform [scale], [rotation] in degrees (clockwise), font size [baseSize] px at scale 1.
 * [w] x [h] is the unscaled measured size including padding (used for hit testing).
 */
data class OverlayItem(
    val id: Long,
    val text: String,
    val emoji: Boolean,
    val color: Int,
    val look: TextLook,
    val cx: Float,
    val cy: Float,
    val scale: Float,
    val rotation: Float,
    val baseSize: Float,
    val w: Float,
    val h: Float,
)

/** Pure maths for overlay items (unit-tested). */
object OverlayMath {
    const val MIN_SCALE = 0.2f
    const val MAX_SCALE = 8f

    /** Maps the bitmap point ([x], [y]) into the item's local (unrotated, unscaled) frame centred on 0,0. */
    fun toLocal(item: OverlayItem, x: Float, y: Float): Pt {
        val dx = x - item.cx
        val dy = y - item.cy
        val rad = Math.toRadians(-item.rotation.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        return Pt((dx * c - dy * s) / item.scale, (dx * s + dy * c) / item.scale)
    }

    /** True if the bitmap point hits the item; [slop] is extra margin in bitmap px. */
    fun hit(item: OverlayItem, x: Float, y: Float, slop: Float = 0f): Boolean {
        val p = toLocal(item, x, y)
        val m = slop / item.scale
        return abs(p.x) <= item.w / 2f + m && abs(p.y) <= item.h / 2f + m
    }

    /** Top-most item under the point (items are drawn in list order, so search from the end). */
    fun topHit(items: List<OverlayItem>, x: Float, y: Float, slop: Float = 0f): OverlayItem? =
        items.lastOrNull { hit(it, x, y, slop) }

    /** Applies a gesture: pan in bitmap px, zoom factor, rotation delta in degrees. */
    fun transform(item: OverlayItem, dx: Float, dy: Float, zoom: Float, rotationDelta: Float): OverlayItem =
        item.copy(
            cx = item.cx + dx,
            cy = item.cy + dy,
            scale = (item.scale * zoom).coerceIn(MIN_SCALE, MAX_SCALE),
            rotation = normalizeDegrees(item.rotation + rotationDelta),
        )

    /** Opaque black: colour emoji glyphs are drawn with the paint's alpha, so it must be 255 (0 = invisible). */
    const val EMOJI_PAINT_COLOR: Int = 0xFF000000.toInt()

    fun newEmoji(id: Long, emoji: String, center: Pt, baseSize: Float, w: Float, h: Float) = OverlayItem(
        id, emoji, true, EMOJI_PAINT_COLOR, TextLook.PLAIN, center.x, center.y, 1f, 0f, baseSize, w, h,
    )

    /** Colour to paint an item's glyphs with; emoji always opaque regardless of the stored colour. */
    fun paintColor(item: OverlayItem): Int =
        if (item.emoji) EMOJI_PAINT_COLOR else item.color

    fun normalizeDegrees(d: Float): Float {
        var r = d % 360f
        if (r > 180f) r -= 360f
        if (r <= -180f) r += 360f
        return r
    }
}
