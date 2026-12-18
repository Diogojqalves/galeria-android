package com.galeria.app.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Bottom controls of the "Ajustar" tool (values −100..100, live preview via ColorMatrix). */
@Composable
fun AdjustControls(
    brightness: Float,
    contrast: Float,
    saturation: Float,
    warmth: Float,
    enabled: Boolean,
    onBrightness: (Float) -> Unit,
    onContrast: (Float) -> Unit,
    onSaturation: (Float) -> Unit,
    onWarmth: (Float) -> Unit,
    onReset: () -> Unit,
    onCancel: () -> Unit,
    onApply: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
            AdjustRow("Brilho", brightness, enabled, onBrightness)
            AdjustRow("Contraste", contrast, enabled, onContrast)
            AdjustRow("Saturação", saturation, enabled, onSaturation)
            AdjustRow("Calor", warmth, enabled, onWarmth)
        }
        val changed = brightness != 0f || contrast != 0f || saturation != 0f || warmth != 0f
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(onClick = onCancel, enabled = enabled) {
                Icon(Icons.Filled.Close, contentDescription = "Cancelar ajustes", tint = Color.White)
            }
            TextButton(onClick = onReset, enabled = enabled && changed) {
                val c = if (changed) Color.White else Color.White.copy(alpha = 0.38f)
                Icon(Icons.Filled.RestartAlt, contentDescription = null, tint = c)
                Text("Repor", color = c, modifier = Modifier.padding(start = 6.dp))
            }
            IconButton(onClick = onApply, enabled = enabled) {
                Icon(Icons.Filled.Check, contentDescription = "Aplicar ajustes", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun AdjustRow(label: String, value: Float, enabled: Boolean, onChange: (Float) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(84.dp))
        Slider(
            value = value,
            onValueChange = { onChange(it.roundToInt().toFloat()) },
            valueRange = -100f..100f,
            enabled = enabled,
            modifier = Modifier.weight(1f).semantics { contentDescription = label },
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.3f),
            ),
        )
        Text(
            value.roundToInt().toString(),
            color = Color.White,
            textAlign = TextAlign.End,
            modifier = Modifier.width(40.dp),
        )
    }
}
