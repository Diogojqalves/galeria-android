package com.galeria.app.ui.viewer

import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.galeria.app.data.MediaThumbnail
import com.galeria.app.data.thumbnail
import com.galeria.app.data.Photo
import com.galeria.app.data.formatDuration
import kotlinx.coroutines.delay
import androidx.media3.common.MediaItem as ExoMediaItem

/**
 * One ExoPlayer for the whole viewer: only the current page uses it. Paused when the app goes to the
 * background, released when the viewer leaves the composition.
 */
@Composable
fun rememberViewerPlayer(): ExoPlayer {
    val context = LocalContext.current
    val player = remember {
        ExoPlayer.Builder(context.applicationContext)
            // Request audio focus (pauses other audio / gets paused by calls) and pause on headphone unplug.
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply { repeatMode = Player.REPEAT_MODE_OFF }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) player.pause()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player.release()
        }
    }
    return player
}

/**
 * A video page in the viewer. When [isCurrent] the shared [player] plays it; otherwise the
 * thumbnail is shown. Tapping toggles the viewer chrome; controls are shown together with it.
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoPage(
    video: Photo,
    player: ExoPlayer,
    isCurrent: Boolean,
    chromeVisible: Boolean,
    thumbnailPx: Int,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val currentOnTap by rememberUpdatedState(onTap)
    var isPlaying by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(video.durationMs) }
    var muted by remember { mutableStateOf(false) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }
    var firstFrame by remember(video.id) { mutableStateOf(false) }
    var error by remember(video.id) { mutableStateOf(false) }
    /** Like Samsung's gallery, nothing plays until the user taps ▶; controls appear after that. */
    var started by remember(video.id) { mutableStateOf(false) }

    // Load this video into the shared player when the page becomes current.
    LaunchedEffect(isCurrent, video.id) {
        // Fresh state each time the page becomes current again (the player was used by other pages).
        firstFrame = false
        error = false
        isPlaying = false
        started = false
        position = 0L
        if (!isCurrent) return@LaunchedEffect
        player.setMediaItem(ExoMediaItem.fromUri(video.uri))
        player.volume = if (muted) 0f else 1f
        player.playWhenReady = false
        player.prepare()
    }
    DisposableEffect(isCurrent, player) {
        if (!isCurrent) return@DisposableEffect onDispose { }
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onRenderedFirstFrame() { firstFrame = true }
            override fun onPlayerError(e: androidx.media3.common.PlaybackException) { error = true }
            override fun onPlaybackStateChanged(state: Int) {
                if (player.duration > 0) duration = player.duration
                if (state == Player.STATE_ENDED) { player.pause(); player.seekTo(0) }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    // Progress ticker while visible and current.
    LaunchedEffect(isCurrent) {
        while (isCurrent) {
            if (!scrubbing) position = player.currentPosition.coerceAtLeast(0)
            delay(200)
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) { detectTapGestures(onTap = { currentOnTap() }) },
    ) {
        if (isCurrent) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    }
                },
                update = { view -> view.player = player },
                onRelease = { view -> view.player = null },
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (!isCurrent || !firstFrame) {
            AsyncImage(
                model = remember(video.id, thumbnailPx) {
                    ImageRequest.Builder(context).data(video.thumbnail()).size(thumbnailPx).build()
                },
                contentDescription = video.displayName,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (error && isCurrent) {
            Text(
                "Não foi possível reproduzir este vídeo. Pode ter sido eliminado ou movido.",
                color = Color.White,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(32.dp),
            )
        } else if (!isPlaying && (!started || chromeVisible || !isCurrent)) {
            IconButton(
                onClick = {
                    if (isCurrent) {
                        if (player.playbackState == Player.STATE_IDLE) player.prepare()
                        started = true
                        player.play()
                    }
                },
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(if (started) 72.dp else 88.dp)
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = "Reproduzir", tint = Color.White, modifier = Modifier.size(44.dp))
            }
        }
        if (chromeVisible && isCurrent && started) {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    // Sits above the viewer's bottom action bar.
                    .padding(start = 12.dp, end = 12.dp, bottom = 84.dp),
            ) {
                Slider(
                    value = if (scrubbing) scrubValue else if (duration > 0) position.toFloat() / duration else 0f,
                    onValueChange = { scrubbing = true; scrubValue = it },
                    onValueChangeFinished = {
                        player.seekTo((scrubValue * duration).toLong())
                        position = (scrubValue * duration).toLong()
                        scrubbing = false
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White,
                        inactiveTrackColor = Color.White.copy(alpha = 0.35f),
                    ),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { if (isPlaying) player.pause() else player.play() }) {
                        Icon(
                            if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pausa" else "Reproduzir",
                            tint = Color.White,
                        )
                    }
                    val shown = if (scrubbing) (scrubValue * duration).toLong() else position
                    Text(
                        "${formatDuration(shown)} / ${formatDuration(duration)}",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f).padding(start = 4.dp),
                    )
                    IconButton(onClick = {
                        muted = !muted
                        player.volume = if (muted) 0f else 1f
                    }) {
                        Icon(
                            if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = if (muted) "Ativar som" else "Desativar som",
                            tint = Color.White,
                        )
                    }
                    androidx.compose.foundation.layout.Spacer(Modifier.width(4.dp))
                }
            }
        }
    }
}
