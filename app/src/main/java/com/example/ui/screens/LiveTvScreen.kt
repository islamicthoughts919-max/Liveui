package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.db.ChannelEntity
import com.example.ui.ChannelFilterState
import com.example.ui.ChannelSortOrder
import com.example.ui.LiveTvUiState
import com.example.ui.components.ChannelCard
import com.example.ui.components.EmptyStateView
import com.example.ui.theme.glassBorderBrush
import androidx.compose.foundation.border

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveTvScreen(
    title: String,
    state: LiveTvUiState,
    channels: List<ChannelEntity>,
    filters: ChannelFilterState,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onUpdateFilters: ((ChannelFilterState) -> ChannelFilterState) -> Unit,
    onClearFilters: () -> Unit,
    onPlayChannel: (ChannelEntity, List<ChannelEntity>) -> Unit,
    onToggleFavourite: (ChannelEntity) -> Unit,
    onChannelLongClick: (ChannelEntity) -> Unit = {},
    onHideChannels: (List<ChannelEntity>) -> Unit = {},
    onDeleteChannels: (List<ChannelEntity>) -> Unit = {},
    onDeleteCurrentBouquet: ((bouquetKey: String, bouquetLabel: String) -> Unit)? = null,
    showSearchAndFilters: Boolean = true,
    emptyTitle: String = "No matching channels",
    emptyMessage: String = "Try clearing one or more filters or enabling the Unknown option.",
    modifier: Modifier = Modifier
) {
    var showFilterPanel by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedKeys by remember { mutableStateOf(emptySet<String>()) }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }
    var showBouquetDeleteConfirm by remember { mutableStateOf(false) }

    BackHandler(enabled = selectionMode) {
        selectionMode = false
        selectedKeys = emptySet()
    }

    val selectedChannels = remember(channels, selectedKeys) {
        channels.filter { it.channelKey in selectedKeys }
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (showSearchAndFilters) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onSearchChange,
                        placeholder = { Text("Search name, country, language, genre…") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(Icons.Rounded.Clear, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("channel_search_input")
                    )

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (showFilterPanel || filters.activeFilterCount > 0)
                            MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        IconButton(
                            onClick = { showFilterPanel = !showFilterPanel },
                            modifier = Modifier.testTag("toggle_filters_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FilterList,
                                contentDescription = "Filters",
                                tint = if (filters.activeFilterCount > 0)
                                    MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = "Sort channels",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            ChannelSortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = order.label,
                                            color = if (filters.sortOrder == order)
                                                MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    onClick = {
                                        onUpdateFilters { it.copy(sortOrder = order) }
                                        showSortMenu = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Active filter chips summary
                if (filters.activeFilterCount > 0 && !showFilterPanel) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        filters.bouquetKey?.let {
                            FilterChip(
                                selected = true,
                                onClick = { onUpdateFilters { it.copy(bouquetKey = null, bouquetLabel = null) } },
                                label = { Text(filters.bouquetLabel ?: "Bouquet") },
                                trailingIcon = { Icon(Icons.Rounded.Clear, null, Modifier.size(14.dp)) }
                            )
                        }
                        filters.country?.let { c ->
                            FilterChip(
                                selected = true,
                                onClick = { onUpdateFilters { it.copy(country = null) } },
                                label = { Text("Country: $c") },
                                trailingIcon = { Icon(Icons.Rounded.Clear, null, Modifier.size(14.dp)) }
                            )
                        }
                        filters.language?.let { l ->
                            FilterChip(
                                selected = true,
                                onClick = { onUpdateFilters { it.copy(language = null) } },
                                label = { Text("Language: $l") },
                                trailingIcon = { Icon(Icons.Rounded.Clear, null, Modifier.size(14.dp)) }
                            )
                        }
                        filters.quality?.let { q ->
                            FilterChip(
                                selected = true,
                                onClick = { onUpdateFilters { it.copy(quality = null) } },
                                label = { Text("Quality: $q") },
                                trailingIcon = { Icon(Icons.Rounded.Clear, null, Modifier.size(14.dp)) }
                            )
                        }
                        filters.genre?.let { g ->
                            FilterChip(
                                selected = true,
                                onClick = { onUpdateFilters { it.copy(genre = null) } },
                                label = { Text("Genre: $g") },
                                trailingIcon = { Icon(Icons.Rounded.Clear, null, Modifier.size(14.dp)) }
                            )
                        }
                        TextButton(onClick = onClearFilters) {
                            Text("Clear all")
                        }
                    }
                }

                // Expandable combined filter sheet
                AnimatedVisibility(visible = showFilterPanel) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, glassBorderBrush(topAlpha = 0.24f, accentAlpha = 0.16f), RoundedCornerShape(18.dp))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Combined Filters", style = MaterialTheme.typography.titleSmall)
                                TextButton(onClick = onClearFilters) { Text("Reset") }
                            }

                            FilterChipGroup(
                                label = "Country",
                                options = state.countryCounts.map { it.first },
                                selected = filters.country,
                                onSelect = { sel -> onUpdateFilters { it.copy(country = if (it.country == sel) null else sel) } }
                            )
                            FilterChipGroup(
                                label = "Language",
                                options = state.languageCounts.map { it.first },
                                selected = filters.language,
                                onSelect = { sel -> onUpdateFilters { it.copy(language = if (it.language == sel) null else sel) } }
                            )
                            FilterChipGroup(
                                label = "Quality",
                                options = listOf("UHD / 4K", "FHD", "HD", "SD", "Unknown"),
                                selected = filters.quality,
                                onSelect = { sel -> onUpdateFilters { it.copy(quality = if (it.quality == sel) null else sel) } }
                            )
                            if (state.genreCounts.isNotEmpty()) {
                                FilterChipGroup(
                                    label = "Genre",
                                    options = state.genreCounts.map { it.first },
                                    selected = filters.genre,
                                    onSelect = { sel -> onUpdateFilters { it.copy(genre = if (it.genre == sel) null else sel) } }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Include unclassified (Unknown)",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        text = "Off by default so confirmed filters stay accurate.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = filters.includeUnknown,
                                    onCheckedChange = { checked ->
                                        onUpdateFilters { it.copy(includeUnknown = checked) }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Result count bar with Multi-Select toggle & Full Bouquet Delete option
        if (selectionMode) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.68f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .border(
                        width = 1.dp,
                        brush = glassBorderBrush(accent = MaterialTheme.colorScheme.primary, topAlpha = 0.34f, accentAlpha = 0.30f),
                        shape = RoundedCornerShape(16.dp)
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            selectionMode = false
                            selectedKeys = emptySet()
                        },
                        modifier = Modifier.testTag("cancel_multi_select_button")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cancel selection")
                    }
                    Text(
                        text = "${selectedChannels.size} selected",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            selectedKeys = if (selectedChannels.size == channels.size) {
                                emptySet()
                            } else {
                                channels.map { it.channelKey }.toSet()
                            }
                        },
                        modifier = Modifier.testTag("select_all_channels_button")
                    ) {
                        Text(if (selectedChannels.size == channels.size && channels.isNotEmpty()) "None" else "All")
                    }
                    IconButton(
                        onClick = {
                            if (selectedChannels.isNotEmpty()) {
                                onHideChannels(selectedChannels)
                                selectionMode = false
                                selectedKeys = emptySet()
                            }
                        },
                        enabled = selectedChannels.isNotEmpty(),
                        modifier = Modifier.testTag("bulk_hide_channels_button")
                    ) {
                        Icon(
                            Icons.Rounded.VisibilityOff,
                            contentDescription = "Hide selected channels",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = { if (selectedChannels.isNotEmpty()) showBulkDeleteConfirm = true },
                        enabled = selectedChannels.isNotEmpty(),
                        modifier = Modifier.testTag("bulk_delete_channels_button")
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete selected channels",
                            tint = if (selectedChannels.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$title (${channels.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    Text(
                        text = filters.sortOrder.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
                if (filters.bouquetKey != null && onDeleteCurrentBouquet != null) {
                    IconButton(
                        onClick = { showBouquetDeleteConfirm = true },
                        modifier = Modifier.testTag("delete_current_bouquet_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Delete full bouquet",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
                if (channels.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            selectionMode = true
                            selectedKeys = emptySet()
                        },
                        modifier = Modifier.testTag("toggle_multi_select_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Checklist,
                            contentDescription = "Select multiple channels",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        if (channels.isEmpty()) {
            EmptyStateView(
                title = emptyTitle,
                message = emptyMessage,
                icon = Icons.Rounded.LiveTv,
                actionLabel = if (filters.activeFilterCount > 0 || searchQuery.isNotBlank()) "Clear Filters" else null,
                onAction = {
                    onSearchChange("")
                    onClearFilters()
                }
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 165.dp),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(
                    items = channels,
                    key = { it.channelKey },
                    contentType = { "channel_card" }
                ) { channel ->
                    val isSelected = channel.channelKey in selectedKeys
                    ChannelCard(
                        channel = channel,
                        onClick = {
                            if (selectionMode) {
                                selectedKeys = if (isSelected) {
                                    selectedKeys - channel.channelKey
                                } else {
                                    selectedKeys + channel.channelKey
                                }
                            } else {
                                onPlayChannel(channel, channels)
                            }
                        },
                        onToggleFavourite = { onToggleFavourite(channel) },
                        onLongClick = {
                            if (selectionMode) {
                                selectedKeys = if (isSelected) {
                                    selectedKeys - channel.channelKey
                                } else {
                                    selectedKeys + channel.channelKey
                                }
                            } else {
                                onChannelLongClick(channel)
                            }
                        },
                        selectionMode = selectionMode,
                        isSelected = isSelected,
                        compact = true
                    )
                }
            }
        }
    }

    if (showBulkDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBulkDeleteConfirm = false },
            title = { Text("Delete ${selectedChannels.size} channel(s)?") },
            text = {
                Text("This removes the selected channels and their saved sources from your library. Use Hide instead if you want them to stay hidden after add-on refreshes.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBulkDeleteConfirm = false
                        onDeleteChannels(selectedChannels)
                        selectionMode = false
                        selectedKeys = emptySet()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_bulk_delete_button")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            showBulkDeleteConfirm = false
                            onHideChannels(selectedChannels)
                            selectionMode = false
                            selectedKeys = emptySet()
                        }
                    ) {
                        Text("Hide Instead")
                    }
                    TextButton(onClick = { showBulkDeleteConfirm = false }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }

    if (showBouquetDeleteConfirm && filters.bouquetKey != null && onDeleteCurrentBouquet != null) {
        val bKey = filters.bouquetKey
        val bLabel = filters.bouquetLabel ?: title
        AlertDialog(
            onDismissRequest = { showBouquetDeleteConfirm = false },
            title = { Text("Delete full bouquet?") },
            text = {
                Text("Delete '$bLabel' and all channels exclusive to it? Channels that also exist in other bouquets will be kept.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBouquetDeleteConfirm = false
                        onDeleteCurrentBouquet(bKey, bLabel)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Delete Bouquet")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBouquetDeleteConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterChipGroup(
    label: String,
    options: List<String>,
    selected: String?,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.take(18).forEach { opt ->
                val isSelected = selected == opt
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelect(opt) },
                    label = { Text(opt) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
        }
    }
}
