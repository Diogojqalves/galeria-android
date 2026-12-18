package com.galeria.app.ui.share

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import androidx.exifinterface.media.ExifInterface
import com.galeria.app.data.Photo
import com.galeria.app.data.countLabel
import com.galeria.app.data.orderShareTargets
import com.galeria.app.data.shareMimeType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** An installed activity that accepts the share intent. */
data class ShareTarget(
    val packageName: String,
    val activityName: String,
    val label: String,
    val icon: ImageBitmap?,
)

private const val TAG = "ShareSheet"
private const val SHARE_DIR = "share"
private const val MAX_CACHE_AGE_MS = 60 * 60 * 1000L

/** ACTION_SEND / SEND_MULTIPLE with EXTRA_STREAM + ClipData + read grant, typed by the items' MIME. */
fun buildShareIntent(uris: List<Uri>, mimeTypes: List<String>): Intent {
    val type = shareMimeType(mimeTypes)
    val intent = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
    }
    intent.type = type
    val clip = ClipData.newRawUri(null, uris[0])
    uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
    intent.clipData = clip
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return intent
}

private suspend fun loadTargets(context: Context, intent: Intent): List<ShareTarget> = withContext(Dispatchers.IO) {
    val pm = context.packageManager
    val iconPx = (48 * context.resources.displayMetrics.density).toInt()
    val resolved = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        .filter { it.activityInfo.packageName != context.packageName }
    val emailPackages = pm.queryIntentActivities(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")), 0)
        .map { it.activityInfo.packageName }.toSet()
    val targets = resolved.map { ri ->
        ShareTarget(
            packageName = ri.activityInfo.packageName,
            activityName = ri.activityInfo.name,
            label = ri.loadLabel(pm).toString(),
            icon = try {
                ri.loadIcon(pm).toBitmap(iconPx, iconPx).asImageBitmap()
            } catch (e: Exception) {
                null
            },
        )
    }.distinctBy { it.packageName + "/" + it.activityName }
    orderShareTargets(targets, { it.packageName }, { it.label }, emailPackages)
}

private val GPS_TAGS = listOf(
    ExifInterface.TAG_GPS_VERSION_ID, ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
    ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF, ExifInterface.TAG_GPS_ALTITUDE,
    ExifInterface.TAG_GPS_ALTITUDE_REF, ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP,
    ExifInterface.TAG_GPS_SATELLITES, ExifInterface.TAG_GPS_STATUS, ExifInterface.TAG_GPS_MEASURE_MODE,
    ExifInterface.TAG_GPS_DOP, ExifInterface.TAG_GPS_SPEED, ExifInterface.TAG_GPS_SPEED_REF,
    ExifInterface.TAG_GPS_TRACK, ExifInterface.TAG_GPS_TRACK_REF, ExifInterface.TAG_GPS_IMG_DIRECTION,
    ExifInterface.TAG_GPS_IMG_DIRECTION_REF, ExifInterface.TAG_GPS_MAP_DATUM, ExifInterface.TAG_GPS_DEST_LATITUDE,
    ExifInterface.TAG_GPS_DEST_LATITUDE_REF, ExifInterface.TAG_GPS_DEST_LONGITUDE, ExifInterface.TAG_GPS_DEST_LONGITUDE_REF,
    ExifInterface.TAG_GPS_DEST_BEARING, ExifInterface.TAG_GPS_DEST_BEARING_REF, ExifInterface.TAG_GPS_DEST_DISTANCE,
    ExifInterface.TAG_GPS_DEST_DISTANCE_REF, ExifInterface.TAG_GPS_PROCESSING_METHOD, ExifInterface.TAG_GPS_AREA_INFORMATION,
    ExifInterface.TAG_GPS_DIFFERENTIAL, ExifInterface.TAG_GPS_H_POSITIONING_ERROR,
)
private val EXIF_WRITABLE = setOf("image/jpeg", "image/png", "image/webp")

/** Result of preparing the items: uris to share and how many images kept their location. */
private data class Prepared(val uris: List<Uri>, val notStripped: Int)

/**
 * Copies images to cacheDir/share/ without GPS tags and returns FileProvider uris for them.
 * Videos and formats ExifInterface can't write are shared as they are (counted in [Prepared.notStripped]).
 */
private suspend fun prepareWithoutLocation(context: Context, items: List<Photo>): Prepared = withContext(Dispatchers.IO) {
    val dir = File(context.cacheDir, SHARE_DIR).apply { mkdirs() }
    cleanShareCache(context)
    var notStripped = 0
    val uris = items.mapIndexed { i, p ->
        if (p.isVideo) return@mapIndexed p.uri
        if (p.mimeType.lowercase() !in EXIF_WRITABLE) { notStripped++; return@mapIndexed p.uri }
        try {
            val safeName = p.displayName.replace(Regex("""[\\/:*?"<>|]"""), "_").ifBlank { "imagem_$i.jpg" }
            val file = File(dir, "${System.currentTimeMillis()}_${i}_$safeName")
            context.contentResolver.openInputStream(p.uri).use { input ->
                requireNotNull(input) { "Sem acesso a ${p.uri}" }
                file.outputStream().use { input.copyTo(it) }
            }
            val exif = ExifInterface(file)
            GPS_TAGS.forEach { exif.setAttribute(it, null) }
            // XMP packets can carry their own GPS (exif:GPSLatitude...), so drop XMP as well.
            exif.setAttribute(ExifInterface.TAG_XMP, null)
            exif.saveAttributes()
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not strip location from ${p.uri}", e)
            notStripped++
            p.uri
        }
    }
    Prepared(uris, notStripped)
}

/** Removes share copies older than an hour (receiving apps had time to read them). */
fun cleanShareCache(context: Context) {
    val dir = File(context.cacheDir, SHARE_DIR)
    val cutoff = System.currentTimeMillis() - MAX_CACHE_AGE_MS
    dir.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
}

/**
 * Share sheet: suggested apps first (Gmail, Outlook, e-mail, WhatsApp, Slack when installed), then every
 * other installed app that accepts the items, then "Mais opções" (system chooser).
 */
@Composable
fun ShareSheet(items: List<Photo>, onDismiss: () -> Unit, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var stripLocation by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val hasImages = remember(items) { items.any { !it.isVideo } }
    val baseIntent = remember(items) { buildShareIntent(items.map { it.uri }, items.map { it.mimeType }) }
    val targets by produceState<List<ShareTarget>?>(null, baseIntent) { value = loadTargets(context, baseIntent) }

    fun launch(target: ShareTarget?) {
        if (busy) return
        busy = true
        scope.launch {
            val prepared = if (stripLocation && hasImages) prepareWithoutLocation(context, items) else Prepared(items.map { it.uri }, 0)
            val intent = buildShareIntent(prepared.uris, items.map { it.mimeType })
            val toStart = if (target != null) {
                Intent(intent).setClassName(target.packageName, target.activityName)
            } else {
                Intent.createChooser(intent, "Partilhar")
            }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(toStart)
                if (prepared.notStripped > 0) {
                    onMessage("Não foi possível remover a localização de ${prepared.notStripped} ${if (prepared.notStripped == 1) "imagem" else "imagens"}")
                }
            } catch (e: ActivityNotFoundException) {
                onMessage("Não foi possível abrir a app")
            } catch (e: SecurityException) {
                onMessage("Não foi possível abrir a app")
            }
            busy = false
            onDismiss()
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Text(
                "Partilhar ${countLabel(items)}",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            if (hasImages) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(role = Role.Switch) { stripLocation = !stripLocation }
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.LocationOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                        Text("Remover localização das fotos", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (items.any { it.isVideo }) "Partilha cópias das fotos sem dados de GPS. Os vídeos são enviados sem alterações."
                            else "Partilha cópias das fotos sem os dados de GPS",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = stripLocation, onCheckedChange = { stripLocation = it })
                }
                HorizontalDivider()
            }
            val list = targets
            when {
                list == null || busy -> Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 88.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp).padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (list.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                "Nenhuma app instalada aceita este conteúdo",
                                modifier = Modifier.padding(16.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    items(list, key = { it.packageName + "/" + it.activityName }) { t ->
                        TargetCell(label = t.label, icon = t.icon, onClick = { launch(t) })
                    }
                    item(key = "__more") {
                        TargetCell(label = "Mais opções", icon = null, fallback = Icons.Outlined.MoreHoriz, onClick = { launch(null) })
                    }
                }
            }
        }
    }
}

@Composable
private fun TargetCell(
    label: String,
    icon: ImageBitmap?,
    onClick: () -> Unit,
    fallback: androidx.compose.ui.graphics.vector.ImageVector = Icons.Outlined.MoreHoriz,
) {
    Column(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 96.dp)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            Image(icon, contentDescription = null, modifier = Modifier.size(48.dp))
        } else {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(48.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(fallback, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
