package com.galeria.app.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.LineWeight
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private val swatchNames = listOf("Branco", "Preto", "Vermelho", "Amarelo", "Verde", "Azul", "Roxo")

private fun hueToColor(hue: Float): Int =
    android.graphics.Color.HSVToColor(floatArrayOf(hue.coerceIn(0f, 360f), 1f, 1f))

/**
 * WhatsApp-style colour picker: pincel / borracha toggle, fixed swatches and a hue gradient slider.
 * [hue] is the current hue (0..360) when the colour came from the slider, or < 0 otherwise.
 * Vertical (right edge) by default; [horizontal] lays it out as a scrollable row for short views
 * (landscape / split screen) so every colour stays reachable.
 */
@Composable
fun ColorPicker(
    selected: Int,
    hue: Float,
    eraser: Boolean,
    onSelect: (color: Int, hue: Float) -> Unit,
    onEraser: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    horizontal: Boolean = false,
    showEraser: Boolean = true,
) {
    val content: @Composable () -> Unit = {
        if (showEraser) {
            ModeButton(selected = !eraser, label = "Pincel", onClick = { onEraser(false) }) {
                Icon(Icons.Filled.Brush, contentDescription = null, tint = if (!eraser) Color.Black else Color.White)
            }
            ModeButton(selected = eraser, label = "Borracha", onClick = { onEraser(true) }) {
                Icon(EraserIcon, contentDescription = null, tint = if (eraser) Color.Black else Color.White)
            }
        }
        EditorViewModel.PALETTE.forEachIndexed { i, c ->
            val isSel = !eraser && c == selected && hue < 0f
            Box(
                Modifier
                    .size(48.dp)
                    .clickable { onSelect(c, -1f) }
                    .semantics { contentDescription = swatchNames.getOrElse(i) { "Cor" } },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(if (isSel) 34.dp else 28.dp)
                        .clip(CircleShape)
                        .background(Color(c))
                        .border(if (isSel) 3.dp else 1.5.dp, if (isSel) Color.White else Color.White.copy(alpha = 0.6f), CircleShape),
                )
            }
        }
        HueSlider(
            hue = if (eraser) -1f else hue,
            horizontal = horizontal,
            onHue = { h -> onSelect(hueToColor(h), h) },
        )
    }
    val shape = RoundedCornerShape(24.dp)
    if (horizontal) {
        Row(
            modifier
                .clip(shape)
                .background(Color.Black.copy(alpha = 0.45f))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { content() }
    } else {
        Column(
            modifier
                .clip(shape)
                .background(Color.Black.copy(alpha = 0.35f))
                .verticalScroll(rememberScrollState())
                .padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) { content() }
    }
}

@Composable
private fun ModeButton(selected: Boolean, label: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clickable(onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (selected) Color.White else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) { icon() }
    }
}

/** Eraser glyph (Material Design Icons "eraser", Apache 2.0); material-icons has no eraser icon. */
private val EraserIcon: ImageVector by lazy {
    ImageVector.Builder(name = "Borracha", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(
            pathData = addPathNodes(
                "M16.24,3.56L21.19,8.5C21.97,9.29 21.97,10.55 21.19,11.34L12,20.53C10.44,22.09 7.91,22.09 " +
                    "6.34,20.53L2.81,17C2.03,16.21 2.03,14.95 2.81,14.16L13.41,3.56C14.2,2.78 15.46,2.78 16.24,3.56" +
                    "M4.22,15.58L7.76,19.11C8.54,19.9 9.8,19.9 10.59,19.11L14.12,15.58L9.17,10.63L4.22,15.58Z",
            ),
            fill = SolidColor(Color.Black),
        )
        .build()
}

@Composable
private fun HueSlider(hue: Float, horizontal: Boolean, onHue: (Float) -> Unit) {
    val onHueState by rememberUpdatedState(onHue)
    val colors = HUE_STOPS
    val sizeModifier = if (horizontal) Modifier.width(180.dp).height(48.dp) else Modifier.width(48.dp).height(180.dp)
    Canvas(
        sizeModifier
            .padding(if (horizontal) 8.dp else 0.dp, if (horizontal) 0.dp else 8.dp)
            .semantics { contentDescription = "Escolher tonalidade" }
            .pointerInput(horizontal) {
                fun hueAt(p: Offset): Float {
                    val f = if (horizontal) p.x / size.width else p.y / size.height
                    return f.coerceIn(0f, 1f) * 360f
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    onHueState(hueAt(down.position))
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        ch.consume()
                        onHueState(hueAt(ch.position))
                    }
                }
            },
    ) {
        val bar = 12.dp.toPx()
        val topLeft = if (horizontal) Offset(0f, (size.height - bar) / 2f) else Offset((size.width - bar) / 2f, 0f)
        val barSize = if (horizontal) Size(size.width, bar) else Size(bar, size.height)
        val brush = if (horizontal) Brush.horizontalGradient(colors) else Brush.verticalGradient(colors)
        drawRoundRect(brush = brush, topLeft = topLeft, size = barSize, cornerRadius = CornerRadius(bar / 2f))
        drawRoundRect(
            color = Color.White, topLeft = topLeft, size = barSize,
            cornerRadius = CornerRadius(bar / 2f), style = Stroke(1.dp.toPx()),
        )
        if (hue >= 0f) {
            val r = 12.dp.toPx()
            val center = if (horizontal) {
                Offset(((hue / 360f) * size.width).coerceIn(r, size.width - r), size.height / 2f)
            } else {
                Offset(size.width / 2f, ((hue / 360f) * size.height).coerceIn(r, size.height - r))
            }
            drawCircle(Color(hueToColor(hue)), radius = r, center = center)
            drawCircle(Color.White, radius = r, center = center, style = Stroke(3.dp.toPx()))
        }
    }
}

private val HUE_STOPS: List<Color> = (0..6).map { Color(hueToColor(it * 60f)) }

/** Brush size slider with a live preview dot. */
@Composable
fun BrushSizeBar(
    sizeDp: Float,
    color: Int,
    onSizeChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Filled.LineWeight, contentDescription = "Espessura", tint = Color.White)
        Slider(
            value = sizeDp,
            onValueChange = onSizeChange,
            valueRange = MIN_BRUSH_DP..MAX_BRUSH_DP,
            modifier = Modifier.weight(1f).semantics { contentDescription = "Espessura do pincel" },
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.3f),
            ),
        )
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(sizeDp.coerceIn(MIN_BRUSH_DP, MAX_BRUSH_DP).dp)
                    .clip(CircleShape)
                    .background(Color(color))
                    .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape),
            )
        }
    }
}

const val MIN_BRUSH_DP = 2f
const val MAX_BRUSH_DP = 40f
