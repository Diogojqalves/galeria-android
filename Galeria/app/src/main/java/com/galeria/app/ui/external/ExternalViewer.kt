package com.galeria.app.ui.external

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.galeria.app.data.MediaType
import com.galeria.app.data.Photo
import com.galeria.app.data.toDayKey
import com.galeria.app.editor.PhotoEditorScreen
import com.galeria.app.ui.components.ConfirmDialog
import com.galeria.app.ui.share.ShareSheet
import com.galeria.app.ui.share.buildShareIntent
import com.galeria.app.ui.viewer.ImmersiveMode
import com.galeria.app.ui.viewer.ViewerAction
import com.galeria.app.ui.viewer.ZoomableImage
import com.galeria.app.ui.viewer.launchOpenWith
import com.galeria.app.ui.viewer.rememberSwipeDismissState
import com.galeria.app.ui.viewer.swipeToDismiss
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

/** What we know about a uri received from another app. */
private data class ExternalItem(
    val uri: Uri,
    val mime: String,
    val name: String,
    /** Set when the uri is a MediaStore row (enables Partilhar via our sheet and Eliminar). */
    val mediaStore: Photo?,
    /** Stand-in used for the zoomable image (size/key/name); its own uri is not used. */
    val display: Photo,
) {
    val isVideo: Boolean get() = mime.startsWith("video/")
}

/**
 * Single-item viewer for content/file uris from other apps. MediaStore items get Editar / Partilhar /
 * Eliminar; any other uri gets Editar (the editor saves a copy in Pictures/Galeria) and Partilhar.
 */
@Composable
fun ExternalViewer(uri: Uri, intentMime: String?, secure: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val item by produceState<ExternalItem?>(null, uri) { value = resolveExternal(context, uri, intentMime) }
    var editing by rememberSaveable { mutableStateOf(false) }
    // Each "Editar" gets a fresh editor ViewModel (see EditSession).
    var editSession by rememberSaveable { mutableIntStateOf(0) }
    val sessionStores = rememberEditSessionStores()
    var chrome by rememberSaveable { mutableStateOf(true) }
    var sharing by remember { mutableStateOf(false) }
    var confirmTrash by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val dismiss = rememberSwipeDismissState()
    var zoomed by remember { mutableStateOf(false) }

    val trashLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) onClose()
    }
    fun requestTrash(p: Photo) {
        try {
            val pi = MediaStore.createTrashRequest(context.contentResolver, listOf(p.uri), true)
            trashLauncher.launch(IntentSenderRequest.Builder(pi).build())
        } catch (e: Exception) {
            Log.w("ExternalViewer", "Trash request failed", e)
            scope.launch { snackbar.showSnackbar("Não foi possível eliminar") }
        }
    }

    val current = item
    if (editing && current != null) {
        val session = editSession
        EditSession(session, sessionStores) {
            PhotoEditorScreen(imageUri = current.uri) { saved ->
                if (!editing || session != editSession) return@PhotoEditorScreen
                editing = false
                sessionStores.end(session)
                editSession++
                if (saved != null) scope.launch { snackbar.showSnackbar("Cópia editada guardada na galeria") }
            }
        }
        return
    }

    ImmersiveMode(hidden = !chrome)
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - dismiss.fraction * 0.9f }.background(Color.Black))
        if (current != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .swipeToDismiss(dismiss, enabled = !zoomed && !current.isVideo, onDismiss = onClose)
                    .graphicsLayer {
                        translationY = dismiss.offsetY
                        val s = 1f - dismiss.fraction * 0.3f
                        scaleX = s
                        scaleY = s
                    },
            ) {
                if (current.isVideo) {
                    ExternalVideo(current.uri, onTap = { chrome = !chrome })
                } else {
                    ZoomableImage(
                        photo = current.display,
                        thumbnailPx = 256,
                        onTap = { chrome = !chrome },
                        onZoomChanged = { zoomed = it },
                        uri = current.uri,
                    )
                }
            }
        }
        AnimatedVisibility(visible = chrome && !dismiss.isDragging, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent)))
                        .statusBarsPadding().heightIn(min = 64.dp).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar", tint = Color.White)
                    }
                    Text(
                        current?.name.orEmpty(),
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(start = 4.dp),
                    )
                }
                if (current != null && !secure) {
                    Row(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
                            .navigationBarsPadding().heightIn(min = 72.dp).padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!current.isVideo) ViewerAction("Editar", Icons.Outlined.Edit) { editing = true }
                        ViewerAction("Partilhar", Icons.Outlined.Share) {
                            if (current.mediaStore != null) sharing = true
                            else {
                                val chooser = Intent.createChooser(buildShareIntent(listOf(current.uri), listOf(current.mime)), "Partilhar")
                                try { context.startActivity(chooser) } catch (_: ActivityNotFoundException) {
                                    scope.launch { snackbar.showSnackbar("Nenhuma app disponível para partilhar") }
                                }
                            }
                        }
                        if (current.isVideo) {
                            ViewerAction("Abrir com", Icons.AutoMirrored.Outlined.OpenInNew) {
                                if (!launchOpenWith(context, current.uri, current.mime)) {
                                    scope.launch { snackbar.showSnackbar("Nenhuma app disponível") }
                                }
                            }
                        }
                        current.mediaStore?.let { p ->
                            ViewerAction("Eliminar", Icons.Outlined.Delete) {
                                if (android.os.Build.VERSION.SDK_INT >= 31 && MediaStore.canManageMedia(context)) confirmTrash = true else requestTrash(p)
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 80.dp), contentAlignment = Alignment.BottomCenter) {
            SnackbarHost(snackbar)
        }
    }

    val p = current?.mediaStore
    if (sharing && p != null) {
        ShareSheet(items = listOf(p), onDismiss = { sharing = false }, onMessage = { scope.launch { snackbar.showSnackbar(it) } })
    }
    if (confirmTrash && p != null) {
        ConfirmDialog(
            title = "Mover para a Reciclagem?",
            message = "Pode restaurar o item durante 30 dias; depois é eliminado permanentemente.",
            confirmLabel = "Mover",
            onConfirm = { requestTrash(p) },
            onDismiss = { confirmTrash = false },
        )
    }
}

