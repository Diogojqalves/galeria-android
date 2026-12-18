package com.galeria.app.editor

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class EditorTool { NONE, CROP, ROTATE, ADJUST, DRAW, TEXT, EMOJI }

/** State of the inline text editor ([itemId] null = new text). */
data class TextEdit(
    val itemId: Long?,
    val text: String,
    val color: Int,
    val look: TextLook,
    val scale: Float,
    val baseSize: Float,
    val rotation: Float,
)

/**
 * Editor state. Layers, bottom to top: [base] photo → [strokes] → [items] (text / emoji).
 *
 * Undo is a linear stack of [Step]s, each holding the state *before* a change. Layer-only steps (stroke,
 * text, emoji, move…) are cheap because the lists are immutable; bitmap steps (crop, rotate, adjust) also keep
 * the previous base and are capped by total bitmap memory.
 */
class EditorViewModel(app: Application) : AndroidViewModel(app) {

    private class Step(val base: Bitmap?, val strokes: List<DrawStroke>, val items: List<OverlayItem>)

    private var sourceUri: Uri? = null
    private var loadingUri: Uri? = null
    private var mimeType: String? = null

    var loading by mutableStateOf(true); private set
    var loadError by mutableStateOf<String?>(null); private set
    /** False when the file is gone / not accessible (retrying is pointless). */
    var loadErrorRetryable by mutableStateOf(true); private set
    var base by mutableStateOf<Bitmap?>(null); private set
    var strokes by mutableStateOf<List<DrawStroke>>(emptyList()); private set
    var items by mutableStateOf<List<OverlayItem>>(emptyList()); private set

    /** Stroke being drawn (bitmap coordinates). */
    val currentPoints = mutableStateListOf<Pt>()
    var currentWidth by mutableFloatStateOf(10f); private set
    var currentErase by mutableStateOf(false); private set

    private val history = ArrayDeque<Step>()
    private var historySize by mutableIntStateOf(0)
    private var historyTruncated by mutableStateOf(false)

    val canUndo: Boolean get() = historySize > 0
    val isDirty: Boolean get() = canUndo || historyTruncated

    var tool by mutableStateOf(EditorTool.NONE); private set

    // Draw settings
    var color by mutableIntStateOf(PALETTE.first()); private set
    var hue by mutableFloatStateOf(-1f); private set
    var brushDp by mutableFloatStateOf(8f)
    var eraser by mutableStateOf(false); private set

    // Crop / rotate state (oriented space of the current base)
    var orientation by mutableStateOf(Orientation()); private set
    var straightenDeg by mutableFloatStateOf(0f); private set
    /** Total of the user's 90° turns (clockwise, 0..270) for the label; the maths uses [orientation]. */
    var rotationDeg by mutableIntStateOf(0); private set
    var cropRect by mutableStateOf(RectF2(0f, 0f, 1f, 1f)); private set
    var aspect by mutableStateOf(CropAspect.FREE); private set

    // Adjust (−100..100)
    var adjBrightness by mutableFloatStateOf(0f); private set
    var adjContrast by mutableFloatStateOf(0f); private set
    var adjSaturation by mutableFloatStateOf(0f); private set
    var adjWarmth by mutableFloatStateOf(0f); private set

    // Text / emoji
    var textEdit by mutableStateOf<TextEdit?>(null); private set
    var draggingItemId by mutableStateOf<Long?>(null); private set
    var overTrash by mutableStateOf(false); private set
    private var itemsBeforeGesture: List<OverlayItem>? = null
    private var nextItemId = 1L

    var busy by mutableStateOf(false); private set
    var saving by mutableStateOf(false); private set
    var savedUri by mutableStateOf<Uri?>(null); private set
    var message by mutableStateOf<String?>(null); private set

    private val locked: Boolean get() = busy || saving || savedUri != null

