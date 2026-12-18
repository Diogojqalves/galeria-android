package com.galeria.app.editor

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButtonColors
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel

private val COMPACT_PALETTE_HEIGHT = 520.dp
private const val TEXT_BASE_DP = 32f
private const val EMOJI_BASE_DP = 56f

/**
 * Photo editor (crop + draw, WhatsApp style). Calls [onClose] with the saved copy's Uri, or null if cancelled.
 */
@Composable
fun PhotoEditorScreen(imageUri: Uri, onClose: (savedUri: Uri?) -> Unit) {
    val vm: EditorViewModel = viewModel(key = "editor:$imageUri")
    val context = LocalContext.current
    val onCloseState by rememberUpdatedState(onClose)
    val snackbar = remember { SnackbarHostState() }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current

    LaunchedEffect(imageUri) { vm.load(imageUri) }
    DarkSystemBars()

    LaunchedEffect(vm.savedUri) {
        val uri = vm.savedUri ?: return@LaunchedEffect
        Toast.makeText(context, "Guardado", Toast.LENGTH_SHORT).show()
        onCloseState(uri)
    }
    LaunchedEffect(vm.message) {
        val msg = vm.message ?: return@LaunchedEffect
        vm.consumeMessage()
        snackbar.showSnackbar(msg)
    }

    val requestClose = {
        if (!vm.busy && !vm.saving) {
            if (vm.isDirty) confirmDiscard = true else onCloseState(null)
        }
    }

    // Always enabled so Back can never leave mid-render / mid-save; ignored while working.
    BackHandler(enabled = true) {
        when {
            vm.busy || vm.saving -> Unit
            confirmDiscard -> confirmDiscard = false
            vm.textEdit != null -> vm.cancelText()
            vm.tool == EditorTool.EMOJI -> vm.closeEmoji()
            vm.isPendingTool -> vm.cancelTransform()
            else -> requestClose()
        }
    }

    val base = vm.base
    val working = vm.busy || vm.saving

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            EditorTopBar(
                tool = vm.tool,
                canUndo = vm.canUndo && !vm.isPendingTool && vm.textEdit == null && !working,
                toolsEnabled = base != null && !working && vm.textEdit == null,
                drawColor = Color(vm.color),
                onClose = requestClose,
                onUndo = vm::undo,
                onTool = vm::selectTool,
            )

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
                    .onSizeChanged { viewSize = it },
            ) {
                when {
                    vm.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
                    base == null || vm.loadError != null -> LoadError(
                        message = vm.loadError ?: "Não foi possível abrir a imagem.",
                        onRetry = if (vm.loadErrorRetryable) ({ vm.retryLoad(imageUri) }) else null,
                        onClose = { onCloseState(null) },
                        modifier = Modifier.align(Alignment.Center),
                    )
                    viewSize == IntSize.Zero -> Unit
                    vm.tool == EditorTool.CROP -> CropOverlay(vm, base, viewSize)
                    vm.tool == EditorTool.ROTATE -> RotateOverlay(vm, base, viewSize)
                    else -> {
                        val bw = base.width.toFloat()
                        val bh = base.height.toFloat()
                        val fit = remember(base, viewSize) {
                            EditorGeometry.fitContain(bw, bh, viewSize.width.toFloat(), viewSize.height.toFloat())
                        }
                        val transformState = remember(base, viewSize) { mutableStateOf(fit) }
                        // Short view (landscape / split screen): horizontal palette along the bottom.
                        val compact = with(density) { viewSize.height.toDp() } < COMPACT_PALETTE_HEIGHT
                        fun visibleCenter(): Pt = transformState.value.toImage(viewSize.width / 2f, viewSize.height / 2f)
                            .let { Pt(it.x.coerceIn(0f, bw), it.y.coerceIn(0f, bh)) }
                        fun screenToBitmapPx(dp: Float) = dp * density.density / transformState.value.scale

                        DrawingCanvas(
                            vm = vm,
                            base = base,
                            viewSize = viewSize,
                            fit = fit,
                            transformState = transformState,
                            drawEnabled = vm.tool == EditorTool.DRAW && !working,
                            objectsEnabled = vm.tool == EditorTool.NONE && !working,
                            onTapItem = { if (!it.emoji) vm.editText(it.id) },
                            adjust = if (vm.tool == EditorTool.ADJUST) vm.adjustMatrix() else null,
                        )
                        if (vm.tool == EditorTool.DRAW) {
                            ColorPicker(
                                horizontal = compact,
                                selected = vm.color,
                                hue = vm.hue,
                                eraser = vm.eraser,
                                onSelect = { c, h -> vm.selectColor(c, h) },
                                onEraser = vm::selectEraser,
                                modifier = if (compact) {
                                    Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp, start = 8.dp, end = 8.dp)
                                } else {
                                    Modifier.align(Alignment.CenterEnd).padding(end = 4.dp)
                                },
                            )
                        }
                        val edit = vm.textEdit
                        if (edit != null) {
                            val newBase = screenToBitmapPx(TEXT_BASE_DP)
                            val basePx = if (edit.baseSize > 0f) edit.baseSize else newBase
                            TextEditOverlay(
                                edit = edit,
                                fontPxAtScale1 = basePx * transformState.value.scale,
                                compactPalette = compact,
                                onChange = vm::updateTextEdit,
                                onDone = { vm.commitText(visibleCenter(), newBase) },
                            )
                        }
                        if (vm.tool == EditorTool.EMOJI) {
                            EmojiPickerSheet(
                                onPick = { e -> vm.addEmoji(e, visibleCenter(), screenToBitmapPx(EMOJI_BASE_DP)) },
                                onDismiss = vm::closeEmoji,
                            )
                        }
                    }
                }
            }

            if (base != null) {
                if (vm.tool == EditorTool.CROP) {
                    CropControls(
                        aspect = vm.aspect,
                        enabled = !working,
                        onAspect = vm::setCropAspect,
                        onRotate = vm::rotateCcw,
                        onFlip = vm::flipHorizontal,
                        onReset = vm::resetCrop,
                        onCancel = vm::cancelTransform,
                        onApply = { vm.applyPending() },
                    )
                } else if (vm.tool == EditorTool.ADJUST) {
                    AdjustControls(
                        brightness = vm.adjBrightness,
                        contrast = vm.adjContrast,
                        saturation = vm.adjSaturation,
                        warmth = vm.adjWarmth,
                        enabled = !working,
                        onBrightness = { vm.setAdjust(brightness = it) },
                        onContrast = { vm.setAdjust(contrast = it) },
                        onSaturation = { vm.setAdjust(saturation = it) },
                        onWarmth = { vm.setAdjust(warmth = it) },
                        onReset = vm::resetAdjust,
                        onCancel = vm::cancelTransform,
                        onApply = { vm.applyPending() },
                    )
                } else if (vm.textEdit != null) {
                    Spacer(Modifier.height(8.dp))
                } else if (vm.tool == EditorTool.ROTATE) {
                    RotateControls(
                        straightenDeg = vm.straightenDeg,
                        rotationDeg = vm.rotationDeg,
                        mirrored = vm.orientation.flipped,
                        enabled = !working,
                        onReset = vm::resetCrop,
                        onStraighten = vm::setStraighten,
                        onRotateLeft = vm::rotateCcw,
                        onRotateRight = vm::rotateCw,
                        onFlip = vm::flipHorizontal,
                        onCancel = vm::cancelTransform,
                        onApply = { vm.applyPending() },
                    )
                } else {
                    EditorBottomBar(vm = vm, enabled = !working)
                }
            }
        }

        SnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(bottom = 88.dp),
        )

        if (working) BusyOverlay(if (vm.saving) "A guardar…" else "A processar…")
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Descartar alterações?") },
            text = { Text("As alterações que fez a esta foto serão perdidas.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    onCloseState(null)
                }) { Text("Descartar") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text("Continuar a editar") }
            },
        )
    }
}

