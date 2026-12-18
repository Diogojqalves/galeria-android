package com.galeria.app.data

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.net.Uri
import android.util.Size
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.key.Keyer
import coil.request.Options
import coil.size.Dimension
import coil.size.pxOrElse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

/** Coil model for a grid thumbnail: served by MediaStore's thumbnail cache (fast, small). */
data class MediaThumbnail(
    val uri: Uri,
    /** Changes when the file changes (DATE_MODIFIED + size), so edited/replaced files get a fresh thumbnail. */
    val version: Long = 0L,
)

/** Thumbnail model for an item, versioned by its modification date and size. */
fun Photo.thumbnail(): MediaThumbnail = MediaThumbnail(uri, dateModified * 31 + size)

class MediaThumbnailFetcher(
    private val data: MediaThumbnail,
    private val options: Options,
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val w = options.size.width.pxOrElse { DEFAULT_PX }.coerceIn(64, MAX_PX)
        val h = options.size.height.pxOrElse { DEFAULT_PX }.coerceIn(64, MAX_PX)
        val bitmap = loadCancellable(w, h)
        return DrawableResult(
            drawable = BitmapDrawable(options.context.resources, bitmap),
            isSampled = true,
            dataSource = DataSource.DISK,
        )
    }

    /** Blocking MediaStore call, cancelled through a CancellationSignal when Coil cancels the request. */
    private suspend fun loadCancellable(w: Int, h: Int): Bitmap = coroutineScope {
        val signal = CancellationSignal()
        val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                signal.cancel()
            }
        }
        try {
            runInterruptible(Dispatchers.IO) {
                try {
                    options.context.contentResolver.loadThumbnail(data.uri, Size(w, h), signal)
                } catch (e: OperationCanceledException) {
                    throw CancellationException("Thumbnail cancelled")
                }
            }
        } finally {
            watcher.cancel()
        }
    }

    class Factory : Fetcher.Factory<MediaThumbnail> {
        override fun create(data: MediaThumbnail, options: Options, imageLoader: ImageLoader): Fetcher =
            MediaThumbnailFetcher(data, options)
    }

    class Key : Keyer<MediaThumbnail> {
        override fun key(data: MediaThumbnail, options: Options): String {
            val w = (options.size.width as? Dimension.Pixels)?.px ?: 0
            return "thumb:${data.uri}:${data.version}:$w"
        }
    }

    private companion object {
        const val DEFAULT_PX = 256
        const val MAX_PX = 1024
    }
}
