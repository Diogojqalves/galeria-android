package com.galeria.app.ui.picker

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.galeria.app.data.Photo
import com.galeria.app.ui.GalleryViewModel
import com.galeria.app.ui.components.ActiveFilterChips
import com.galeria.app.ui.components.BackTopBar
import com.galeria.app.ui.components.EmptyState
import com.galeria.app.ui.components.FilterSheet
import com.galeria.app.ui.components.LoadingState
import com.galeria.app.ui.components.PhotoGrid
import com.galeria.app.ui.components.PruneSelection
import com.galeria.app.ui.components.rememberFlatLabel
import com.galeria.app.ui.components.rememberSelection
import com.galeria.app.ui.permission.MediaAccess
import com.galeria.app.ui.permission.PermissionScreen
import com.galeria.app.ui.permission.rememberMediaPermissionState

/** What the calling app asked for. */
data class PickRequest(val mimeTypes: List<String>, val allowMultiple: Boolean) {
    val wantsImages: Boolean get() = mimeTypes.any { it == "*/*" || it.startsWith("image/") || it.endsWith("/image") }
    val wantsVideos: Boolean get() = mimeTypes.any { it == "*/*" || it.startsWith("video/") || it.endsWith("/video") }

    fun accepts(p: Photo): Boolean = mimeTypes.any { m ->
        when {
            m == "*/*" -> true
            m == "vnd.android.cursor.dir/image" -> !p.isVideo
            m == "vnd.android.cursor.dir/video" -> p.isVideo
            m.endsWith("/*") -> p.mimeType.startsWith(m.removeSuffix("*"))
            else -> p.mimeType.equals(m, ignoreCase = true)
        }
    }

    companion object {
        /** [resolveType] is ContentResolver.getType: ACTION_PICK often sends only a collection uri as data. */
        fun from(intent: Intent?, resolveType: (android.net.Uri) -> String? = { null }): PickRequest {
            val extra = intent?.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)?.filter { it.isNotBlank() }.orEmpty()
            val data = intent?.data
            val type = (intent?.type ?: data?.let { d ->
                runCatching { resolveType(d) }.getOrNull() ?: when {
                    d.path.orEmpty().contains("/video/") -> "vnd.android.cursor.dir/video"
                    d.path.orEmpty().contains("/images/") -> "vnd.android.cursor.dir/image"
                    else -> null
                }
            })?.lowercase()
            val types = extra.map { it.lowercase() }.ifEmpty { listOfNotNull(type) }.ifEmpty { listOf("image/*") }
                .map { if (it.contains('/')) it else "*/*" }
            return PickRequest(types, intent?.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false) == true)
        }
    }
}

@Composable
fun ExternalPickerScreen(request: PickRequest, onCancel: () -> Unit, onPicked: (List<Uri>, List<String>) -> Unit) {
    val vm: GalleryViewModel = viewModel()
    val permission = rememberMediaPermissionState(onChanged = { vm.onPermissionChanged(it != MediaAccess.DENIED) })
    LaunchedEffect(permission.access) { vm.onPermissionChanged(permission.access != MediaAccess.DENIED) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    if (permission.access == MediaAccess.DENIED) {
        PermissionScreen(permission)
        return
    }

    val photos by vm.filteredPhotos.collectAsStateWithLifecycle()
    val allPhotos by vm.allPhotos.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val volumes by vm.volumes.collectAsStateWithLifecycle()
    val columns by vm.gridColumns.collectAsStateWithLifecycle()
    val prefs by vm.organizePrefs.collectAsStateWithLifecycle()
    var selection by rememberSelection()
    var showFilter by rememberSaveable { mutableStateOf(false) }
    val candidates = remember(photos, request) { photos?.filter(request::accepts) }
    PruneSelection(candidates, selection) { selection = it }
    fun finish(items: List<Photo>) = onPicked(items.map { it.uri }, items.map { it.mimeType })

    val what = when {
        request.wantsImages && request.wantsVideos -> if (request.allowMultiple) "fotos ou vídeos" else "uma foto ou vídeo"
        request.wantsVideos -> if (request.allowMultiple) "vídeos" else "um vídeo"
        else -> if (request.allowMultiple) "fotos" else "uma foto"
    }
    Scaffold(
        topBar = {
            BackTopBar(
                title = "Selecionar $what",
                subtitle = if (request.allowMultiple && selection.isNotEmpty()) {
                    if (selection.size == 1) "1 selecionado" else "${selection.size} selecionados"
                } else null,
                onBack = onCancel,
                actions = {
                    IconButton(onClick = { showFilter = true }) {
                        BadgedBox(badge = { if (filter.isActive) Badge() }) { Icon(Icons.Outlined.FilterList, contentDescription = "Filtrar") }
                    }
                },
            )
        },
        bottomBar = {
            if (request.allowMultiple) {
                Surface(tonalElevation = 3.dp) {
                    Button(
                        enabled = selection.isNotEmpty(),
                        onClick = { finish(candidates.orEmpty().filter { it.id in selection }) },
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                    ) { Text(if (selection.isEmpty()) "Concluído" else "Concluído (${selection.size})") }
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            ActiveFilterChips(filter, vm::setFilter)
            val list = candidates
            when {
                list == null -> LoadingState()
                list.isEmpty() -> EmptyState(title = "Nada para mostrar", message = null, icon = Icons.Outlined.PhotoLibrary)
                else -> PhotoGrid(
                    photos = list,
                    columns = columns,
                    selection = selection,
                    onSelectionChange = { if (request.allowMultiple) selection = it },
                    onOpen = { photo, _ -> finish(listOf(photo)) },
                    onColumnsChange = vm::setGridColumns,
                    alwaysSelecting = request.allowMultiple,
                    flatLabel = rememberFlatLabel(prefs.photoSort),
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
