package com.galeria.app.video

import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** MediaStore helpers for the trimmed copy. All functions do blocking I/O: call them off the main thread. */
internal object VideoStore {
    private const val TAG = "VideoStore"
    private const val FALLBACK_RELATIVE_PATH = "Movies/Galeria/"

    class SourceInfo(
        val displayName: String?, val relativePath: String?, val volumeName: String?, val dateTaken: Long?,
    )

    fun querySource(context: Context, uri: Uri): SourceInfo {
        val projection = arrayOf(
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.VOLUME_NAME,
            MediaStore.Video.Media.DATE_TAKEN,
        )
        var name: String? = null
        var rel: String? = null
        var vol: String? = null
        var taken: Long? = null
        runCatching {
            context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    fun idx(col: String): Int = c.getColumnIndex(col).takeIf { it >= 0 && !c.isNull(it) } ?: -1
                    idx(MediaStore.MediaColumns.DISPLAY_NAME).let { if (it >= 0) name = c.getString(it) }
                    idx(MediaStore.MediaColumns.RELATIVE_PATH).let { if (it >= 0) rel = c.getString(it) }
                    idx(MediaStore.MediaColumns.VOLUME_NAME).let { if (it >= 0) vol = c.getString(it) }
                    idx(MediaStore.Video.Media.DATE_TAKEN).let { if (it >= 0) taken = c.getLong(it).takeIf { v -> v > 0 } }
                }
            }
        }.onFailure { Log.w(TAG, "query original failed", it) }
        if (vol == null) vol = runCatching { MediaStore.getVolumeName(uri) }.getOrNull()
        if (name == null) name = uri.lastPathSegment?.substringAfterLast('/')
        return SourceInfo(name, rel, vol, taken)
    }

    /**
     * Copies [file] (an MP4) into MediaStore.Video next to the original: same volume (SD card included) and
     * RELATIVE_PATH, falling back to Movies/Galeria/ on that volume and then on the primary volume.
     * DATE_TAKEN = original's DATE_TAKEN (fallback: now), re-set after publishing because MediaProvider's
     * re-scan on IS_PENDING=0 derives it from the MP4 metadata.
     */
    /**
     * The original's capture time (unix ms): MediaStore DATE_TAKEN, else the container's creation date
     * (MediaMetadataRetriever METADATA_KEY_DATE), else null.
     */
    fun originalDateTaken(context: Context, uri: Uri): Long? {
        querySource(context, uri).dateTaken?.let { return it }
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri)
            parseMetadataDate(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE))
        } catch (t: Exception) {
            Log.w(TAG, "METADATA_KEY_DATE failed", t)
            null
        } finally {
            runCatching { r.release() }
        }
    }

    /** Parses MediaMetadataRetriever dates like "20261217T120000.000Z" (UTC). Ignores the 1904/1970 epoch. */
    private fun parseMetadataDate(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        for (pattern in listOf("yyyyMMdd'T'HHmmss.SSS'Z'", "yyyyMMdd'T'HHmmss'Z'", "yyyyMMdd'T'HHmmss")) {
            val f = SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            val ms = runCatching { f.parse(value)?.time }.getOrNull() ?: continue
            return ms.takeIf { it > 86_400_000L * 365 } // reject 1904 / 1970 "unset" values
        }
        return null
    }

    fun saveTrimmedCopy(context: Context, sourceUri: Uri, file: File, dateTakenMs: Long?): Uri {
        val info = querySource(context, sourceUri)
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val displayName = TrimMath.trimmedDisplayName(info.displayName, ts)
        val primary = MediaStore.VOLUME_EXTERNAL_PRIMARY
        val vol = info.volumeName?.takeIf { it.isNotBlank() && it != MediaStore.VOLUME_INTERNAL } ?: primary
        val attempts = buildList {
            info.relativePath?.takeIf { it.isNotBlank() }?.let { add(vol to it) }
            add(vol to FALLBACK_RELATIVE_PATH)
            add(primary to FALLBACK_RELATIVE_PATH)
        }.distinct()
        val dateTaken = dateTakenMs ?: info.dateTaken ?: System.currentTimeMillis()

        var lastError: Throwable? = null
        for ((volume, relPath) in attempts) {
            try {
                return writeVideo(context, volume, relPath, displayName, file, dateTaken)
            } catch (t: Exception) {
                Log.w(TAG, "save to $volume/$relPath failed", t)
                lastError = t
            }
        }
        throw lastError ?: IllegalStateException("Falha ao guardar")
    }

    /**
     * MediaProvider re-scans the file after IS_PENDING=0 (possibly asynchronously) and may overwrite DATE_TAKEN
     * with the MP4 creation time. The in-app muxer already writes the original time; this verifies it and
     * re-applies DATE_TAKEN a few times as a safety net (e.g. platform-muxer fallback).
     */
    private fun ensureDateTaken(context: Context, uri: Uri, dateTaken: Long) {
        val resolver = context.contentResolver
        repeat(DATE_FIX_ATTEMPTS) { attempt ->
            val current = runCatching {
                resolver.query(uri, arrayOf(MediaStore.Video.Media.DATE_TAKEN), null, null, null)?.use { c ->
                    if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
                }
            }.getOrNull()
            if (current != null && kotlin.math.abs(current - dateTaken) < 1_000L && attempt > 0) return
            if (current == null || kotlin.math.abs(current - dateTaken) >= 1_000L) {
                runCatching {
                    val dt = ContentValues().apply { put(MediaStore.Video.Media.DATE_TAKEN, dateTaken) }
                    resolver.update(uri, dt, null, null)
                }.onFailure { Log.w(TAG, "DATE_TAKEN update failed", it) }
            }
            Thread.sleep(DATE_FIX_DELAY_MS)
        }
    }

    private const val DATE_FIX_ATTEMPTS = 4
    private const val DATE_FIX_DELAY_MS = 250L

    private fun writeVideo(
        context: Context, volume: String, relPath: String, displayName: String, file: File, dateTaken: Long,
    ): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
            put(MediaStore.Video.Media.DATE_TAKEN, dateTaken)
        }
        val collection = MediaStore.Video.Media.getContentUri(volume)
        val uri = resolver.insert(collection, values) ?: throw IllegalStateException("insert devolveu null")
        try {
            resolver.openOutputStream(uri, "w")?.use { out ->
                file.inputStream().use { it.copyTo(out, 256 * 1024) }
            } ?: throw IllegalStateException("openOutputStream devolveu null")
            val done = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
                put(MediaStore.Video.Media.DATE_TAKEN, dateTaken)
            }
            val updated = resolver.update(uri, done, null, null)
            if (updated != 1) throw IllegalStateException("IS_PENDING=0 falhou ($updated)")
            ensureDateTaken(context, uri, dateTaken)
            return uri
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw if (t is Exception) t else IllegalStateException(t)
        }
    }
}
