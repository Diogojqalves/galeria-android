package com.galeria.app.ui

import android.net.Uri
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galeria.app.ui.components.LocalToday
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.galeria.app.editor.PhotoEditorScreen
import com.galeria.app.ui.albums.AlbumDetailScreen
import com.galeria.app.ui.albums.PhotoPickerScreen
import com.galeria.app.ui.main.MainScreen
import com.galeria.app.ui.permission.MediaAccess
import com.galeria.app.ui.permission.PermissionScreen
import com.galeria.app.ui.permission.missingLaterPermissions
import com.galeria.app.ui.permission.rememberMediaPermissionState
import com.galeria.app.ui.settings.SettingsScreen
import com.galeria.app.ui.trash.TrashScreen
import com.galeria.app.ui.viewer.ViewerScreen

/** Route helpers. Arguments are Uri-encoded so album keys / content uris survive as one path segment. */
object Routes {
    const val MAIN = "main"
    const val ALBUM = "album/{key}"
    const val PICKER = "picker/{key}"
    const val VIEWER = "viewer/{source}/{photoId}"
    const val EDITOR = "editor/{encodedUri}"
    const val VIDEO_TRIM = "videotrim/{encodedUri}"
    const val TRASH = "trash"
    const val SETTINGS = "settings"
    const val FAVORITES = "favorites"
    const val SEARCH = "search"
    const val SLIDESHOW = "slideshow/{source}/{photoId}"
    const val HIDDEN_ALBUMS = "hiddenAlbums"
    const val ALBUM_ORDER = "albumOrder"

    /** savedStateHandle key used by the editor to hand back the saved copy's uri. */
    const val EDITED_URI = "editedUri"

    /** savedStateHandle key used by the slideshow to report the photo it stopped on. */
    const val SLIDESHOW_PHOTO = "slideshowPhoto"

    fun album(key: String) = "album/${Uri.encode(key)}"
    fun picker(key: String) = "picker/${Uri.encode(key)}"
    fun viewer(source: PhotoSource, photoId: Long) = "viewer/${Uri.encode(source.encode())}/$photoId"
    fun editor(uri: Uri) = "editor/${Uri.encode(uri.toString())}"
    fun videoTrim(uri: Uri) = "videotrim/${Uri.encode(uri.toString())}"
    fun slideshow(source: PhotoSource, photoId: Long) = "slideshow/${Uri.encode(source.encode())}/$photoId"
}

/** Navigation actions passed to screens (keeps NavController out of composables' signatures). */
class AppNavigator(private val nav: NavHostController) {
    /** Never pops the start destination (a double back / swipe would leave a blank screen). */
    fun back() {
        if (nav.previousBackStackEntry != null) {
            nav.popBackStack()
        }
    }
    fun album(key: String) = nav.navigate(Routes.album(key)) { launchSingleTop = true }
    fun picker(key: String) = nav.navigate(Routes.picker(key)) { launchSingleTop = true }
    fun viewer(source: PhotoSource, photoId: Long) = nav.navigate(Routes.viewer(source, photoId)) { launchSingleTop = true }
    fun editor(uri: Uri) = nav.navigate(Routes.editor(uri)) { launchSingleTop = true }
    fun videoTrim(uri: Uri) = nav.navigate(Routes.videoTrim(uri)) { launchSingleTop = true }
    fun trash() = nav.navigate(Routes.TRASH) { launchSingleTop = true }
    fun settings() = nav.navigate(Routes.SETTINGS) { launchSingleTop = true }
    fun favorites() = nav.navigate(Routes.FAVORITES) { launchSingleTop = true }
    fun search() = nav.navigate(Routes.SEARCH) { launchSingleTop = true }
    fun slideshow(source: PhotoSource, photoId: Long) = nav.navigate(Routes.slideshow(source, photoId)) { launchSingleTop = true }
    /** Stops the slideshow and tells the viewer below which photo was showing. */
    fun slideshowDone(photoId: Long?) {
        if (photoId != null) nav.previousBackStackEntry?.savedStateHandle?.set(Routes.SLIDESHOW_PHOTO, photoId)
        back()
    }
    fun hiddenAlbums() = nav.navigate(Routes.HIDDEN_ALBUMS) { launchSingleTop = true }
    fun albumOrder() = nav.navigate(Routes.ALBUM_ORDER) { launchSingleTop = true }

    /** After renaming an album, replace its detail screen with the renamed one. */
    fun replaceAlbum(key: String) {
        if (nav.currentDestination?.route != Routes.ALBUM) return
        nav.popBackStack()
        nav.navigate(Routes.album(key)) { launchSingleTop = true }
    }

    /** After adding photos to a newly created album, show that album instead of the picker. */
    fun pickerDone(key: String) {
        nav.popBackStack()
        if (nav.currentDestination?.route != Routes.ALBUM) nav.navigate(Routes.album(key)) { launchSingleTop = true }
    }
}

/** Navigation decodes path arguments once; decode again only if still percent-encoded. */
private fun String.decodedArg(): String =
    if (contains("%2F", ignoreCase = true) || contains("%7C", ignoreCase = true) || contains("%3A", ignoreCase = true)) {
        Uri.decode(this)
    } else this

