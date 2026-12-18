package com.galeria.app.ui.albums

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.PhotoAlbum
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.galeria.app.data.Album
import com.galeria.app.data.AlbumSort
import com.galeria.app.data.thumbnail
import com.galeria.app.data.moved
import com.galeria.app.data.sortAlbums
import com.galeria.app.ui.AppNavigator
import com.galeria.app.ui.GalleryViewModel
import com.galeria.app.ui.components.BackTopBar
import com.galeria.app.ui.components.LoadingState
import com.galeria.app.ui.setAlbumOrder

/** "Editar ordem": long-press the handle (or a row) and drag, or use the arrows. Saved with "Concluído". */
@Composable
fun AlbumOrderScreen(vm: GalleryViewModel, navigator: AppNavigator) {
    val albums by vm.albums.collectAsStateWithLifecycle()
    val prefs by vm.organizePrefs.collectAsStateWithLifecycle()
    var order by remember { mutableStateOf<List<Album>?>(null) }
    LaunchedEffect(albums) {
        val a = albums ?: return@LaunchedEffect
        if (order == null) order = sortAlbums(a, AlbumSort.CUSTOM, prefs.albumOrder)
    }
    val listState = rememberLazyListState()
    val haptics = LocalHapticFeedback.current
    var draggingKey by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }

    Scaffold(
        topBar = {
            BackTopBar(
                title = "Editar ordem",
                subtitle = "Mantenha premido e arraste",
                onBack = navigator::back,
                actions = {
                    TextButton(onClick = {
                        order?.let { list ->
                            val keys = list.map { it.key }
                            // Keep the saved position of albums not shown now (hidden / other storage).
                            vm.setAlbumOrder(keys + prefs.albumOrder.filterNot { it in keys })
                        }
                        navigator.back()
                    }) { Text("Concluído") }
                },
            )
        },
    ) { padding ->
        val list = order
        if (list == null) {
            LoadingState(Modifier.padding(padding))
            return@Scaffold
        }
        fun move(from: Int, to: Int) { order = list.moved(from, to) }
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(padding)) {
            itemsIndexed(list, key = { _, a -> a.key }) { index, album ->
                val dragging = draggingKey == album.key
                Surface(
                    tonalElevation = if (dragging) 6.dp else 0.dp,
                    shadowElevation = if (dragging) 6.dp else 0.dp,
                    modifier = Modifier
                        .zIndex(if (dragging) 1f else 0f)
                        .graphicsLayer { translationY = if (dragging) dragOffset else 0f }
                        .then(if (dragging) Modifier else Modifier.animateItem())
                        .pointerInput(album.key) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    draggingKey = album.key
                                    dragOffset = 0f
                                },
                                onDragEnd = { draggingKey = null; dragOffset = 0f },
                                onDragCancel = { draggingKey = null; dragOffset = 0f },
                            ) { change, amount ->
                                change.consume()
                                dragOffset += amount.y
                                val cur = order ?: return@detectDragGesturesAfterLongPress
                                val i = cur.indexOfFirst { it.key == album.key }
                                val info = listState.layoutInfo.visibleItemsInfo
                                val me = info.firstOrNull { it.key == album.key } ?: return@detectDragGesturesAfterLongPress
                                // Swap with the neighbour once the dragged row passes its middle.
                                if (dragOffset > 0 && i < cur.lastIndex) {
                                    val next = info.firstOrNull { it.index == me.index + 1 }
                                    if (next != null && dragOffset > next.size / 2f) {
                                        order = cur.moved(i, i + 1)
                                        dragOffset -= next.size
                                    }
                                } else if (dragOffset < 0 && i > 0) {
                                    val prev = info.firstOrNull { it.index == me.index - 1 }
                                    if (prev != null && -dragOffset > prev.size / 2f) {
                                        order = cur.moved(i, i - 1)
                                        dragOffset += prev.size
                                    }
                                }
                            }
                        },
                ) {
                    OrderRow(
                        album = album,
                        canUp = index > 0,
                        canDown = index < list.lastIndex,
                        onUp = { move(index, index - 1) },
                        onDown = { move(index, index + 1) },
                    )
                }
            }
        }
    }
}

@Composable
private fun OrderRow(album: Album, canUp: Boolean, canDown: Boolean, onUp: () -> Unit, onDown: () -> Unit) {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.DragHandle, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            val cover = album.cover
            if (cover != null) {
                AsyncImage(
                    model = remember(cover.id) { ImageRequest.Builder(context).data(cover.thumbnail()).size(160).build() },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else Icon(Icons.Outlined.PhotoAlbum, contentDescription = null)
        }
        Spacer(Modifier.width(16.dp))
        Text(album.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        IconButton(onClick = onUp, enabled = canUp) { Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = "Subir ${album.name}") }
        IconButton(onClick = onDown, enabled = canDown) { Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Descer ${album.name}") }
    }
}
