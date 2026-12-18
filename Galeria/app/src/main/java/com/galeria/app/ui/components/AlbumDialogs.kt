package com.galeria.app.ui.components

import android.provider.MediaStore
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.PhotoAlbum
import androidx.compose.material.icons.outlined.SdCard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.galeria.app.data.Album
import com.galeria.app.data.AlbumTarget
import com.galeria.app.data.MediaThumbnail
import com.galeria.app.data.thumbnail
import com.galeria.app.data.PendingAlbum
import com.galeria.app.data.VolumeInfo
import com.galeria.app.data.albumRelativePath
import com.galeria.app.data.toTarget
import com.galeria.app.data.validateAlbumName

/** Dialog to name a new album and pick its storage (memória interna / cartão SD). */
@Composable
fun CreateAlbumDialog(
    volumes: List<VolumeInfo>,
    existingAlbums: List<Album>,
    onDismiss: () -> Unit,
    onCreate: (PendingAlbum) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var touched by rememberSaveable { mutableStateOf(false) }
    val sd = volumes.firstOrNull { it.isSdCard }
    var volume by rememberSaveable { mutableStateOf(MediaStore.VOLUME_EXTERNAL_PRIMARY) }
    // The SD card may be removed while the dialog is open: fall back to internal storage.
    androidx.compose.runtime.LaunchedEffect(sd?.name) {
        if (volume != MediaStore.VOLUME_EXTERNAL_PRIMARY && sd?.name != volume) volume = MediaStore.VOLUME_EXTERNAL_PRIMARY
    }
    val namesOnVolume = existingAlbums.filter { it.volumeName == volume }
        .flatMap { listOf(it.name, it.relativePath.trimEnd('/').substringAfterLast('/')) }
    val error = validateAlbumName(name, namesOnVolume)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Novo álbum") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; touched = true },
                    label = { Text("Nome do álbum") },
                    singleLine = true,
                    isError = touched && error != null,
                    supportingText = { if (touched && error != null) Text(error) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text("Guardar em", style = MaterialTheme.typography.titleSmall)
                StorageOption("Memória interna", null, volume == MediaStore.VOLUME_EXTERNAL_PRIMARY, true) {
                    volume = MediaStore.VOLUME_EXTERNAL_PRIMARY
                }
                StorageOption(
                    "Cartão SD",
                    if (sd == null) "Nenhum cartão SD inserido" else sd.description,
                    sd != null && volume == sd.name,
                    sd != null,
                ) { if (sd != null) volume = sd.name }
            }
        },
        confirmButton = {
            TextButton(
                enabled = error == null,
                onClick = {
                    val clean = name.trim()
                    onCreate(PendingAlbum(clean, volume, albumRelativePath(clean), System.currentTimeMillis()))
                },
            ) { Text("Criar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun StorageOption(label: String, sub: String?, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                label,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            )
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Bottom sheet to choose the destination album for move / copy, with "Novo álbum". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumPickerSheet(
    title: String,
    albums: List<Album>,
    volumes: List<VolumeInfo>,
    excludeKey: String?,
    onDismiss: () -> Unit,
    onPick: (AlbumTarget) -> Unit,
    onCreated: (PendingAlbum) -> Unit,
) {
    var creating by remember { mutableStateOf(false) }
    val targets = remember(albums, excludeKey) { albums.filter { it.isWritable && it.key != excludeKey } }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.navigationBarsPadding()) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
                item(key = "new") {
                    AlbumRow(name = "Novo álbum", subtitle = null, album = null, icon = Icons.Outlined.Add) { creating = true }
                }
                items(targets, key = { it.key }) { album ->
                    AlbumRow(
                        name = album.name,
                        subtitle = buildString {
                            append(if (album.count == 1) "1 item" else "${album.count} itens")
                            if (album.isOnSd) append(" · Cartão SD")
                        },
                        album = album,
                        icon = Icons.Outlined.PhotoAlbum,
                    ) { onPick(album.toTarget()) }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
    if (creating) {
        CreateAlbumDialog(
            volumes = volumes,
            existingAlbums = albums,
            onDismiss = { creating = false },
            onCreate = {
                creating = false
                onCreated(it)
                onPick(it.toTarget())
            },
        )
    }
}

@Composable
private fun AlbumRow(
    name: String,
    subtitle: String?,
    album: Album?,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 64.dp).padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            val cover = album?.cover
            if (cover != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(cover.thumbnail()).size(160).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (album?.isOnSd == true) {
            Icon(Icons.Outlined.SdCard, contentDescription = "Cartão SD", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