@Composable
fun GaleriaApp(vm: GalleryViewModel = viewModel()) {
    val permission = rememberMediaPermissionState(onChanged = { vm.onPermissionChanged(it != MediaAccess.DENIED) })
    LaunchedEffect(permission.access) { vm.onPermissionChanged(permission.access != MediaAccess.DENIED) }
    // Older grants (before ACCESS_MEDIA_LOCATION was requested): ask once for location access too.
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(permission.access) {
        val prefs = context.getSharedPreferences("galeria_flags", android.content.Context.MODE_PRIVATE)
        if (permission.access == MediaAccess.FULL && missingLaterPermissions(context) && !prefs.getBoolean("asked_perms_v2", false)) {
            prefs.edit().putBoolean("asked_perms_v2", true).apply()
            permission.request()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.setForeground(true) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.setForeground(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onAppResumed(forceReload = permission.access == MediaAccess.PARTIAL) }

    if (permission.access == MediaAccess.DENIED) {
        PermissionScreen(permission)
        return
    }

    val snackbar = remember { SnackbarHostState() }
    val actions = rememberMediaActions(vm)
    ConsentHost(vm)
    ShareHost(actions, vm)
    LaunchedEffect(vm) {
        vm.messages.collect { m ->
            // Launch so a long-lived snackbar doesn't block the next message's collection.
            launch {
                val result = snackbar.showSnackbar(m.text, actionLabel = m.actionLabel, duration = SnackbarDuration.Short)
                if (result == SnackbarResult.ActionPerformed) m.onAction?.invoke()
            }
        }
    }
    val today by vm.today.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val navigator = remember(navController) { AppNavigator(navController) }

    CompositionLocalProvider(
        LocalMediaActions provides actions,
        LocalSnackbar provides snackbar,
        LocalToday provides today,
    ) {
        NavHost(
            navController = navController,
            startDestination = Routes.MAIN,
            enterTransition = { fadeIn() },
            exitTransition = { fadeOut() },
        ) {
            composable(Routes.MAIN) {
                MainScreen(vm, navigator, permission)
            }
            composable(Routes.ALBUM, arguments = listOf(navArgument("key") { type = NavType.StringType })) { entry ->
                val key = entry.arguments?.getString("key").orEmpty().decodedArg()
                AlbumDetailScreen(vm, navigator, key)
            }
            composable(Routes.PICKER, arguments = listOf(navArgument("key") { type = NavType.StringType })) { entry ->
                val key = entry.arguments?.getString("key").orEmpty().decodedArg()
                PhotoPickerScreen(vm, navigator, key)
            }
            composable(
                Routes.VIEWER,
                arguments = listOf(
                    navArgument("source") { type = NavType.StringType },
                    navArgument("photoId") { type = NavType.LongType },
                ),
            ) { entry ->
                val source = PhotoSource.decode(entry.arguments?.getString("source").orEmpty().decodedArg())
                val photoId = entry.arguments?.getLong("photoId") ?: 0L
                val editedUri = entry.savedStateHandle.getStateFlow<String?>(Routes.EDITED_URI, null)
                ViewerScreen(
                    vm = vm,
                    navigator = navigator,
                    source = source,
                    initialPhotoId = photoId,
                    editedUri = editedUri,
                    onEditedUriConsumed = { entry.savedStateHandle[Routes.EDITED_URI] = null },
                    slideshowResult = entry.savedStateHandle.getStateFlow<Long?>(Routes.SLIDESHOW_PHOTO, null),
                    onSlideshowResultConsumed = { entry.savedStateHandle[Routes.SLIDESHOW_PHOTO] = null },
                )
            }
            composable(Routes.EDITOR, arguments = listOf(navArgument("encodedUri") { type = NavType.StringType })) { entry ->
                val uri = Uri.parse(entry.arguments?.getString("encodedUri").orEmpty().decodedArg())
                PhotoEditorScreen(imageUri = uri) { saved ->
                    // Ignore repeated callbacks once we already left the editor.
                    if (!entry.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@PhotoEditorScreen
                    if (saved != null) {
                        navController.previousBackStackEntry?.savedStateHandle?.set(Routes.EDITED_URI, saved.toString())
                        vm.refresh()
                    }
                    navController.popBackStack()
                }
            }
            composable(Routes.VIDEO_TRIM, arguments = listOf(navArgument("encodedUri") { type = NavType.StringType })) { entry ->
                val uri = Uri.parse(entry.arguments?.getString("encodedUri").orEmpty().decodedArg())
                com.galeria.app.video.VideoTrimScreen(videoUri = uri) { saved ->
                    if (!entry.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@VideoTrimScreen
                    if (saved != null) {
                        // Same hand-back as the editor: the viewer jumps to the new copy.
                        navController.previousBackStackEntry?.savedStateHandle?.set(Routes.EDITED_URI, saved.toString())
                        vm.refresh()
                    }
                    navController.popBackStack()
                }
            }
            composable(Routes.TRASH) { TrashScreen(vm, navigator) }
            composable(Routes.SETTINGS) { SettingsScreen(vm, navigator) }
            composable(Routes.FAVORITES) { com.galeria.app.ui.albums.FavoritesScreen(vm, navigator) }
            composable(Routes.SEARCH) { com.galeria.app.ui.search.SearchScreen(vm, navigator) }
            composable(Routes.HIDDEN_ALBUMS) { com.galeria.app.ui.settings.HiddenAlbumsScreen(vm, navigator) }
            composable(Routes.ALBUM_ORDER) { com.galeria.app.ui.albums.AlbumOrderScreen(vm, navigator) }
            composable(
                Routes.SLIDESHOW,
                arguments = listOf(
                    navArgument("source") { type = NavType.StringType },
                    navArgument("photoId") { type = NavType.LongType },
                ),
            ) { entry ->
                val source = PhotoSource.decode(entry.arguments?.getString("source").orEmpty().decodedArg())
                com.galeria.app.ui.viewer.SlideshowScreen(vm, navigator, source, entry.arguments?.getLong("photoId") ?: 0L)
            }
        }
    }
}
