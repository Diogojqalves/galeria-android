package com.galeria.app.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoAlbum
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PhotoAlbum
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.TopAppBar
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galeria.app.ui.AppNavigator
import com.galeria.app.ui.GalleryViewModel
import com.galeria.app.ui.setAlbumSort
import com.galeria.app.ui.setPhotoSort
import com.galeria.app.ui.LocalSnackbar
import com.galeria.app.ui.albums.AlbumsTab
import com.galeria.app.ui.components.CreateAlbumDialog
import com.galeria.app.ui.components.FilterSheet
import com.galeria.app.ui.components.SelectionBottomBar
import com.galeria.app.ui.components.SelectionTopBar
import com.galeria.app.ui.components.PruneSelection
import com.galeria.app.ui.components.rememberSelection
import com.galeria.app.ui.components.rememberSelectionActions
import com.galeria.app.ui.gallery.GalleryTab
import com.galeria.app.ui.permission.MediaAccess
import com.galeria.app.ui.permission.MediaPermissionState

private enum class Tab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    Images("Imagens", Icons.Outlined.Image, Icons.Filled.Image),
    Albums("Álbuns", Icons.Outlined.PhotoAlbum, Icons.Filled.PhotoAlbum),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: GalleryViewModel, navigator: AppNavigator, permission: MediaPermissionState) {
    var tabIndex by rememberSaveable { mutableStateOf(0) }
    val tab = Tab.entries[tabIndex]
    var selection by rememberSelection()
    var showFilter by rememberSaveable { mutableStateOf(false) }
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var showSort by rememberSaveable { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    val photos by vm.filteredPhotos.collectAsStateWithLifecycle()
    val allPhotos by vm.allPhotos.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val volumes by vm.volumes.collectAsStateWithLifecycle()
    val allAlbums by vm.allAlbums.collectAsStateWithLifecycle()

    val selecting = tab == Tab.Images && selection.isNotEmpty()
    BackHandler(enabled = selecting) { selection = emptySet() }
    BackHandler(enabled = !selecting && tab != Tab.Images) { tabIndex = 0 }

    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val imagesBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    val albumsBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    val behavior = if (tab == Tab.Images) imagesBehavior else albumsBehavior

    val list = photos.orEmpty()
    val selectionActions = rememberSelectionActions(vm, list, selection, onProcessed = { selection = selection - it })
    PruneSelection(photos, selection) { selection = it }

    // When the filter changes, go back to the top (and expand the title to show the new count).
    val gridState = rememberLazyGridState()
    var lastFilter by rememberSaveable { mutableStateOf(filter.toString()) }
    LaunchedEffect(filter) {
        if (filter.toString() != lastFilter) {
            lastFilter = filter.toString()
            gridState.scrollToItem(0)
            imagesBehavior.state.heightOffset = 0f
            imagesBehavior.state.contentOffset = 0f
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(behavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(LocalSnackbar.current) },
        topBar = {
            if (selecting) {
                SelectionTopBar(
                    count = selection.size,
                    allSelected = selection.size == list.size,
                    onClose = { selection = emptySet() },
                    onToggleAll = { selection = if (selection.size == list.size) emptySet() else list.map { it.id }.toSet() },
                )
            } else {
                val title: @Composable () -> Unit = {
                        Column {
                            Text(tab.label)
                            val subtitle = when (tab) {
                                Tab.Images -> photos?.let { remember(it) { com.galeria.app.data.countLabel(it) } }
                                Tab.Albums -> null
                            }
                            if (subtitle != null && behavior.state.collapsedFraction < 0.5f) {
                                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                }
                val barActions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
                        if (tab == Tab.Albums) {
                            IconButton(onClick = { showCreate = true }) { Icon(Icons.Outlined.Add, contentDescription = "Criar álbum") }
                        }
                        IconButton(onClick = navigator::search) {
                            Icon(Icons.Outlined.Search, contentDescription = "Pesquisar")
                        }
                        IconButton(onClick = { showFilter = true }) {
                            BadgedBox(badge = { if (filter.isActive) Badge() }) {
                                Icon(Icons.Outlined.FilterList, contentDescription = "Filtrar")
                            }
                        }
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Outlined.MoreVert, contentDescription = "Mais opções") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            if (tab == Tab.Images && list.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("Selecionar") },
                                    onClick = { menuOpen = false; selection = setOf(list.first().id) },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Ordenar por") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Sort, null) },
                                onClick = { menuOpen = false; showSort = true },
                            )
                            if (tab == Tab.Images && list.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("Apresentação") },
                                    leadingIcon = { Icon(Icons.Outlined.Slideshow, null) },
                                    onClick = { menuOpen = false; navigator.slideshow(com.galeria.app.ui.PhotoSource.All, list.first().id) },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Reciclagem") },
                                leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                                onClick = { menuOpen = false; navigator.trash() },
                            )
                            DropdownMenuItem(
                                text = { Text("Definições") },
                                leadingIcon = { Icon(Icons.Outlined.Settings, null) },
                                onClick = { menuOpen = false; navigator.settings() },
                            )
                        }
                }
                // Landscape: a compact pinned bar so the grid keeps most of the short height.
                if (landscape) TopAppBar(title = title, actions = barActions)
                else LargeTopAppBar(title = title, actions = barActions, scrollBehavior = behavior)
            }
        },
        bottomBar = {
            if (selecting) {
                SelectionBottomBar(selectionActions)
            } else if (!landscape) {
                NavigationBar {
                    Tab.entries.forEachIndexed { index, t ->
                        NavigationBarItem(
                            selected = tabIndex == index,
                            onClick = { tabIndex = index },
                            icon = { Icon(if (tabIndex == index) t.selectedIcon else t.icon, contentDescription = null) },
                            label = { Text(t.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Row(Modifier.fillMaxSize().padding(padding)) {
        if (landscape && !selecting) {
            NavigationRail {
                Tab.entries.forEachIndexed { index, t ->
                    NavigationRailItem(
                        selected = tabIndex == index,
                        onClick = { tabIndex = index },
                        icon = { Icon(if (tabIndex == index) t.selectedIcon else t.icon, contentDescription = null) },
                        label = { Text(t.label) },
                    )
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxSize()) {
            if (permission.access == MediaAccess.PARTIAL) {
                LimitedAccessBanner(onManage = permission.request)
            }
            when (tab) {
                Tab.Images -> GalleryTab(
                    vm = vm,
                    photos = photos,
                    filter = filter,
                    selection = selection,
                    onSelectionChange = { selection = it },
                    navigator = navigator,
                    gridState = gridState,
                    modifier = Modifier.weight(1f),
                )
                Tab.Albums -> AlbumsTab(
                    vm = vm,
                    navigator = navigator,
                    filter = filter,
                    onCreateAlbum = { showCreate = true },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        }
    }

    if (showFilter) {
        FilterSheet(
            filter = filter,
            volumes = volumes,
            photosForMonths = allPhotos.orEmpty(),
            onChange = vm::setFilter,
            onDismiss = { showFilter = false },
            showDate = tab == Tab.Images,
        )
    }
    if (showSort) {
        val organize by vm.organizePrefs.collectAsStateWithLifecycle()
        if (tab == Tab.Images) {
            com.galeria.app.ui.components.PhotoSortSheet(
                sort = organize.photoSort,
                onChange = { vm.setPhotoSort(it) },
                onDismiss = { showSort = false },
            )
        } else {
            com.galeria.app.ui.components.AlbumSortSheet(
                sort = organize.albumSort,
                onChange = { vm.setAlbumSort(it); showSort = false },
                onEditOrder = { showSort = false; navigator.albumOrder() },
                onDismiss = { showSort = false },
            )
        }
    }
    if (showCreate) {
        CreateAlbumDialog(
            volumes = volumes,
            existingAlbums = allAlbums,
            onDismiss = { showCreate = false },
            onCreate = { album ->
                showCreate = false
                vm.createPendingAlbum(album)
                navigator.picker(album.key)
            },
        )
    }
}

@Composable
private fun LimitedAccessBanner(onManage: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.width(12.dp))
            Text(
                "Acesso limitado: só são mostradas as fotos que escolheu.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onManage) { Text("Gerir") }
        }
    }
}
