package com.galeria.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.SdCard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.galeria.app.data.DateFilter
import com.galeria.app.data.MediaFilter
import com.galeria.app.data.MediaKind
import com.galeria.app.data.Photo
import com.galeria.app.data.StorageSource
import com.galeria.app.data.VolumeInfo
import com.galeria.app.data.availableMonths
import com.galeria.app.data.label
import com.galeria.app.data.monthLabel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Chips under the top bar showing active filters; each can be cleared. */
@Composable
fun ActiveFilterChips(filter: MediaFilter, onChange: (MediaFilter) -> Unit, modifier: Modifier = Modifier) {
    if (!filter.isActive) return
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (filter.storage != StorageSource.ALL) {
            InputChip(
                selected = true,
                onClick = { onChange(filter.copy(storage = StorageSource.ALL)) },
                label = { Text(filter.storage.label()) },
                leadingIcon = {
                    Icon(
                        if (filter.storage == StorageSource.SD_CARD) Icons.Outlined.SdCard else Icons.Outlined.PhoneAndroid,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Remover filtro", modifier = Modifier.size(18.dp)) },
            )
        }
        if (filter.kind != MediaKind.ALL) {
            InputChip(
                selected = true,
                onClick = { onChange(filter.copy(kind = MediaKind.ALL)) },
                label = { Text(filter.kind.label()) },
                leadingIcon = {
                    Icon(
                        if (filter.kind == MediaKind.VIDEOS) Icons.Outlined.Videocam else Icons.Outlined.Image,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Remover filtro", modifier = Modifier.size(18.dp)) },
            )
        }
        if (filter.date != DateFilter.All) {
            InputChip(
                selected = true,
                onClick = { onChange(filter.copy(date = DateFilter.All)) },
                label = { Text(filter.date.label()) },
                leadingIcon = { Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Remover filtro", modifier = Modifier.size(18.dp)) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FilterSheet(
    filter: MediaFilter,
    volumes: List<VolumeInfo>,
    photosForMonths: List<Photo>,
    onChange: (MediaFilter) -> Unit,
    onDismiss: () -> Unit,
    showDate: Boolean = true,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showMonthPicker by remember { mutableStateOf(false) }
    var showRangePicker by remember { mutableStateOf(false) }
    val sdVolumes = volumes.filter { it.isSdCard }
    val hasSd = sdVolumes.isNotEmpty()

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Filtrar", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (filter.isActive) TextButton(onClick = { onChange(MediaFilter()) }) { Text("Limpar") }
            }
            Spacer(Modifier.height(12.dp))
            Text("Armazenamento", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StorageSource.entries.forEach { src ->
                    val enabled = src != StorageSource.SD_CARD || hasSd
                    FilterChip(
                        selected = filter.storage == src,
                        enabled = enabled || filter.storage == src,
                        onClick = { onChange(filter.copy(storage = src)) },
                        label = { Text(src.label()) },
                        leadingIcon = when (src) {
                            StorageSource.INTERNAL -> ({ Icon(Icons.Outlined.PhoneAndroid, null, Modifier.size(FilterChipDefaults.IconSize)) })
                            StorageSource.SD_CARD -> ({ Icon(Icons.Outlined.SdCard, null, Modifier.size(FilterChipDefaults.IconSize)) })
                            StorageSource.ALL -> if (filter.storage == src) ({ Icon(Icons.Filled.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }) else null
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
            Text(
                if (hasSd) "Cartão SD: " + sdVolumes.joinToString { it.description } else "Nenhum cartão SD inserido",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Type and date apply to photo lists (not to the album list).
            if (showDate) {
            Spacer(Modifier.height(20.dp))
            Text("Tipo", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MediaKind.entries.forEach { k ->
                    FilterChip(
                        selected = filter.kind == k,
                        onClick = { onChange(filter.copy(kind = k)) },
                        label = { Text(k.label()) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
            }

            if (showDate) {
                Spacer(Modifier.height(20.dp))
                Text("Data", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                val presets = listOf(DateFilter.All, DateFilter.Today, DateFilter.Last7Days, DateFilter.Last30Days, DateFilter.ThisYear)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { d ->
                        FilterChip(
                            selected = filter.date == d,
                            onClick = { onChange(filter.copy(date = d)) },
                            label = { Text(d.label()) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                    FilterChip(
                        selected = filter.date is DateFilter.YearMonth,
                        onClick = { showMonthPicker = true },
                        label = { Text((filter.date as? DateFilter.YearMonth)?.label() ?: "Mês…") },
                        leadingIcon = { Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(FilterChipDefaults.IconSize)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    FilterChip(
                        selected = filter.date is DateFilter.Range,
                        onClick = { showRangePicker = true },
                        label = { Text((filter.date as? DateFilter.Range)?.label() ?: "Intervalo…") },
                        leadingIcon = { Icon(Icons.Outlined.DateRange, null, Modifier.size(FilterChipDefaults.IconSize)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }
    }

    if (showMonthPicker) {
        val months = remember(photosForMonths) { availableMonths(photosForMonths) }
        AlertDialog(
            onDismissRequest = { showMonthPicker = false },
            title = { Text("Escolher mês") },
            text = {
                if (months.isEmpty()) Text("Sem fotos")
                else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(months, key = { it.first * 100 + it.second }) { (y, m, count) ->
                        val selected = filter.date == DateFilter.YearMonth(y, m)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable {
                                    onChange(filter.copy(date = DateFilter.YearMonth(y, m)))
                                    showMonthPicker = false
                                }
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                monthLabel(y, m),
                                modifier = Modifier.weight(1f),
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                            Text("$count", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showMonthPicker = false }) { Text("Fechar") } },
        )
    }

    if (showRangePicker) {
        val initial = filter.date as? DateFilter.Range
        val state = rememberDateRangePickerState(
            initialSelectedStartDateMillis = initial?.let { LocalDate.ofEpochDay(it.startEpochDay).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() },
            initialSelectedEndDateMillis = initial?.let { LocalDate.ofEpochDay(it.endEpochDay).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() },
        )
        DatePickerDialog(
            onDismissRequest = { showRangePicker = false },
            confirmButton = {
                TextButton(
                    enabled = state.selectedStartDateMillis != null,
                    onClick = {
                        // The picker reports UTC midnight of the chosen calendar days.
                        val start = Instant.ofEpochMilli(state.selectedStartDateMillis!!).atZone(ZoneOffset.UTC).toLocalDate()
                        val end = state.selectedEndDateMillis
                            ?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() } ?: start
                        onChange(filter.copy(date = DateFilter.Range(start.toEpochDay(), end.toEpochDay())))
                        showRangePicker = false
                    },
                ) { Text("Aplicar") }
            },
            dismissButton = { TextButton(onClick = { showRangePicker = false }) { Text("Cancelar") } },
        ) {
            DateRangePicker(
                state = state,
                title = { Text("Escolher intervalo", modifier = Modifier.padding(start = 24.dp, top = 16.dp)) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}
