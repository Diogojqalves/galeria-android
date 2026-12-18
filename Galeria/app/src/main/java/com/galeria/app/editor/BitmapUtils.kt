package com.galeria.app.editor

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.provider.OpenableColumns
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.net.Uri
import android.provider.MediaStore
import android.system.Os
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * A finished brush stroke, in bitmap coordinates of the bitmap it was drawn on.
 * [erase] strokes clear previously drawn strokes (never the photo) on the stroke layer.
 */
class DrawStroke(val points: List<Pt>, val color: Int, val width: Float, val erase: Boolean = false) {
    val path: Path by lazy { BitmapUtils.buildSmoothPath(points) }
}

/** The stroke currently being drawn (not yet committed). */
class LiveStroke(val path: Path, val color: Int, val width: Float, val erase: Boolean)

class DecodedImage(val bitmap: Bitmap, val mimeType: String?)

/** Reusable paints (and text layout cache) for [BitmapUtils.drawScene]. */
class ScenePaints {
    val bitmap = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    val box = Paint(Paint.ANTI_ALIAS_FLAG)
    val layouts = TextLayoutCache()
    val stroke = BitmapUtils.newStrokePaint()
    val erase = BitmapUtils.newStrokePaint().apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        color = Color.BLACK
    }
}

/** Small LRU of StaticLayouts so preview frames don't re-layout text. */
class TextLayoutCache {
    private data class Key(val text: String, val size: Float, val color: Int, val variant: Int, val emoji: Boolean)

    private val map = object : LinkedHashMap<Key, StaticLayout>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, StaticLayout>?) = size > 64
    }

    /** [variant]: 0 = fill, 1 = outline stroke. */
    fun get(text: String, size: Float, color: Int, variant: Int, emoji: Boolean): StaticLayout =
        map.getOrPut(Key(text, size, color, variant, emoji)) {
            BitmapUtils.buildTextLayout(text, size, color, variant, emoji)
        }
}

object BitmapUtils {

    private const val TAG = "GaleriaEditor"
    private const val FALLBACK_RELATIVE_PATH = "Pictures/Galeria/"

    /**
     * Decodes [uri] for editing: EXIF orientation applied (ImageDecoder), software + mutable bitmap,
     * long edge downsampled to ≤ [EditorGeometry.MAX_DECODE_EDGE]. Must be called off the main thread.
     */
    fun decodeForEditing(context: Context, uri: Uri): DecodedImage {
        val resolver = context.contentResolver
        val mime = runCatching { resolver.getType(uri) }.getOrNull()
        val source = ImageDecoder.createSource(resolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = true
            val target = EditorGeometry.targetDecodeSize(info.size.width, info.size.height)
            if (target.width != info.size.width || target.height != info.size.height) {
                decoder.setTargetSize(target.width, target.height)
            }
        }
        return DecodedImage(bitmap, mime)
    }

    /** Smooth path through [points]: quadratic béziers between consecutive midpoints. */
    fun buildSmoothPath(points: List<Pt>): Path {
        val path = Path()
        if (points.isEmpty()) return path
        val first = points[0]
        path.moveTo(first.x, first.y)
        if (points.size == 1) {
            // A tap: tiny segment so the round cap draws a dot.
            path.lineTo(first.x + 0.01f, first.y)
            return path
        }
        for (i in 1 until points.size) {
            val p = points[i - 1]
            val c = points[i]
            path.quadTo(p.x, p.y, (p.x + c.x) / 2f, (p.y + c.y) / 2f)
        }
        val last = points.last()
        path.lineTo(last.x, last.y)
        return path
    }

    fun newStrokePaint(): Paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    /** Matrix mapping bitmap space to oriented space (see [Orientation]). */
    fun orientationMatrix(o: Orientation, w: Int, h: Int): Matrix {
        val m = Matrix()
        if (o.isIdentity) return m
        m.setRotate(90f * o.quarterTurnsCw)
        val bounds = RectF(0f, 0f, w.toFloat(), h.toFloat())
        m.mapRect(bounds)
        m.postTranslate(-bounds.left, -bounds.top)
        if (o.flipped) {
            m.postScale(-1f, 1f)
            m.postTranslate(bounds.width(), 0f)
        }
        return m
    }

