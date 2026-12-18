package com.galeria.app.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.PermMedia
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.SdCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.galeria.app.data.SettingsStore
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galeria.app.ui.AppNavigator
import com.galeria.app.ui.GalleryViewModel
import com.galeria.app.ui.LocalSnackbar
import com.galeria.app.ui.components.BackTopBar

@Composable
fun SettingsScreen(vm: GalleryViewModel, navigator: AppNavigator) {
    val context = LocalContext.current
    val canManage by vm.canManageMedia.collectAsStateWithLifecycle()
    val volumes by vm.volumes.collectAsStateWithLifecycle()
    val columns by vm.gridColumns.collectAsStateWithLifecycle()
    val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val snackbar = LocalSnackbar.current

    fun openManageMedia() {
        if (!supported) return
        val intent = Intent(Settings.ACTION_REQUEST_MANAGE_MEDIA, Uri.parse("package:${context.packageName}"))
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            vm.showMessage("Não foi possível abrir as definições")
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { BackTopBar(title = "Definições", onBack = navigator::back) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            SectionTitle("Confirmações")
            ListItem(
                headlineContent = { Text("Gestão de multimédia") },
                supportingContent = {
                    Text(
                        if (supported) {
                            "Permite mover, eliminar e restaurar fotos sem pedir confirmação de cada vez. " +
                                if (canManage) "Ativo." else "Inativo — toque para ativar nas definições do sistema."
                        } else "Disponível a partir do Android 12.",
                    )
                },
                leadingContent = { Icon(Icons.Outlined.PermMedia, contentDescription = null) },
                trailingContent = { Switch(checked = canManage, onCheckedChange = { openManageMedia() }, enabled = supported) },
                modifier = Modifier.clickable(enabled = supported) { openManageMedia() },
            )
            HorizontalDivider()
            SectionTitle("Grelha")
            ListItem(
                headlineContent = { Text("Colunas na grelha") },
                supportingContent = { Text("Também pode juntar ou afastar dois dedos na grelha.") },
                leadingContent = { Icon(Icons.Outlined.GridView, contentDescription = null) },
            )
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                SettingsStore.COLUMN_STEPS.forEachIndexed { i, n ->
                    SegmentedButton(
                        selected = columns == n,
                        onClick = { vm.setGridColumns(n) },
                        shape = SegmentedButtonDefaults.itemShape(i, SettingsStore.COLUMN_STEPS.size),
                        modifier = Modifier.semantics { contentDescription = "$n colunas" },
                    ) { Text("$n") }
                }
            }
            HorizontalDivider(Modifier.padding(top = 12.dp))
            SectionTitle("Álbuns")
            ListItem(
                headlineContent = { Text("Álbuns ocultos") },
                supportingContent = { Text("Escolha os álbuns a ocultar de Imagens e Álbuns.") },
                leadingContent = { Icon(Icons.Outlined.VisibilityOff, contentDescription = null) },
                modifier = Modifier.clickable { navigator.hiddenAlbums() },
            )
            HorizontalDivider()
            SectionTitle("Armazenamento")
            volumes.forEach { v ->
                ListItem(
                    headlineContent = { Text(if (v.isPrimary) "Memória interna" else "Cartão SD") },
                    supportingContent = { Text(v.description) },
                    leadingContent = {
                        Icon(if (v.isPrimary) Icons.Outlined.PhoneAndroid else Icons.Outlined.SdCard, contentDescription = null)
                    },
                )
            }
            if (volumes.none { it.isSdCard }) {
                ListItem(
                    headlineContent = { Text("Cartão SD") },
                    supportingContent = { Text("Nenhum cartão SD inserido") },
                    leadingContent = { Icon(Icons.Outlined.SdCard, contentDescription = null) },
                )
            }
            HorizontalDivider()
            SectionTitle("Sobre")
            val version = runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            }.getOrNull() ?: "?"
            ListItem(
                headlineContent = { Text("Galeria") },
                supportingContent = { Text("Versão $version") },
                leadingContent = { Icon(Icons.Outlined.Info, contentDescription = null) },
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp),
    )
}
