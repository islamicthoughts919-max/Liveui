package com.example.ui.screens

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
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sort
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
    showSearchAndFilters: Boolean = true,
    emptyTitle: String = "No matching channels",
    emptyMessage: String = "Try clearing one or more filters or enabling the Unknown option.",
    modifier: Modifier = Modifier
) {
    var showFilterPanel by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }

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
                                imageVector = Icons.Rounded.Sort,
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
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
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

        // Result count bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "$title (${channels.size})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = filters.sortOrder.label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
            )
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
                items(channels, key = { it.channelKey }) { channel ->
                    ChannelCard(
                        channel = channel,
                        onClick = { onPlayChannel(channel, channels) },
                        onToggleFavourite = { onToggleFavourite(channel) },
                        onLongClick = { onChannelLongClick(channel) },
                        compact = true
                    )
                }
            }
        }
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