private class ToolSpec(val tool: EditorTool, val label: String, val icon: ImageVector)

private val TOOLS = listOf(
    ToolSpec(EditorTool.CROP, "Recortar", Icons.Filled.Crop),
    ToolSpec(EditorTool.ROTATE, "Rodar", Icons.Filled.Rotate90DegreesCw),
    ToolSpec(EditorTool.ADJUST, "Ajustar", Icons.Filled.Tune),
    ToolSpec(EditorTool.DRAW, "Desenhar", Icons.Filled.Brush),
    ToolSpec(EditorTool.TEXT, "Texto", Icons.Filled.TextFields),
    ToolSpec(EditorTool.EMOJI, "Emoji", Icons.Filled.EmojiEmotions),
)

/** X and Desfazer on the left; the 6 tools in a horizontally scrollable row (48dp targets) on the right. */
@Composable
private fun EditorTopBar(
    tool: EditorTool,
    canUndo: Boolean,
    toolsEnabled: Boolean,
    drawColor: Color,
    onClose: () -> Unit,
    onUndo: () -> Unit,
    onTool: (EditorTool) -> Unit,
) {
    val toggleColors = IconButtonDefaults.iconToggleButtonColors(
        contentColor = Color.White,
        checkedContentColor = Color.Black,
        disabledContentColor = Color.White.copy(alpha = 0.38f),
    )
    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.Close, contentDescription = "Cancelar", tint = Color.White)
        }
        IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.size(48.dp)) {
            Icon(
                Icons.AutoMirrored.Filled.Undo,
                contentDescription = "Desfazer",
                tint = if (canUndo) Color.White else Color.White.copy(alpha = 0.38f),
            )
        }
        // All 6 tools share the rest of the bar evenly (≥48dp each, fits ~430dp portrait). Only on very narrow
        // windows does it fall back to scrolling, with a fade at the edge hinting at more tools.
        BoxWithConstraints(Modifier.weight(1f).padding(start = 4.dp)) {
            val fits = maxWidth >= TOOL_SIZE * TOOLS.size
            val scroll = rememberScrollState()
            Row(
                if (fits) Modifier.fillMaxWidth() else Modifier.horizontalScroll(scroll),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (fits) Arrangement.SpaceEvenly else Arrangement.Start,
            ) {
                TOOLS.forEach { spec ->
                    ToolButton(spec, tool, toolsEnabled, drawColor, toggleColors, onTool)
                }
            }
            if (!fits && scroll.canScrollForward) {
                Box(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .width(32.dp)
                        .height(48.dp)
                        .background(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black))),
                )
            }
        }
    }
}

