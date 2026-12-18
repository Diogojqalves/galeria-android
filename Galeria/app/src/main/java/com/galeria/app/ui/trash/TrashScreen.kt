package com.galeria.app.ui.trash

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galeria.app.data.daysRemainingLabel
import com.galeria.app.ui.AppNavigator
import com.galeria.app.ui.GalleryViewModel
import com.galeria.app.ui.LocalMediaActions
import com.galeria.app.ui.LocalSnackbar
import com.galeria.app.ui.PhotoSource
import com.galeria.app.ui.components.BackTopBar
import com.galeria.app.ui.components.ConfirmDialog
import com.galeria.app.ui.components.EmptyState
import com.galeria.app.ui.components.LoadingState
import com.galeria.app.ui.components.PhotoGrid
import com.galeria.app.ui.components.SelectionAction
import com.galeria.app.ui.components.SelectionBottomBar
import com.galeria.app.ui.components.SelectionTopBar
import com.galeria.app.ui.components.PruneSelection
import com.galeria.app.ui.components.rememberSelection

private enum class TrashConfirm { NONE, DELETE_SELECTED, EMPTY }

/**
 * Reciclagem: items deleted in the app (MediaStore IS_TRASHED). They stay 30 days, can be viewed,
 * restored or deleted permanently; the system removes them automatically when DATE_EXPIRES passes.
 */
@Composable
fun TrashScreen(vm: GalleryViewModel, navigator: AppNavigator) {
    val trash by vm.trash.collectAsStateWithLifecycle()
    val columns by vm.gridColumns.collectAsStateWithLifecycle()
    val actions = LocalMediaActions.current
    var selection by rememberSelection()
    var confirm by rememberSaveable { mutableStateOf(TrashConfirm.NONE) }
    val list = trash.orEmpty()
    val selecting = selection.isNotEmpty()
    BackHandler(enabled = selecting) { selection = emptySet() }
    PruneSelection(trash, selection) { selection = it }
    fun selected() = list.filter { it.id in selection }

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
                    title = "Reciclagem",
                    subtitle = trash?.let { if (it.size == 1) "1 item" else "${it.size} itens" },
                    onBack = navigator::back,
                    actions = {
                        if (list.isNotEmpty()) {
                            TextButton(onClick = { confirm = TrashConfirm.EMPTY }) { Text("Esvaziar") }
                        }
                    },
                )
            }
        },
        bottomBar = {
            if (selecting) {
                SelectionBottomBar(
                    listOf(
                        SelectionAction("Restaurar", Icons.Outlined.RestoreFromTrash) {
                            actions.restore(selected()) { selection = selection - it }
                        },
                        SelectionAction("Eliminar permanentemente", Icons.Outlined.DeleteForever) {
                            confirm = TrashConfirm.DELETE_SELECTED
                        },
                    ),
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when {
                trash == null -> LoadingState()
                list.isEmpty() -> EmptyState(
                    title = "A Reciclagem está vazia",
                    message = "As fotos que eliminar ficam aqui durante 30 dias antes de serem eliminadas permanentemente.",
                    icon = Icons.Outlined.DeleteOutline,
                )
                else -> PhotoGrid(
                    photos = list,
                    columns = columns,
                    selection = selection,
                    onSelectionChange = { selection = it },
                    onOpen = { photo, _ -> navigator.viewer(PhotoSource.Trash, photo.id) },
                    onColumnsChange = vm::setGridColumns,
                    showSdBadge = true,
                    sdBadgeAlignment = Alignment.TopEnd,
                    videoBadgeAlignment = Alignment.Center,
                    contentPadding = PaddingValues(bottom = 8.dp),
                    leadingItem = { TrashExplanation() },
                    cellOverlay = { photo ->
                        if (columns <= 4) {
                            Box(
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    daysRemainingLabel(photo.dateExpires),
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    modifier = Modifier.align(Alignment.BottomEnd),
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            }
        }
    }

    // Items past 30 days the system hasn't purged yet (it only does so while idle and charging).
    val expired by vm.expiredTrash.collectAsStateWithLifecycle()
    var expiredHandled by rememberSaveable { mutableStateOf(false) }
    if (expired.isNotEmpty() && !expiredHandled) {
        val n = expired.size
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { expiredHandled = true },
            title = { Text("Itens expirados") },
            text = {
                Text(
                    "${if (n == 1) "1 item está" else "$n itens estão"} na Reciclagem há mais de 30 dias. " +
                        "Vão ser eliminados permanentemente, como previsto.",
                )
            },
            confirmButton = {
                TextButton(onClick = { expiredHandled = true; vm.purgeExpired() }) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = { expiredHandled = true }) { Text("Agora não") } },
        )
    }

    when (confirm) {
        TrashConfirm.EMPTY -> ConfirmDialog(
            title = "Esvaziar a Reciclagem?",
            message = "${if (list.size == 1) "1 item será eliminado" else "${list.size} itens serão eliminados"} " +
                "permanentemente. Não é possível anular.",
            confirmLabel = "Esvaziar",
            onConfirm = { actions.deleteForever(list) { selection = selection - it } },
            onDismiss = { confirm = TrashConfirm.NONE },
        )
        TrashConfirm.DELETE_SELECTED -> ConfirmDialog(
            title = "Eliminar permanentemente?",
            message = "${if (selection.size == 1) "1 item será eliminado" else "${selection.size} itens serão eliminados"} " +
                "de forma definitiva. Não é possível anular.",
            confirmLabel = "Eliminar",
            onConfirm = { actions.deleteForever(selected()) { selection = selection - it } },
            onDismiss = { confirm = TrashConfirm.NONE },
        )
        TrashConfirm.NONE -> Unit
    }
}

@Composable
private fun TrashExplanation() {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(12.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Text(
                "Os itens na Reciclagem são eliminados permanentemente 30 dias depois de terem sido eliminados. " +
                    "Até lá pode vê-los e restaurá-los.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
