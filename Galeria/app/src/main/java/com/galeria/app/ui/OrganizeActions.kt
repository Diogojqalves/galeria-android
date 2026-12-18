package com.galeria.app.ui

import android.util.Log
import androidx.lifecycle.viewModelScope
import com.galeria.app.GaleriaApplication
import com.galeria.app.data.Album
import com.galeria.app.data.AlbumSort
import com.galeria.app.data.AlbumTarget
import com.galeria.app.data.MediaEditOps
import com.galeria.app.data.PendingAlbum
import com.galeria.app.data.Photo
import com.galeria.app.data.PhotoSort
import com.galeria.app.data.albumKeyOf
import com.galeria.app.data.renamedRelativePath
import kotlinx.coroutines.launch

/**
 * Favoritos, rename (file and album), sort, hide and recent searches. Extension functions on the shared
 * [GalleryViewModel] so they reuse its consent bridge and survive configuration changes.
 */

private fun GalleryViewModel.editOps() = MediaEditOps(getApplication())
private fun GalleryViewModel.settingsStore() = getApplication<GaleriaApplication>().settings

private fun itens(n: Int) = if (n == 1) "1 item" else "$n itens"

fun GalleryViewModel.setFavorite(photos: List<Photo>, favorite: Boolean, onDone: (Set<Long>) -> Unit = {}) {
    val todo = photos.filter { it.isFavorite != favorite }
    if (todo.isEmpty()) { onDone(photos.map { it.id }.toSet()); return }
    viewModelScope.launch {
        val ops = editOps()
        val done = requestChunked(todo) { ops.favoriteRequest(it, favorite) }
        onDone(done.map { it.id }.toSet())
        if (done.isNotEmpty() && (done.size > 1 || photos.size > 1)) {
            showMessage(if (favorite) "${itens(done.size)} adicionados aos Favoritos" else "${itens(done.size)} removidos dos Favoritos")
        }
    }
}

/** Renames a photo/video file (keeps the extension the caller put in [newName]). */
fun GalleryViewModel.renameFile(photo: Photo, newName: String, onDone: (Boolean) -> Unit = {}) {
    viewModelScope.launch {
        val ops = editOps()
        val granted = requestChunked(listOf(photo)) { repository.writeRequest(it) }
        val ok = granted.isNotEmpty() && ops.rename(photo.uri, newName)
        if (granted.isNotEmpty()) showMessage(if (ok) "Nome alterado para \"$newName\"" else "Não foi possível mudar o nome")
        refresh()
        onDone(ok)
    }
}

/** Existing file names in [photo]'s folder (for validation). */
suspend fun GalleryViewModel.namesInFolderOf(photo: Photo): Set<String> =
    editOps().namesInFolder(photo.volumeName, photo.relativePath)

/** Folders already present on a volume (lowercase relative paths), to avoid renaming onto one. */
suspend fun GalleryViewModel.foldersOnVolume(volumeName: String): Set<String> = editOps().foldersOnVolume(volumeName)

/**
 * Renames an album = moves every item to a sibling folder named [newName] (write consent, then
 * RELATIVE_PATH update, like "Mover"). [onDone] gets the new album key, or null on failure.
 */
fun GalleryViewModel.renameAlbum(album: Album, items: List<Photo>, newName: String, onDone: (String?) -> Unit = {}) {
    val clean = newName.trim()
    val newPath = renamedRelativePath(album.relativePath, clean)
    val newKey = albumKeyOf(album.volumeName, newPath)
    viewModelScope.launch {
        val settings = settingsStore()
        if (album.isPending || items.isEmpty()) {
            settings.removePendingAlbums(setOf(album.key))
            settings.addPendingAlbum(PendingAlbum(clean, album.volumeName, newPath, System.currentTimeMillis()))
            organize.renameAlbumKey(album.key, newKey)
            showMessage("Nome do álbum alterado para \"$clean\"")
            onDone(newKey)
            return@launch
        }
        val target = AlbumTarget(clean, album.volumeName, newPath)
        val granted = requestChunked(items) { repository.writeRequest(it) }
        val moved = if (granted.isEmpty()) emptyList() else repository.applyMove(granted, target)
        refresh()
        when {
            moved.isEmpty() -> {
                if (granted.isNotEmpty()) showMessage("Não foi possível mudar o nome do álbum")
                onDone(null)
            }
            else -> {
                organize.renameAlbumKey(album.key, newKey)
                val failed = items.size - moved.size
                showMessage(
                    "Nome do álbum alterado para \"$clean\"" +
                        if (failed > 0) " · ${itens(failed)} ficaram em \"${album.name}\"" else "",
                )
                Log.i("OrganizeActions", "Album renamed ${album.key} -> $newKey (${moved.size}/${items.size})")
                onDone(newKey)
            }
        }
    }
}

fun GalleryViewModel.setPhotoSort(sort: PhotoSort) { viewModelScope.launch { organize.setPhotoSort(sort) } }
fun GalleryViewModel.setAlbumSort(sort: AlbumSort) { viewModelScope.launch { organize.setAlbumSort(sort) } }
fun GalleryViewModel.setAlbumOrder(keys: List<String>) {
    viewModelScope.launch {
        organize.setAlbumOrder(keys)
        organize.setAlbumSort(AlbumSort.CUSTOM)
    }
}
fun GalleryViewModel.setAlbumHidden(key: String, hidden: Boolean) { viewModelScope.launch { organize.setHidden(key, hidden) } }
fun GalleryViewModel.addRecentSearch(query: String) { viewModelScope.launch { organize.addRecentSearch(query) } }
fun GalleryViewModel.removeRecentSearch(query: String) { viewModelScope.launch { organize.removeRecentSearch(query) } }
fun GalleryViewModel.clearRecentSearches() { viewModelScope.launch { organize.clearRecentSearches() } }
