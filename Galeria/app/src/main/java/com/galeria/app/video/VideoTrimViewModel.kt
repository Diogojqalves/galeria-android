package com.galeria.app.video

import android.app.Application
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.container.Mp4TimestampData
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.InAppMuxer
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** State of the video trimmer. Survives configuration changes (rotation); the player itself lives in the UI. */
class VideoTrimViewModel(app: Application) : AndroidViewModel(app) {

    private var loadedUri: Uri? = null

    var loading by mutableStateOf(true)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set

    var durationMs by mutableLongStateOf(0L)
        private set
    var startMs by mutableLongStateOf(0L)
        private set
    var endMs by mutableLongStateOf(0L)
        private set

    /** Last known playback position (updated by the UI's polling loop; restored after rotation / ON_STOP). */
    var positionMs by mutableLongStateOf(0L)
    var playing by mutableStateOf(false)
    var muted by mutableStateOf(false)

    /** Filmstrip thumbnails (null = not loaded yet). */
    val thumbnails = mutableStateListOf<ImageBitmap?>()

    var exporting by mutableStateOf(false)
        private set
    /** 0..100, or -1 when unknown. */
    var exportProgress by mutableStateOf(-1)
        private set
    /** True while the exported file is being copied into MediaStore (cannot be cancelled). */
    var saving by mutableStateOf(false)
        private set
    var savedUri by mutableStateOf<Uri?>(null)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    private var exportJob: Job? = null

