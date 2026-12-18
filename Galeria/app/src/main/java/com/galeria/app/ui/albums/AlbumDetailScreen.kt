package com.galeria.app.ui.albums

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PhotoAlbum
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galeria.app.ui.AppNavigator
import com.galeria.app.ui.GalleryViewModel
import com.galeria.app.ui.LocalMediaActions
import com.galeria.app.ui.LocalSnackbar
import com.galeria.app.ui.PhotoSource
import com.galeria.app.ui.components.ActiveFilterChips
import com.galeria.app.ui.components.BackTopBar
import com.galeria.app.ui.components.ConfirmDialog
import com.galeria.app.ui.components.EmptyState
import com.galeria.app.ui.components.FilterSheet
import com.galeria.app.ui.components.LoadingState
import com.galeria.app.ui.components.PhotoGrid
import com.galeria.app.ui.components.SelectionBottomBar
import com.galeria.app.ui.components.SelectionTopBar
import com.galeria.app.ui.components.PruneSelection
import com.galeria.app.ui.components.rememberSelection
import com.galeria.app.ui.components.rememberSelectionActions
import com.galeria.app.ui.gallery.FilteredEmptyState

/** Photos of one album, with the same grid, filters and selection actions as "Imagens". */
@Composable
fun AlbumDetailScreen(vm: GalleryViewModel, navigator: AppNavigator, albumKey: String) {
    val album by remember(albumKey) { vm.albumFlow(albumKey) }.collectAsStateWithLifecycle(null)
    val photos by remember(albumKey) { vm.photosFor(PhotoSource.AlbumOf(albumKey)) }.collectAsStateWithLifecycle(null)
    val allPhotos by vm.allPhotos.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val volumes by vm.volumes.collectAsStateWithLifecycle()
    val columns by vm.gridColumns.collectAsStateWithLifecycle()
    val actions = LocalMediaActions.current

    var selection by rememberSelection()
    var showFilter by rememberSaveable { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var extra by rememberSaveable { mutableStateOf<String?>(null) }
    val organize by vm.organizePrefs.collectAsStateWithLifecycle()
    val list = photos.orEmpty()
    val selecting = selection.isNotEmpty()
    BackHandler(enabled = selecting) { selection = emptySet() }

    val selectionActions = rememberSelectionActions(vm, list, selection, { selection = selection - it }, currentAlbumKey = albumKey)
    PruneSelection(photos, selection) { selection = it }
    val name = album?.name ?: albumKey.substringAfter('|').trimEnd('/').substringAfterLast('/')
    val writable = album?.isWritable ?: true

    Scaffold(
        snackbarHost = { SnackbarHost(LocalSnackbar.current) },
        topBar = {
            if (selecting) {
                SelectionTopBar(
                    count = selection.size,
                    allSelected = selection.size == list.size,
                    onClose = { selection = emptySet() },
                    onToggleAll = { selection = if (selection.size == list.size) emptySet() else list.map { it.id }.toSet() },
                )
            } else {
                BackTopBar(
                    title = name,
                    subtitle = buildString {
                        val n = album?.count ?: 0
                        append(if (n == 1) "1 item" else "$n itens")
                        if (album?.isOnSd == true) append(" · Cartão SD")
                    },
                    onBack = navigator::back,
                    actions = {
                        IconButton(onClick = { showFilter = true }) {
                            BadgedBox(badge = { if (filter.isActive) Badge() }) {
                                Icon(Icons.Outlined.FilterList, contentDescription = "Filtrar")
                            }
                        }
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Outlined.MoreVert, contentDescription = "Mais opções") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            if (writable) {
                                DropdownMenuItem(
                                    text = { Text("Adicionar fotos") },
                                    leadingIcon = { Icon(Icons.Outlined.AddPhotoAlternate, null) },
                                    onClick = { menuOpen = false; navigator.picker(albumKey) },
                                )
                            }
                            AlbumExtraMenuItems(
                                album = album,
                                hidden = albumKey in organize.hiddenAlbums,
                                hasItems = list.isNotEmpty(),
                                onAction = { menuOpen = false; extra = it },
                            )
                            DropdownMenuItem(
                                text = { Text("Eliminar álbum") },
                                leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                                onClick = { menuOpen = false; confirmDelete = true },
                            )
                        }
                    },
                )
            }
        },
        bottomBar = { if (selecting) SelectionBottomBar(selectionActions) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            ActiveFilterChips(filter, vm::setFilter)
            when {
                photos == null -> LoadingState()
                list.isEmpty() && (album?.count ?: 0) == 0 -> EmptyState(
                    title = "Álbum vazio",
                    message = if (writable) "Adicione fotos movendo-as ou copiando-as para este álbum." else null,
                    icon = Icons.Outlined.PhotoAlbum,
                    action = if (writable) ({ Button(onClick = { navigator.picker(albumKey) }) { Text("Adicionar fotos") } }) else null,
                )
                list.isEmpty() -> FilteredEmptyState(filter, volumes.any { it.isSdCard }, onClear = { vm.setFilter(com.galeria.app.data.MediaFilter()) })
                else -> PhotoGrid(
                    photos = list,
                    columns = columns,
                    selection = selection,
                    onSelectionChange = { selection = it },
                    onOpen = { photo, _ -> navigator.viewer(PhotoSource.AlbumOf(albumKey), photo.id) },
                    onColumnsChange = vm::setGridColumns,
                    flatLabel = com.galeria.app.ui.components.rememberFlatLabel(organize.photoSort),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            }
        }
    }

    if (showFilter) {
        FilterSheet(
            filter = filter,
            volumes = volumes,
            photosForMonths = allPhotos.orEmpty().filter { it.albumKey == albumKey },
            onChange = vm::setFilter,
            onDismiss = { showFilter = false },
        )
    }
    AlbumExtraDialogs(
        vm = vm,
        navigator = navigator,
        album = album,
        items = allPhotos.orEmpty().filter { it.albumKey == albumKey },
        firstVisibleId = list.firstOrNull()?.id,
        action = extra,
        onDone = { extra = null },
    )
    if (confirmDelete) {
        val all = allPhotos.orEmpty().filter { it.albumKey == albumKey }
        val pendingOnly = album?.isPending == true || all.isEmpty()
        ConfirmDialog(
            title = "Eliminar álbum \"$name\"?",
            message = if (pendingOnly) "O álbum vazio será removido."
            else "${if (all.size == 1) "A foto deste álbum será movida" else "As ${all.size} fotos deste álbum serão movidas"} " +
                "para a Reciclagem, onde ficam 30 dias antes de serem eliminadas permanentemente.",
            confirmLabel = "Eliminar",
            onConfirm = {
                if (pendingOnly) {
                    vm.removePendingAlbum(albumKey)
                    navigator.back()
                } else {
                    actions.trash(all) { done -> if (done.size == all.size) { vm.removePendingAlbum(albumKey); navigator.back() } }
                }
            },
            onDismiss = { confirmDelete = false },
        )
    }
}