    fun load(uri: Uri) {
        if (sourceUri == uri || loadingUri == uri) return
        loadingUri = uri
        loading = true
        loadError = null
        loadErrorRetryable = true
        viewModelScope.launch {
            try {
                val decoded = withContext(Dispatchers.IO) {
                    BitmapUtils.decodeForEditing(getApplication(), uri)
                }
                mimeType = decoded.mimeType
                    ?: if (uri.lastPathSegment?.endsWith(".png", ignoreCase = true) == true) "image/png" else null
                base = decoded.bitmap
                sourceUri = uri // only on success, so a failed load can be retried
            } catch (oom: OutOfMemoryError) {
                loadError = "Imagem demasiado grande para editar."
            } catch (e: java.io.FileNotFoundException) {
                loadError = "O ficheiro já não existe."
                loadErrorRetryable = false
            } catch (e: SecurityException) {
                loadError = "O ficheiro já não existe."
                loadErrorRetryable = false
            } catch (e: Exception) {
                loadError = "Não foi possível abrir a imagem."
            } finally {
                loadingUri = null
                loading = false
            }
        }
    }

    fun retryLoad(uri: Uri) {
        if (base == null) load(uri)
    }

    fun consumeMessage() { message = null }

    // ---------------------------------------------------------------- tools

    /** Tools with pending state that must be applied (baked) or cancelled. */
    val isPendingTool: Boolean
        get() = tool == EditorTool.CROP || tool == EditorTool.ROTATE || tool == EditorTool.ADJUST

    fun selectTool(t: EditorTool) {
        if (locked || base == null || textEdit != null) return
        when {
            tool == t && t == EditorTool.DRAW -> tool = EditorTool.NONE
            tool == t && isPendingTool -> applyPending(next = EditorTool.NONE) // tapping the tool again applies
            tool == t -> Unit
            isPendingTool -> applyPending(next = t)
            else -> enterTool(t)
        }
    }

    private fun enterTool(t: EditorTool) {
        val b = base ?: return
        cancelStroke()
        when (t) {
            EditorTool.CROP, EditorTool.ROTATE -> resetTransformState(b)
            EditorTool.ADJUST -> resetAdjust()
            EditorTool.TEXT -> textEdit = TextEdit(null, "", color, TextLook.PLAIN, 1f, 0f, 0f)
            else -> Unit
        }
        tool = t
    }

    private fun resetTransformState(b: Bitmap) {
        orientation = Orientation()
        straightenDeg = 0f
        rotationDeg = 0
        aspect = CropAspect.FREE
        cropRect = RectF2.ofSize(b.width.toFloat(), b.height.toFloat())
    }

    /** Leaves crop / rotate / adjust discarding pending changes. */
    fun cancelTransform() {
        if (busy || !isPendingTool) return
        base?.let { resetTransformState(it) }
        resetAdjust()
        tool = EditorTool.NONE
    }

    /** Applies (bakes) the pending crop / rotation / adjustment, then switches to [next]. */
    fun applyPending(next: EditorTool = EditorTool.NONE) {
        when (tool) {
            EditorTool.CROP, EditorTool.ROTATE -> applyTransform(next)
            EditorTool.ADJUST -> applyAdjust(next)
            else -> enterTool(next)
        }
    }

    // ---------------------------------------------------------------- history

    private fun pushStep(s: Step) {
        history.addLast(s)
        var total = history.sumOf { it.base?.allocationByteCount?.toLong() ?: 0L }
        var bitmapSteps = history.count { it.base != null }
        while (history.isNotEmpty() &&
            (history.size > MAX_STEPS || (bitmapSteps > 1 && total > MAX_HISTORY_BYTES))
        ) {
            // The oldest step is never on screen, so its bitmap can be recycled safely.
            val dropped = history.removeFirst()
            dropped.base?.let {
                total -= it.allocationByteCount
                bitmapSteps--
                it.recycle()
            }
            historyTruncated = true
        }
        historySize = history.size
    }

    private fun pushLayerStep(prevStrokes: List<DrawStroke> = strokes, prevItems: List<OverlayItem> = items) =
        pushStep(Step(null, prevStrokes, prevItems))