@Composable
private fun ExternalVideo(uri: Uri, onTap: () -> Unit) {
    val context = LocalContext.current
    val player = remember(uri) {
        ExoPlayer.Builder(context.applicationContext).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { player.pause() }
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                this.player = player
                useController = true
                setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { onTap() })
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
}

private suspend fun resolveExternal(context: Context, uri: Uri, intentMime: String?): ExternalItem = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val mime = (intentMime?.takeIf { it.contains('/') && !it.endsWith("/*") }
        ?: runCatching { resolver.getType(uri) }.getOrNull()
        ?: intentMime
        ?: guessMime(uri)).lowercase()
    val mediaStore = if (uri.authority == MediaStore.AUTHORITY) queryMediaStore(context, uri, mime) else null
    var name = mediaStore?.displayName
    var size = mediaStore?.size ?: 0L
    if (name == null) {
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0)
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        }
    }
    val finalName = name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Imagem"
    var w = mediaStore?.width ?: 0
    var h = mediaStore?.height ?: 0
    if ((w <= 0 || h <= 0) && !mime.startsWith("video/")) {
        // Bounds + EXIF rotation so the zoom limits match the displayed image.
        runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            w = opts.outWidth
            h = opts.outHeight
            val rotation = resolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
            if (rotation == 90 || rotation == 270) { val t = w; w = h; h = t }
        }
    }
    val display = mediaStore ?: Photo(
        id = uri.hashCode().toLong(), displayName = finalName, dateTaken = 0L, dateAdded = 0L, bucketId = 0L,
        bucketName = "", relativePath = "", volumeName = MediaStore.VOLUME_EXTERNAL_PRIMARY, size = size,
        width = w, height = h, mimeType = mime, dayKey = 0,
    )
    ExternalItem(uri, mime, finalName, mediaStore, display.copy(width = w, height = h))
}

private fun guessMime(uri: Uri): String {
    val ext = uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase().orEmpty()
    return android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "image/*"
}

/** Builds a [Photo] for a MediaStore uri (works with just the uri grant from the calling app). */
private fun queryMediaStore(context: Context, uri: Uri, mime: String): Photo? = try {
    val projection = arrayOf(
        MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATE_TAKEN,
        MediaStore.MediaColumns.DATE_ADDED, MediaStore.MediaColumns.BUCKET_ID, MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
        MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.VOLUME_NAME, MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.WIDTH, MediaStore.MediaColumns.HEIGHT, MediaStore.MediaColumns.MIME_TYPE,
        MediaStore.MediaColumns.ORIENTATION, MediaStore.MediaColumns.IS_FAVORITE,
    )
    context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
        if (!c.moveToFirst()) return@use null
        val type = c.getString(11) ?: mime
        val added = c.getLong(3) * 1000L
        val taken = if (c.isNull(2)) 0L else c.getLong(2)
        val date = if (taken > 0) taken else added
        var w = c.getInt(9)
        var h = c.getInt(10)
        val orientation = if (c.isNull(12)) 0 else c.getInt(12)
        if (orientation == 90 || orientation == 270) { val t = w; w = h; h = t }
        Photo(
            id = c.getLong(0),
            displayName = c.getString(1) ?: "",
            dateTaken = date,
            dateAdded = added,
            bucketId = c.getLong(4),
            bucketName = c.getString(5) ?: "",
            relativePath = c.getString(6) ?: "",
            volumeName = c.getString(7) ?: MediaStore.VOLUME_EXTERNAL_PRIMARY,
            size = c.getLong(8),
            width = w,
            height = h,
            mimeType = type,
            dayKey = Instant.ofEpochMilli(date).atZone(ZoneId.systemDefault()).toLocalDate().toDayKey(),
            mediaType = if (type.startsWith("video/")) MediaType.VIDEO else MediaType.IMAGE,
            isFavorite = c.getInt(13) == 1,
        )
    }
} catch (e: Exception) {
    Log.w("ExternalViewer", "Not a readable MediaStore item: $uri", e)
    null
}
