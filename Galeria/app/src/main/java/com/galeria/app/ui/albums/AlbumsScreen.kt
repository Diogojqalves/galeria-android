package com.galeria.app.ui.albums

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.PhotoAlbum
import androidx.compose.material.icons.outlined.SdCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.galeria.app.data.Album
import com.galeria.app.data.MediaFilter
import com.galeria.app.data.MediaThumbnail
import com.galeria.app.data.thumbnail
import com.galeria.app.ui.AppNavigator
import com.galeria.app.ui.GalleryViewModel
import com.galeria.app.ui.components.ActiveFilterChips
import com.galeria.app.ui.components.EmptyState
import com.galeria.app.ui.components.LoadingState

private fun itens(n: Int) = if (n == 1) "1 item" else "$n itens"

/** "Álbuns" tab: 2-column grid (Câmara / Capturas first), pending albums, and the Reciclagem tile. */
@Composable
fun AlbumsTab(
    vm: GalleryViewModel,
    navigator: AppNavigator,
    filter: MediaFilter,
    onCreateAlbum: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val albums by vm.albums.collectAsStateWithLifecycle()
    val trash by vm.trash.collectAsStateWithLifecycle()
    val favorites by remember(vm) { vm.photosFor(com.galeria.app.ui.PhotoSource.Favorites) }.collectAsStateWithLifecycle(null)
    Column(modifier.fillMaxSize()) {
        // Only the storage part of the filter applies to the album list.
        ActiveFilterChips(MediaFilter(storage = filter.storage), { vm.setFilter(filter.copy(storage = it.storage)) })
        val list = albums
        when {
            list == null -> LoadingState()
            else -> LazyVerticalGrid(
                // 2 columns on the phone in portrait, more in landscape.
                columns = GridCells.Adaptive(minSize = 160.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (list.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        EmptyState(
                            title = "Sem álbuns",
                            message = "Crie um álbum para organizar as suas fotos.",
                            icon = Icons.Outlined.PhotoAlbum,
                            modifier = Modifier.height(320.dp),
                            action = { OutlinedButton(onClick = onCreateAlbum) { Text("Criar álbum") } },
                        )
                    }
                }
                item(key = "__favorites") {
                    val fav = favorites.orEmpty()
                    if (fav.isEmpty()) {
                        SpecialTile(
                            title = "Favoritos",
                            subtitle = itens(0),
                            icon = Icons.Outlined.FavoriteBorder,
                            onClick = navigator::favorites,
                        )
                    } else {
                        AlbumTile(
                            Album(
                                key = "__favorites", name = "Favoritos", volumeName = "", relativePath = "",
                                count = fav.size, cover = fav.first(), isOnSd = false, isPending = false,
                            ),
                            onClick = navigator::favorites,
                        )
                    }
                }
                items(list, key = { it.key }) { album ->
                    AlbumTile(album, onClick = { navigator.album(album.key) })
                }
                item(key = "__trash") {
                    SpecialTile(
                        title = "Reciclagem",
                        subtitle = trash?.let { itens(it.size) } ?: "",
                        icon = Icons.Outlined.Delete,
                        onClick = navigator::trash,
                    )
                }
            }
        }
    }
}

@Composable
private fun AlbumTile(album: Album, onClick: () -> Unit) {
    val context = LocalContext.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClickLabel = "Abrir álbum", onClick = onClick),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            val cover = album.cover
            if (cover != null) {
                val request = remember(cover.id) {
                    ImageRequest.Builder(context).data(cover.thumbnail()).size(512).build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Outlined.AddPhotoAlternate,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (album.isOnSd) {
                Icon(
                    Icons.Outlined.SdCard,
                    contentDescription = "Cartão SD",
                    tint = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .background(Color.Black.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                        .padding(3.dp)
                        .size(16.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            album.name,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Text(
            if (album.isOnSd) "${itens(album.count)} · Cartão SD" else itens(album.count),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun SpecialTile(title: String, subtitle: String, icon: ImageVector, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Spacer(Modifier.height(8.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 4.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        )
    }
}
