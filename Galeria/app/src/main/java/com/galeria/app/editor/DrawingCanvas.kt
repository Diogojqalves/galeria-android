package com.galeria.app.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Renders [base] (+ colour [adjust]) + [strokes] (+ the in-progress stroke) + [items] through [orientation],
 * [straightenDeg] and [transform], clipped to the output frame. Uses the native canvas so preview and saved
 * output share [BitmapUtils.drawScene].
 */
@Composable
fun EditorImage(
    base: Bitmap,
    strokes: List<DrawStroke>,
    orientation: Orientation,
    transform: ViewTransform,
    modifier: Modifier = Modifier,
    items: List<OverlayItem> = emptyList(),
    hiddenItemId: Long? = null,
    adjust: FloatArray? = null,
    straightenDeg: Float = 0f,
    currentPoints: SnapshotStateList<Pt>? = null,
    currentColor: Int = 0,
    currentWidth: Float = 0f,
    currentErase: Boolean = false,
) {
    val paints = remember { ScenePaints() }
    val matrix = remember(orientation, straightenDeg, base) {
        BitmapUtils.sceneMatrix(orientation, straightenDeg, base.width, base.height)
    }
    val (ow, oh) = orientation.orientedSize(base.width.toFloat(), base.height.toFloat())
    Canvas(modifier.fillMaxSize()) {
        if (base.isRecycled) return@Canvas
        drawIntoCanvas { c ->
            val nc = c.nativeCanvas
            val save = nc.save()
            nc.translate(transform.tx, transform.ty)
            nc.scale(transform.scale, transform.scale)
            // Only what is inside the output frame is saved, so only that is shown.
            nc.clipRect(0f, 0f, ow, oh)
            nc.concat(matrix)
            val live = if (currentPoints != null && currentPoints.isNotEmpty()) {
                LiveStroke(BitmapUtils.buildSmoothPath(currentPoints.toList()), currentColor, currentWidth, currentErase)
            } else {
                null
            }
            BitmapUtils.drawScene(nc, base, strokes, live, paints, items, hiddenItemId, adjust)
            nc.restoreToCount(save)
        }
    }
}

private val TRASH_SIZE = 64.dp
private val TRASH_BOTTOM = 24.dp

/**
 * Image view used outside crop / rotate. Pinch-zoom / pan (two fingers, or one finger when not drawing);
 * one-finger drawing when [drawEnabled]; when [objectsEnabled], text / emoji objects can be dragged, pinched,
 * rotated, tapped ([onTapItem]) or dropped on the bin to delete. All stored in bitmap coordinates.
 */
@Composable
fun DrawingCanvas(
    vm: EditorViewModel,
    base: Bitmap,
    viewSize: IntSize,
    fit: ViewTransform,
    transformState: MutableState<ViewTransform>,
    drawEnabled: Boolean,
    objectsEnabled: Boolean,
    onTapItem: (OverlayItem) -> Unit,
    modifier: Modifier = Modifier,
    adjust: FloatArray? = null,
) {
    val density = LocalDensity.current.density
    val vw = viewSize.width.toFloat()
    val vh = viewSize.height.toFloat()
    val bw = base.width.toFloat()
    val bh = base.height.toFloat()
    val brushDp by rememberUpdatedState(vm.brushDp)
    val onTap by rememberUpdatedState(onTapItem)
    val minMovePx = 1.5f * density
    val trashRadius = TRASH_SIZE.value * density / 2f
    val trashCenter = Offset(vw / 2f, vh - (TRASH_BOTTOM.value * density) - trashRadius)

    val gestures = Modifier.pointerInput(base, viewSize, drawEnabled, objectsEnabled) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = true)
            val t0 = transformState.value
            val downImg = t0.toImage(down.position.x, down.position.y)
            val hitItem = if (objectsEnabled && !drawEnabled) {
                OverlayMath.topHit(vm.items, downImg.x, downImg.y, slop = 12f * density / t0.scale)
            } else {
                null
            }

            if (hitItem != null) {
                // ---- object gesture: drag / pinch / rotate / tap / drop on bin
                down.consume()
                vm.beginItemGesture(hitItem.id)
                var travelled = 0f
                var moved = false
                while (true) {
                    val event = awaitPointerEvent()
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.isEmpty()) break
                    val zoom = event.calculateZoom()
                    val rotation = event.calculateRotation()
                    val pan = event.calculatePan()
                    travelled += abs(pan.x) + abs(pan.y)
                    if (!moved && (travelled > viewConfiguration.touchSlop || zoom != 1f || rotation != 0f)) moved = true
                    if (moved) {
                        val s = transformState.value.scale
                        vm.transformItem(hitItem.id, pan.x / s, pan.y / s, zoom, rotation)
                        val p = (event.changes.firstOrNull { it.id == down.id } ?: pressed.first()).position
                        vm.markOverTrash(
                            pressed.size == 1 && hypot(p.x - trashCenter.x, p.y - trashCenter.y) <= trashRadius * 1.3f,
                        )
                    }
                    event.changes.forEach { it.consume() }
                }
                val delete = vm.overTrash
                vm.endItemGesture(delete = delete)
                if (!moved) vm.items.firstOrNull { it.id == hitItem.id }?.let { onTap(it) }
                return@awaitEachGesture
            }

            // ---- drawing / zoom-pan gesture
            var drawing = drawEnabled
            if (drawing) {
                vm.startStroke(downImg, (brushDp * density) / t0.scale)
                down.consume()
            }
            while (true) {
                val event = awaitPointerEvent()
                val pressed = event.changes.filter { it.pressed }
                if (pressed.isEmpty()) break
                if (pressed.size >= 2 || !drawing) {
                    if (drawing) {
                        vm.cancelStroke()
                        drawing = false
                    }
                    val zoom = event.calculateZoom()
                    val pan = event.calculatePan()
                    val c = event.calculateCentroid(useCurrent = true)
                    if (c.x.isFinite() && c.y.isFinite()) {
                        transformState.value = EditorGeometry.zoomPan(
                            transformState.value, fit, zoom, c.x, c.y, pan.x, pan.y, bw, bh, vw, vh,
                        )
                    }
                    event.changes.forEach { it.consume() }
                } else {
                    val change = event.changes.firstOrNull { it.id == down.id } ?: pressed.first()
                    val t = transformState.value
                    vm.addPoint(t.toImage(change.position.x, change.position.y), minMovePx / t.scale)
                    change.consume()
                }
            }
            if (drawing) vm.endStroke()
        }
    }

    Box(modifier.fillMaxSize().then(gestures)) {
        EditorImage(
            base = base,
            strokes = vm.strokes,
            orientation = Orientation(),
            transform = transformState.value,
            items = vm.items,
            hiddenItemId = vm.textEdit?.itemId,
            adjust = adjust,
            currentPoints = vm.currentPoints,
            currentColor = vm.color,
            currentWidth = vm.currentWidth,
            currentErase = vm.currentErase,
        )
        if (vm.draggingItemId != null) {
            val over = vm.overTrash
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = TRASH_BOTTOM)
                    .size(if (over) TRASH_SIZE + 8.dp else TRASH_SIZE)
                    .clip(CircleShape)
                    .background(if (over) Color(0xFFE53935) else Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Delete, contentDescription = "Largar aqui para eliminar", tint = Color.White)
            }
        }
    }
}
