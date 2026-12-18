package com.galeria.app

import android.app.Application
import android.content.pm.ApplicationInfo
import android.os.StrictMode
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.ImageDecoderDecoder
import coil.decode.VideoFrameDecoder
import coil.memory.MemoryCache
import com.galeria.app.data.MediaRepository
import com.galeria.app.data.MediaThumbnailFetcher
import com.galeria.app.data.SettingsStore

class GaleriaApplication : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            // Debug only: report unclosed cursors/streams/descriptors with a stack trace in logcat.
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectLeakedClosableObjects()
                    .detectLeakedSqlLiteObjects()
                    .penaltyLog()
                    .build(),
            )
        }
    }

    val repository: MediaRepository by lazy { MediaRepository(this) }
    val settings: SettingsStore by lazy { SettingsStore(this) }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components {
            add(MediaThumbnailFetcher.Factory())
            add(MediaThumbnailFetcher.Key())
            // Animated GIF / WebP / HEIF sequences in the viewer (grid uses static MediaStore thumbnails).
            add(ImageDecoderDecoder.Factory())
            // Frame decoding if a video uri is ever loaded directly.
            add(VideoFrameDecoder.Factory())
        }
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.25).build() }
        .crossfade(false)
        .build()
}
