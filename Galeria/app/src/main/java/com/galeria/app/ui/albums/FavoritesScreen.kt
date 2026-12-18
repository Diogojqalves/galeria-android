package com.galeria.app.ui.albums

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galeria.app.ui.AppNavigator
import com.galeria.app.ui.GalleryViewModel
import com.galeria.app.ui.LocalSnackbar
import com.galeria.app.ui.PhotoSource
import com.galeria.app.ui.components.ActiveFilterChips
import com.galeria.app.ui.components.BackTopBar
import com.galeria.app.ui.components.EmptyState
import com.galeria.app.ui.components.LoadingState
import com.galeria.app.ui.components.PhotoGrid
import com.galeria.app.ui.components.PruneSelection
import com.galeria.app.ui.components.SelectionBottomBar
import com.galeria.app.ui.components.SelectionTopBar
import com.galeria.app.ui.components.rememberFlatLabel
import com.galeria.app.ui.components.rememberSelection
import com.galeria.app.ui.components.rememberSelectionActions

/** Virtual "Favoritos" album: every item with MediaStore IS_FAVORITE = 1. */
@Composable
fun FavoritesScreen(vm: GalleryViewModel, navigator: AppNavigator) {
    val photos by remember(vm) { vm.photosFor(PhotoSource.Favorites) }.collectAsStateWithLifecycle(null)
    val filter by vm.filter.collectAsStateWithLifecycle()
    val columns by vm.gridColumns.collectAsStateWithLifecycle()
    val organize by vm.organizePrefs.collectAsStateWithLifecycle()
    var selection by rememberSelection()
    val list = photos.orEmpty()
    val selecting = selection.isNotEmpty()
    BackHandler(enabled = selecting) { selection = emptySet() }
    val selectionActions = rememberSelectionActions(vm, list, selection, { selection = selection - it })
    PruneSelection(photos, selection) { selection = it }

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
                    title = "Favoritos",
                    subtitle = if (list.size == 1) "1 item" else "${list.size} itens",
                    onBack = navigator::back,
                    actions = {
                        if (list.isNotEmpty()) {
                            IconButton(onClick = { navigator.slideshow(PhotoSource.Favorites, list.first().id) }) {
                                Icon(Icons.Outlined.Slideshow, contentDescription = "Apresentação")
                            }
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
                list.isEmpty() -> EmptyState(
                    title = "Sem favoritos",
                    message = "Toque no coração de uma foto ou vídeo para o adicionar aos Favoritos.",
                    icon = Icons.Outlined.FavoriteBorder,
                )
                else -> PhotoGrid(
                    photos = list,
                    columns = columns,
                    selection = selection,
                    onSelectionChange = { selection = it },
                    onOpen = { photo, _ -> navigator.viewer(PhotoSource.Favorites, photo.id) },
                    onColumnsChange = vm::setGridColumns,
                    flatLabel = rememberFlatLabel(organize.photoSort),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            }
        }
    }
}