    fun undo() {
        if (locked || isPendingTool || textEdit != null) return
        val step = history.removeLastOrNull() ?: return
        historySize = history.size
        // A discarded bitmap may still be referenced by the frame being drawn; let the GC free it.
        step.base?.let { base = it }
        strokes = step.strokes
        items = step.items
    }

    // ---------------------------------------------------------------- drawing

    fun selectColor(c: Int, fromHue: Float = -1f) {
        color = c
        hue = fromHue
        eraser = false
    }

    fun selectEraser(on: Boolean) { eraser = on }

    fun startStroke(p: Pt, widthPx: Float) {
        currentPoints.clear()
        currentWidth = widthPx
        currentErase = eraser
        currentPoints.add(p)
    }

    fun addPoint(p: Pt, minDistance: Float) {
        if (currentPoints.isEmpty()) return
        if (EditorGeometry.farEnough(currentPoints.last(), p, minDistance)) currentPoints.add(p)
    }

    fun endStroke() {
        if (currentPoints.isEmpty()) return
        val pts = currentPoints.toList()
        currentPoints.clear()
        // An eraser stroke with nothing to erase would only add a no-op undo step.
        if (currentErase && strokes.none { !it.erase }) return
        pushLayerStep()
        strokes = strokes + DrawStroke(pts, color, currentWidth, currentErase)
    }

    fun cancelStroke() { currentPoints.clear() }

    // ---------------------------------------------------------------- text / emoji

    fun editText(id: Long) {
        if (locked) return
        val it = items.firstOrNull { i -> i.id == id && !i.emoji } ?: return
        textEdit = TextEdit(it.id, it.text, it.color, it.look, it.scale, it.baseSize, it.rotation)
        tool = EditorTool.TEXT
    }

    fun updateTextEdit(e: TextEdit) { if (textEdit != null) textEdit = e }

    /**
     * Commits the text editor. New text goes to [center] (bitmap px) with font size [newBaseSize] (bitmap px).
     * Blank text deletes an existing item.
     */
    fun commitText(center: Pt, newBaseSize: Float) {
        val e = textEdit ?: return
        textEdit = null
        tool = EditorTool.NONE
        val text = e.text.trimEnd()
        val existing = e.itemId?.let { id -> items.firstOrNull { it.id == id } }
        if (text.isBlank()) {
            if (existing != null) {
                pushLayerStep()
                items = items.filterNot { it.id == existing.id }
            }
            return
        }
        val size = if (existing != null) existing.baseSize else newBaseSize
        val (w, h) = BitmapUtils.measureOverlay(text, false, size)
        if (existing != null) {
            val updated = existing.copy(text = text, color = e.color, look = e.look, scale = e.scale, w = w, h = h)
            if (updated == existing) return
            pushLayerStep()
            items = items.map { if (it.id == existing.id) updated else it }
        } else {
            pushLayerStep()
            items = items + OverlayItem(
                nextItemId++, text, false, e.color, e.look, center.x, center.y, e.scale, 0f, size, w, h,
            )
        }
    }

    fun cancelText() {
        textEdit = null
        tool = EditorTool.NONE
    }

    fun addEmoji(emoji: String, center: Pt, baseSize: Float) {
        tool = EditorTool.NONE
        if (locked) return
        val (w, h) = BitmapUtils.measureOverlay(emoji, true, baseSize)
        pushLayerStep()
        items = items + OverlayMath.newEmoji(nextItemId++, emoji, center, baseSize, w, h)
    }

    fun closeEmoji() { if (tool == EditorTool.EMOJI) tool = EditorTool.NONE }

    fun beginItemGesture(id: Long) {
        if (locked) return
        itemsBeforeGesture = items
        draggingItemId = id
        // bring to front
        items.firstOrNull { it.id == id }?.let { item -> items = items.filterNot { it.id == id } + item }
    }

