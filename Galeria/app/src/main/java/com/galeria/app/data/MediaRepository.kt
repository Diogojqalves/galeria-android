package com.galeria.app.data

import android.app.PendingIntent
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import androidx.exifinterface.media.ExifInterface
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * MediaStore access layer. Every query runs on [Dispatchers.IO]. Writes that need user consent
 * (move, trash, restore, delete) are split in two: build the [PendingIntent] here, let the UI launch
 * it, then (for moves) call [applyMove].
 */
class MediaRepository(context: Context) {
    private val appContext = context.applicationContext
    private val resolver: ContentResolver = appContext.contentResolver
    /** Files collection: one query returns both images and videos (filtered by MEDIA_TYPE). */
    private val collection: Uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
    /** Observed with notifyForDescendants = true: covers every volume (internal + SD) and every item. */
    private val observedUris = listOf(
        MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL),
        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
        MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
    )

    /** Only the columns the UI needs (keeps the cursor window small for 10k+ items). */
    private val projection = arrayOf(
        MediaStore.MediaColumns._ID,
        MediaStore.Files.FileColumns.MEDIA_TYPE,
        MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.MediaColumns.DATE_TAKEN,
        MediaStore.MediaColumns.DATE_ADDED,
        MediaStore.MediaColumns.DATE_MODIFIED,
        MediaStore.MediaColumns.BUCKET_ID,
        MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
        MediaStore.MediaColumns.RELATIVE_PATH,
        MediaStore.MediaColumns.VOLUME_NAME,
        MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.WIDTH,
        MediaStore.MediaColumns.HEIGHT,
        MediaStore.MediaColumns.MIME_TYPE,
        MediaStore.MediaColumns.ORIENTATION,
        MediaStore.MediaColumns.DURATION,
        MediaStore.MediaColumns.IS_FAVORITE,
        MediaStore.MediaColumns.DATE_EXPIRES,
    )

    /**
     * Emits whenever MediaStore images or videos change, by this or any other app (WhatsApp deleting media,
     * downloads, screenshots, file managers, SD card scans). [MediaChange.isDelete] lets callers react faster.
     */
    fun changes(): Flow<MediaChange> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uris: Collection<Uri>, flags: Int) {
                trySend(MediaChange(flags and ContentResolver.NOTIFY_DELETE != 0))
            }

            override fun onChange(selfChange: Boolean) {
                trySend(MediaChange(false))
            }
        }
        observedUris.forEach { resolver.registerContentObserver(it, true, observer) }
        awaitClose { resolver.unregisterContentObserver(observer) }
    }.conflate()

    /**
     * Cheap staleness token: MediaStore version + generation of every external volume. If it is
     * unchanged since the last query, nothing was added, changed or deleted (and no volume came or went).
     */
    fun generationSnapshot(): MediaGeneration = try {
        val volumes = MediaStore.getExternalVolumeNames(appContext)
        MediaGeneration(
            version = MediaStore.getVersion(appContext),
            generations = volumes.associateWith { MediaStore.getGeneration(appContext, it) },
        )
    } catch (e: Exception) {
        MediaGeneration.UNKNOWN
    }

    /** All non-trashed, non-pending images and videos on every external volume, newest first. */
    suspend fun queryPhotos(): List<Photo> = query(trashed = false)

    /** Only trashed images and videos (Android 11+), newest first, including already-expired ones. */
    suspend fun queryTrash(): List<Photo> = query(trashed = true)

    private suspend fun query(trashed: Boolean): List<Photo> = withContext(Dispatchers.IO) {
        val args = Bundle().apply {
            putString(
                ContentResolver.QUERY_ARG_SQL_SELECTION,
                "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (" +
                    "${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE},${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO})",
            )
            putStringArray(
                ContentResolver.QUERY_ARG_SORT_COLUMNS,
                arrayOf(MediaStore.MediaColumns.DATE_TAKEN, MediaStore.MediaColumns.DATE_ADDED),
            )
            putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
            if (trashed) putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
            // Defaults already exclude trashed and pending items for the normal query.
        }
        try {
            resolver.query(collection, projection, args, null)?.use { readPhotos(it) } ?: emptyList()
        } catch (e: SecurityException) {
            Log.w(TAG, "No permission to read media", e)
            emptyList()
        }.let { list ->
            // DATE_TAKEN may be null and fall back to other columns: re-sort (on IO) to be safe.
            list.sortedWith(compareByDescending<Photo> { it.dateTaken }.thenByDescending { it.id })
        }
    }

    private fun readPhotos(c: Cursor): List<Photo> {
        val idC = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
        val typeC = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
        val nameC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
        val takenC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
        val addedC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
        val modC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
        val bucketC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
        val bucketNameC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
        val pathC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
        val volC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.VOLUME_NAME)
        val sizeC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
        val wC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
        val hC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
        val mimeC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
        val orientC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.ORIENTATION)
        val durC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
        val favC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.IS_FAVORITE)
        val expC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_EXPIRES)
        val zone = ZoneId.systemDefault()
        val out = ArrayList<Photo>(c.count)
        while (c.moveToNext()) {
            val isVideo = c.getInt(typeC) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
            val added = c.getLong(addedC) * 1000L
            val modified = c.getLong(modC) * 1000L
            val taken = if (c.isNull(takenC)) 0L else c.getLong(takenC)
            val date = when {
                taken > 0L -> taken
                modified > 0L -> modified
                else -> added
            }
            val orientation = if (c.isNull(orientC)) 0 else c.getInt(orientC)
            var w = c.getInt(wC)
            var h = c.getInt(hC)
            if (orientation == 90 || orientation == 270) { val t = w; w = h; h = t }
            val local = Instant.ofEpochMilli(date).atZone(zone).toLocalDate()
            out += Photo(
                id = c.getLong(idC),
                displayName = c.getString(nameC) ?: "",
                dateTaken = date,
                dateAdded = added,
                bucketId = c.getLong(bucketC),
                bucketName = c.getString(bucketNameC) ?: "",
                relativePath = c.getString(pathC) ?: "",
                volumeName = c.getString(volC) ?: MediaStore.VOLUME_EXTERNAL_PRIMARY,
                size = c.getLong(sizeC),
                width = w,
                height = h,
                mimeType = c.getString(mimeC) ?: if (isVideo) "video/mp4" else "image/jpeg",
                dayKey = local.toDayKey(),
                dateExpires = if (c.isNull(expC)) 0L else c.getLong(expC) * 1000L,
                mediaType = if (isVideo) MediaType.VIDEO else MediaType.IMAGE,
                durationMs = if (c.isNull(durC)) 0L else c.getLong(durC),
                isFavorite = c.getInt(favC) == 1,
                dateModified = modified,
            )
        }
        return out
    }

    /** Mounted external volumes known to MediaStore, labelled via StorageManager. */
    fun volumes(): List<VolumeInfo> {
        val names = MediaStore.getExternalVolumeNames(appContext)
        val sm = appContext.getSystemService(StorageManager::class.java)
        val storageVolumes = sm?.storageVolumes.orEmpty()
        return names.map { name ->
            val sv = storageVolumes.firstOrNull { it.mediaStoreVolumeName == name }
            val primary = name == MediaStore.VOLUME_EXTERNAL_PRIMARY
            VolumeInfo(
                name = name,
                isPrimary = primary,
                isRemovable = sv?.isRemovable ?: !primary,
                description = sv?.getDescription(appContext)
                    ?: if (primary) "Memória interna" else "Cartão SD",
            )
        }.sortedBy { !it.isPrimary }
    }

    // ------------------------------------------------------------- consent requests (Android 11+)

    fun trashRequest(uris: List<Uri>, trash: Boolean): PendingIntent =
        MediaStore.createTrashRequest(resolver, uris, trash)

    fun deleteRequest(uris: List<Uri>): PendingIntent = MediaStore.createDeleteRequest(resolver, uris)

    fun writeRequest(uris: List<Uri>): PendingIntent = MediaStore.createWriteRequest(resolver, uris)

    fun canManageMedia(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && MediaStore.canManageMedia(appContext)

    // ------------------------------------------------------------- copy / move

    /** Copies [photo] into [target]; no user consent needed (the app owns the new row). */
    suspend fun copy(photo: Photo, target: AlbumTarget): Uri = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, photo.displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, photo.mimeType)
            put(MediaStore.Images.Media.RELATIVE_PATH, target.relativePath)
            put(MediaStore.Images.Media.DATE_TAKEN, photo.dateTaken)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val targetCollection = if (photo.isVideo) MediaStore.Video.Media.getContentUri(target.volumeName)
        else MediaStore.Images.Media.getContentUri(target.volumeName)
        val dest = resolver.insert(targetCollection, values)
            ?: error("Não foi possível criar o ficheiro em ${target.relativePath}")
        try {
            resolver.openInputStream(photo.uri).use { input ->
                requireNotNull(input) { "Não foi possível ler ${photo.displayName}" }
                resolver.openOutputStream(dest, "w").use { output ->
                    requireNotNull(output) { "Não foi possível escrever ${photo.displayName}" }
                    input.copyTo(output, 64 * 1024)
                }
            }
            if (photo.dateTaken > 0 && photo.mimeType in EXIF_WRITABLE) pinExifDate(dest, photo.dateTaken)
            resolver.update(dest, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            // Clearing IS_PENDING makes MediaProvider re-scan the file and rebuild DATE_TAKEN from EXIF
            // (NULL when it doesn't trust the EXIF date), so restore the source's date in a second update.
            if (photo.dateTaken > 0) {
                resolver.update(
                    dest,
                    ContentValues().apply { put(MediaStore.Images.Media.DATE_TAKEN, photo.dateTaken) },
                    null,
                    null,
                )
            }
            dest
        } catch (t: Throwable) {
            try { resolver.delete(dest, null, null) } catch (_: Exception) { }
            throw t
        }
    }

    /**
     * Moves photos (already granted by a write request, or owned by the app) to another folder on the
     * same volume by updating RELATIVE_PATH. Returns the photos that were moved.
     */
    suspend fun applyMove(photos: List<Photo>, target: AlbumTarget): List<Photo> = withContext(Dispatchers.IO) {
        val ok = ArrayList<Photo>()
        for (p in photos) {
            if (p.relativePath == target.relativePath) { ok += p; continue }
            val values = ContentValues().apply { put(MediaStore.Images.Media.RELATIVE_PATH, target.relativePath) }
            val updated = try {
                resolver.update(p.uri, values, null, null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Move failed for ${p.uri}", e)
                0
            }
            if (updated > 0) ok += p
        }
        ok
    }

    /**
     * When IS_PENDING is cleared MediaProvider re-scans the file and derives DATE_TAKEN from EXIF
     * DateTimeOriginal, trusting it only with an OffsetTimeOriginal tag (or if it is within 24 h of the
     * file's mtime, which for a fresh copy is "now"). Writing a matching offset makes the copy keep the
     * original date. Failures are non-fatal (the copy is still valid, just dated by its mtime).
     */
    private fun pinExifDate(dest: Uri, dateTaken: Long) {
        try {
            resolver.openFileDescriptor(dest, "rw")?.use { pfd ->
                val exif = ExifInterface(pfd.fileDescriptor)
                val fmt = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")
                val existing = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?.let { runCatching { LocalDateTime.parse(it.trim(), fmt) }.getOrNull() }
                var offsetSeconds = existing?.let {
                    // Offset that makes DateTimeOriginal equal the MediaStore date, rounded to 15 min.
                    val raw = it.toEpochSecond(ZoneOffset.UTC) - dateTaken / 1000
                    (Math.round(raw / 900.0) * 900).toInt()
                }
                var changed = false
                if (existing == null || offsetSeconds == null || kotlin.math.abs(offsetSeconds) > 18 * 3600) {
                    changed = true
                    val zoned = Instant.ofEpochMilli(dateTaken).atZone(ZoneId.systemDefault())
                    exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, zoned.toLocalDateTime().format(fmt))
                    offsetSeconds = zoned.offset.totalSeconds
                }
                if (changed || exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL) == null) {
                    val offset = ZoneOffset.ofTotalSeconds(offsetSeconds)
                    exif.setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, if (offset == ZoneOffset.UTC) "+00:00" else offset.id)
                    exif.saveAttributes()
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not pin EXIF date on $dest", e)
        }
    }

    companion object {
        private val EXIF_WRITABLE = setOf("image/jpeg", "image/png", "image/webp")
        private const val TAG = "MediaRepository"
    }
}
