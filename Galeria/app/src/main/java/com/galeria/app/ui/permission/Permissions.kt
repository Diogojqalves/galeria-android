package com.galeria.app.ui.permission

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

enum class MediaAccess { FULL, PARTIAL, DENIED }

/** Runtime permissions that grant reading images on this Android version. */
fun readPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
    )
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
    )
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

/**
 * Everything requested in the single permission dialog: read access plus ACCESS_MEDIA_LOCATION
 * (only granted together with read access; needed for unredacted EXIF GPS).
 */
fun mediaPermissions(): Array<String> = readPermissions() + Manifest.permission.ACCESS_MEDIA_LOCATION

fun hasMediaLocation(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED

fun currentMediaAccess(context: Context): MediaAccess {
    fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
    return when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && granted(Manifest.permission.READ_MEDIA_IMAGES) -> MediaAccess.FULL
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> MediaAccess.PARTIAL
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && granted(Manifest.permission.READ_EXTERNAL_STORAGE) -> MediaAccess.FULL
        else -> MediaAccess.DENIED
    }
}

/** State holder for the media permission; re-checked on every resume (partial grants can change). */
class MediaPermissionState(
    val access: MediaAccess,
    /** True after a denial where the system will no longer show the dialog. */
    val permanentlyDenied: Boolean,
    val request: () -> Unit,
    val openAppSettings: () -> Unit,
)

private fun Context.findActivity(): Activity? {
    var c = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

@Composable
fun rememberMediaPermissionState(onChanged: (MediaAccess) -> Unit): MediaPermissionState {
    val context = LocalContext.current
    var access by remember { mutableStateOf(currentMediaAccess(context)) }
    var askedOnce by rememberSaveable { mutableStateOf(false) }
    var permanentlyDenied by rememberSaveable { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        askedOnce = true
        access = currentMediaAccess(context)
        val activity = context.findActivity()
        permanentlyDenied = access == MediaAccess.DENIED && activity != null &&
            readPermissions().none { p -> activity.shouldShowRequestPermissionRationale(p) }
        onChanged(access)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        access = currentMediaAccess(context)
        onChanged(access)
    }
    return MediaPermissionState(
        access = access,
        permanentlyDenied = permanentlyDenied && askedOnce,
        request = { launcher.launch(mediaPermissions()) },
        openAppSettings = {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        },
    )
}

@Composable
fun PermissionScreen(state: MediaPermissionState) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Outlined.PhotoLibrary,
                contentDescription = null,
                modifier = Modifier.size(96.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(24.dp))
            Text("Bem-vindo à Galeria", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(
                "Para mostrar as suas fotos, vídeos e álbuns, da memória interna e do cartão SD, a Galeria precisa de " +
                    "acesso às fotos e vídeos do dispositivo. As fotos nunca saem do telemóvel.",
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(32.dp))
            if (state.permanentlyDenied) {
                Text(
                    "O acesso foi recusado. Ative a permissão \"Fotos e vídeos\" nas definições da app.",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = state.openAppSettings, modifier = Modifier.height(48.dp)) { Text("Abrir definições") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = state.request, modifier = Modifier.height(48.dp)) { Text("Tentar novamente") }
            } else {
                Button(onClick = state.request, modifier = Modifier.height(48.dp)) { Text("Permitir acesso") }
            }
        }
    }
}

/** Permissions added after the first release (video, unredacted location) that older grants may lack. */
fun missingLaterPermissions(context: Context): Boolean {
    val noVideo = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) != PackageManager.PERMISSION_GRANTED
    return noVideo || !hasMediaLocation(context)
}