    /**
     * Matrix mapping bitmap space to output space: [o] first, then a fine rotation of [straightenDeg] about the
     * centre, scaled by [EditorGeometry.straightenScale] so the oriented frame has no empty corners.
     */
    fun sceneMatrix(o: Orientation, straightenDeg: Float, w: Int, h: Int): Matrix {
        val m = orientationMatrix(o, w, h)
        if (straightenDeg != 0f) {
            val (ow, oh) = o.orientedSize(w.toFloat(), h.toFloat())
            val s = EditorGeometry.straightenScale(ow, oh, straightenDeg)
            m.postTranslate(-ow / 2f, -oh / 2f)
            m.postScale(s, s)
            m.postRotate(straightenDeg)
            m.postTranslate(ow / 2f, oh / 2f)
        }
        return m
    }

    /**
     * Draws [base] at (0,0) and the strokes (plus [live]) on top, in bitmap space. When eraser strokes exist the
     * strokes go to an offscreen layer so CLEAR only removes ink, never the photo.
     */
    fun drawScene(
        canvas: Canvas,
        base: Bitmap,
        strokes: List<DrawStroke>,
        live: LiveStroke?,
        paints: ScenePaints,
        items: List<OverlayItem> = emptyList(),
        hiddenItemId: Long? = null,
        adjust: FloatArray? = null,
    ) {
        // 1) photo (adjustments apply to the photo only)
        paints.bitmap.colorFilter = adjust?.let { ColorMatrixColorFilter(it) }
        canvas.drawBitmap(base, 0f, 0f, paints.bitmap)
        paints.bitmap.colorFilter = null
        // 2) stroke layer, 3) text / emoji
        drawStrokes(canvas, base, strokes, live, paints)
        for (item in items) if (item.id != hiddenItemId) drawItem(canvas, item, paints)
    }

    private fun drawStrokes(canvas: Canvas, base: Bitmap, strokes: List<DrawStroke>, live: LiveStroke?, paints: ScenePaints) {
        if (strokes.isEmpty() && live == null) return
        val needsLayer = (live?.erase == true) || strokes.any { it.erase }
        val save = if (needsLayer) {
            canvas.saveLayer(0f, 0f, base.width.toFloat(), base.height.toFloat(), null)
        } else {
            -1
        }
        for (s in strokes) drawStroke(canvas, s.path, s.color, s.width, s.erase, paints)
        if (live != null) drawStroke(canvas, live.path, live.color, live.width, live.erase, paints)
        if (save >= 0) canvas.restoreToCount(save)
    }

    private fun drawStroke(canvas: Canvas, path: Path, color: Int, width: Float, erase: Boolean, paints: ScenePaints) {
        val paint = if (erase) paints.erase else paints.stroke.also { it.color = color }
        paint.strokeWidth = width
        canvas.drawPath(path, paint)
    }

    // ------------------------------------------------------------------------------------------ text / emoji

    /** Black or white, whichever reads better on [color]. */
    fun contrastColor(color: Int): Int {
        val l = 0.2126f * Color.red(color) + 0.7152f * Color.green(color) + 0.0722f * Color.blue(color)
        return if (l > 150f) Color.BLACK else Color.WHITE
    }

