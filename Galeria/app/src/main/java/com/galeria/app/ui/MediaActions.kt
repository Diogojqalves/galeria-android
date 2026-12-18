package com.galeria.app.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galeria.app.data.AlbumTarget
import com.galeria.app.data.Photo

val LocalMediaActions = staticCompositionLocalOf<MediaActions> { error("MediaActions not provided") }
val LocalSnackbar = staticCompositionLocalOf<SnackbarHostState> { error("SnackbarHostState not provided") }

/**
 * Launches the consent dialog requested by the ViewModel and reports the answer back. The launched
 * id is saved so a recreated activity doesn't launch it twice; the result is still delivered to the
 * re-registered launcher.
 */
@Composable
fun ConsentHost(vm: GalleryViewModel) {
    val request by vm.consent.collectAsStateWithLifecycle()
    var launchedId by rememberSaveable { mutableLongStateOf(0L) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.onConsentResult(launchedId, it.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(request) {
        val r = request ?: return@LaunchedEffect
        if (r.id == launchedId) return@LaunchedEffect
        launchedId = r.id
        try {
            launcher.launch(IntentSenderRequest.Builder(r.intent).build())
        } catch (e: ActivityNotFoundException) {
            Log.w("ConsentHost", "Cannot launch consent", e)
            vm.onConsentResult(r.id, false)
        }
    }
}

/**
 * User-facing photo operations. Everything except sharing runs in the ViewModel, so it survives
 * configuration changes. Callbacks receive the ids that were actually processed.
 */
class MediaActions(private val context: Context, private val vm: GalleryViewModel) {

    /** Items waiting in the share sheet (shown by [ShareHost]). */
    var shareRequest by mutableStateOf<List<Photo>?>(null)
        private set

    /** Opens the app's share sheet for photos and/or videos. */
    fun share(photos: List<Photo>) {
        if (photos.isNotEmpty()) shareRequest = photos
    }

    fun dismissShare() {
        shareRequest = null
    }

    fun trash(photos: List<Photo>, onDone: (Set<Long>) -> Unit = {}) = vm.trash(photos, onDone)
    fun restore(photos: List<Photo>, onDone: (Set<Long>) -> Unit = {}) = vm.restore(photos, onDone)
    fun deleteForever(photos: List<Photo>, onDone: (Set<Long>) -> Unit = {}) = vm.deleteForever(photos, onDone)
    fun copy(photos: List<Photo>, target: AlbumTarget, onDone: (Set<Long>) -> Unit = {}) = vm.copy(photos, target, onDone)
    fun move(photos: List<Photo>, target: AlbumTarget, onDone: (Set<Long>) -> Unit = {}) = vm.move(photos, target, onDone)
    fun message(text: String) = vm.showMessage(text)
}

/** Shows the share sheet whenever [MediaActions.share] was called. Place once at the app root. */
@Composable
fun ShareHost(actions: MediaActions, vm: GalleryViewModel) {
    val items = actions.shareRequest ?: return
    com.galeria.app.ui.share.ShareSheet(items = items, onDismiss = actions::dismissShare, onMessage = { vm.showMessage(it) })
}

@Composable
fun rememberMediaActions(vm: GalleryViewModel): MediaActions {
    val context = LocalContext.current
    return remember(vm, context) { MediaActions(context, vm) }
}
