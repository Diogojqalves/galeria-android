package com.galeria.app.ui.albums

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galeria.app.data.AlbumTarget
import com.galeria.app.data.MediaFilter
import com.galeria.app.data.toTarget
import com.galeria.app.ui.AppNavigator
import com.galeria.app.ui.GalleryViewModel
import com.galeria.app.ui.LocalMediaActions
import com.galeria.app.ui.LocalSnackbar
import com.galeria.app.ui.components.ActiveFilterChips
import com.galeria.app.ui.components.BackTopBar
import com.galeria.app.ui.components.FilterSheet
import com.galeria.app.ui.components.LoadingState
import com.galeria.app.ui.components.PhotoGrid
import com.galeria.app.ui.components.PruneSelection
import com.galeria.app.ui.components.rememberSelection
import com.galeria.app.ui.gallery.FilteredEmptyState

/** Pick photos to move or copy into an album (used right after creating one, or via "Adicionar fotos"). */
@Composable
fun PhotoPickerScreen(vm: GalleryViewModel, navigator: AppNavigator, albumKey: String) {
    val album by remember(albumKey) { vm.albumFlow(albumKey) }.collectAsStateWithLifecycle(null)
    val photos by vm.filteredPhotos.collectAsStateWithLifecycle()
    val allPhotos by vm.allPhotos.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val volumes by vm.volumes.collectAsStateWithLifecycle()
    val columns by vm.gridColumns.collectAsStateWithLifecycle()
    val actions = LocalMediaActions.current

    var selection by rememberSelection()
    var showFilter by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val candidates = remember(photos, albumKey) { photos?.filter { it.albumKey != albumKey } }

    val target: AlbumTarget = album?.toTarget() ?: run {
        val volume = albumKey.substringBefore('|')
        val path = albumKey.substringAfter('|')
        AlbumTarget(path.trimEnd('/').substringAfterLast('/'), volume, path)
    }
    PruneSelection(candidates, selection) { selection = it }
    fun chosen() = candidates.orEmpty().filter { it.id in selection }

    Scaffold(
        snackbarHost = { SnackbarHost(LocalSnackbar.current) },
        topBar = {
            BackTopBar(
                title = "Adicionar a \"${target.name}\"",
                subtitle = if (selection.isEmpty()) "Toque nas fotos para as selecionar" else
                    if (selection.size == 1) "1 selecionada" else "${selection.size} selecionadas",
                onBack = navigator::back,
                actions = {
                    IconButton(onClick = { showFilter = true }) {
                        BadgedBox(badge = { if (filter.isActive) Badge() }) {
                            Icon(Icons.Outlined.FilterList, contentDescription = "Filtrar")
                        }
                    }
                    val list = candidates.orEmpty()
                    if (list.isNotEmpty()) {
                        TextButton(onClick = {
                            selection = if (selection.size == list.size) emptySet() else list.map { it.id }.toSet()
                        }) { Text(if (selection.size == list.size) "Nenhuma" else "Tudo") }
                    }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        enabled = selection.isNotEmpty() && !busy,
                        onClick = {
                            busy = true
                            actions.copy(chosen(), target) { done -> busy = false; if (done.isNotEmpty()) navigator.pickerDone(albumKey) }
                        },
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) { Text("Copiar") }
                    Button(
                        enabled = selection.isNotEmpty() && !busy,
                        onClick = {
                            busy = true
                            actions.move(chosen(), target) { done -> busy = false; if (done.isNotEmpty()) navigator.pickerDone(albumKey) }
                        },
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) { Text("Mover") }
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            ActiveFilterChips(filter, vm::setFilter)
            val list = candidates
            when {
                list == null || busy -> LoadingState()
                list.isEmpty() -> FilteredEmptyState(filter, volumes.any { it.isSdCard }, onClear = { vm.setFilter(MediaFilter()) })
                else -> PhotoGrid(
                    photos = list,
                    columns = columns,
                    selection = selection,
                    onSelectionChange = { selection = it },
                    onOpen = { _, _ -> },
                    onColumnsChange = vm::setGridColumns,
                    alwaysSelecting = true,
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
            photosForMonths = allPhotos.orEmpty(),
            onChange = vm::setFilter,
            onDismiss = { showFilter = false },
        )
    }
}
