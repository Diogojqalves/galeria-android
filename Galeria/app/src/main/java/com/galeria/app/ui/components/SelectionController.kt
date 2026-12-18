package com.galeria.app.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galeria.app.data.Photo
import com.galeria.app.ui.GalleryViewModel
import com.galeria.app.ui.LocalMediaActions
import com.galeria.app.ui.setFavorite

private enum class PendingOp { NONE, MOVE, COPY, DELETE }

/**
 * Standard actions for a photo selection (Partilhar / Mover / Copiar / Eliminar). Renders the album
 * picker and confirmation dialogs it needs, and returns the actions for [SelectionBottomBar].
 */
@Composable
fun rememberSelectionActions(
    vm: GalleryViewModel,
    photos: List<Photo>,
    selection: Set<Long>,
    /** Called with the ids that were processed, so they can be removed from the selection. */
    onProcessed: (Set<Long>) -> Unit,
    currentAlbumKey: String? = null,
): List<SelectionAction> {
    val actions = LocalMediaActions.current
    var op by rememberSaveable { mutableStateOf(PendingOp.NONE) }
    val albums by vm.allAlbums.collectAsStateWithLifecycle()
    val volumes by vm.volumes.collectAsStateWithLifecycle()
    val canManage by vm.canManageMedia.collectAsStateWithLifecycle()
    fun selected() = photos.filter { it.id in selection }
    val n = selection.size

    when (op) {
        PendingOp.MOVE, PendingOp.COPY -> AlbumPickerSheet(
            title = if (op == PendingOp.MOVE) "Mover para álbum" else "Copiar para álbum",
            albums = albums,
            volumes = volumes,
            excludeKey = currentAlbumKey,
            onDismiss = { op = PendingOp.NONE },
            onPick = { target ->
                val items = selected()
                val move = op == PendingOp.MOVE
                op = PendingOp.NONE
                if (move) actions.move(items, target) { onProcessed(it) }
                else actions.copy(items, target) { onProcessed(it) }
            },
            onCreated = { vm.createPendingAlbum(it) },
        )
        PendingOp.DELETE -> ConfirmDialog(
            title = "Mover para a Reciclagem?",
            message = "${if (n == 1) "1 item será movido" else "$n itens serão movidos"} para a Reciclagem. " +
                "Pode restaurá-los durante 30 dias; depois são eliminados permanentemente.",
            confirmLabel = "Mover",
            onConfirm = { actions.trash(selected()) { onProcessed(it) } },
            onDismiss = { op = PendingOp.NONE },
        )
        PendingOp.NONE -> Unit
    }

    val enabled = n > 0
    return listOf(
        SelectionAction("Partilhar", Icons.Outlined.Share, enabled) { actions.share(selected()) },
        SelectionAction("Mover", Icons.AutoMirrored.Outlined.DriveFileMove, enabled) { op = PendingOp.MOVE },
        SelectionAction("Copiar", Icons.Outlined.ContentCopy, enabled) { op = PendingOp.COPY },
        run {
            // Heart: adds all to Favoritos, or removes them when every selected item already is one.
            val allFav = enabled && photos.none { it.id in selection && !it.isFavorite }
            SelectionAction(
                "Favorito",
                if (allFav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                enabled,
            ) { vm.setFavorite(selected(), !allFav) }
        },
        SelectionAction("Eliminar", Icons.Outlined.Delete, enabled) {
            // The system already shows a confirmation unless the app has "Gestão de multimédia".
            if (canManage) op = PendingOp.DELETE else actions.trash(selected()) { onProcessed(it) }
        },
    )
}

/** Selected photo ids, surviving configuration changes. */
@Composable
fun rememberSelection(): androidx.compose.runtime.MutableState<Set<Long>> =
    rememberSaveable(
        saver = androidx.compose.runtime.saveable.Saver(
            save = { it.value.toLongArray() },
            restore = { mutableStateOf(it.toSet()) },
        ),
    ) { mutableStateOf(emptySet()) }

/** Drops selected ids that are no longer in [photos] (deleted, moved out, filtered away). */
@Composable
fun PruneSelection(photos: List<com.galeria.app.data.Photo>?, selection: Set<Long>, onChange: (Set<Long>) -> Unit) {
    androidx.compose.runtime.LaunchedEffect(photos) {
        if (photos == null || selection.isEmpty()) return@LaunchedEffect
        val ids = photos.asSequence().map { it.id }.toHashSet()
        if (!ids.containsAll(selection)) onChange(selection.filterTo(HashSet()) { it in ids })
    }
}
