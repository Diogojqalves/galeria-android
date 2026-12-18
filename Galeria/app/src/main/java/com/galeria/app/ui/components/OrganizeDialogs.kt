package com.galeria.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.galeria.app.data.Album
import com.galeria.app.data.AlbumSort
import com.galeria.app.data.Photo
import com.galeria.app.data.PhotoSort
import com.galeria.app.data.PhotoSortField
import com.galeria.app.data.cleanTrashedName
import com.galeria.app.data.renamedRelativePath
import com.galeria.app.data.splitFileName
import com.galeria.app.data.validateAlbumName
import com.galeria.app.data.validateFileBaseName
import com.galeria.app.ui.GalleryViewModel
import com.galeria.app.ui.foldersOnVolume
import com.galeria.app.ui.namesInFolderOf

/** Text field dialog shared by both rename dialogs; the whole base name starts selected. */
@Composable
private fun NameDialog(
    title: String,
    label: String,
    initial: String,
    suffix: String,
    validate: (String) -> String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    var touched by rememberSaveable { mutableStateOf(false) }
    val error = validate(value.text)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it; touched = true },
                label = { Text(label) },
                singleLine = true,
                suffix = if (suffix.isNotEmpty()) ({ Text(suffix) }) else null,
                isError = touched && error != null,
                supportingText = { if (touched && error != null) Text(error) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (error == null) onConfirm(value.text.trim()) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = {
            TextButton(enabled = error == null, onClick = { onConfirm(value.text.trim()) }) { Text("Mudar o nome") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** "Mudar o nome" of a file; the extension is kept. [onRename] gets the full new file name. */
@Composable
fun RenameFileDialog(vm: GalleryViewModel, photo: Photo, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    val current = cleanTrashedName(photo.displayName)
    val (base, ext) = remember(current) { splitFileName(current) }
    val existing by produceState<Set<String>>(emptySet(), photo.id) { value = vm.namesInFolderOf(photo) }
    NameDialog(
        title = "Mudar o nome",
        label = "Nome do ficheiro",
        initial = base,
        suffix = ext,
        validate = { validateFileBaseName(it, ext, current, existing) },
        onDismiss = onDismiss,
        onConfirm = { onRename(it + ext) },
    )
}

/** "Mudar o nome" of an album; validated against the other albums/folders next to it. */
@Composable
fun RenameAlbumDialog(vm: GalleryViewModel, album: Album, allAlbums: List<Album>, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    val folders by produceState<Set<String>>(emptySet(), album.volumeName) { value = vm.foldersOnVolume(album.volumeName) }
    val siblings = remember(allAlbums, album) {
        allAlbums.filter { it.volumeName == album.volumeName && it.key != album.key }
            .flatMap { listOf(it.name, it.relativePath.trimEnd('/').substringAfterLast('/')) }
    }
    val currentFolder = album.relativePath.trimEnd('/').substringAfterLast('/')
    NameDialog(
        title = "Mudar o nome do álbum",
        label = "Nome do álbum",
        initial = album.name,
        suffix = "",
        validate = { name ->
            validateAlbumName(name, siblings) ?: run {
                val newPath = renamedRelativePath(album.relativePath, name).lowercase()
                when {
                    name.trim() == album.name || name.trim() == currentFolder -> "O nome é igual ao atual"
                    newPath in folders -> "Já existe uma pasta com este nome"
                    else -> null
                }
            }
        },
        onDismiss = onDismiss,
        onConfirm = onRename,
    )
}

@Composable
private fun OptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

/** "Ordenar por" for photos: field + Ascendente/Descendente. */
@Composable
fun PhotoSortSheet(sort: PhotoSort, onChange: (PhotoSort) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            Text("Ordenar por", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            PhotoSortField.entries.forEach { f ->
                OptionRow(f.label, sort.field == f) {
                    // Dates default to newest first, name/size to A→Z / smallest first.
                    val asc = if (f == sort.field) sort.ascending else f == PhotoSortField.NAME
                    onChange(PhotoSort(f, asc))
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            val (ascLabel, descLabel) = when (sort.field) {
                PhotoSortField.NAME -> "A → Z" to "Z → A"
                PhotoSortField.SIZE -> "Menor primeiro" to "Maior primeiro"
                else -> "Mais antigas primeiro" to "Mais recentes primeiro"
            }
            OptionRow(descLabel, !sort.ascending) { onChange(sort.copy(ascending = false)) }
            OptionRow(ascLabel, sort.ascending) { onChange(sort.copy(ascending = true)) }
        }
    }
}

/** "Ordenar por" for albums, with "Editar ordem" for the custom order. */
@Composable
fun AlbumSortSheet(sort: AlbumSort, onChange: (AlbumSort) -> Unit, onEditOrder: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            Text("Ordenar álbuns por", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            AlbumSort.entries.forEach { s -> OptionRow(s.label, sort == s) { onChange(s) } }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            TextButton(onClick = onEditOrder, modifier = Modifier.padding(horizontal = 12.dp)) { Text("Editar ordem personalizada") }
        }
    }
}

/** Fast-scroll labels for a flat grid, or null when the sort groups by date (headers). */
@Composable
fun rememberFlatLabel(sort: PhotoSort): ((Photo) -> String)? = remember(sort) {
    if (sort.groupsByDate) null else { p: Photo -> com.galeria.app.data.flatGroupLabel(p, sort.field) }
}
