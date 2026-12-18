package com.galeria.app.data

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore

enum class MediaType { IMAGE, VIDEO }

/** Kind of media shown (filter "Tipo"). */
enum class MediaKind { ALL, IMAGES, VIDEOS }

/** Preferred name for gallery items (photos and videos). */
typealias MediaItem = Photo

/**
 * A single image or video row from MediaStore (the class keeps its historic name; see [MediaItem]).
 * All dates are epoch milliseconds.
 */
data class Photo(
    val id: Long,
    val displayName: String,
    /** DATE_TAKEN, falling back to DATE_MODIFIED / DATE_ADDED when missing. */
    val dateTaken: Long,
    val dateAdded: Long,
    val bucketId: Long,
    val bucketName: String,
    /** e.g. "DCIM/Camera/" (always ends with '/'). */
    val relativePath: String,
    /** MediaStore volume name, e.g. "external_primary" or "1a2b-3c4d" (SD card). */
    val volumeName: String,
    val size: Long,
    val width: Int,
    val height: Int,
    val mimeType: String,
    /** Local calendar day as yyyyMMdd, precomputed for fast grouping/filtering. */
    val dayKey: Int,
    /** Only for trashed items: when the system will delete it permanently (epoch ms), else 0. */
    val dateExpires: Long = 0L,
    val mediaType: MediaType = MediaType.IMAGE,
    /** Video duration in ms (0 for images). */
    val durationMs: Long = 0L,
    /** MediaStore IS_FAVORITE. */
    val isFavorite: Boolean = false,
    /** DATE_MODIFIED (ms): changes when the file is rewritten; part of thumbnail cache keys. */
    val dateModified: Long = 0L,
) {
    val isVideo: Boolean get() = mediaType == MediaType.VIDEO

    /** Content uri on the item's own volume and collection (required by trash/write/delete requests). */
    val uri: Uri by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val collection = if (mediaType == MediaType.VIDEO) MediaStore.Video.Media.getContentUri(volumeName)
        else MediaStore.Images.Media.getContentUri(volumeName)
        ContentUris.withAppendedId(collection, id)
    }
    val isOnPrimary: Boolean get() = volumeName == MediaStore.VOLUME_EXTERNAL_PRIMARY
    val albumKey: String get() = albumKeyOf(volumeName, relativePath)
}

fun albumKeyOf(volumeName: String, relativePath: String): String = "$volumeName|$relativePath"

/** A mounted external storage volume as seen by MediaStore. */
data class VolumeInfo(
    val name: String,
    val isPrimary: Boolean,
    val isRemovable: Boolean,
    /** User-visible label from StorageManager, e.g. "Cartão SD SanDisk". */
    val description: String,
) {
    val isSdCard: Boolean get() = !isPrimary
}

enum class StorageSource { ALL, INTERNAL, SD_CARD }

/** Date filter. Ranges use local epoch days (LocalDate.toEpochDay), end inclusive. */
sealed interface DateFilter {
    data object All : DateFilter
    data object Today : DateFilter
    data object Last7Days : DateFilter
    data object Last30Days : DateFilter
    data object ThisYear : DateFilter
    data class YearMonth(val year: Int, val month: Int) : DateFilter
    data class Range(val startEpochDay: Long, val endEpochDay: Long) : DateFilter
}

data class MediaFilter(
    val storage: StorageSource = StorageSource.ALL,
    val date: DateFilter = DateFilter.All,
    val kind: MediaKind = MediaKind.ALL,
) {
    val isActive: Boolean get() = storage != StorageSource.ALL || date != DateFilter.All || kind != MediaKind.ALL
}

/** An album = a folder (volume + relative path) that holds images, or a locally created empty one. */
data class Album(
    val key: String,
    val name: String,
    val volumeName: String,
    val relativePath: String,
    val count: Int,
    val cover: Photo?,
    val isOnSd: Boolean,
    /** True when it only exists locally (created in the app, no photos yet). */
    val isPending: Boolean,
) {
    /** MediaStore only accepts new images under DCIM/ or Pictures/. */
    val isWritable: Boolean
        get() = relativePath.startsWith("DCIM/") || relativePath.startsWith("Pictures/")
}

/** Album created in the app that may still be empty (kept in DataStore). */
data class PendingAlbum(
    val name: String,
    val volumeName: String,
    val relativePath: String,
    val createdAt: Long,
) {
    val key: String get() = albumKeyOf(volumeName, relativePath)
}

/** Where a copy/move goes. */
data class AlbumTarget(val name: String, val volumeName: String, val relativePath: String) {
    val key: String get() = albumKeyOf(volumeName, relativePath)
}

fun Album.toTarget() = AlbumTarget(name, volumeName, relativePath)
fun PendingAlbum.toTarget() = AlbumTarget(name, volumeName, relativePath)
