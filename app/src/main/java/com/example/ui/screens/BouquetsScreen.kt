package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.db.BouquetEntity
import com.example.ui.components.EmptyStateView
import com.example.ui.theme.glassBorderBrush

/**
 * Sleek numbered Bouquets browser styled cleanly to match the requested layout:
 *
 * BOUQUETS (119)
 * 01   Clown IPTV (tv) · India       26
 * 02   Clown IPTV (tv) · United...   39
 * ...
 */
@Composable
fun BouquetsScreen(
    bouquets: List<BouquetEntity>,
    selectedBouquetKey: String?,
    onSelectBouquet: (BouquetEntity) -> Unit,
    onDeleteBouquet: (BouquetEntity) -> Unit = {},
    onDeleteBouquets: (List<BouquetEntity>) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var pendingDelete by remember { mutableStateOf<BouquetEntity?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedKeys by remember { mutableStateOf(emptySet<String>()) }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }

    BackHandler(enabled = selectionMode) {
        selectionMode = false
        selectedKeys = emptySet()
    }

    val selectedBouquets = remember(bouquets, selectedKeys) {
        bouquets.filter { it.bouquetKey in selectedKeys }
    }

    if (bouquets.isEmpty()) {
        EmptyStateView(
            title = "No bouquets discovered",
            message = "Connect or refresh a Stremio Live TV add-on to list every source bouquet declared in its manifest.",
            icon = Icons.Rounded.Layers,
            modifier = modifier
        )
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (selectionMode) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.68f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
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
                        modifier = Modifier.testTag("cancel_bouquet_multi_select_button")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cancel bouquet selection")
                    }
                    Text(
                        text = "${selectedBouquets.size} selected",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            selectedKeys = if (selectedBouquets.size == bouquets.size) {
                                emptySet()
                            } else {
                                bouquets.map { it.bouquetKey }.toSet()
                            }
                        },
                        modifier = Modifier.testTag("select_all_bouquets_button")
                    ) {
                        Text(if (selectedBouquets.size == bouquets.size && bouquets.isNotEmpty()) "None" else "All")
                    }
                    IconButton(
                        onClick = { if (selectedBouquets.isNotEmpty()) showBulkDeleteConfirm = true },
                        enabled = selectedBouquets.isNotEmpty(),
                        modifier = Modifier.testTag("bulk_delete_bouquets_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete selected bouquets",
                            tint = if (selectedBouquets.isNotEmpty()) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "BOUQUETS (${bouquets.size})",
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 2.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        selectionMode = true
                        selectedKeys = emptySet()
                    },
                    modifier = Modifier.testTag("toggle_bouquet_multi_select_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Checklist,
                        contentDescription = "Select multiple bouquets",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
            thickness = 1.dp
        )

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(
                items = bouquets,
                key = { _, b -> b.bouquetKey },
                contentType = { _, _ -> "bouquet_row" }
            ) { index, bouquet ->
                val isChecked = bouquet.bouquetKey in selectedKeys
                BouquetRow(
                    number = index + 1,
                    bouquet = bouquet,
                    selected = if (selectionMode) isChecked else bouquet.bouquetKey == selectedBouquetKey,
                    selectionMode = selectionMode,
                    isChecked = isChecked,
                    onClick = {
                        if (selectionMode) {
                            selectedKeys = if (isChecked) {
                                selectedKeys - bouquet.bouquetKey
                            } else {
                                selectedKeys + bouquet.bouquetKey
                            }
                        } else {
                            onSelectBouquet(bouquet)
                        }
                    },
                    onDeleteClick = { pendingDelete = bouquet }
                )
            }
        }
    }

    pendingDelete?.let { bouquet ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete full bouquet?") },
            text = {
                Text(
                    "Delete '${bouquet.displayName}' and all channels exclusive to it? Channels that also exist in other bouquets will be kept. Refreshing the add-on may re-import it."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDelete = null
                        onDeleteBouquet(bouquet)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_delete_bouquet_button")
                ) {
                    Text("Delete Bouquet")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showBulkDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBulkDeleteConfirm = false },
            title = { Text("Delete ${selectedBouquets.size} bouquet(s)?") },
            text = {
                Text(
                    "Delete the selected ${selectedBouquets.size} bouquet(s) and all channels exclusive to them? Channels that also exist in remaining bouquets will be kept. Refreshing the add-on may re-import them."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBulkDeleteConfirm = false
                        onDeleteBouquets(selectedBouquets)
                        selectionMode = false
                        selectedKeys = emptySet()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_bulk_delete_bouquets_button")
                ) {
                    Text("Delete Selected")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun BouquetRow(
    number: Int,
    bouquet: BouquetEntity,
    selected: Boolean,
    selectionMode: Boolean,
    isChecked: Boolean,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val numText = number.toString().padStart(2, '0')
    val bg = when {
        selected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        focused -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> Color.Transparent
    }
    val border = when {
        focused -> MaterialTheme.colorScheme.primary
        selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(if (focused || selected) 2.dp else 0.dp, border, RoundedCornerShape(14.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp)
            .testTag("bouquet_row_${bouquet.orderIndex}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (selectionMode) {
            Checkbox(
                checked = isChecked,
                onCheckedChange = null
            )
        } else {
            Text(
                text = numText,
                style = MaterialTheme.typography.titleSmall,
                fontFamily = FontFamily.Monospace,
                color = if (bouquet.isIndiaPriority || selected || focused) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                },
                modifier = Modifier.width(30.dp)
            )
        }

        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = bouquet.displayName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (bouquet.isIndiaPriority || selected) FontWeight.SemiBold else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (bouquet.isIndiaPriority) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = "IN",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
        }

        Text(
            text = bouquet.channelCount.toString(),
            style = MaterialTheme.typography.titleSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (!selectionMode) {
            IconButton(
                onClick = onDeleteClick,
                modifier = Modifier.testTag("delete_bouquet_${bouquet.orderIndex}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete bouquet ${bouquet.displayName}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                )
            }
        }
    }
}
