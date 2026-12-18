package com.galeria.app.ui.albums

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galeria.app.data.Album
import com.galeria.app.data.Photo
import com.galeria.app.data.albumRenameBlockReason
import com.galeria.app.ui.AppNavigator
import com.galeria.app.ui.GalleryViewModel
import com.galeria.app.ui.PhotoSource
import com.galeria.app.ui.components.PhotoSortSheet
import com.galeria.app.ui.components.RenameAlbumDialog
import com.galeria.app.ui.renameAlbum
import com.galeria.app.ui.setAlbumHidden
import com.galeria.app.ui.setPhotoSort

private const val RENAME = "rename"
private const val HIDE = "hide"
private const val SLIDESHOW = "slideshow"
private const val SORT = "sort"

/** Extra entries of the album detail "⋮" menu: Ordenar, Apresentação, Mudar o nome, Ocultar/Mostrar. */
@Composable
fun AlbumExtraMenuItems(album: Album?, hidden: Boolean, hasItems: Boolean, onAction: (String) -> Unit) {
    DropdownMenuItem(
        text = { Text("Ordenar por") },
        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Sort, null) },
        onClick = { onAction(SORT) },
    )
    if (hasItems) {
        DropdownMenuItem(
            text = { Text("Apresentação") },
            leadingIcon = { Icon(Icons.Outlined.Slideshow, null) },
            onClick = { onAction(SLIDESHOW) },
        )
    }
    if (album != null) {
        DropdownMenuItem(
            text = { Text("Mudar o nome") },
            leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null) },
            onClick = { onAction(RENAME) },
        )
        DropdownMenuItem(
            text = { Text(if (hidden) "Mostrar álbum" else "Ocultar álbum") },
            leadingIcon = { Icon(if (hidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff, null) },
            onClick = { onAction(HIDE) },
        )
    }
}

@Composable
fun AlbumExtraDialogs(
    vm: GalleryViewModel,
    navigator: AppNavigator,
    album: Album?,
    items: List<Photo>,
    firstVisibleId: Long?,
    action: String?,
    onDone: () -> Unit,
) {
    val organize by vm.organizePrefs.collectAsStateWithLifecycle()
    when (action) {
        SORT -> PhotoSortSheet(sort = organize.photoSort, onChange = { vm.setPhotoSort(it) }, onDismiss = onDone)
        SLIDESHOW -> LaunchedEffect(Unit) {
            onDone()
            if (album != null && firstVisibleId != null) navigator.slideshow(PhotoSource.AlbumOf(album.key), firstVisibleId)
        }
        HIDE -> LaunchedEffect(Unit) {
            onDone()
            if (album == null) return@LaunchedEffect
            val hide = album.key !in organize.hiddenAlbums
            vm.setAlbumHidden(album.key, hide)
            if (hide) {
                vm.showMessage("\"${album.name}\" ocultado de Imagens e Álbuns. Pode mostrá-lo em Definições › Álbuns ocultos.")
                navigator.back()
            } else vm.showMessage("\"${album.name}\" voltou a ser mostrado")
        }
        RENAME -> {
            if (album == null) { LaunchedEffect(Unit) { onDone() }; return }
            val blocked = albumRenameBlockReason(album.relativePath, items.firstOrNull()?.bucketName.orEmpty())
            if (blocked != null) {
                LaunchedEffect(Unit) { onDone(); vm.showMessage(blocked) }
                return
            }
            val all by vm.allAlbums.collectAsStateWithLifecycle()
            RenameAlbumDialog(
                vm = vm,
                album = album,
                allAlbums = all,
                onDismiss = onDone,
                onRename = { name ->
                    onDone()
                    vm.renameAlbum(album, items, name) { newKey -> if (newKey != null) navigator.replaceAlbum(newKey) }
                },
            )
        }
    }
}
