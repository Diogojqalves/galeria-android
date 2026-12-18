package com.galeria.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoAlbum
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.galeria.app.data.thumbnail
import com.galeria.app.ui.AppNavigator
import com.galeria.app.ui.GalleryViewModel
import com.galeria.app.ui.components.BackTopBar
import com.galeria.app.ui.setAlbumHidden

/** "Álbuns ocultos": a switch per album. Hidden albums disappear from Imagens and Álbuns (no .nomedia). */
@Composable
fun HiddenAlbumsScreen(vm: GalleryViewModel, navigator: AppNavigator) {
    val albums by vm.allAlbums.collectAsStateWithLifecycle()
    val prefs by vm.organizePrefs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Scaffold(topBar = { BackTopBar(title = "Álbuns ocultos", subtitle = "Ative para ocultar o álbum", onBack = navigator::back) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item {
                Text(
                    "Os álbuns ocultos deixam de aparecer em Imagens e Álbuns desta app. Os ficheiros não são alterados " +
                        "e continuam visíveis noutras apps.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
            items(albums, key = { it.key }) { album ->
                val hidden = album.key in prefs.hiddenAlbums
                ListItem(
                    headlineContent = { Text(album.name) },
                    supportingContent = {
                        Text(
                            buildString {
                                append(if (album.count == 1) "1 item" else "${album.count} itens")
                                if (album.isOnSd) append(" · Cartão SD")
                                append(" · ").append(album.relativePath.trimEnd('/'))
                            },
                        )
                    },
                    leadingContent = {
                        Box(
                            Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            val cover = album.cover
                            if (cover != null) {
                                AsyncImage(
                                    model = remember(cover.id) { ImageRequest.Builder(context).data(cover.thumbnail()).size(160).build() },
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else Icon(Icons.Outlined.PhotoAlbum, contentDescription = null)
                        }
                    },
                    trailingContent = { Switch(checked = hidden, onCheckedChange = { vm.setAlbumHidden(album.key, it) }) },
                    modifier = Modifier.clickable { vm.setAlbumHidden(album.key, !hidden) },
                )
            }
        }
    }
}
