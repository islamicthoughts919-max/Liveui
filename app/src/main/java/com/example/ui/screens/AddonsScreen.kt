package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.AddonEntity
import com.example.data.db.ChannelEntity
import com.example.ui.components.EmptyStateView
import com.example.ui.components.MetadataPill
import java.text.DateFormat
import java.util.Date

@Composable
fun AddonsScreen(
    addons: List<AddonEntity>,
    removedCandidates: List<ChannelEntity>,
    refreshingAddonId: String?,
    onAddAddon: () -> Unit,
    onRefreshAddon: (AddonEntity) -> Unit,
    onRemoveAddon: (AddonEntity) -> Unit,
    onKeepRemoved: (List<String>) -> Unit,
    onDeleteRemoved: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingDelete by remember { mutableStateOf<AddonEntity?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Connected Add-ons", style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = "${addons.size} Stremio source(s) configured",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = onAddAddon,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("add_addon_button")
            ) {
                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add")
            }
        }

        if (addons.isEmpty()) {
            EmptyStateView(
                title = "No add-ons connected",
                message = "Connect a compatible Stremio Live TV add-on manifest URL to import channels.",
                icon = Icons.Rounded.Extension,
                actionLabel = "Connect Add-on",
                onAction = onAddAddon
            )
            return@Column
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Prompt user when channels disappear during refresh — never silently wipe them
            if (removedCandidates.isNotEmpty()) {
                item(key = "removed_candidates_banner") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.WarningAmber, null, tint = MaterialTheme.colorScheme.tertiary)
                                Text(
                                    text = "${removedCandidates.size} channel(s) missing from latest sync",
                                    style = MaterialTheme.typography.titleSmall
                                )
                            }
                            Text(
                                text = "Choose whether to keep these channels in your library or remove them.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = { onKeepRemoved(removedCandidates.map { it.channelKey }) },
                                    shape = RoundedCornerShape(10.dp)
                                ) { Text("Keep All") }
                                Button(
                                    onClick = onDeleteRemoved,
                                    shape = RoundedCornerShape(10.dp)
                                ) { Text("Remove Missing") }
                            }
                        }
                    }
                }
            }

            items(addons, key = { it.addonId }) { addon ->
                AddonCard(
                    addon = addon,
                    isRefreshing = refreshingAddonId == addon.addonId,
                    onRefresh = { onRefreshAddon(addon) },
                    onRemove = { pendingDelete = addon }
                )
            }
        }
    }

    pendingDelete?.let { addon ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Remove ${addon.displayName}?") },
            text = {
                Text("This will remove the add-on and its ${addon.channelCount} imported channel(s) from this device.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRemoveAddon(addon)
                        pendingDelete = null
                    }
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddonCard(
    addon: AddonEntity,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onRemove: () -> Unit
) {
    val isOffline = addon.lastSyncStatus.equals("Offline", true) || addon.lastError != null
    val lastSyncLabel = addon.lastSyncTimeMs?.let {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it))
    } ?: "Never"

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (isOffline) MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("addon_card_${addon.addonId}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (isOffline) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                    contentDescription = addon.lastSyncStatus,
                    tint = if (isOffline) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = addon.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "v${addon.version} • ${addon.lastSyncStatus}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isOffline) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                    )
                }
                if (addon.isHttps) {
                    MetadataPill(
                        text = "HTTPS",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.secondary
                    )
                } else {
                    MetadataPill(
                        text = "HTTP",
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.tertiary
                    )
                }
            }

            Text(
                text = addon.manifestUrl,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MetadataPill(text = "${addon.channelCount} channels", containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.primary)
                MetadataPill(text = "${addon.catalogsCount} catalog(s)")
                if (addon.supportsMeta) MetadataPill(text = "Meta")
                if (addon.supportsEpg) MetadataPill(text = "EPG")
            }

            Text(
                text = "Last synced: $lastSyncLabel",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
            )

            addon.lastError?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onRefresh,
                    enabled = !isRefreshing,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    } else {
                        Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(if (isRefreshing) "Refreshing…" else "Refresh")
                }
                OutlinedButton(
                    onClick = onRemove,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Rounded.DeleteOutline, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Remove")
                }
            }
        }
    }
}
