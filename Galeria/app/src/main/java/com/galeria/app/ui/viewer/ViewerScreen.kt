package com.galeria.app.ui.viewer

import android.app.Activity
import android.content.ContentUris
import android.net.Uri
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galeria.app.data.ExifDetails
import com.galeria.app.data.PT_LOCALE
import com.galeria.app.data.formatFileSize
import com.galeria.app.data.readExifDetails
import androidx.compose.runtime.produceState
import androidx.compose.material.icons.outlined.Place
import com.galeria.app.data.Photo
import com.galeria.app.data.cleanTrashedName
import com.galeria.app.data.daysRemainingLabel
import com.galeria.app.ui.AppNavigator
import com.galeria.app.ui.setFavorite
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.outlined.MoreVert
import com.galeria.app.ui.GalleryViewModel
import com.galeria.app.ui.LocalMediaActions
import com.galeria.app.ui.LocalSnackbar
import com.galeria.app.ui.PhotoSource
import com.galeria.app.ui.components.ConfirmDialog
import com.galeria.app.ui.components.thumbnailRequestPx
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val titleDate = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", PT_LOCALE)
private val titleTime = DateTimeFormatter.ofPattern("HH:mm", PT_LOCALE)

@Composable
fun ViewerScreen(
    vm: GalleryViewModel,
    navigator: AppNavigator,
    source: PhotoSource,
    initialPhotoId: Long,
    editedUri: StateFlow<String?>,
    onEditedUriConsumed: () -> Unit,
    /** Id of the photo that was showing when a slideshow started here was stopped. */
    slideshowResult: StateFlow<Long?>? = null,
    onSlideshowResultConsumed: () -> Unit = {},
) {
    val photos by remember(source) { vm.photosFor(source) }.collectAsStateWithLifecycle(null)
    // Once the pager is shown it draws its own (fading) black background for swipe-to-close.
    Box(Modifier.fillMaxSize().background(if (photos.isNullOrEmpty()) Color.Black else Color.Transparent)) {
        val list = photos
        when {
            list == null -> Unit
            list.isEmpty() -> LaunchedEffect(Unit) { navigator.back() }
            else -> {
                ViewerPager(vm, navigator, source, list, initialPhotoId, editedUri, onEditedUriConsumed, slideshowResult, onSlideshowResultConsumed)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ViewerPager(
    vm: GalleryViewModel,
    navigator: AppNavigator,
    source: PhotoSource,
    photos: List<Photo>,
    initialPhotoId: Long,
    editedUri: StateFlow<String?>,
    onEditedUriConsumed: () -> Unit,
    slideshowResult: StateFlow<Long?>?,
    onSlideshowResultConsumed: () -> Unit,
) {
    val actions = LocalMediaActions.current
    val snackbar = LocalSnackbar.current
    val isTrash = source == PhotoSource.Trash
    val initialIndex = remember { photos.indexOfFirst { it.id == initialPhotoId }.coerceAtLeast(0) }
    val pagerState = rememberPagerState(initialPage = initialIndex) { photos.size }
    var chrome by rememberSaveable { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var showInfo by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf<String?>(null) }
    // The item a dialog was opened for (the pager may move or the list change while it is open).
    var confirmId by rememberSaveable { mutableStateOf<Long?>(null) }
    fun ask(kind: String, id: Long) { confirmId = id; confirm = kind }
    val confirmItem = confirmId?.let { id -> photos.firstOrNull { it.id == id } }
    if (confirm != null && confirmItem == null) LaunchedEffect(confirm) { confirm = null }
    var menuOpen by remember { mutableStateOf(false) }
    val current = photos.getOrNull(pagerState.currentPage.coerceIn(0, photos.lastIndex))
    val context = LocalContext.current
    val dismiss = rememberSwipeDismissState()
    val columns by vm.gridColumns.collectAsStateWithLifecycle()
    val canManage by vm.canManageMedia.collectAsStateWithLifecycle()
    val density = LocalDensity.current
    val screenWidthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() }
    val thumbPx = thumbnailRequestPx(screenWidthPx / columns.coerceAtLeast(1))

    ImmersiveMode(hidden = !chrome)

    // One shared player; stop it whenever the current page isn't a video.
    val player = rememberViewerPlayer()
    LaunchedEffect(current?.id) { if (current?.isVideo != true) player.stop() }

    // After the editor saved a copy, jump to it once MediaStore reports it.
    val edited by editedUri.collectAsStateWithLifecycle()
    val latestPhotos by androidx.compose.runtime.rememberUpdatedState(photos)
    // Back from "Apresentação": show the photo that was on screen when it stopped.
    val slideshowDone by (slideshowResult ?: remember { kotlinx.coroutines.flow.MutableStateFlow<Long?>(null) }).collectAsStateWithLifecycle()
    LaunchedEffect(slideshowDone) {
        val id = slideshowDone ?: return@LaunchedEffect
        val index = latestPhotos.indexOfFirst { it.id == id }
        if (index >= 0) pagerState.scrollToPage(index)
        onSlideshowResultConsumed()
    }
    LaunchedEffect(edited) {
        val uriString = edited ?: return@LaunchedEffect
        val id = runCatching { ContentUris.parseId(Uri.parse(uriString)) }.getOrDefault(-1L)
        val found = withTimeoutOrNull(5_000) {
            snapshotFlow { latestPhotos.indexOfFirst { it.id == id } }.filter { it >= 0 }.first()
        }
        if (found != null) pagerState.scrollToPage(found)
        else snackbar.showSnackbar("Cópia editada guardada na galeria")
        onEditedUriConsumed()
    }

    Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - dismiss.fraction * 0.9f }.background(Color.Black))
    HorizontalPager(
        state = pagerState,
        key = { photos[it].id },
        beyondViewportPageCount = 1,
        userScrollEnabled = !zoomed && !dismiss.isDragging,
        modifier = Modifier
            .fillMaxSize()
            .swipeToDismiss(dismiss, enabled = !zoomed, onDismiss = navigator::back, onSwipeUp = { showInfo = true })
            .graphicsLayer {
                translationY = dismiss.offsetY
                val s = 1f - dismiss.fraction * 0.3f
                scaleX = s
                scaleY = s
            },
    ) { page ->
        val item = photos[page]
        if (item.isVideo) {
            VideoPage(
                video = item,
                player = player,
                isCurrent = page == pagerState.currentPage,
                chromeVisible = chrome,
                thumbnailPx = thumbPx,
                onTap = { chrome = !chrome },
            )
        } else {
            ZoomableImage(
                photo = item,
                thumbnailPx = thumbPx,
                onTap = { chrome = !chrome },
                onZoomChanged = { if (page == pagerState.currentPage) zoomed = it },
            )
        }
    }
    LaunchedEffect(pagerState.currentPage) { zoomed = false }

    AnimatedVisibility(visible = chrome && !dismiss.isDragging, enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize()) {
            // Top bar
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent)))
                    .statusBarsPadding()
                    .heightIn(min = 64.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = navigator::back) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar", tint = Color.White)
                }
                if (current != null) {
                    val dt = Instant.ofEpochMilli(current.dateTaken).atZone(ZoneId.systemDefault())
                    Column(Modifier.weight(1f).padding(start = 4.dp)) {
                        Text(dt.format(titleDate), color = Color.White, style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (isTrash) daysRemainingLabel(current.dateExpires) else dt.format(titleTime),
                            color = Color.White.copy(alpha = 0.8f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (!isTrash) {
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "Mais opções", tint = Color.White)
                            }
                            ViewerMenu(
                                expanded = menuOpen,
                                item = current,
                                onDismiss = { menuOpen = false },
                                onAction = { action ->
                                    menuOpen = false
                                    when (action) {
                                        ViewerMenuAction.SET_AS -> if (!launchSetAs(context, current.uri, current.mimeType)) {
                                            vm.showMessage("Nenhuma app disponível para definir a imagem")
                                        }
                                        ViewerMenuAction.OPEN_WITH -> if (!launchOpenWith(context, current.uri, current.mimeType)) {
                                            vm.showMessage("Nenhuma app disponível para abrir este ficheiro")
                                        }
                                        ViewerMenuAction.SLIDESHOW -> navigator.slideshow(source, current.id)
                                        ViewerMenuAction.DETAILS -> showInfo = true
                                        else -> ask(action.name, current.id)
                                    }
                                },
                            )
                        }
                    }
                }
            }
            // Bottom actions
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
                    .navigationBarsPadding()
                    .heightIn(min = 72.dp)
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (current != null) {
                    if (isTrash) {
                        ViewerAction("Restaurar", Icons.Outlined.RestoreFromTrash) { actions.restore(listOf(current)) }
                        ViewerAction("Eliminar permanentemente", Icons.Outlined.DeleteForever) {
                            if (canManage) ask("delete", current.id) else actions.deleteForever(listOf(current))
                        }
                        ViewerAction("Info", Icons.Outlined.Info) { showInfo = true }
                    } else {
                        if (current.isVideo) {
                            ViewerAction("Cortar", Icons.Outlined.ContentCut) { navigator.videoTrim(current.uri) }
                        } else {
                            ViewerAction("Editar", Icons.Outlined.Edit) { navigator.editor(current.uri) }
                        }
                        ViewerAction("Partilhar", Icons.Outlined.Share) { actions.share(listOf(current)) }
                        FavoriteAction(current.isFavorite) { vm.setFavorite(listOf(current), !current.isFavorite) }
                        ViewerAction("Eliminar", Icons.Outlined.Delete) {
                            if (canManage) ask("trash", current.id) else actions.trash(listOf(current))
                        }
                        ViewerAction("Info", Icons.Outlined.Info) { showInfo = true }
                    }
                }
            }
        }
    }
    Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 80.dp), contentAlignment = Alignment.BottomCenter) {
        SnackbarHost(snackbar)
    }

    if (showInfo && current != null) {
        ModalBottomSheet(onDismissRequest = { showInfo = false }) {
            PhotoInfo(current, vm)
        }
    }
    ViewerMenuDialogs(
        vm = vm,
        pending = confirm,
        item = confirmItem,
        excludeAlbumKey = (source as? PhotoSource.AlbumOf)?.key ?: current?.albumKey,
        onDone = { confirm = null },
    )
    when (confirm) {
        "trash" -> confirmItem?.let { p ->
            ConfirmDialog(
                title = "Mover para a Reciclagem?",
                message = "Pode restaurar a foto durante 30 dias; depois é eliminada permanentemente.",
                confirmLabel = "Mover",
                onConfirm = { actions.trash(listOf(p)) },
                onDismiss = { confirm = null },
            )
        }
        "delete" -> confirmItem?.let { p ->
            ConfirmDialog(
                title = "Eliminar permanentemente?",
                message = "Esta foto será eliminada de forma definitiva. Não é possível anular.",
                confirmLabel = "Eliminar",
                onConfirm = { actions.deleteForever(listOf(p)) },
                onDismiss = { confirm = null },
            )
        }
    }
}