    init {
        // Remove temp exports left behind by a killed process.
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                getApplication<Application>().cacheDir
                    .listFiles { f -> f.isFile && f.name.startsWith(TEMP_PREFIX) && f.name.endsWith(".mp4") }
                    ?.forEach { it.delete() }
            }
        }
    }

    val isTrimmed: Boolean get() = TrimMath.isTrimmed(startMs, endMs, durationMs)

    fun load(uri: Uri) {
        if (loadedUri == uri) return
        loadedUri = uri
        loading = true
        loadError = null
        viewModelScope.launch {
            val dur = withContext(Dispatchers.IO) { readDuration(uri) }
            if (dur == null || dur <= 0L) {
                loading = false
                loadError = "Não foi possível abrir o vídeo."
                return@launch
            }
            durationMs = dur
            startMs = 0L
            endMs = dur
            positionMs = 0L
            loading = false
            loadThumbnails(uri, dur)
        }
    }

    fun retry(uri: Uri) {
        loadedUri = null
        load(uri)
    }

    /** Called by the player when it knows the real duration (MediaMetadataRetriever may be slightly off). */
    fun onPlayerDuration(dur: Long) {
        if (dur <= 0L || durationMs <= 0L || dur == durationMs) return
        val wasFullEnd = endMs >= durationMs
        durationMs = dur
        endMs = if (wasFullEnd) dur else TrimMath.clampEnd(endMs, startMs, dur)
        startMs = TrimMath.clampStart(startMs, endMs, dur)
    }

    fun setStart(ms: Long): Long {
        startMs = TrimMath.clampStart(ms, endMs, durationMs)
        positionMs = startMs
        return startMs
    }

    fun setEnd(ms: Long): Long {
        endMs = TrimMath.clampEnd(ms, startMs, durationMs)
        positionMs = endMs
        return endMs
    }

    fun consumeMessage() {
        message = null
    }

    private fun readDuration(uri: Uri): Long? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(getApplication(), uri)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } catch (t: Exception) {
            Log.w(TAG, "duration failed", t)
            null
        } finally {
            runCatching { r.release() }
        }
    }

    private fun loadThumbnails(uri: Uri, dur: Long) {
        val times = TrimMath.thumbnailTimesUs(dur, THUMB_COUNT)
        thumbnails.clear()
        repeat(times.size) { thumbnails.add(null) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(getApplication(), uri)
                    times.forEachIndexed { i, t ->
                        if (!isActive) return@withContext
                        val bmp: Bitmap? = runCatching {
                            r.getScaledFrameAtTime(t, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, THUMB_PX, THUMB_PX)
                        }.getOrNull()
                        if (bmp != null) {
                            val img = bmp.asImageBitmap()
                            withContext(Dispatchers.Main) { if (i < thumbnails.size) thumbnails[i] = img }
                        }
                    }
                } catch (t: Exception) {
                    Log.w(TAG, "thumbnails failed", t)
                } finally {
                    runCatching { r.release() }
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------ export

    @OptIn(UnstableApi::class)
    fun export(uri: Uri) {
        if (exporting || durationMs <= 0L) return
        val start = startMs
        val end = endMs
        exporting = true
        saving = false
        exportProgress = 0
        exportJob = viewModelScope.launch {
            val app = getApplication<Application>()
            val tmp = File(app.cacheDir, "$TEMP_PREFIX${System.currentTimeMillis()}.mp4")
            try {
                val dateTaken = withContext(Dispatchers.IO) { VideoStore.originalDateTaken(app, uri) }
                    ?: System.currentTimeMillis()
                // Transformer must be built, started, polled and cancelled on a thread with a Looper: main here.
                // The in-app muxer writes the original's creation time into the MP4 (mvhd), which MediaProvider
                // uses for DATE_TAKEN when it scans the published file. Fallback: platform muxer.
                withContext(Dispatchers.Main) {
                    try {
                        runTransformer(uri, tmp, start, end, dateTaken, inAppMuxer = true)
                    } catch (e: ExportException) {
                        if (e.errorCode != ExportException.ERROR_CODE_MUXING_FAILED) throw e
                        Log.w(TAG, "in-app muxer failed, retrying with the platform muxer", e)
                        exportProgress = 0
                        runTransformer(uri, tmp, start, end, dateTaken, inAppMuxer = false)
                    }
                }
                // Save phase: not cancellable (a half-cancelled copy could still be published).
                exportProgress = 100
                saving = true
                val saved = withContext(NonCancellable + Dispatchers.IO) {
                    VideoStore.saveTrimmedCopy(app, uri, tmp, dateTaken)
                }
                savedUri = saved
            } catch (c: CancellationException) {
                throw c
            } catch (e: ExportException) {
                Log.w(TAG, "export failed (${e.errorCodeName})", e)
                message = exportErrorMessage(e)
            } catch (e: Exception) {
                Log.w(TAG, "save failed", e)
                message = "Não foi possível guardar o vídeo."
            } finally {
                withContext(NonCancellable + Dispatchers.IO) { runCatching { tmp.delete() } }
                exporting = false
                saving = false
                exportProgress = -1
                exportJob = null
            }
        }
    }

    fun cancelExport() {
        if (saving) return
        exportJob?.cancel()
    }

    @OptIn(UnstableApi::class)
    private suspend fun runTransformer(
        uri: Uri, out: File, start: Long, end: Long, creationUnixMs: Long, inAppMuxer: Boolean,
    ) {
        val done = CompletableDeferred<Unit>()
        val builder = Transformer.Builder(getApplication<Application>())
        if (inAppMuxer) {
            val mp4Secs = Mp4TimestampData.unixTimeToMp4TimeSeconds(creationUnixMs)
            builder.setMuxerFactory(
                InAppMuxer.Factory.Builder()
                    .setMetadataProvider { entries ->
                        entries.removeAll { it is Mp4TimestampData }
                        entries.add(Mp4TimestampData(mp4Secs, mp4Secs))
                    }
                    .build(),
            )
        }
        val transformer = builder
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    done.complete(Unit)
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    done.completeExceptionally(exportException)
                }
            })
            .build()
        val mediaItem = MediaItem.Builder()
            .setUri(uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(start)
                    .setEndPositionMs(end)
                    .build(),
            )
            .build()
        val edited = EditedMediaItem.Builder(mediaItem).build()
        if (out.exists()) out.delete()
        try {
            transformer.start(edited, out.absolutePath)
            val holder = ProgressHolder()
            while (!done.isCompleted) {
                if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                    exportProgress = holder.progress.coerceIn(0, 100)
                }
                delay(PROGRESS_POLL_MS)
            }
            done.await()
        } catch (c: CancellationException) {
            runCatching { transformer.cancel() }
            throw c
        }
    }

    @OptIn(UnstableApi::class)
    private fun exportErrorMessage(e: ExportException): String = when (e.errorCode) {
        ExportException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        ExportException.ERROR_CODE_DECODER_INIT_FAILED,
        ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED,
        ExportException.ERROR_CODE_ENCODER_INIT_FAILED,
        ExportException.ERROR_CODE_MUXING_FAILED,
        -> "Formato de vídeo não suportado. Não é possível cortar este vídeo."
        ExportException.ERROR_CODE_IO_FILE_NOT_FOUND,
        ExportException.ERROR_CODE_IO_NO_PERMISSION,
        -> "Não foi possível ler o vídeo original."
        else -> "Não foi possível exportar o vídeo (${e.errorCodeName})."
    }

    override fun onCleared() {
        exportJob?.cancel()
        super.onCleared()
    }

    companion object {
        private const val TAG = "VideoTrimVM"
        const val THUMB_COUNT = 10
        private const val THUMB_PX = 200
        private const val PROGRESS_POLL_MS = 200L
        private const val TEMP_PREFIX = "trim_"
    }
}
