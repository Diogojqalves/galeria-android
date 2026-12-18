package com.galeria.app.ui.viewer

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galeria.app.data.Photo
import com.galeria.app.ui.GalleryViewModel
import com.galeria.app.ui.LocalMediaActions
import com.galeria.app.ui.components.AlbumPickerSheet
import com.galeria.app.ui.components.RenameFileDialog
import com.galeria.app.ui.renameFile

/** Entries of the viewer's "⋮" menu. COPY / MOVE / RENAME open a dialog via [ViewerMenuDialogs]. */
enum class ViewerMenuAction(val label: String, val icon: ImageVector) {
    COPY("Copiar para álbum", Icons.Outlined.ContentCopy),
    MOVE("Mover para álbum", Icons.AutoMirrored.Outlined.DriveFileMove),
    SET_AS("Definir como", Icons.Outlined.Wallpaper),
    OPEN_WITH("Abrir com", Icons.AutoMirrored.Outlined.OpenInNew),
    SLIDESHOW("Apresentação", Icons.Outlined.Slideshow),
    RENAME("Mudar o nome", Icons.Outlined.DriveFileRenameOutline),
    DETAILS("Detalhes", Icons.Outlined.Info),
}

@Composable
fun ViewerMenu(expanded: Boolean, item: Photo, onDismiss: () -> Unit, onAction: (ViewerMenuAction) -> Unit) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        ViewerMenuAction.entries.forEach { a ->
            if (a == ViewerMenuAction.SET_AS && item.isVideo) return@forEach
            DropdownMenuItem(
                text = { Text(a.label) },
                leadingIcon = { Icon(a.icon, contentDescription = null) },
                onClick = { onAction(a) },
            )
        }
    }
}

@Composable
fun FavoriteAction(isFavorite: Boolean, onClick: () -> Unit) {
    // Toggle with its state exposed to TalkBack ("Favorito" / "Não favorito").
    androidx.compose.foundation.layout.Column(
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        modifier = androidx.compose.ui.Modifier
            .heightIn(min = 56.dp)
            .widthIn(min = 64.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
            .toggleable(value = isFavorite, role = Role.Switch, onValueChange = { onClick() })
            .clearAndSetSemantics {
                contentDescription = if (isFavorite) "Remover dos favoritos" else "Adicionar aos favoritos"
                stateDescription = if (isFavorite) "Favorito" else "Não favorito"
                role = Role.Switch
                toggleableState = androidx.compose.ui.state.ToggleableState(isFavorite)
                onClick(label = if (isFavorite) "Remover dos favoritos" else "Adicionar aos favoritos") { onClick(); true }
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Icon(
            if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
            contentDescription = null,
            tint = if (isFavorite) Color(0xFFFF4D6D) else Color.White,
        )
        Text("Favorito", color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

/** Dialogs opened from the "⋮" menu; [pending] is a [ViewerMenuAction] name (other values are ignored). */
@Composable
fun ViewerMenuDialogs(vm: GalleryViewModel, pending: String?, item: Photo?, excludeAlbumKey: String?, onDone: () -> Unit) {
    if (item == null) return
    val actions = LocalMediaActions.current
    when (pending) {
        ViewerMenuAction.COPY.name, ViewerMenuAction.MOVE.name -> {
            val albums by vm.allAlbums.collectAsStateWithLifecycle()
            val volumes by vm.volumes.collectAsStateWithLifecycle()
            val move = pending == ViewerMenuAction.MOVE.name
            AlbumPickerSheet(
                title = if (move) "Mover para álbum" else "Copiar para álbum",
                albums = albums,
                volumes = volumes,
                excludeKey = excludeAlbumKey,
                onDismiss = onDone,
                onPick = { target ->
                    onDone()
                    if (move) actions.move(listOf(item), target) else actions.copy(listOf(item), target)
                },
                onCreated = { vm.createPendingAlbum(it) },
            )
        }
        ViewerMenuAction.RENAME.name -> RenameFileDialog(
            vm = vm,
            photo = item,
            onDismiss = onDone,
            onRename = { name -> onDone(); vm.renameFile(item, name) },
        )
    }
}
