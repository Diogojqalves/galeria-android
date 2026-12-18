package com.galeria.app.ui.viewer

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import com.galeria.app.data.thumbnail
import com.galeria.app.data.Photo
import com.galeria.app.ui.AppNavigator
import com.galeria.app.ui.GalleryViewModel
import com.galeria.app.ui.PhotoSource
import kotlinx.coroutines.delay
import kotlin.math.min

private const val SLIDE_MS = 3_000L

/**
 * "Apresentação": full-screen, immersive, screen kept on; advances every 3 s with a crossfade and loops.
 * Videos are skipped (if the list only has videos, their posters are shown). Tap or back to stop.
 */
@Composable
fun SlideshowScreen(vm: GalleryViewModel, navigator: AppNavigator, source: PhotoSource, startPhotoId: Long) {
    val all by remember(source) { vm.photosFor(source) }.collectAsStateWithLifecycle(null)
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    ImmersiveMode(hidden = true)
    // Photo on screen, handed back to the viewer so it doesn't jump to where the slideshow started.
    var shownId by remember { mutableStateOf<Long?>(null) }
    BackHandler { navigator.slideshowDone(shownId) }

    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { navigator.slideshowDone(shownId) } }) {
        val source0 = all ?: return@Box
        val slides = remember(source0) { source0.filterNot { it.isVideo }.ifEmpty { source0 } }
        if (slides.isEmpty()) {
            LaunchedEffect(Unit) { navigator.back() }
            return@Box
        }
        var index by rememberSaveable { mutableIntStateOf(-1) }
        if (index < 0) {
            // Start at the item that was open (or the next photo after it, when it was a video).
            val start = source0.indexOfFirst { it.id == startPhotoId }.coerceAtLeast(0)
            index = source0.drop(start).firstNotNullOfOrNull { p -> slides.indexOf(p).takeIf { it >= 0 } } ?: 0
        }
        val i = index.coerceIn(0, slides.lastIndex)
        SideEffect { shownId = slides[i].id }
        val context = LocalContext.current
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val w = min(2048, constraints.maxWidth.coerceAtLeast(1))
            val h = min(2048, constraints.maxHeight.coerceAtLeast(1))
            fun request(p: Photo) = ImageRequest.Builder(context)
                .data(if (p.isVideo) p.thumbnail() else p.uri)
                .size(w, h)
                .apply { if (!p.isVideo) memoryCacheKey("slide:${p.uri}:${p.dateModified}:${p.size}:${w}x$h") }
                .build()
            LaunchedEffect(i, slides) {
                // Preload the next slide so the crossfade never shows a blank frame.
                context.imageLoader.enqueue(request(slides[(i + 1) % slides.size]))
                delay(SLIDE_MS)
                index = (i + 1) % slides.size
            }
            Crossfade(targetState = slides[i], animationSpec = tween(700), label = "slideshow") { p ->
                AsyncImage(
                    model = remember(p.id, p.dateModified, p.size, w, h) { request(p) },
                    contentDescription = p.displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