    fun transformItem(id: Long, dx: Float, dy: Float, zoom: Float, rotation: Float) {
        if (draggingItemId != id) return
        items = items.map { if (it.id == id) OverlayMath.transform(it, dx, dy, zoom, rotation) else it }
    }

    fun markOverTrash(v: Boolean) { overTrash = v }

    fun endItemGesture(delete: Boolean) {
        val before = itemsBeforeGesture ?: return
        val id = draggingItemId
        itemsBeforeGesture = null
        draggingItemId = null
        overTrash = false
        if (delete && id != null) items = items.filterNot { it.id == id }
        val moved = id != null && before.firstOrNull { it.id == id } != items.firstOrNull { it.id == id }
        // A plain tap (no move) restores the previous order, so it adds no undo step.
        if (delete || moved) pushLayerStep(prevItems = before) else items = before
    }

    // ---------------------------------------------------------------- crop / rotate

    private fun orientedSize(): Pair<Float, Float> {
        val b = base ?: return 1f to 1f
        return orientation.orientedSize(b.width.toFloat(), b.height.toFloat())
    }

    fun aspectRatio(): Float? {
        val (w, h) = orientedSize()
        return aspect.resolve(w, h)
    }

    fun updateCropRect(r: RectF2) {
        if (busy) return
        cropRect = r
    }

    fun setCropAspect(a: CropAspect) {
        if (busy) return
        aspect = a
        val (w, h) = orientedSize()
        val ratio = a.resolve(w, h)
        cropRect = if (ratio == null) RectF2.ofSize(w, h) else EditorGeometry.centeredAspectRect(w, h, ratio)
    }

    private fun refitAspectAfterRotation(rotated: RectF2) {
        val (nw, nh) = orientedSize()
        val ratio = aspect.resolve(nw, nh)
        cropRect = if (ratio == null) rotated else EditorGeometry.centeredAspectRect(nw, nh, ratio)
    }

    fun rotateCcw() {
        if (busy) return
        val (w, _) = orientedSize()
        val rotated = EditorGeometry.rotateRectCcw(cropRect, w)
        orientation = orientation.rotateCcw()
        rotationDeg = (rotationDeg + 270) % 360
        refitAspectAfterRotation(rotated)
    }

    fun rotateCw() {
        if (busy) return
        val (_, h) = orientedSize()
        val rotated = EditorGeometry.rotateRectCw(cropRect, h)
        orientation = orientation.rotateCw()
        rotationDeg = (rotationDeg + 90) % 360
        refitAspectAfterRotation(rotated)
    }

    fun flipHorizontal() {
        if (busy) return
        val (w, _) = orientedSize()
        cropRect = EditorGeometry.flipRectHorizontal(cropRect, w)
        orientation = orientation.flipHorizontal()
    }

    fun setStraighten(deg: Float) {
        if (busy) return
        straightenDeg = EditorGeometry.snapStraighten(deg)
    }

    fun resetCrop() {
        if (busy) return
        base?.let { resetTransformState(it) }
    }

    private fun applyTransform(next: EditorTool) {
        val b = base ?: return
        if (locked) return
        val (w, h) = orientedSize()
        val full = IntRect2(0, 0, w.toInt(), h.toInt())
        val px = if (tool == EditorTool.CROP) EditorGeometry.toPixelRect(cropRect, w.toInt(), h.toInt()) else full
        val deg = if (tool == EditorTool.ROTATE) straightenDeg else 0f
        if (orientation.isIdentity && deg == 0f && px == full) {
            tool = EditorTool.NONE
            enterTool(next)
            return
        }
        val o = orientation
        val currentStrokes = strokes
        val currentItems = items
        runBitmapOp(next) {
            // Strokes and text/emoji are baked first so they follow the crop / rotation.
            BitmapUtils.renderTransformed(b, currentStrokes, currentItems, o, deg, px) to true
        }
    }

    // ---------------------------------------------------------------- adjust

