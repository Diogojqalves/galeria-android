package com.galeria.app.video

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

private val Accent = Color(0xFFFFC107)
private val HandleWidth = 20.dp
private val StripHeight = 56.dp
private val TimelineHeight = 64.dp

/**
 * Video trimmer: choose start/end on a filmstrip, preview the selection in a loop, save a trimmed MP4 copy next
 * to the original (same volume and folder). Calls [onClose] with the new copy's Uri, or null if cancelled.
 */
@Composable
fun VideoTrimScreen(videoUri: Uri, onClose: (savedUri: Uri?) -> Unit) {
    val vm: VideoTrimViewModel = viewModel(key = "videotrim:$videoUri")
    val context = LocalContext.current
    val onCloseState by rememberUpdatedState(onClose)
    val snackbar = remember { SnackbarHostState() }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(videoUri) { vm.load(videoUri) }
    DarkSystemBars()

    LaunchedEffect(vm.savedUri) {
        val uri = vm.savedUri ?: return@LaunchedEffect
        Toast.makeText(context, "Vídeo guardado", Toast.LENGTH_SHORT).show()
        onCloseState(uri)
    }
    LaunchedEffect(vm.message) {
        val msg = vm.message ?: return@LaunchedEffect
        vm.consumeMessage()
        snackbar.showSnackbar(msg)
    }

    // ----------------------------------------------------------------------------------- player lifecycle
    val lifecycleOwner = LocalLifecycleOwner.current
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    val ready = !vm.loading && vm.loadError == null && vm.durationMs > 0
    DisposableEffect(lifecycleOwner, videoUri, ready) {
        fun create() {
            if (player != null || !ready) return
            player = buildPlayer(context, videoUri, vm)
        }
        fun release() {
            player?.let {
                vm.positionMs = TrimMath.clampPosition(it.currentPosition, vm.startMs, vm.endMs)
                it.release()
            }
            player = null
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> create()
                Lifecycle.Event.ON_PAUSE -> {
                    player?.pause()
                    vm.playing = false
                }
                Lifecycle.Event.ON_STOP -> release()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            release()
        }
    }

    // Keep the player in sync with the ViewModel.
    val p = player
    LaunchedEffect(p, vm.muted) { p?.volume = if (vm.muted) 0f else 1f }
    LaunchedEffect(p, vm.playing) {
        if (p == null) return@LaunchedEffect
        if (vm.playing) {
            val pos = p.currentPosition
            if (pos < vm.startMs || pos >= vm.endMs - 50) p.seekTo(vm.startMs)
            p.play()
        } else {
            p.pause()
        }
    }
    // Playhead polling + looping within [start, end].
    LaunchedEffect(p) {
        if (p == null) return@LaunchedEffect
        while (true) {
            if (p.isPlaying || p.playbackState == Player.STATE_ENDED) {
                val pos = p.currentPosition
                if (TrimMath.shouldLoop(pos, vm.endMs) || p.playbackState == Player.STATE_ENDED) {
                    p.seekTo(vm.startMs)
                    vm.positionMs = vm.startMs
                    if (vm.playing) p.play()
                } else {
                    vm.positionMs = pos
                }
            }
            delay(30)
        }
    }

    val working = vm.exporting
    val requestClose = {
        if (!working) {
            if (vm.isTrimmed) confirmDiscard = true else onCloseState(null)
        }
    }
    BackHandler(enabled = true) {
        when {
            working -> vm.cancelExport() // ignored during the save phase
            confirmDiscard -> confirmDiscard = false
            else -> requestClose()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            TopBar(
                saveEnabled = ready && vm.isTrimmed && !working,
                onClose = requestClose,
                onSave = {
                    player?.pause()
                    vm.playing = false
                    vm.export(videoUri)
                },
            )

            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                when {
                    vm.loading -> CircularProgressIndicator(color = Color.White)
                    vm.loadError != null -> LoadError(
                        message = vm.loadError ?: "",
                        onRetry = { vm.retry(videoUri) },
                        onClose = { onCloseState(null) },
                    )
                    else -> VideoSurface(player, Modifier.fillMaxSize())
                }
            }

            if (ready) {
                PlaybackRow(
                    playing = vm.playing,
                    muted = vm.muted,
                    positionMs = vm.positionMs,
                    enabled = !working,
                    onPlayPause = { vm.playing = !vm.playing },
                    onMute = { vm.muted = !vm.muted },
                )
                Timeline(
                    vm = vm,
                    enabled = !working,
                    onScrubStart = {
                        vm.playing = false
                        player?.pause()
                    },
                    onSeek = { ms -> player?.seekTo(ms) },
                    modifier = Modifier.padding(horizontal = 20.dp), // keep handles away from the back-gesture edges
                )
                RangeLabels(vm.startMs, vm.endMs, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                Spacer(Modifier.height(8.dp))
            }
        }

        SnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(bottom = 140.dp),
        )

        if (working) ExportOverlay(vm.exportProgress, saving = vm.saving, onCancel = vm::cancelExport)
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Descartar alterações?") },
            text = { Text("O corte que fez a este vídeo será perdido.") },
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

@OptIn(UnstableApi::class)
private fun buildPlayer(context: Context, uri: Uri, vm: VideoTrimViewModel): ExoPlayer =
    ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            /* handleAudioFocus = */ true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build().apply {
        setSeekParameters(SeekParameters.EXACT)
        repeatMode = Player.REPEAT_MODE_OFF
        volume = if (vm.muted) 0f else 1f
        addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    val d = duration
                    if (d > 0) vm.onPlayerDuration(d)
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                // Keep the UI flag honest if the system paused playback (audio focus, headphones unplugged…).
                if (!isPlaying && playWhenReady.not() && vm.playing) vm.playing = false
            }
        })
        setMediaItem(MediaItem.fromUri(uri))
        prepare()
        seekTo(TrimMath.clampPosition(vm.positionMs, vm.startMs, vm.endMs))
        playWhenReady = false
    }

