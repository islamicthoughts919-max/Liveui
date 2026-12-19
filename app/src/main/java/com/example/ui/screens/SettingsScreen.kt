package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.Coil
import com.example.R
import com.example.data.prefs.AspectRatioMode
import com.example.data.prefs.UserPreferences
import com.example.ui.BroadcastScanState

@OptIn(ExperimentalLayoutApi::class, coil.annotation.ExperimentalCoilApi::class)
@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    addonCount: Int,
    bouquetCount: Int,
    channelCount: Int,
    reviewCount: Int,
    hiddenCount: Int,
    scanState: BroadcastScanState,
    onManageAddons: () -> Unit,
    onOpenBouquets: () -> Unit,
    onRefreshAll: () -> Unit,
    onRunBroadcastScan: () -> Unit,
    onConsolidateDuplicates: () -> Unit,
    onOpenReviewCenter: () -> Unit,
    onOpenHiddenChannels: () -> Unit,
    onDefaultQualityChange: (String) -> Unit,
    onAspectRatioChange: (AspectRatioMode) -> Unit,
    onAutoPlayNextChange: (Boolean) -> Unit,
    onRememberLastChange: (Boolean) -> Unit,
    onIncludeUnknownChange: (Boolean) -> Unit,
    onAutoEnrichChange: (Boolean) -> Unit,
    onConfirmMediumChange: (Boolean) -> Unit,
    onOnlyAllowedLanguagesChange: (Boolean) -> Unit,
    onClearRecent: () -> Unit,
    onCacheCleared: () -> Unit,
    onResetAllData: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showResetConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            SettingsSectionTitle("Add-ons & Catalogue")
            Spacer(Modifier.height(8.dp))
            SettingsCard {
                SettingsActionRow(
                    title = "Manage add-ons",
                    subtitle = "$addonCount add-on(s) • $channelCount channel(s)",
                    icon = Icons.Rounded.Extension,
                    onClick = onManageAddons
                )
                SettingsActionRow(
                    title = "Browse bouquets",
                    subtitle = "$bouquetCount source bouquet(s) discovered from manifests",
                    icon = Icons.Rounded.Layers,
                    onClick = onOpenBouquets
                )
                SettingsActionRow(
                    title = "Refresh channel catalogue",
                    subtitle = "Preserves favourites & confirmed classifications",
                    icon = Icons.Rounded.Refresh,
                    onClick = onRefreshAll
                )
                val scanSubtitle = when (scanState) {
                    is BroadcastScanState.Scanning -> scanState.status
                    is BroadcastScanState.Completed -> "Last scan: ${scanState.result.matchedCount}/${scanState.result.scannedCount} mapped (${scanState.result.indianMatchedCount} Indian)"
                    BroadcastScanState.Idle -> "Scan all channels (India #1 priority) & assign country, language, category"
                }
                SettingsActionRow(
                    title = "Official broadcast mapping engine",
                    subtitle = scanSubtitle,
                    icon = Icons.Rounded.AutoAwesome,
                    onClick = onRunBroadcastScan
                )
                if (scanState is BroadcastScanState.Scanning) {
                    val frac = if (scanState.total > 0) scanState.done.toFloat() / scanState.total.toFloat() else 0f
                    LinearProgressIndicator(
                        progress = { frac.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
                SettingsActionRow(
                    title = "Combine duplicate channels",
                    subtitle = "Optional manual action — channels are kept separate by default",
                    icon = Icons.AutoMirrored.Rounded.MergeType,
                    onClick = onConsolidateDuplicates
                )
                SettingsActionRow(
                    title = "Manual channel classification",
                    subtitle = if (reviewCount > 0) "$reviewCount channel(s) awaiting review" else "Review or verify channel tags",
                    icon = Icons.Rounded.RateReview,
                    onClick = onOpenReviewCenter
                )
            }
        }

        item {
            SettingsSectionTitle("Classification Preferences")
            Spacer(Modifier.height(8.dp))
            SettingsCard {
                SettingsToggleRow(
                    title = "Only Telugu, Hindi & English",
                    subtitle = "Off by default so all channels load initially. Turn on to hide/exclude other languages.",
                    checked = preferences.onlyTeluguHindiEnglish,
                    onCheckedChange = onOnlyAllowedLanguagesChange
                )
                SettingsToggleRow(
                    title = "Auto-enrich missing metadata",
                    subtitle = "Query the add-on's meta resource during sync when available.",
                    checked = preferences.autoEnrichMetadata,
                    onCheckedChange = onAutoEnrichChange
                )
                SettingsToggleRow(
                    title = "Require confirmation for medium confidence",
                    subtitle = "Keep uncertain channels in Review Required instead of auto-assigning.",
                    checked = preferences.requireConfirmationForMediumConfidence,
                    onCheckedChange = onConfirmMediumChange
                )
                SettingsToggleRow(
                    title = "Include Unknown in confirmed filters",
                    subtitle = "Default filter behavior when browsing by country, language, or quality.",
                    checked = preferences.includeUnknownInFilters,
                    onCheckedChange = onIncludeUnknownChange
                )
            }
        }

        item {
            SettingsSectionTitle("Player Settings")
            Spacer(Modifier.height(8.dp))
            SettingsCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Default video quality preference", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Auto", "UHD / 4K", "FHD", "HD", "SD").forEach { q ->
                            FilterChip(
                                selected = preferences.defaultQualityPreference == q,
                                onClick = { onDefaultQualityChange(q) },
                                label = { Text(q) }
                            )
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Text("Default aspect ratio", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AspectRatioMode.entries.forEach { mode ->
                            FilterChip(
                                selected = preferences.aspectRatioMode == mode,
                                onClick = { onAspectRatioChange(mode) },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                }
                SettingsToggleRow(
                    title = "Auto-play next channel",
                    subtitle = "Automatically advance when a live stream finishes cleanly.",
                    checked = preferences.autoPlayNextChannel,
                    onCheckedChange = onAutoPlayNextChange
                )
                SettingsToggleRow(
                    title = "Remember last channel",
                    subtitle = "Track your last watched channel locally for quick resume.",
                    checked = preferences.rememberLastChannel,
                    onCheckedChange = onRememberLastChange
                )
            }
        }

        item {
            SettingsSectionTitle("Storage & Privacy")
            Spacer(Modifier.height(8.dp))
            SettingsCard {
                SettingsActionRow(
                    title = "Hidden channels",
                    subtitle = if (hiddenCount > 0) "$hiddenCount hidden channel(s) — tap to restore or delete" else "No hidden channels (long-press any channel to hide)",
                    icon = Icons.Rounded.VisibilityOff,
                    onClick = onOpenHiddenChannels
                )
                SettingsActionRow(
                    title = "Clear recently watched",
                    subtitle = "Removes your local watch history strip from Home",
                    icon = Icons.Rounded.History,
                    onClick = onClearRecent
                )
                SettingsActionRow(
                    title = "Clear image cache",
                    subtitle = "Clears cached channel logos from memory and disk",
                    icon = Icons.Rounded.CleaningServices,
                    onClick = {
                        val imageLoader = Coil.imageLoader(context)
                        imageLoader.memoryCache?.clear()
                        imageLoader.diskCache?.clear()
                        onCacheCleared()
                    }
                )
                SettingsActionRow(
                    title = "Reset application data",
                    subtitle = "Deletes all connected add-ons, channels, favourites, and preferences",
                    icon = Icons.Rounded.DeleteForever,
                    destructive = true,
                    onClick = { showResetConfirm = true }
                )
            }
        }

        item {
            SettingsSectionTitle("About")
            Spacer(Modifier.height(8.dp))
            SettingsCard {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.primary)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Live TV — v1.0", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = stringResource(R.string.about_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "No viewing telemetry or analytics are transmitted to any add-on.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Reset all application data?") },
            text = {
                Text("All connected add-ons, imported channels, favourites, watch history, and manual classifications will be permanently deleted.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        onResetAllData()
                    }
                ) { Text("Reset Everything") }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingsSectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column { content() }
    }
}

@Composable
private fun SettingsActionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    destructive: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