    fun adjustMatrix(): FloatArray? = AdjustMath.matrix(adjBrightness, adjContrast, adjSaturation, adjWarmth)

    fun setAdjust(brightness: Float = adjBrightness, contrast: Float = adjContrast,
                  saturation: Float = adjSaturation, warmth: Float = adjWarmth) {
        if (busy) return
        adjBrightness = brightness.coerceIn(-100f, 100f)
        adjContrast = contrast.coerceIn(-100f, 100f)
        adjSaturation = saturation.coerceIn(-100f, 100f)
        adjWarmth = warmth.coerceIn(-100f, 100f)
    }

    fun resetAdjust() {
        if (busy) return
        adjBrightness = 0f; adjContrast = 0f; adjSaturation = 0f; adjWarmth = 0f
    }

    private fun applyAdjust(next: EditorTool) {
        val b = base ?: return
        if (locked) return
        val m = adjustMatrix()
        if (m == null) {
            tool = EditorTool.NONE
            enterTool(next)
            return
        }
        // Adjustments affect the photo only: strokes and text stay as separate layers on top.
        runBitmapOp(next) { BitmapUtils.renderAdjusted(b, m) to false }
    }

    /** Runs a bitmap-producing op off the main thread; second = whether layers were baked into the result. */
    private fun runBitmapOp(next: EditorTool, op: () -> Pair<Bitmap, Boolean>) {
        val b = base ?: return
        val prevStrokes = strokes
        val prevItems = items
        busy = true
        viewModelScope.launch {
            try {
                val (out, bakedLayers) = withContext(Dispatchers.Default) { op() }
                pushStep(Step(b, prevStrokes, prevItems))
                base = out
                if (bakedLayers) {
                    strokes = emptyList()
                    items = emptyList()
                }
                resetTransformState(out)
                adjBrightness = 0f; adjContrast = 0f; adjSaturation = 0f; adjWarmth = 0f
                tool = EditorTool.NONE
                busy = false
                enterTool(next)
            } catch (oom: OutOfMemoryError) {
                message = "Memória insuficiente para aplicar a alteração."
            } catch (e: Exception) {
                message = "Não foi possível aplicar a alteração."
            } finally {
                busy = false
            }
        }
    }

    // ---------------------------------------------------------------- save

    fun save() {
        val b = base ?: return
        val uri = sourceUri ?: return
        if (locked || textEdit != null) return
        endStroke()
        val currentStrokes = strokes
        val currentItems = items
        val png = mimeType.equals("image/png", ignoreCase = true)
        saving = true
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val needsRender = currentStrokes.isNotEmpty() || currentItems.isNotEmpty() || (!png && b.hasAlpha())
                    val out = if (needsRender) {
                        BitmapUtils.renderFlattened(b, currentStrokes, currentItems, opaque = !png)
                    } else {
                        b
                    }
                    try {
                        BitmapUtils.saveCopy(getApplication(), uri, out, png)
                    } finally {
                        if (out !== b) out.recycle()
                    }
                }
                savedUri = result // also locks the editor against a second save during the exit animation
            } catch (oom: OutOfMemoryError) {
                message = "Memória insuficiente para guardar."
            } catch (e: Exception) {
                message = "Não foi possível guardar a imagem."
            } finally {
                saving = false
            }
        }
    }

    override fun onCleared() {
        history.forEach { it.base?.recycle() }
        history.clear()
        super.onCleared()
    }

    companion object {
        const val MAX_STEPS = 200
        const val MAX_HISTORY_BYTES = 150L * 1024 * 1024
        val PALETTE: List<Int> = listOf(
            0xFFFFFFFF.toInt(), // branco
            0xFF000000.toInt(), // preto
            0xFFF44336.toInt(), // vermelho
            0xFFFFEB3B.toInt(), // amarelo
            0xFF4CAF50.toInt(), // verde
            0xFF2196F3.toInt(), // azul
            0xFF9C27B0.toInt(), // roxo
        )
    }
}