@OptIn(UnstableApi::class)
@Composable
private fun VideoSurface(player: ExoPlayer?, modifier: Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PlayerView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                setKeepContentOnPlayerReset(true)
                setBackgroundColor(android.graphics.Color.BLACK)
            }
        },
        update = { it.player = player },
        onRelease = { it.player = null },
    )
}

@Composable
private fun TopBar(saveEnabled: Boolean, onClose: () -> Unit, onSave: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) {
            Icon(Icons.Filled.Close, contentDescription = "Cancelar", tint = Color.White)
        }
        Text(
            "Cortar vídeo",
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f).padding(start = 8.dp),
        )
        Button(
            onClick = onSave,
            enabled = saveEnabled,
            colors = ButtonDefaults.buttonColors(
                containerColor = Accent,
                contentColor = Color.Black,
                disabledContainerColor = Color.White.copy(alpha = 0.12f),
                disabledContentColor = Color.White.copy(alpha = 0.38f),
            ),
            modifier = Modifier.padding(end = 8.dp).height(40.dp),
        ) { Text("Guardar") }
    }
}

@Composable
private fun PlaybackRow(
    playing: Boolean,
    muted: Boolean,
    positionMs: Long,
    enabled: Boolean,
    onPlayPause: () -> Unit,
    onMute: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onPlayPause, enabled = enabled, modifier = Modifier.size(48.dp)) {
            Icon(
                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (playing) "Pausa" else "Reproduzir",
                tint = Color.White,
                modifier = Modifier.size(32.dp),
            )
        }
        Text(
            TrimMath.formatTime(positionMs),
            color = Color.White,
            fontSize = 14.sp,
            modifier = Modifier.weight(1f).padding(start = 4.dp),
        )
        IconButton(onClick = onMute, enabled = enabled, modifier = Modifier.size(48.dp)) {
            Icon(
                if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = if (muted) "Ativar som" else "Desativar som",
                tint = Color.White,
            )
        }
    }
}

