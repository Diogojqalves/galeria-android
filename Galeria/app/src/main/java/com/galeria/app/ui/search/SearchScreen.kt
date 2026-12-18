package com.galeria.app.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galeria.app.data.monthLabel
import com.galeria.app.ui.AppNavigator
import com.galeria.app.ui.GalleryViewModel
import com.galeria.app.ui.LocalSnackbar
import com.galeria.app.ui.PhotoSource
import com.galeria.app.ui.addRecentSearch
import com.galeria.app.ui.clearRecentSearches
import com.galeria.app.ui.components.EmptyState
import com.galeria.app.ui.components.LoadingState
import com.galeria.app.ui.components.PhotoGrid
import com.galeria.app.ui.components.PruneSelection
import com.galeria.app.ui.components.SelectionBottomBar
import com.galeria.app.ui.components.SelectionTopBar
import com.galeria.app.ui.components.LocalToday
import com.galeria.app.ui.components.rememberFlatLabel
import com.galeria.app.ui.components.rememberSelection
import com.galeria.app.ui.components.rememberSelectionActions
import com.galeria.app.ui.removeRecentSearch
import kotlinx.coroutines.delay

/** "Pesquisa": local search by file/album name, month/year (pt-PT), vídeos, capturas, favoritos. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(vm: GalleryViewModel, navigator: AppNavigator) {
    var query by rememberSaveable { mutableStateOf("") }
    // Debounced query that drives the results.
    var effective by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(query) {
        if (query.isBlank()) { effective = ""; return@LaunchedEffect }
        delay(250)
        effective = query.trim()
    }
    val results by remember(effective) { vm.photosFor(PhotoSource.Search(effective)) }.collectAsStateWithLifecycle(null)
    val prefs by vm.organizePrefs.collectAsStateWithLifecycle()
    val columns by vm.gridColumns.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { if (query.isEmpty()) runCatching { focus.requestFocus() } }

    var selection by rememberSelection()
    val list = if (effective.isEmpty()) emptyList() else results.orEmpty()
    val selecting = selection.isNotEmpty()
    BackHandler(enabled = selecting) { selection = emptySet() }
    val selectionActions = rememberSelectionActions(vm, list, selection, { selection = selection - it })
    PruneSelection(results, selection) { selection = it }

    fun submit(q: String) {
        query = q
        effective = q.trim()
        if (q.isNotBlank()) vm.addRecentSearch(q.trim())
        focusManager.clearFocus()
    }

    Scaffold(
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
                Surface(tonalElevation = 2.dp) {
                    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = navigator::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar") }
                        TextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text("Pesquisar fotos, álbuns, datas…") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { submit(query) }),
                            trailingIcon = {
                                if (query.isNotEmpty()) {
                                    IconButton(onClick = { query = ""; runCatching { focus.requestFocus() } }) {
                                        Icon(Icons.Outlined.Close, contentDescription = "Limpar")
                                    }
                                }
                            },
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                            modifier = Modifier.weight(1f).focusRequester(focus),
                        )
                    }
                }
            }
        },
        bottomBar = { if (selecting) SelectionBottomBar(selectionActions) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when {
                effective.isEmpty() -> Suggestions(
                    recent = prefs.recentSearches,
                    onPick = ::submit,
                    onRemove = { vm.removeRecentSearch(it) },
                    onClear = { vm.clearRecentSearches() },
                )
                results == null -> LoadingState()
                list.isEmpty() -> EmptyState(
                    title = "Sem resultados",
                    message = "Nada encontrado para \"$effective\". Experimente um nome, um álbum, um mês ou um ano.",
                    icon = Icons.Outlined.SearchOff,
                )
                else -> {
                    Text(
                        if (list.size == 1) "1 resultado" else "${list.size} resultados",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    PhotoGrid(
                        photos = list,
                        columns = columns,
                        selection = selection,
                        onSelectionChange = { selection = it },
                        onOpen = { photo, _ ->
                            vm.addRecentSearch(effective)
                            navigator.viewer(PhotoSource.Search(effective), photo.id)
                        },
                        onColumnsChange = vm::setGridColumns,
                        flatLabel = rememberFlatLabel(prefs.photoSort),
                        contentPadding = PaddingValues(bottom = 8.dp),
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Suggestions(recent: List<String>, onPick: (String) -> Unit, onRemove: (String) -> Unit, onClear: () -> Unit) {
    val today = LocalToday.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("Sugestões", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))
        FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val thisMonth = monthLabel(today.year, today.monthValue).substringBefore(" de ").lowercase()
            listOf("Favoritos", "Vídeos", "Capturas de ecrã", "$thisMonth ${today.year}", "${today.year - 1}").forEach { s ->
                AssistChip(onClick = { onPick(s) }, label = { Text(s) })
            }
        }
        if (recent.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Pesquisas recentes", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f))
                TextButton(onClick = onClear) { Text("Limpar") }
            }
            recent.forEach { q ->
                ListItem(
                    headlineContent = { Text(q) },
                    leadingContent = { Icon(Icons.Outlined.History, contentDescription = null) },
                    trailingContent = {
                        IconButton(onClick = { onRemove(q) }) { Icon(Icons.Outlined.Close, contentDescription = "Remover \"$q\"") }
                    },
                    modifier = Modifier.clickable { onPick(q) },
                )
            }
        }
    }
}
