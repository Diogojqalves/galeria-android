package com.galeria.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.SdCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.galeria.app.data.GridEntry
import com.galeria.app.data.MediaThumbnail
import com.galeria.app.data.thumbnail
import com.galeria.app.data.Photo
import com.galeria.app.data.SettingsStore
import com.galeria.app.data.buildGridEntries
import com.galeria.app.data.formatDuration
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Date-grouped photo grid with Samsung-like gestures:
 * - tap opens (or toggles in selection mode), long-press enters selection, drag after long-press selects a range,
 * - pinch changes the column count (2/3/4/6/8; month headers at 8),
 * - a fast-scroll thumb with a date bubble on the right.
 *
 * Selection mode is active when [alwaysSelecting] or [selection] is not empty.
 */
@Composable
fun PhotoGrid(
    photos: List<Photo>,
    columns: Int,
    selection: Set<Long>,
    onSelectionChange: (Set<Long>) -> Unit,
    onOpen: (photo: Photo, index: Int) -> Unit,
    modifier: Modifier = Modifier,
    onColumnsChange: ((Int) -> Unit)? = null,
    alwaysSelecting: Boolean = false,
    showSdBadge: Boolean = true,
    sdBadgeAlignment: Alignment = Alignment.BottomStart,
    /** Where the ▶ + duration badge goes; [Alignment.Center] shows a plain ▶ only. */
    videoBadgeAlignment: Alignment = Alignment.BottomEnd,
    gridState: LazyGridState = rememberLazyGridState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    cellOverlay: (@Composable BoxScope.(Photo) -> Unit)? = null,
    /** Optional full-width item shown above the first group (banner, explanation...). */
    leadingItem: (@Composable () -> Unit)? = null,
    /** When set, the grid is flat (no date headers) and this gives each cell's fast-scroll label. */
    flatLabel: ((Photo) -> String)? = null,
) {
    val byMonth = columns >= 8
    val today = LocalToday.current
    // Entries index into the list they were built from, so both travel together.
    // Small lists are grouped synchronously; large libraries on Dispatchers.Default, keeping the
    // previous grid on screen meanwhile.
    // Keyed on whether a flat label is used (not the lambda's identity, which may change every recomposition).
    val flat = flatLabel != null
    val syncGrid = if (photos.size <= SYNC_GROUPING_LIMIT) {
        remember(photos, byMonth, today, flat) { GridData(photos, buildEntries(photos, byMonth, today, flatLabel)) }
    } else null
    var asyncGrid by remember { mutableStateOf<GridData?>(null) }
    LaunchedEffect(photos, byMonth, today, flat) {
        if (photos.size > SYNC_GROUPING_LIMIT) {
            asyncGrid = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                GridData(photos, buildEntries(photos, byMonth, today, flatLabel))
            }
        }
    }
    val grid = syncGrid ?: asyncGrid ?: EMPTY_GRID
    val entries = grid.entries
    val gridPhotos = grid.photos
    val selecting = alwaysSelecting || selection.isNotEmpty()
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val currentEntries by rememberUpdatedState(entries)
    val currentPhotos by rememberUpdatedState(gridPhotos)
    val currentSelection by rememberUpdatedState(selection)
    val currentSelecting by rememberUpdatedState(selecting)
    val currentOnSelection by rememberUpdatedState(onSelectionChange)
    val currentOnOpen by rememberUpdatedState(onOpen)
    val currentColumns by rememberUpdatedState(columns)
    val currentOnColumns by rememberUpdatedState(onColumnsChange)
    val extraLeading = rememberUpdatedState(if (leadingItem != null) 1 else 0)

    // Drag-select state.
    var dragAnchor by remember { mutableStateOf<Int?>(null) }
    var dragBase by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var lastDragPos by remember { mutableStateOf(Offset.Zero) }
    var autoScrollSpeed by remember { mutableFloatStateOf(0f) }
    var viewportHeight by remember { mutableFloatStateOf(0f) }

    fun entryAt(pos: Offset): GridEntry? {
        val info = gridState.layoutInfo
        val y = pos.y + info.viewportStartOffset
        val hit = info.visibleItemsInfo.firstOrNull {
            pos.x >= it.offset.x && pos.x < it.offset.x + it.size.width &&
                y >= it.offset.y && y < it.offset.y + it.size.height
        } ?: return null
        return currentEntries.getOrNull(hit.index - extraLeading.value)
    }

    fun groupIds(h: GridEntry.Header): List<Long> =
        currentPhotos.subList(h.firstPhotoIndex, h.firstPhotoIndex + h.count).map { it.id }

    fun updateDrag(pos: Offset) {
        val anchor = dragAnchor ?: return
        val cell = entryAt(pos) as? GridEntry.Cell ?: return
        val lo = minOf(anchor, cell.photoIndex)
        val hi = maxOf(anchor, cell.photoIndex)
        val list = currentPhotos
        if (hi >= list.size) return
        val range = list.subList(lo, hi + 1).map { it.id }
        currentOnSelection(dragBase + range)
    }

    LaunchedEffect(autoScrollSpeed != 0f) {
        while (autoScrollSpeed != 0f) {
            withFrameNanos { }
            gridState.scrollBy(autoScrollSpeed)
            updateDrag(lastDragPos)
        }
    }

    val gestureModifier = Modifier.pointerInput(Unit) {
        val edge = with(density) { 72.dp.toPx() }
        val maxSpeed = with(density) { 18.dp.toPx() }
        detectGridGestures(
            isScrolling = { gridState.isScrollInProgress },
            pinchEnabled = { currentOnColumns != null },
            onTap = { pos ->
                when (val e = entryAt(pos)) {
                    is GridEntry.Cell -> if (currentSelecting) {
                        val id = e.photo.id
                        currentOnSelection(if (id in currentSelection) currentSelection - id else currentSelection + id)
                    } else currentOnOpen(e.photo, e.photoIndex)
                    is GridEntry.Header -> if (currentSelecting) {
                        val ids = groupIds(e)
                        currentOnSelection(
                            if (currentSelection.containsAll(ids)) currentSelection - ids.toSet() else currentSelection + ids,
                        )
                    }
                    null -> Unit
                }
            },
            onLongPress = { pos ->
                when (val e = entryAt(pos)) {
                    is GridEntry.Cell -> {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        dragBase = currentSelection
                        dragAnchor = e.photoIndex
                        lastDragPos = pos
                        currentOnSelection(currentSelection + e.photo.id)
                    }
                    is GridEntry.Header -> {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        currentOnSelection(currentSelection + groupIds(e))
                    }
                    null -> Unit
                }
            },
            onDrag = { pos ->
                lastDragPos = pos
                if (dragAnchor != null) {
                    updateDrag(pos)
                    autoScrollSpeed = when {
                        pos.y < edge -> -maxSpeed * ((edge - pos.y) / edge).coerceIn(0f, 1f)
                        pos.y > viewportHeight - edge -> maxSpeed * ((pos.y - (viewportHeight - edge)) / edge).coerceIn(0f, 1f)
                        else -> 0f
                    }
                }
            },
            onDragEnd = {
                dragAnchor = null
                autoScrollSpeed = 0f
            },
            onPinchStep = { dir ->
                val steps = SettingsStore.COLUMN_STEPS
                val i = steps.indexOf(currentColumns).let { if (it < 0) steps.indexOf(SettingsStore.DEFAULT_COLUMNS) else it }
                val next = steps.getOrNull(i + dir)
                if (next != null) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    currentOnColumns?.invoke(next)
                }
            },
        )
    }

    // Stable callbacks (read the latest state), so a selection change only recomposes the cells
    // whose `selected` flag actually changed.
    val cellClick: (Photo, Int) -> Unit = remember {
        { p, index ->
            if (currentSelecting) {
                val id = p.id
                currentOnSelection(if (id in currentSelection) currentSelection - id else currentSelection + id)
            } else currentOnOpen(p, index)
        }
    }
    val cellLongClick: (Photo) -> Unit = remember { { p -> currentOnSelection(currentSelection + p.id) } }

    BoxWithConstraints(modifier) {
        viewportHeight = constraints.maxHeight.toFloat()
        // Landscape / wide windows: scale the user's column count with the width so cells keep their size.
        val shortSide = minOf(maxWidth, maxHeight)
        val shownColumns = if (maxWidth > maxHeight && shortSide > 0.dp) {
            (columns * (maxWidth / shortSide)).roundToInt().coerceIn(columns, 16)
        } else columns
        val gap = if (shownColumns >= 6) 1.dp else 2.dp
        val cellPx = with(density) { (maxWidth / shownColumns).roundToPx() }
        // Round up to a few buckets so thumbnails are reused across zoom levels.
        val requestPx = thumbnailRequestPx(cellPx)
        LazyVerticalGrid(
            columns = GridCells.Fixed(shownColumns),
            state = gridState,
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            modifier = Modifier.fillMaxSize().then(gestureModifier),
        ) {
            if (leadingItem != null) {
                item(key = "leading", span = { GridItemSpan(maxLineSpan) }, contentType = 2) { leadingItem() }
            }
            items(
                items = entries,
                key = { it.key },
                span = { if (it is GridEntry.Header) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                contentType = { if (it is GridEntry.Header) 0 else 1 },
            ) { entry ->
                // Stable keys + animateItem: an item deleted elsewhere (e.g. by WhatsApp) fades out and
                // the rest slide into place, keeping the scroll position.
                Box(Modifier.animateItem(fadeInSpec = null)) {
                when (entry) {
                    is GridEntry.Header -> GroupHeader(
                        label = entry.label,
                        compact = byMonth,
                        selecting = selecting,
                        allSelected = selecting && gridPhotos.subList(entry.firstPhotoIndex, entry.firstPhotoIndex + entry.count)
                            .all { it.id in selection },
                    )
                    is GridEntry.Cell -> PhotoCell(
                        photo = entry.photo,
                        photoIndex = entry.photoIndex,
                        requestPx = requestPx,
                        selecting = selecting,
                        selected = entry.photo.id in selection,
                        showSdBadge = showSdBadge && !entry.photo.isOnPrimary,
                        compact = shownColumns >= 6,
                        sdBadgeAlignment = sdBadgeAlignment,
                        videoBadgeAlignment = videoBadgeAlignment,
                        overlay = cellOverlay,
                        onClick = cellClick,
                        onLongClick = cellLongClick,
                    )
                }
                }
            }
        }
        if (entries.size > 60) {
            FastScroller(
                gridState = gridState,
                labelAt = { index ->
                    when (val e = entries.getOrNull(index - extraLeading.value)) {
                        is GridEntry.Header -> e.label
                        is GridEntry.Cell -> e.groupLabel
                        null -> null
                    }
                },
                modifier = Modifier.align(Alignment.TopEnd).padding(contentPadding),
            )
        }
    }
}

