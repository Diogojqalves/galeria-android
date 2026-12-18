package com.galeria.app.ui.gallery

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FilterListOff
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.SdCard
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galeria.app.data.MediaFilter
import com.galeria.app.data.Photo
import com.galeria.app.data.StorageSource
import com.galeria.app.ui.AppNavigator
import com.galeria.app.ui.GalleryViewModel
import com.galeria.app.ui.PhotoSource
import com.galeria.app.ui.components.ActiveFilterChips
import com.galeria.app.ui.components.EmptyState
import com.galeria.app.ui.components.LoadingState
import com.galeria.app.ui.components.PhotoGrid

/** "Imagens" tab: every photo, grouped by day, with the active filter applied. */
@Composable
fun GalleryTab(
    vm: GalleryViewModel,
    photos: List<Photo>?,
    filter: MediaFilter,
    selection: Set<Long>,
    onSelectionChange: (Set<Long>) -> Unit,
    navigator: AppNavigator,
    modifier: Modifier = Modifier,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState = rememberLazyGridState(),
) {
    val columns by vm.gridColumns.collectAsStateWithLifecycle()
    val organize by vm.organizePrefs.collectAsStateWithLifecycle()
    val volumes by vm.volumes.collectAsStateWithLifecycle()
    Column(modifier.fillMaxSize()) {
        ActiveFilterChips(filter, vm::setFilter)
        when {
            photos == null -> LoadingState()
            photos.isEmpty() -> FilteredEmptyState(filter, hasSd = volumes.any { it.isSdCard }, onClear = { vm.setFilter(MediaFilter()) })
            else -> PhotoGrid(
                photos = photos,
                columns = columns,
                selection = selection,
                onSelectionChange = onSelectionChange,
                onOpen = { photo, _ -> navigator.viewer(PhotoSource.All, photo.id) },
                onColumnsChange = vm::setGridColumns,
                flatLabel = com.galeria.app.ui.components.rememberFlatLabel(organize.photoSort),
                gridState = gridState,
                contentPadding = PaddingValues(bottom = 8.dp),
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }
    }
}

@Composable
fun FilteredEmptyState(filter: MediaFilter, hasSd: Boolean, onClear: () -> Unit, modifier: Modifier = Modifier) {
    when {
        filter.storage == StorageSource.SD_CARD && !hasSd -> EmptyState(
            title = "Nenhum cartão SD inserido",
            message = "Insira um cartão microSD para ver as fotos guardadas nele.",
            icon = Icons.Outlined.SdCard,
            modifier = modifier,
            action = { OutlinedButton(onClick = onClear) { Text("Mostrar todas") } },
        )
        filter.isActive -> EmptyState(
            title = "Sem fotos para este filtro",
            icon = Icons.Outlined.FilterListOff,
            modifier = modifier,
            action = { OutlinedButton(onClick = onClear) { Text("Limpar filtros") } },
        )
        else -> EmptyState(
            title = "Sem fotos",
            message = "As fotos que tirar ou transferir aparecem aqui.",
            icon = Icons.Outlined.PhotoLibrary,
            modifier = modifier,
        )
    }
}
