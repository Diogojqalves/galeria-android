package com.galeria.app.data

import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Favourite and rename operations (MediaStore, Android 11+). */
class MediaEditOps(context: Context) {
    private val resolver = context.applicationContext.contentResolver

    /** Consent request that sets IS_FAVORITE (no dialog when the app has "Gestão de multimédia"). */
    fun favoriteRequest(uris: List<Uri>, favorite: Boolean): PendingIntent =
        MediaStore.createFavoriteRequest(resolver, uris, favorite)

    /** Renames the file on disk by updating DISPLAY_NAME (after a granted write request). */
    suspend fun rename(uri: Uri, newName: String): Boolean = withContext(Dispatchers.IO) {
        try {
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, newName) }, null, null) > 0
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("MediaEditOps", "Rename failed for $uri", e)
            false
        }
    }

    /** Display names of every MediaStore file in a folder (for name collision checks). */
    suspend fun namesInFolder(volumeName: String, relativePath: String): Set<String> = withContext(Dispatchers.IO) {
        val out = HashSet<String>()
        try {
            resolver.query(
                MediaStore.Files.getContentUri(volumeName),
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                "${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
                arrayOf(relativePath),
                null,
            )?.use { c -> while (c.moveToNext()) c.getString(0)?.let(out::add) }
        } catch (e: Exception) {
            Log.w("MediaEditOps", "Cannot list $relativePath", e)
        }
        out
    }

    /** Folders (relative paths) that already exist on a volume, from MediaStore. */
    suspend fun foldersOnVolume(volumeName: String): Set<String> = withContext(Dispatchers.IO) {
        val out = HashSet<String>()
        try {
            resolver.query(
                MediaStore.Files.getContentUri(volumeName),
                arrayOf(MediaStore.MediaColumns.RELATIVE_PATH),
                null, null, null,
            )?.use { c -> while (c.moveToNext()) c.getString(0)?.let { out += it.lowercase() } }
        } catch (e: Exception) {
            Log.w("MediaEditOps", "Cannot list folders", e)
        }
        out
    }
}
