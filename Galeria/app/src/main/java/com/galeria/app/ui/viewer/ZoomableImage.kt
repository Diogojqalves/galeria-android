package com.galeria.app.ui.viewer

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import com.galeria.app.data.MediaThumbnail
import com.galeria.app.data.Photo
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

private const val MAX_SCALE = 6f
private const val DOUBLE_TAP_SCALE = 2.5f

/**
 * Full-screen image with pinch zoom (around the fingers), pan, and double-tap zoom.
 * While not zoomed, single-finger drags are left unconsumed so the pager can swipe.
 */
@Composable
fun ZoomableImage(
    photo: Photo,
    thumbnailPx: Int,
    onTap: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** Image to show; defaults to the MediaStore item (the external viewer passes any content/file uri). */
    uri: android.net.Uri = photo.uri,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scale by remember(photo.id) { mutableFloatStateOf(1f) }
    var offset by remember(photo.id) { mutableStateOf(Offset.Zero) }
    var loaded by remember(photo.id) { mutableStateOf(false) }
    var failed by remember(photo.id) { mutableStateOf(false) }
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnZoom by rememberUpdatedState(onZoomChanged)

    BoxWithConstraints(modifier.fillMaxSize()) {
        val vw = constraints.maxWidth.toFloat()
        val vh = constraints.maxHeight.toFloat()
        // Size of the image when fitted (scale = 1).
        val aspect = if (photo.width > 0 && photo.height > 0) photo.width.toFloat() / photo.height else vw / vh
        val fitW = if (aspect > vw / vh) vw else vh * aspect
        val fitH = if (aspect > vw / vh) vw / aspect else vh

        fun clamp(o: Offset, s: Float): Offset {
            val maxX = max(0f, (fitW * s - vw) / 2f)
            val maxY = max(0f, (fitH * s - vh) / 2f)
            return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
        }

        val gestures = Modifier
            .pointerInput(photo.id) {
                detectTapGestures(
                    onTap = { currentOnTap() },
                    onDoubleTap = { tap ->
                        val center = Offset(vw / 2f, vh / 2f)
                        val fromScale = scale
                        val toScale = if (scale > 1.05f) 1f else DOUBLE_TAP_SCALE
                        val fromOffset = offset
                        val toOffset = if (toScale == 1f) Offset.Zero
                        else clamp((center - tap) * (toScale - 1f), toScale)
                        scope.launch {
                            val anim = Animatable(0f)
                            anim.animateTo(1f) {
                                scale = fromScale + (toScale - fromScale) * value
                                offset = fromOffset + (toOffset - fromOffset) * value
                            }
                            currentOnZoom(toScale > 1f)
                        }
                    },
                )
            }
            .pointerInput(photo.id) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed >= 2 || scale > 1f) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = true)
                            val newScale = (scale * zoom).coerceIn(1f, MAX_SCALE)
                            val c = if (centroid == Offset.Unspecified) Offset.Zero
                            else centroid - Offset(vw / 2f, vh / 2f)
                            // Keep the content point under the fingers fixed while zooming.
                            val newOffset = c - (c - offset) * (newScale / scale) + pan
                            scale = newScale
                            offset = clamp(newOffset, newScale)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    if (scale < 1.02f) {
                        scale = 1f
                        offset = Offset.Zero
                    }
                    currentOnZoom(scale > 1f)
                }
            }

        val transform = Modifier.fillMaxSize().graphicsLayer {
            scaleX = scale
            scaleY = scale
            translationX = offset.x
            translationY = offset.y
        }
        Box(Modifier.fillMaxSize().then(gestures)) {
        if (!loaded) {
            // Grid thumbnail from the memory cache, shown instantly while the large image decodes.
            AsyncImage(
                model = remember(photo.id, photo.dateModified, thumbnailPx) {
                    ImageRequest.Builder(context).data(MediaThumbnail(uri, photo.dateModified * 31 + photo.size)).size(thumbnailPx).build()
                },
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = transform,
            )
        }
        val request = remember(photo.id, photo.dateModified, vw, vh) {
            // Twice the screen size allows sharp zoom without decoding 100 MP originals at full size.
            val w = min(4096, (vw * 2).toInt().coerceAtLeast(1))
            val h = min(4096, (vh * 2).toInt().coerceAtLeast(1))
            ImageRequest.Builder(context).data(uri).size(w, h)
                // Versioned key: a file edited/replaced in place must not come back from the memory cache.
                .memoryCacheKey("full:$uri:${photo.dateModified}:${photo.size}:${w}x$h")
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = photo.displayName,
            contentScale = ContentScale.Fit,
            onState = {
                if (it is AsyncImagePainter.State.Success) loaded = true
                failed = it is AsyncImagePainter.State.Error
            },
            modifier = transform,
        )
        if (failed) {
            // E.g. the file was deleted by another app while the viewer was open.
            Text(
                "Não foi possível abrir este ficheiro. Pode ter sido eliminado ou movido.",
                color = androidx.compose.ui.graphics.Color.White,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.align(androidx.compose.ui.Alignment.Center).padding(32.dp),
            )
        }
        }
    }
}