@Composable
internal fun ViewerAction(label: String, icon: ImageVector, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 56.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, tint = Color.White)
            Text(
                label,
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 2,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@Composable
private fun PhotoInfo(photo: Photo, vm: GalleryViewModel) {
    val context = LocalContext.current
    val volumes by vm.volumes.collectAsStateWithLifecycle()
    val dt = Instant.ofEpochMilli(photo.dateTaken).atZone(ZoneId.systemDefault())
    val volume = volumes.firstOrNull { it.name == photo.volumeName }
    val storage = if (photo.isOnPrimary) "Memória interna" else "Cartão SD" + (volume?.let { " (${it.description})" } ?: "")
    val name = cleanTrashedName(photo.displayName)
    Column(
        Modifier.fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState())
            .navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 24.dp),
    ) {
        Text("Detalhes", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.size(16.dp))
        InfoRow("Nome", name)
        InfoRow("Data", "${dt.format(titleDate)}, ${dt.format(titleTime)}")
        if (photo.isVideo && photo.durationMs > 0) InfoRow("Duração", com.galeria.app.data.formatDuration(photo.durationMs))
        InfoRow("Tamanho", formatFileSize(photo.size))
        if (photo.width > 0 && photo.height > 0) {
            val mp = photo.width.toLong() * photo.height / 1_000_000.0
            InfoRow("Resolução", "${photo.width} × ${photo.height} (${String.format(PT_LOCALE, "%.1f", mp)} MP)")
        }
        InfoRow("Tipo", photo.mimeType)
        InfoRow("Caminho", "${photo.relativePath}$name")
        InfoRow("Armazenamento", storage)
        if (photo.dateExpires > 0) InfoRow("Reciclagem", daysRemainingLabel(photo.dateExpires))
        val exif by produceState<ExifDetails?>(null, photo.id) { value = if (photo.isVideo) null else readExifDetails(context, photo) }
        exif?.let { e ->
            e.camera?.let { InfoRow("Câmara", it) }
            e.exposure?.let { InfoRow("Exposição", it) }
            val lat = e.latitude
            val lng = e.longitude
            if (lat != null && lng != null) {
                InfoRow("Localização", String.format(PT_LOCALE, "%.5f, %.5f", lat, lng))
                TextButton(onClick = {
                    val geo = Uri.parse("geo:$lat,$lng?q=$lat,$lng")
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, geo).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: ActivityNotFoundException) {
                        vm.showMessage("Nenhuma app de mapas instalada")
                    }
                }) {
                    Icon(Icons.Outlined.Place, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Abrir no mapa")
                }
            } else if (!e.locationAvailable) {
                InfoRow("Localização", "Sem permissão de acesso à localização das fotos")
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(120.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

/** Hides status + navigation bars while [hidden]; they reappear with a swipe from the edge. */
@Composable
internal fun ImmersiveMode(hidden: Boolean) {
    val view = LocalView.current
    val window = (view.context as? Activity)?.window ?: return
    val controller = remember(window, view) { WindowCompat.getInsetsController(window, view) }
    DisposableEffect(controller) {
        val lightStatus = controller.isAppearanceLightStatusBars
        val lightNav = controller.isAppearanceLightNavigationBars
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        // Light icons over the black viewer.
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        onDispose {
            controller.show(WindowInsetsCompat.Type.systemBars())
            controller.isAppearanceLightStatusBars = lightStatus
            controller.isAppearanceLightNavigationBars = lightNav
        }
    }
    LaunchedEffect(controller, hidden) {
        if (hidden) controller.hide(WindowInsetsCompat.Type.systemBars())
        else controller.show(WindowInsetsCompat.Type.systemBars())
    }
}