    fun buildTextLayout(text: String, size: Float, color: Int, variant: Int, emoji: Boolean): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = if (emoji) Typeface.DEFAULT else Typeface.DEFAULT_BOLD
            if (variant == 1) {
                style = Paint.Style.STROKE
                strokeWidth = size * 0.14f
                strokeJoin = Paint.Join.ROUND
            }
        }
        val width = text.split('\n').maxOf { Layout.getDesiredWidth(it, paint) }.let { kotlin.math.ceil(it).toInt() }
            .coerceAtLeast(1)
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .build()
    }

    private fun itemPadding(baseSize: Float) = baseSize * 0.3f

    /** Unscaled size (w, h) of an overlay item including padding, as drawn by [drawItem]. */
    fun measureOverlay(text: String, emoji: Boolean, baseSize: Float): Pair<Float, Float> {
        val l = buildTextLayout(text, baseSize, Color.WHITE, 0, emoji)
        val pad = itemPadding(baseSize)
        return (l.width + 2 * pad) to (l.height + 2 * pad)
    }

    private fun drawItem(canvas: Canvas, item: OverlayItem, paints: ScenePaints) {
        if (item.text.isEmpty()) return
        val textColor = if (!item.emoji && item.look == TextLook.BOX) contrastColor(item.color) else OverlayMath.paintColor(item)
        val fill = paints.layouts.get(item.text, item.baseSize, textColor, 0, item.emoji)
        val save = canvas.save()
        canvas.translate(item.cx, item.cy)
        canvas.rotate(item.rotation)
        canvas.scale(item.scale, item.scale)
        canvas.translate(-fill.width / 2f, -fill.height / 2f)
        if (!item.emoji) {
            when (item.look) {
                TextLook.BOX -> {
                    val pad = itemPadding(item.baseSize)
                    paints.box.color = item.color
                    canvas.drawRoundRect(
                        -pad, -pad * 0.6f, fill.width + pad, fill.height + pad * 0.6f,
                        item.baseSize * 0.3f, item.baseSize * 0.3f, paints.box,
                    )
                }
                TextLook.OUTLINE ->
                    paints.layouts.get(item.text, item.baseSize, contrastColor(item.color), 1, false).draw(canvas)
                TextLook.PLAIN -> Unit
            }
        }
        fill.draw(canvas)
        canvas.restoreToCount(save)
    }

    /** Applies the colour [matrix] to the photo only (new bitmap). */
    fun renderAdjusted(base: Bitmap, matrix: FloatArray): Bitmap {
        val out = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(matrix) }
        Canvas(out).drawBitmap(base, 0f, 0f, paint)
        out.setHasAlpha(base.hasAlpha())
        return out
    }

    /**
     * Renders base + strokes through [orientation] and [straightenDeg], cropped to [crop] (pixel rect in
     * oriented space). Produces one new bitmap; the inputs are untouched.
     */
    fun renderTransformed(
        base: Bitmap, strokes: List<DrawStroke>, items: List<OverlayItem>,
        orientation: Orientation, straightenDeg: Float, crop: IntRect2,
    ): Bitmap {
        val out = Bitmap.createBitmap(crop.width, crop.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.translate(-crop.left.toFloat(), -crop.top.toFloat())
        canvas.concat(sceneMatrix(orientation, straightenDeg, base.width, base.height))
        drawScene(canvas, base, strokes, null, ScenePaints(), items)
        // Opaque source stays opaque (straighten auto-scales, so there are no empty corners).
        out.setHasAlpha(base.hasAlpha())
        return out
    }

    /** Renders base + strokes into a new bitmap. With [opaque] the background is white (for JPEG). */
    fun renderFlattened(base: Bitmap, strokes: List<DrawStroke>, items: List<OverlayItem>, opaque: Boolean): Bitmap {
        val out = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (opaque) canvas.drawColor(Color.WHITE)
        drawScene(canvas, base, strokes, null, ScenePaints(), items)
        if (opaque) out.setHasAlpha(false)
        return out
    }

    // ------------------------------------------------------------------------------------------ save

    private class SourceInfo(
        val displayName: String?, val relativePath: String?, val volumeName: String?, val dateTaken: Long?,
    )

    private fun querySource(context: Context, uri: Uri): SourceInfo {
        val projection = arrayOf(
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.VOLUME_NAME,
            MediaStore.Images.Media.DATE_TAKEN,
        )
        var name: String? = null
        var rel: String? = null
        var vol: String? = null
        var taken: Long? = null
        val isMediaStore = uri.authority == MediaStore.AUTHORITY
        // Foreign providers (FileProvider, DocumentsProvider...) only know OpenableColumns.
        val cols = if (isMediaStore) projection else arrayOf(OpenableColumns.DISPLAY_NAME)
        runCatching {
            context.contentResolver.query(uri, cols, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    fun idx(col: String): Int = c.getColumnIndex(col).takeIf { it >= 0 && !c.isNull(it) } ?: -1
                    idx(MediaStore.MediaColumns.DISPLAY_NAME).let { if (it >= 0) name = c.getString(it) }
                    idx(MediaStore.MediaColumns.RELATIVE_PATH).let { if (it >= 0) rel = c.getString(it) }
                    idx(MediaStore.MediaColumns.VOLUME_NAME).let { if (it >= 0) vol = c.getString(it) }
                    idx(MediaStore.Images.Media.DATE_TAKEN).let { if (it >= 0) taken = c.getLong(it).takeIf { v -> v > 0 } }
                }
            }
        }.onFailure { Log.w(TAG, "query original failed", it) }
        if (vol == null && isMediaStore) vol = runCatching { MediaStore.getVolumeName(uri) }.getOrNull()
        if (name == null) name = uri.lastPathSegment?.substringAfterLast('/')
        return SourceInfo(name, rel, vol, taken)
    }

    /**
     * Saves [bitmap] as a NEW MediaStore image next to the original (same RELATIVE_PATH and volume), falling
     * back to Pictures/Galeria/ on the same volume and then on the primary volume. EXIF is copied from the
     * original. DATE_TAKEN = original's DATE_TAKEN (fallback: now). Must be called off the main thread.
     */
    fun saveCopy(context: Context, sourceUri: Uri, bitmap: Bitmap, png: Boolean): Uri {
        val info = querySource(context, sourceUri)
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val displayName = EditorGeometry.editedDisplayName(info.displayName, ts, png)
        val primary = MediaStore.VOLUME_EXTERNAL_PRIMARY
        val vol = info.volumeName?.takeIf { it.isNotBlank() && it != MediaStore.VOLUME_INTERNAL } ?: primary
        val attempts = buildList {
            info.relativePath?.takeIf { it.isNotBlank() }?.let { add(vol to it) }
            add(vol to FALLBACK_RELATIVE_PATH) // keeps SD-card photos on the SD card
            add(primary to FALLBACK_RELATIVE_PATH)
        }.distinct()
        // Non-MediaStore sources have no DATE_TAKEN: use the EXIF date when present.
        val originalDate = info.dateTaken ?: exifDateTaken(context, sourceUri)
        val dateTaken = originalDate ?: System.currentTimeMillis()

        var lastError: Throwable? = null
        for ((volume, relPath) in attempts) {
            try {
                return writeImage(context, sourceUri, volume, relPath, displayName, bitmap, png, dateTaken, originalDate)
            } catch (t: Exception) {
                Log.w(TAG, "save to $volume/$relPath failed", t)
                lastError = t
            }
        }
        throw lastError ?: IllegalStateException("Falha ao guardar")
    }

    private fun writeImage(
        context: Context, sourceUri: Uri, volume: String, relPath: String, displayName: String,
        bitmap: Bitmap, png: Boolean, dateTaken: Long, originalDateTaken: Long?,
    ): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, if (png) "image/png" else "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
            put(MediaStore.Images.Media.DATE_TAKEN, dateTaken)
        }
        val collection = MediaStore.Images.Media.getContentUri(volume)
        val uri = resolver.insert(collection, values) ?: throw IllegalStateException("insert devolveu null")
        try {
            val ok = resolver.openOutputStream(uri, "w")?.use { out ->
                if (png) bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                else bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
            } ?: false
            if (!ok) throw IllegalStateException("compress falhou")
            // Order matters: bytes -> EXIF -> publish. Publishing (IS_PENDING=0) makes MediaProvider re-scan the
            // file and derive DATE_TAKEN from EXIF DateTimeOriginal + OffsetTimeOriginal (without an offset it
            // only trusts the EXIF date if it is within 24 h of the file's mtime, otherwise DATE_TAKEN = NULL).
            // copyExif therefore always writes an offset, and DATE_TAKEN is set again with and after publishing.
            copyExif(context, sourceUri, uri, bitmap.width, bitmap.height, originalDateTaken ?: dateTaken)
            val done = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
                put(MediaStore.Images.Media.DATE_TAKEN, dateTaken)
            }
            val updated = resolver.update(uri, done, null, null)
            if (updated != 1) throw IllegalStateException("IS_PENDING=0 falhou ($updated)")
            runCatching {
                val dt = ContentValues().apply { put(MediaStore.Images.Media.DATE_TAKEN, dateTaken) }
                resolver.update(uri, dt, null, null)
            }.onFailure { Log.w(TAG, "DATE_TAKEN update after publish failed", it) }
            return uri
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            if (t is OutOfMemoryError) throw t
            throw if (t is Exception) t else IllegalStateException(t)
        }
    }

    /** EXIF tags copied from the original. Orientation, dimensions and thumbnail tags are intentionally absent. */
    private val EXIF_TAGS = listOf(
        // dates
        ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_OFFSET_TIME, ExifInterface.TAG_OFFSET_TIME_ORIGINAL, ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
        ExifInterface.TAG_SUBSEC_TIME, ExifInterface.TAG_SUBSEC_TIME_ORIGINAL, ExifInterface.TAG_SUBSEC_TIME_DIGITIZED,
        // GPS
        ExifInterface.TAG_GPS_VERSION_ID,
        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP,
        ExifInterface.TAG_GPS_PROCESSING_METHOD, ExifInterface.TAG_GPS_MAP_DATUM,
        ExifInterface.TAG_GPS_IMG_DIRECTION, ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
        ExifInterface.TAG_GPS_SPEED, ExifInterface.TAG_GPS_SPEED_REF,
        ExifInterface.TAG_GPS_TRACK, ExifInterface.TAG_GPS_TRACK_REF,
        ExifInterface.TAG_GPS_DOP, ExifInterface.TAG_GPS_MEASURE_MODE,
        ExifInterface.TAG_GPS_SATELLITES, ExifInterface.TAG_GPS_STATUS,
        // camera / lens
        ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
        ExifInterface.TAG_LENS_MAKE, ExifInterface.TAG_LENS_MODEL, ExifInterface.TAG_LENS_SPECIFICATION,
        ExifInterface.TAG_BODY_SERIAL_NUMBER, ExifInterface.TAG_CAMERA_OWNER_NAME,
        // exposure
        ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_APERTURE_VALUE,
        ExifInterface.TAG_MAX_APERTURE_VALUE, ExifInterface.TAG_SHUTTER_SPEED_VALUE,
        ExifInterface.TAG_BRIGHTNESS_VALUE, ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
        ExifInterface.TAG_EXPOSURE_PROGRAM, ExifInterface.TAG_EXPOSURE_MODE, ExifInterface.TAG_EXPOSURE_INDEX,
        ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, ExifInterface.TAG_SENSITIVITY_TYPE,
        ExifInterface.TAG_RECOMMENDED_EXPOSURE_INDEX, ExifInterface.TAG_ISO_SPEED,
        ExifInterface.TAG_METERING_MODE, ExifInterface.TAG_LIGHT_SOURCE, ExifInterface.TAG_FLASH,
        ExifInterface.TAG_WHITE_BALANCE, ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
        ExifInterface.TAG_DIGITAL_ZOOM_RATIO, ExifInterface.TAG_SUBJECT_DISTANCE,
        ExifInterface.TAG_SUBJECT_DISTANCE_RANGE, ExifInterface.TAG_SCENE_CAPTURE_TYPE, ExifInterface.TAG_SCENE_TYPE,
        ExifInterface.TAG_SENSING_METHOD, ExifInterface.TAG_CONTRAST, ExifInterface.TAG_SATURATION,
        ExifInterface.TAG_SHARPNESS, ExifInterface.TAG_GAIN_CONTROL, ExifInterface.TAG_CUSTOM_RENDERED,
        // descriptive
        ExifInterface.TAG_ARTIST, ExifInterface.TAG_COPYRIGHT, ExifInterface.TAG_IMAGE_DESCRIPTION,
        ExifInterface.TAG_USER_COMMENT, ExifInterface.TAG_SOFTWARE,
    )

    /** DateTimeOriginal (+ OffsetTimeOriginal, else device time zone) of [uri] as epoch millis, or null. */
    private fun exifDateTaken(context: Context, uri: Uri): Long? = try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val exif = ExifInterface(input)
            val date = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
            val local = ExifMath.parseExifDateAsUtc(date) ?: return@use null
            val offset = ExifMath.parseOffset(exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL))
                ?: (TimeZone.getDefault().getOffset(local) / 60_000)
            ExifMath.exifDateToEpoch(date, offset)
        }
    } catch (e: Exception) {
        Log.w(TAG, "EXIF date read failed", e)
        null
    }

    /** Rational tags that ExifInterface converts through a 4-decimal double; their exact bytes are patched. */
    private val COMPAT_RATIONAL_TAGS = listOf(
        ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_DIGITAL_ZOOM_RATIO, ExifInterface.TAG_SUBJECT_DISTANCE,
    )

    /**
     * Reads the original's EXIF. With ACCESS_MEDIA_LOCATION granted the original is opened with
     * [MediaStore.setRequireOriginal] so GPS is not redacted; second value = whether GPS can be trusted.
     */
    private fun readOriginalExif(context: Context, source: Uri): Pair<ExifInterface, Boolean>? {
        val resolver = context.contentResolver
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_MEDIA_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (granted && source.authority == MediaStore.AUTHORITY) {
            try {
                resolver.openInputStream(MediaStore.setRequireOriginal(source))?.use { return ExifInterface(it) to true }
            } catch (e: Exception) { // SecurityException, UnsupportedOperationException, FileNotFoundException
                Log.w(TAG, "setRequireOriginal failed, GPS will be skipped", e)
            }
        }
        // Only the media providers redact location; other providers (FileProvider, external storage documents,
        // file://) hand out the real bytes, so their GPS can be trusted (zeroed values are still rejected).
        val redacting = source.authority == MediaStore.AUTHORITY ||
            source.authority == "com.android.providers.media.documents"
        return resolver.openInputStream(source)?.use { ExifInterface(it) to !redacting }
    }

    private fun exactRational(src: ExifInterface, tag: String): ExifMath.URational? {
        val d = src.getAttributeDouble(tag, Double.NaN)
        if (d.isNaN()) return null
        val raw = runCatching { src.getAttributeBytes(tag) }.getOrNull()
        if (raw != null && raw.size >= 8) {
            val order = ExifMath.detectByteOrder(raw, d)
            if (order != null) return ExifMath.decodeURational(raw, order)
        }
        return if (tag == ExifInterface.TAG_EXPOSURE_TIME) ExifMath.exposureRational(d) else null
    }

    /**
     * Copies EXIF from [source] to the freshly written [target] (still pending). Failures are logged and never
     * fail the save. GPS is only copied from an un-redacted original and never as zeroed coordinates.
     */
    private fun copyExif(context: Context, source: Uri, target: Uri, width: Int, height: Int, dateTaken: Long) {
        try {
            val (src, gpsTrusted) = readOriginalExif(context, source) ?: return
            val copyGps = gpsTrusted && ExifMath.isUsableGps(
                src.getAttribute(ExifInterface.TAG_GPS_LATITUDE), src.getAttribute(ExifInterface.TAG_GPS_LATITUDE_REF),
                src.getAttribute(ExifInterface.TAG_GPS_LONGITUDE), src.getAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF),
            )
            val exact = COMPAT_RATIONAL_TAGS.mapNotNull { tag -> exactRational(src, tag)?.let { tag to it } }.toMap()
            val resolver = context.contentResolver
            resolver.openFileDescriptor(target, "rw")?.use { pfd ->
                val dst = ExifInterface(pfd.fileDescriptor)
                for (tag in EXIF_TAGS) {
                    if (!copyGps && tag.startsWith("GPS")) continue
                    val v = src.getAttribute(tag) ?: continue
                    dst.setAttribute(tag, v)
                }
                writeDates(src, dst, dateTaken)
                val software = src.getAttribute(ExifInterface.TAG_SOFTWARE)
                dst.setAttribute(
                    ExifInterface.TAG_SOFTWARE,
                    if (software.isNullOrBlank()) "Galeria" else "$software; editado com Galeria",
                )
                dst.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
                dst.setAttribute(ExifInterface.TAG_PIXEL_X_DIMENSION, width.toString())
                dst.setAttribute(ExifInterface.TAG_PIXEL_Y_DIMENSION, height.toString())
                dst.setAttribute(ExifInterface.TAG_IMAGE_WIDTH, width.toString())
                dst.setAttribute(ExifInterface.TAG_IMAGE_LENGTH, height.toString())
                dst.saveAttributes()
            }
            if (exact.isNotEmpty()) patchRationals(context, target, exact)
        } catch (t: Exception) {
            Log.w(TAG, "EXIF copy failed (ignored)", t)
        }
    }

    /**
     * Makes sure DateTimeOriginal has an OffsetTimeOriginal so MediaProvider's re-scan computes DATE_TAKEN
     * (instead of NULL). The offset is inferred from the original's DATE_TAKEN, else the device time zone.
     */
    private fun writeDates(src: ExifInterface, dst: ExifInterface, dateTaken: Long) {
        val tzMinutes = TimeZone.getDefault().getOffset(dateTaken) / 60_000
        val dto = src.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
        val local = ExifMath.parseExifDateAsUtc(dto)
        if (local == null) {
            // No usable EXIF date: write the original's date taken.
            dst.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, ExifMath.formatExifDate(dateTaken, tzMinutes))
            dst.setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, ExifMath.formatOffset(tzMinutes))
            return
        }
        if (src.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL).isNullOrBlank()) {
            val minutes = ExifMath.inferOffsetMinutes(local, dateTaken) ?: tzMinutes
            val offset = ExifMath.formatOffset(minutes)
            dst.setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, offset)
            if (src.getAttribute(ExifInterface.TAG_DATETIME) != null &&
                src.getAttribute(ExifInterface.TAG_OFFSET_TIME).isNullOrBlank()
            ) dst.setAttribute(ExifInterface.TAG_OFFSET_TIME, offset)
            if (src.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED) != null &&
                src.getAttribute(ExifInterface.TAG_OFFSET_TIME_DIGITIZED).isNullOrBlank()
            ) dst.setAttribute(ExifInterface.TAG_OFFSET_TIME_DIGITIZED, offset)
        }
    }

    /**
     * ExifInterface.setAttribute stores ExposureTime/FNumber/... as n/10000 (1/120 s -> 83/10000). Rewrites the
     * 8 value bytes in place with the original's exact rational, using the byte order found in the file.
     */
    private fun patchRationals(context: Context, target: Uri, exact: Map<String, ExifMath.URational>) {
        try {
            context.contentResolver.openFileDescriptor(target, "rw")?.use { pfd ->
                val fd = pfd.fileDescriptor
                val exif = ExifInterface(fd)
                for ((tag, r) in exact) {
                    val range = exif.getAttributeRange(tag) ?: continue
                    if (range.size < 2 || range[1] < 8) continue
                    val cur = ByteArray(8)
                    if (Os.pread(fd, cur, 0, 8, range[0]) != 8) continue
                    val order = ExifMath.detectByteOrder(cur, exif.getAttributeDouble(tag, Double.NaN)) ?: continue
                    Os.pwrite(fd, ExifMath.encodeURational(r, order), 0, 8, range[0])
                }
            }
        } catch (t: Exception) {
            Log.w(TAG, "EXIF rational patch failed (ignored)", t)
        }
    }
}