@Composable
private fun GroupHeader(label: String, compact: Boolean, selecting: Boolean, allSelected: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = if (compact) 40.dp else 48.dp)
            .padding(start = 12.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            Icon(
                if (allSelected) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                contentDescription = if (allSelected) "Desmarcar grupo" else "Selecionar grupo",
                tint = if (allSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            label,
            style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun PhotoCell(
    photo: Photo,
    photoIndex: Int,
    requestPx: Int,
    selecting: Boolean,
    selected: Boolean,
    showSdBadge: Boolean,
    sdBadgeAlignment: Alignment,
    videoBadgeAlignment: Alignment,
    compact: Boolean,
    overlay: (@Composable BoxScope.(Photo) -> Unit)?,
    onClick: (Photo, Int) -> Unit,
    onLongClick: (Photo) -> Unit,
) {
    val context = LocalContext.current
    val scale by animateFloatAsState(if (selected) 0.86f else 1f, label = "cellScale")
    val request = remember(photo.id, photo.volumeName, requestPx) {
        ImageRequest.Builder(context)
            .data(photo.thumbnail())
            .size(requestPx)
            .build()
    }
    Box(
        Modifier
            .aspectRatio(1f)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .semantics(mergeDescendants = true) {
                contentDescription = photo.displayName
                this.selected = selected
                onClick(label = if (selecting) "Selecionar" else "Abrir") { onClick(photo, photoIndex); true }
                onLongClick(label = "Selecionar") { onLongClick(photo); true }
            },
    ) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .scale(scale)
                .clip(if (selected) RoundedCornerShape(8.dp) else RoundedCornerShape(0.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        if (overlay != null) overlay(photo)
        if (photo.isVideo) {
            Row(
                Modifier
                    .align(videoBadgeAlignment)
                    .padding(4.dp)
                    .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = "Vídeo",
                    tint = Color.White,
                    modifier = Modifier.size(if (compact) 12.dp else 14.dp),
                )
                if (!compact && photo.durationMs > 0 && videoBadgeAlignment != Alignment.Center) {
                    Text(formatDuration(photo.durationMs), color = Color.White, fontSize = 11.sp, maxLines = 1)
                }
            }
        }
        if (showSdBadge && !compact) {
            Icon(
                Icons.Outlined.SdCard,
                contentDescription = "Cartão SD",
                tint = Color.White,
                modifier = Modifier
                    .align(sdBadgeAlignment)
                    .padding(4.dp)
                    .size(16.dp)
                    .background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(4.dp))
                    .padding(1.dp),
            )
        }
        if (selecting) {
            Icon(
                if (selected) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else Color.White,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(if (compact) 2.dp else 6.dp)
                    .size(if (compact) 18.dp else 24.dp)
                    .background(
                        if (selected) MaterialTheme.colorScheme.onPrimary else Color.Black.copy(alpha = 0.25f),
                        CircleShape,
                    ),
            )
        }
    }
}

/** Right-edge fast-scroll thumb with a date bubble, visible while scrolling or dragging. */
@Composable
private fun FastScroller(
    gridState: LazyGridState,
    labelAt: (Int) -> String?,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var visible by remember { mutableStateOf(false) }
    val scrolling = gridState.isScrollInProgress
    LaunchedEffect(scrolling, dragging) {
        if (scrolling || dragging) visible = true
        else {
            kotlinx.coroutines.delay(1500)
            visible = false
        }
    }
    val fraction by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val total = info.totalItemsCount
            val visibleCount = info.visibleItemsInfo.size
            if (total <= visibleCount) 0f
            else (gridState.firstVisibleItemIndex.toFloat() / (total - visibleCount)).coerceIn(0f, 1f)
        }
    }
    val thumbHeight = 52.dp
    // Full-size overlay without pointer input (touches pass through) so the bubble isn't width-limited.
    BoxWithConstraints(modifier.fillMaxSize()) {
        val trackPx = with(density) { (maxHeight - thumbHeight).toPx() }.coerceAtLeast(1f)
        val shown = if (dragging) dragFraction else fraction
        AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize()) {
                if (dragging) {
                    val total = gridState.layoutInfo.totalItemsCount
                    val label = labelAt((shown * (total - 1)).roundToInt())
                    if (label != null) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.inverseSurface,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset { IntOffset(-with(density) { 64.dp.roundToPx() }, (shown * trackPx).roundToInt()) }
                                .wrapContentWidth(unbounded = true),
                        ) {
                            Text(
                                label,
                                color = MaterialTheme.colorScheme.inverseOnSurface,
                                fontSize = 14.sp,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            )
                        }
                    }
                }
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset { IntOffset(0, (shown * trackPx).roundToInt()) }
                        .size(width = 48.dp, height = thumbHeight)
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragStart = { dragging = true; dragFraction = fraction },
                                onDragEnd = { dragging = false },
                                onDragCancel = { dragging = false },
                            ) { change, dy ->
                                change.consume()
                                dragFraction = (dragFraction + dy / trackPx).coerceIn(0f, 1f)
                                val info = gridState.layoutInfo
                                val target = (dragFraction * (info.totalItemsCount - info.visibleItemsInfo.size).coerceAtLeast(0))
                                    .roundToInt()
                                scope.launch { gridState.scrollToItem(target) }
                            }
                        },
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Box(
                        Modifier
                            .padding(end = 4.dp)
                            .size(width = 6.dp, height = 44.dp)
                            .background(
                                if (dragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                RoundedCornerShape(3.dp),
                            ),
                    )
                }
            }
        }
    }
}

