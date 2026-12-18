package com.galeria.app.ui.external

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel

/** Activity-scoped holder of one ViewModelStore per edit session (survives rotation, cleared on close). */
class EditSessionStores : ViewModel() {
    private val stores = HashMap<Int, ViewModelStore>()
    fun store(id: Int): ViewModelStore = stores.getOrPut(id) { ViewModelStore() }
    fun end(id: Int) { stores.remove(id)?.clear() }
    override fun onCleared() { stores.values.forEach { it.clear() }; stores.clear() }
}

private class SessionOwner(
    override val viewModelStore: ViewModelStore,
    app: Application,
) : ViewModelStoreOwner, HasDefaultViewModelProviderFactory {
    override val defaultViewModelProviderFactory: ViewModelProvider.Factory =
        ViewModelProvider.AndroidViewModelFactory.getInstance(app)
    override val defaultViewModelCreationExtras: CreationExtras =
        MutableCreationExtras().apply { set(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY, app) }
}

/**
 * Runs [content] with its own ViewModelStore for session [id], so each "Editar" starts a fresh editor
 * (its ViewModel is keyed by uri and would otherwise keep the finished state of the previous session).
 * Call [EditSessionStores.end] when the session closes.
 */
@Composable
fun EditSession(id: Int, stores: EditSessionStores, content: @Composable () -> Unit) {
    val app = LocalContext.current.applicationContext as Application
    val owner = remember(id, stores) { SessionOwner(stores.store(id), app) }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { content() }
}

@Composable
fun rememberEditSessionStores(): EditSessionStores = viewModel()
