package com.galeria.app.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Camera details shown in the viewer's Info sheet. */
data class ExifDetails(
    val camera: String?,
    val exposure: String?,
    val latitude: Double?,
    val longitude: Double?,
    /** False when ACCESS_MEDIA_LOCATION is missing (MediaStore redacts the GPS tags). */
    val locationAvailable: Boolean,
)

/** Reads EXIF; with ACCESS_MEDIA_LOCATION the original (unredacted) stream is used so GPS is visible. */
suspend fun readExifDetails(context: Context, photo: Photo): ExifDetails? = withContext(Dispatchers.IO) {
    val canLocate = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_MEDIA_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    val uri = if (canLocate) MediaStore.setRequireOriginal(photo.uri) else photo.uri
    try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val exif = ExifInterface(input)
            val make = exif.getAttribute(ExifInterface.TAG_MAKE)?.trim()
            val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim()
            val camera = when {
                make.isNullOrBlank() -> model?.takeIf { it.isNotBlank() }
                model.isNullOrBlank() -> make
                model.startsWith(make, ignoreCase = true) -> model
                else -> "$make $model"
            }
            val exposure = buildList {
                exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0).takeIf { it > 0 }
                    ?.let { add("f/" + String.format(PT_LOCALE, "%.1f", it)) }
                exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0).takeIf { it > 0 }
                    ?.let { add(formatExposure(it)) }
                exif.getAttributeInt(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, 0).takeIf { it > 0 }
                    ?.let { add("ISO $it") }
                exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0).takeIf { it > 0 }
                    ?.let { add(String.format(PT_LOCALE, "%.1f mm", it)) }
            }.joinToString(" · ").ifBlank { null }
            val latLong = if (canLocate) exif.latLong?.takeIf { !(it[0] == 0.0 && it[1] == 0.0) } else null
            ExifDetails(camera, exposure, latLong?.get(0), latLong?.get(1), canLocate)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("ExifDetails", "Cannot read EXIF of ${photo.uri}", e)
        null
    }
}

/** 0.008333 → "1/120 s", 2.0 → "2 s". */
fun formatExposure(seconds: Double): String =
    if (seconds >= 1.0) String.format(PT_LOCALE, "%.1f s", seconds).replace(",0 s", " s")
    else "1/${(1.0 / seconds).roundToInt()} s"