private val TOOL_SIZE = 48.dp

@Composable
private fun ToolButton(
    spec: ToolSpec,
    tool: EditorTool,
    toolsEnabled: Boolean,
    drawColor: Color,
    toggleColors: IconToggleButtonColors,
    onTool: (EditorTool) -> Unit,
) {
    val selected = tool == spec.tool
    val bg = when {
        !selected -> Color.Transparent
        spec.tool == EditorTool.DRAW -> drawColor
        else -> Color.White
    }
    val tint = when {
        !selected -> Color.White
        spec.tool == EditorTool.DRAW && drawColor.luminance() <= 0.5f -> Color.White
        else -> Color.Black
    }
    IconToggleButton(
        checked = selected,
        onCheckedChange = { onTool(spec.tool) },
        enabled = toolsEnabled,
        colors = toggleColors,
        modifier = Modifier
            .size(TOOL_SIZE)
            .background(bg, CircleShape),
    ) {
        Icon(spec.icon, contentDescription = spec.label, tint = if (toolsEnabled) tint else tint.copy(alpha = 0.38f))
    }
}

private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

@Composable
private fun EditorBottomBar(vm: EditorViewModel, enabled: Boolean) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        if (vm.tool == EditorTool.DRAW) {
            BrushSizeBar(
                sizeDp = vm.brushDp,
                color = vm.color,
                onSizeChange = { vm.brushDp = it },
                modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
            )
            Spacer(Modifier.height(4.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            ExtendedFloatingActionButton(
                onClick = { if (enabled) vm.save() },
                icon = { Icon(Icons.Filled.Check, contentDescription = null) },
                text = { Text("Guardar", fontWeight = FontWeight.SemiBold) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "Guardar" },
            )
        }
    }
}

@Composable
private fun LoadError(message: String, onRetry: (() -> Unit)?, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(message, color = Color.White, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = onClose) { Text("Fechar", color = Color.White) }
            if (onRetry != null) Button(onClick = onRetry) { Text("Tentar novamente") }
        }
    }
}

@Composable
private fun BusyOverlay(label: String) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            // swallow touches while working
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = Color.White)
            Spacer(Modifier.height(12.dp))
            Text(label, color = Color.White)
        }
    }
}

/** Light (white) system bar icons over the black editor; restores the previous appearance on exit. */
@Composable
private fun DarkSystemBars() {
    val view = LocalView.current
    if (view.isInEditMode) return
    DisposableEffect(view) {
        val window = view.context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val prevStatus = controller?.isAppearanceLightStatusBars
        val prevNav = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            if (controller != null) {
                prevStatus?.let { controller.isAppearanceLightStatusBars = it }
                prevNav?.let { controller.isAppearanceLightNavigationBars = it }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