private const val SYNC_GROUPING_LIMIT = 3_000

private class GridData(val photos: List<Photo>, val entries: List<GridEntry>)
private val EMPTY_GRID = GridData(emptyList(), emptyList())

private fun buildEntries(photos: List<Photo>, byMonth: Boolean, today: java.time.LocalDate, flatLabel: ((Photo) -> String)?) =
    if (flatLabel != null) com.galeria.app.data.buildFlatEntries(photos, flatLabel) else buildGridEntries(photos, byMonth, today)

/** Current local date; provided at the app root and updated at midnight. */
val LocalToday = androidx.compose.runtime.compositionLocalOf { java.time.LocalDate.now() }

/** Thumbnail sizes are rounded up to a few buckets so they are shared across zoom levels and the viewer. */
fun thumbnailRequestPx(cellPx: Int): Int = when {
    cellPx <= 128 -> 128
    cellPx <= 256 -> 256
    cellPx <= 384 -> 384
    else -> 512
}

private enum class GridGesture { Tap, Scroll, Pinch, Cancel }

/**
 * Low-level gesture loop observing the Initial pass so it can coexist with the grid's own scrolling:
 * nothing is consumed unless a long-press or a pinch is recognised.
 */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.detectGridGestures(
    isScrolling: () -> Boolean,
    pinchEnabled: () -> Boolean,
    onTap: (Offset) -> Unit,
    onLongPress: (Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onPinchStep: (Int) -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        // A touch that stops a fling must not open or select anything (checked before the grid sees the down).
        val stoppedFling = isScrolling()
        val slop = viewConfiguration.touchSlop
        val decision: GridGesture? = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            var result: GridGesture? = null
            while (result == null) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                val change = ev.changes.firstOrNull { it.id == down.id }
                result = when {
                    ev.changes.count { it.pressed } >= 2 -> GridGesture.Pinch
                    change == null -> GridGesture.Cancel
                    !change.pressed -> if (change.isConsumed) GridGesture.Cancel else GridGesture.Tap
                    change.isConsumed || (change.position - down.position).getDistance() > slop -> GridGesture.Scroll
                    else -> null
                }
            }
            result
        }

        suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.pinchLoop() {
            var acc = 1f
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                val pressed = ev.changes.count { it.pressed }
                if (pressed == 0) break
                if (pressed >= 2) {
                    acc *= ev.calculateZoom()
                    ev.changes.forEach { if (it.positionChanged()) it.consume() }
                    if (acc > 1.3f) { onPinchStep(-1); acc = 1f }
                    else if (acc < 0.77f) { onPinchStep(+1); acc = 1f }
                }
            }
        }

        when (decision) {
            null -> if (stoppedFling) Unit else {
                // Long press, then drag-select until release.
                onLongPress(down.position)
                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    ev.changes.forEach { it.consume() }
                    val c = ev.changes.firstOrNull { it.id == down.id }
                    if (c == null || !c.pressed) break
                    onDrag(c.position)
                }
                onDragEnd()
            }
            GridGesture.Tap -> if (!stoppedFling) onTap(down.position)
            GridGesture.Pinch -> if (pinchEnabled()) pinchLoop()
            GridGesture.Scroll -> {
                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    val pressed = ev.changes.count { it.pressed }
                    if (pressed == 0) break
                    if (pressed >= 2 && pinchEnabled()) { pinchLoop(); break }
                }
            }
            GridGesture.Cancel -> Unit
        }
    }
}
