package com.galeria.app.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Rotate90DegreesCcw
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

private val CROP_PADDING = 28.dp
private val HANDLE_TOUCH_RADIUS = 28.dp
private val MIN_CROP_SCREEN = 40.dp
private const val MIN_CROP_BITMAP_PX = 32f

/**
 * Crop editor: shows the (oriented) image fitted to the view with a draggable / resizable crop rectangle.
 * All crop math happens in oriented-image space; screen deltas are divided by the fit scale.
 */
@Composable
fun CropOverlay(vm: EditorViewModel, base: Bitmap, viewSize: IntSize, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val orientation = vm.orientation
    val (ow, oh) = orientation.orientedSize(base.width.toFloat(), base.height.toFloat())
    val paddingPx = with(density) { CROP_PADDING.toPx() }
    val transform = remember(ow, oh, viewSize) {
        EditorGeometry.fitContain(ow, oh, viewSize.width.toFloat(), viewSize.height.toFloat(), paddingPx)
    }
    val touchRadius = with(density) { HANDLE_TOUCH_RADIUS.toPx() }
    val minScreen = with(density) { MIN_CROP_SCREEN.toPx() }
    var dragging by remember { mutableStateOf(false) }

    val rect by rememberUpdatedState(vm.cropRect)
    val ratio by rememberUpdatedState(vm.aspectRatio())

    val gestures = Modifier.pointerInput(transform, ow, oh) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val start = rect
            val handle = EditorGeometry.hitTestCropHandle(
                transform.rectToScreen(start), down.position.x, down.position.y, touchRadius,
            ) ?: return@awaitEachGesture
            down.consume()
            dragging = true
            val minImg = maxOf(MIN_CROP_BITMAP_PX, minScreen / transform.scale)
            try {
                while (true) {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (!ch.pressed) break
                    ch.consume()
                    val dx = (ch.position.x - down.position.x) / transform.scale
                    val dy = (ch.position.y - down.position.y) / transform.scale
                    vm.updateCropRect(EditorGeometry.dragCrop(start, handle, dx, dy, ow, oh, minImg, ratio))
                }
            } finally {
                dragging = false
            }
        }
    }

    Box(modifier.fillMaxSize().then(gestures)) {
        EditorImage(base = base, strokes = vm.strokes, items = vm.items, orientation = orientation, transform = transform)
        Canvas(Modifier.fillMaxSize()) {
            drawCropFrame(transform.rectToScreen(vm.cropRect), dragging)
        }
    }
}

private fun DrawScope.drawCropFrame(r: RectF2, showGrid: Boolean) {
    val dim = Color.Black.copy(alpha = 0.6f)
    // darkened outside area (4 rects)
    drawRect(dim, Offset(0f, 0f), Size(size.width, r.top))
    drawRect(dim, Offset(0f, r.bottom), Size(size.width, size.height - r.bottom))
    drawRect(dim, Offset(0f, r.top), Size(r.left, r.height))
    drawRect(dim, Offset(r.right, r.top), Size(size.width - r.right, r.height))

    val line = 1.5.dp.toPx()
    drawRect(Color.White, Offset(r.left, r.top), Size(r.width, r.height), style = Stroke(line))

    if (showGrid) {
        val g = Color.White.copy(alpha = 0.7f)
        val w = 1.dp.toPx()
        for (i in 1..2) {
            val x = r.left + r.width * i / 3f
            val y = r.top + r.height * i / 3f
            drawLine(g, Offset(x, r.top), Offset(x, r.bottom), w)
            drawLine(g, Offset(r.left, y), Offset(r.right, y), w)
        }
    }

    // L-shaped corner handles + edge bars
    val t = 4.dp.toPx()
    val len = minOf(22.dp.toPx(), r.width / 2f, r.height / 2f)
    val o = t / 2f
    val c = Color.White
    fun l(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(c, Offset(x1, y1), Offset(x2, y2), t)
    // top-left
    l(r.left - o, r.top - o, r.left - o + len, r.top - o); l(r.left - o, r.top - o, r.left - o, r.top - o + len)
    // top-right
    l(r.right + o, r.top - o, r.right + o - len, r.top - o); l(r.right + o, r.top - o, r.right + o, r.top - o + len)
    // bottom-left
    l(r.left - o, r.bottom + o, r.left - o + len, r.bottom + o); l(r.left - o, r.bottom + o, r.left - o, r.bottom + o - len)
    // bottom-right
    l(r.right + o, r.bottom + o, r.right + o - len, r.bottom + o); l(r.right + o, r.bottom + o, r.right + o, r.bottom + o - len)
    // edge midpoints
    val half = minOf(12.dp.toPx(), r.width / 4f, r.height / 4f)
    l(r.centerX - half, r.top - o, r.centerX + half, r.top - o)
    l(r.centerX - half, r.bottom + o, r.centerX + half, r.bottom + o)
    l(r.left - o, r.centerY - half, r.left - o, r.centerY + half)
    l(r.right + o, r.centerY - half, r.right + o, r.centerY + half)
}

/** Bottom controls of the crop tool: aspect chips, then cancel / rotate / flip / reset / apply. */
@Composable
fun CropControls(
    aspect: CropAspect,
    enabled: Boolean,
    onAspect: (CropAspect) -> Unit,
    onRotate: () -> Unit,
    onFlip: () -> Unit,
    onReset: () -> Unit,
    onCancel: () -> Unit,
    onApply: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        // Compact chips so all 7 fit on a ~430dp-wide screen; still scrollable (with edge padding) if not.
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        ) {
            CropAspect.entries.forEach { a ->
                AspectChip(label = a.label, selected = a == aspect, enabled = enabled, onClick = { onAspect(a) })
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(onClick = onCancel, enabled = enabled) {
                Icon(Icons.Filled.Close, contentDescription = "Cancelar recorte", tint = Color.White)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = onRotate, enabled = enabled) {
                    Icon(Icons.Filled.Rotate90DegreesCcw, contentDescription = "Rodar 90°", tint = Color.White)
                }
                IconButton(onClick = onFlip, enabled = enabled) {
                    Icon(Icons.Filled.Flip, contentDescription = "Espelhar", tint = Color.White)
                }
                IconButton(onClick = onReset, enabled = enabled) {
                    Icon(Icons.Filled.RestartAlt, contentDescription = "Repor", tint = Color.White)
                }
            }
            IconButton(onClick = onApply, enabled = enabled) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = "Aplicar recorte",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun AspectChip(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .height(48.dp)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .height(34.dp)
                .clip(RoundedCornerShape(17.dp))
                .background(if (selected) Color.White else Color.Transparent)
                .border(1.dp, Color.White.copy(alpha = if (selected) 1f else 0.5f), RoundedCornerShape(17.dp))
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                color = if (selected) Color.Black else Color.White,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
            )
        }
    }
}
