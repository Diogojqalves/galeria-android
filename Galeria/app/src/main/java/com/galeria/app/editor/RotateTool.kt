package com.galeria.app.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Rotate90DegreesCcw
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.util.Locale

private val ROTATE_PADDING = 28.dp

/** Live preview of the rotate tool: 90° steps / flip / fine straighten, auto-scaled so there are no empty corners. */
@Composable
fun RotateOverlay(vm: EditorViewModel, base: Bitmap, viewSize: IntSize, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val orientation = vm.orientation
    val (ow, oh) = orientation.orientedSize(base.width.toFloat(), base.height.toFloat())
    val padding = with(density) { ROTATE_PADDING.toPx() }
    val transform = remember(ow, oh, viewSize) {
        EditorGeometry.fitContain(ow, oh, viewSize.width.toFloat(), viewSize.height.toFloat(), padding)
    }
    Box(modifier.fillMaxSize()) {
        EditorImage(
            base = base,
            strokes = vm.strokes,
            items = vm.items,
            orientation = orientation,
            straightenDeg = vm.straightenDeg,
            transform = transform,
        )
        Canvas(Modifier.fillMaxSize()) {
            val r = transform.rectToScreen(RectF2.ofSize(ow, oh))
            drawRect(Color.White, Offset(r.left, r.top), Size(r.width, r.height), style = Stroke(1.5.dp.toPx()))
            // Straightening grid (rule of thirds plus finer lines) to align horizons.
            val fine = Color.White.copy(alpha = if (vm.straightenDeg != 0f) 0.45f else 0.25f)
            val n = 6
            for (i in 1 until n) {
                val x = r.left + r.width * i / n
                val y = r.top + r.height * i / n
                drawLine(fine, Offset(x, r.top), Offset(x, r.bottom), 1.dp.toPx())
                drawLine(fine, Offset(r.left, y), Offset(r.right, y), 1.dp.toPx())
            }
        }
    }
}

/** Bottom controls of the rotate tool. */
@Composable
fun RotateControls(
    straightenDeg: Float,
    rotationDeg: Int,
    mirrored: Boolean,
    enabled: Boolean,
    onReset: () -> Unit,
    onStraighten: (Float) -> Unit,
    onRotateLeft: () -> Unit,
    onRotateRight: () -> Unit,
    onFlip: () -> Unit,
    onCancel: () -> Unit,
    onApply: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val onStraightenState by rememberUpdatedState(onStraighten)
    Column(modifier.fillMaxWidth()) {
        // Total angle label ("90° · endireitar 10,5°"); double-tap resets the fine angle, "Repor" resets all.
        val changed = straightenDeg != 0f || rotationDeg != 0 || mirrored
        val label = buildString {
            append("$rotationDeg°")
            append(" · endireitar ")
            append(String.format(Locale.forLanguageTag("pt-PT"), "%.1f°", straightenDeg))
            if (mirrored) append(" · espelhado")
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                label,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .weight(1f)
                    .pointerInput(enabled) {
                        detectTapGestures(onDoubleTap = { if (enabled) onStraightenState(0f) })
                    },
            )
            TextButton(onClick = onReset, enabled = enabled && changed) {
                Icon(
                    Icons.Filled.RestartAlt,
                    contentDescription = null,
                    tint = if (changed) Color.White else Color.White.copy(alpha = 0.38f),
                )
                Text(
                    "Repor",
                    color = if (changed) Color.White else Color.White.copy(alpha = 0.38f),
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            // Ticks every 5°, larger every 15°
            Canvas(Modifier.fillMaxWidth().height(48.dp)) {
                val thumbInset = 10.dp.toPx() // Material Slider track inset (half the thumb width)
                val left = thumbInset
                val width = size.width - 2 * thumbInset
                for (d in -45..45 step 5) {
                    val x = left + width * (d + 45f) / 90f
                    val major = d % 15 == 0
                    val len = if (major) 10.dp.toPx() else 5.dp.toPx()
                    drawLine(
                        Color.White.copy(alpha = if (d == 0) 1f else 0.5f),
                        Offset(x, 2.dp.toPx()), Offset(x, 2.dp.toPx() + len),
                        if (major) 2.dp.toPx() else 1.dp.toPx(),
                    )
                }
            }
            Slider(
                value = straightenDeg,
                onValueChange = { v -> onStraighten(v) }, // snapped to 0.5° in the ViewModel
                valueRange = -EditorGeometry.MAX_STRAIGHTEN_DEG..EditorGeometry.MAX_STRAIGHTEN_DEG,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .semantics { contentDescription = "Endireitar" },
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White.copy(alpha = 0.3f),
                    inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                ),
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(onClick = onCancel, enabled = enabled) {
                Icon(Icons.Filled.Close, contentDescription = "Cancelar rotação", tint = Color.White)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = onRotateLeft, enabled = enabled) {
                    Icon(Icons.Filled.Rotate90DegreesCcw, contentDescription = "Rodar 90° à esquerda", tint = Color.White)
                }
                IconButton(onClick = onRotateRight, enabled = enabled) {
                    Icon(Icons.Filled.Rotate90DegreesCw, contentDescription = "Rodar 90° à direita", tint = Color.White)
                }
                IconButton(onClick = onFlip, enabled = enabled) {
                    Icon(Icons.Filled.Flip, contentDescription = "Espelhar", tint = Color.White)
                }
            }
            IconButton(onClick = onApply, enabled = enabled) {
                Icon(Icons.Filled.Check, contentDescription = "Aplicar rotação", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
