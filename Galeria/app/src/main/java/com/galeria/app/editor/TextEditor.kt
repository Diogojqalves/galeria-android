package com.galeria.app.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * WhatsApp-like inline text editor shown over the dimmed photo. The live text is a Compose approximation;
 * once committed the item is rendered with StaticLayout (same code as the saved image).
 * [fontPxAtScale1] is the on-screen font size in px for scale 1.
 */
@Composable
fun TextEditOverlay(
    edit: TextEdit,
    fontPxAtScale1: Float,
    compactPalette: Boolean,
    onChange: (TextEdit) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    var value by remember { mutableStateOf(TextFieldValue(edit.text, TextRange(edit.text.length))) }
    var hue by remember { mutableFloatStateOf(-1f) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val textColor = if (edit.look == TextLook.BOX) Color(BitmapUtils.contrastColor(edit.color)) else Color(edit.color)
    val fontSize = with(density) { (fontPxAtScale1 * edit.scale).coerceIn(8f, 400f).toSp() }
    val shadow = when (edit.look) {
        TextLook.OUTLINE -> Shadow(Color(BitmapUtils.contrastColor(edit.color)), Offset.Zero, 6f)
        TextLook.PLAIN -> Shadow(Color.Black.copy(alpha = 0.4f), Offset(0f, 2f), 4f)
        TextLook.BOX -> null
    }

    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDone() },
    ) {
        Row(
            Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { onChange(edit.copy(look = edit.look.next())) }) {
                Text("Estilo: ${edit.look.label}", color = Color.White)
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onDone) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White)
                Text("Concluído", color = Color.White, modifier = Modifier.padding(start = 6.dp))
            }
        }

        BasicTextField(
            value = value,
            onValueChange = {
                value = it
                onChange(edit.copy(text = it.text))
            },
            textStyle = TextStyle(
                color = textColor,
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                shadow = shadow,
            ),
            cursorBrush = SolidColor(Color.White),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(start = 24.dp, end = if (compactPalette) 24.dp else 64.dp)
                .then(
                    if (edit.look == TextLook.BOX) {
                        Modifier.clip(RoundedCornerShape(8.dp)).background(Color(edit.color)).padding(8.dp)
                    } else {
                        Modifier
                    },
                )
                .focusRequester(focus)
                .semantics { contentDescription = "Texto" },
        )

        ColorPicker(
            selected = edit.color,
            hue = hue,
            eraser = false,
            showEraser = false,
            horizontal = compactPalette,
            onSelect = { c, h ->
                hue = h
                onChange(edit.copy(color = c))
            },
            onEraser = {},
            modifier = if (compactPalette) {
                Modifier.align(Alignment.BottomCenter).padding(bottom = 56.dp, start = 8.dp, end = 8.dp)
            } else {
                Modifier.align(Alignment.CenterEnd).padding(end = 4.dp)
            },
        )

        Row(
            Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.FormatSize, contentDescription = null, tint = Color.White)
            Slider(
                value = edit.scale,
                onValueChange = { onChange(edit.copy(scale = it)) },
                valueRange = 0.4f..4f,
                modifier = Modifier.weight(1f).padding(start = 8.dp).semantics { contentDescription = "Tamanho do texto" },
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                ),
            )
        }
    }
}