@Composable
private fun Timeline(
    vm: VideoTrimViewModel,
    enabled: Boolean,
    onScrubStart: () -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val handlePx = with(density) { HandleWidth.toPx() }
    val slopPx = with(density) { 36.dp.toPx() } // ≥48dp effective target together with the handle width
    val enabledState by rememberUpdatedState(enabled)
    val scrubStart by rememberUpdatedState(onScrubStart)
    val seek by rememberUpdatedState(onSeek)

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(TimelineHeight)
            .systemGestureExclusion() // dragging a handle must not trigger the system back gesture
            .semantics { contentDescription = "Linha temporal do vídeo" },
    ) {
        val totalPx = constraints.maxWidth.toFloat()
        val trackPx = (totalPx - 2 * handlePx).coerceAtLeast(1f)
        val dur = vm.durationMs

        // Filmstrip
        Row(
            Modifier
                .fillMaxSize()
                .padding(horizontal = HandleWidth, vertical = (TimelineHeight - StripHeight) / 2)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFF222222)),
        ) {
            vm.thumbnails.forEach { img ->
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    if (img != null) {
                        Image(img, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }

        // Overlay: dimmed outside, selection frame, handles, playhead.
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(dur, trackPx) {
                    detectTapGestures { o ->
                        if (!enabledState || dur <= 0) return@detectTapGestures
                        scrubStart()
                        val ms = TrimMath.clampPosition(TrimMath.pxToMs(o.x - handlePx, trackPx, dur), vm.startMs, vm.endMs)
                        vm.positionMs = ms
                        seek(ms)
                    }
                }
                .pointerInput(dur, trackPx) {
                    var active: TrimHandle? = null
                    var grabOffset = 0f
                    detectDragGestures(
                        onDragStart = { o ->
                            if (!enabledState || dur <= 0) {
                                active = null
                                return@detectDragGestures
                            }
                            val sX = handlePx + TrimMath.msToPx(vm.startMs, trackPx, dur)
                            val eX = handlePx + TrimMath.msToPx(vm.endMs, trackPx, dur)
                            active = TrimMath.pickHandle(o.x, sX - handlePx / 2, eX + handlePx / 2, slopPx)
                            grabOffset = when (active) {
                                TrimHandle.START -> sX - o.x
                                TrimHandle.END -> eX - o.x
                                null -> 0f
                            }
                            scrubStart()
                        },
                        onDragEnd = { active = null },
                        onDragCancel = { active = null },
                        onDrag = { change, _ ->
                            if (!enabledState) return@detectDragGestures
                            change.consume()
                            val x = change.position.x
                            when (active) {
                                TrimHandle.START -> seek(vm.setStart(TrimMath.pxToMs(x + grabOffset - handlePx, trackPx, dur)))
                                TrimHandle.END -> seek(vm.setEnd(TrimMath.pxToMs(x + grabOffset - handlePx, trackPx, dur)))
                                null -> {
                                    // Scrub the playhead inside the selection.
                                    val ms = TrimMath.clampPosition(TrimMath.pxToMs(x - handlePx, trackPx, dur), vm.startMs, vm.endMs)
                                    vm.positionMs = ms
                                    seek(ms)
                                }
                            }
                        },
                    )
                },
        ) {
            if (dur <= 0) return@Canvas
            val top = (TimelineHeight - StripHeight).toPx() / 2
            val bottom = size.height - top
            val sX = handlePx + TrimMath.msToPx(vm.startMs, trackPx, dur)
            val eX = handlePx + TrimMath.msToPx(vm.endMs, trackPx, dur)
            val dim = Color.Black.copy(alpha = 0.6f)
            if (sX > handlePx) drawRect(dim, Offset(handlePx, top), Size(sX - handlePx, bottom - top))
            if (eX < handlePx + trackPx) drawRect(dim, Offset(eX, top), Size(handlePx + trackPx - eX, bottom - top))

            val border = 3.dp.toPx()
            drawRect(Accent, Offset(sX, top), Size(eX - sX, border))
            drawRect(Accent, Offset(sX, bottom - border), Size(eX - sX, border))
            val r = CornerRadius(4.dp.toPx())
            drawRoundRect(Accent, Offset(sX - handlePx, top), Size(handlePx, bottom - top), r)
            drawRoundRect(Accent, Offset(eX, top), Size(handlePx, bottom - top), r)
            // Grip lines on the handles
            val gripH = (bottom - top) * 0.35f
            val cy = (top + bottom) / 2
            listOf(sX - handlePx / 2, eX + handlePx / 2).forEach { cx ->
                drawLine(Color.Black, Offset(cx, cy - gripH / 2), Offset(cx, cy + gripH / 2), strokeWidth = 2.dp.toPx())
            }

            // Playhead
            val pX = handlePx + TrimMath.msToPx(TrimMath.clampPosition(vm.positionMs, vm.startMs, vm.endMs), trackPx, dur)
            drawRoundRect(
                Color.White,
                Offset(pX - 1.5.dp.toPx(), 0f),
                Size(3.dp.toPx(), size.height),
                CornerRadius(1.5.dp.toPx()),
            )
            drawRoundRect(
                Color.Black.copy(alpha = 0.4f),
                Offset(pX - 1.5.dp.toPx(), 0f),
                Size(3.dp.toPx(), size.height),
                CornerRadius(1.5.dp.toPx()),
                style = Stroke(0.5.dp.toPx()),
            )
        }
    }
}

@Composable
private fun RangeLabels(startMs: Long, endMs: Long, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Label("Início", TrimMath.formatTime(startMs), Alignment.Start)
        Label("Duração", TrimMath.formatTime(endMs - startMs), Alignment.CenterHorizontally, highlight = true)
        Label("Fim", TrimMath.formatTime(endMs), Alignment.End)
    }
}

@Composable
private fun Label(title: String, value: String, align: Alignment.Horizontal, highlight: Boolean = false) {
    Column(horizontalAlignment = align) {
        Text(title, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
        Text(
            value,
            color = if (highlight) Accent else Color.White,
            fontSize = 15.sp,
            fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun ExportOverlay(progress: Int, saving: Boolean, onCancel: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.7f))
            .pointerInput(Unit) { detectTapGestures { } }, // swallow touches
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(280.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF1E1E1E))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val copying = saving || progress >= 100
            Text(if (copying) "A guardar…" else "A exportar vídeo…", color = Color.White, fontSize = 16.sp)
            Spacer(Modifier.height(16.dp))
            if (progress in 0..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    color = Accent,
                    trackColor = Color.White.copy(alpha = 0.2f),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text("$progress%", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
            } else {
                LinearProgressIndicator(color = Accent, trackColor = Color.White.copy(alpha = 0.2f), modifier = Modifier.fillMaxWidth())
            }
            if (!copying) {
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = onCancel, modifier = Modifier.height(48.dp)) {
                    Text("Cancelar", color = Accent)
                }
            }
        }
    }
}

@Composable
private fun LoadError(message: String, onRetry: () -> Unit, onClose: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
        Text(message, color = Color.White, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(16.dp))
        Row {
            TextButton(onClick = onClose) { Text("Fechar", color = Color.White) }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onRetry) { Text("Tentar novamente", color = Accent) }
        }
    }
}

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
