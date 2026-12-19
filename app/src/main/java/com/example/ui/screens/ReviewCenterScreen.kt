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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import com.example.data.classification.ClassificationEngine
import com.example.data.classification.DuplicateCandidate
import com.example.data.db.ChannelEntity
import com.example.ui.BroadcastScanState
import com.example.ui.components.ChannelLogoBox
import com.example.ui.components.EmptyStateView
import com.example.ui.components.MetadataPill

@Composable
fun ReviewCenterScreen(
    reviewChannels: List<ChannelEntity>,
    duplicateCandidates: List<DuplicateCandidate>,
    scanState: BroadcastScanState,
    onRunBroadcastScan: () -> Unit,
    onConsolidateDuplicates: () -> Unit,
    onConfirm: (channelKey: String, country: String?, language: String?, quality: String?, genres: List<String>?, name: String?) -> Unit,
    onBulkConfirm: (List<ChannelEntity>) -> Unit,
    onLeaveUnclassified: (String) -> Unit,
    onSkip: (String) -> Unit,
    onMergeDuplicate: (DuplicateCandidate) -> Unit,
    onDismissDuplicate: (DuplicateCandidate) -> Unit,
    onPlayChannel: (ChannelEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableStateOf(0) }
    var editingChannel by remember { mutableStateOf<ChannelEntity?>(null) }
    var selectedKeys by remember { mutableStateOf(setOf<String>()) }

    // Bulk confirmation is allowed ONLY when all selected channels share the same clear, reliable evidence.
    val selectedChannels = reviewChannels.filter { it.channelKey in selectedKeys }
    val bulkEligible = selectedChannels.isNotEmpty() && selectedChannels.all { ch ->
        (ch.suggestedCountries.size == 1 || ch.autoCountry != null) ||
            (ch.suggestedLanguages.size == 1 || ch.autoLanguage != null)
    } && selectedChannels.map { it.evidence }.distinct().size == 1

    Column(modifier = modifier.fillMaxSize()) {
        // Dedicated Official Broadcast Mapping Engine card (India #1 priority)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.52f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Official Broadcast Mapping Engine",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Maps all channels (India #1 priority) to official broadcasters using the curated Indian/global database and live IPTV-org registry. Never overwrites your manual edits.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                when (scanState) {
                    is BroadcastScanState.Scanning -> {
                        val frac = if (scanState.total > 0) scanState.done.toFloat() / scanState.total.toFloat() else 0f
                        LinearProgressIndicator(
                            progress = { frac.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "${scanState.done}/${scanState.total} • ${scanState.status}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    is BroadcastScanState.Completed -> {
                        Text(
                            text = "Matched ${scanState.result.matchedCount}/${scanState.result.scannedCount} (${scanState.result.indianMatchedCount} Indian) • ${scanState.result.unmatchedCount} unmatched",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    BroadcastScanState.Idle -> Unit
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onRunBroadcastScan,
                        enabled = scanState !is BroadcastScanState.Scanning,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("run_broadcast_mapper_button")
                    ) {
                        Text(if (scanState is BroadcastScanState.Scanning) "Scanning…" else "Map All Channels")
                    }
                    OutlinedButton(
                        onClick = onConsolidateDuplicates,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Combine Sources")
                    }
                }
            }
        }

        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Needs Review (${reviewChannels.size})") }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Duplicates (${duplicateCandidates.size})") }
            )
        }

        if (selectedTab == 0) {
            if (reviewChannels.isEmpty()) {
                EmptyStateView(
                    title = "All caught up",
                    message = "No channels currently require manual classification confirmation. You can still edit any channel's classification from Settings.",
                    icon = Icons.Rounded.CheckCircle
                )
            } else {
                if (selectedChannels.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${selectedChannels.size} selected",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                if (!bulkEligible) {
                                    Text(
                                        text = "Bulk confirm requires identical clear evidence on selected channels.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    onBulkConfirm(selectedChannels)
                                    selectedKeys = emptySet()
                                },
                                enabled = bulkEligible,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Confirm Selected")
                            }
                        }
                    }
                }

                LazyColumn(
                    contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(reviewChannels, key = { it.channelKey }) { channel ->
                        ReviewChannelCard(
                            channel = channel,
                            checked = channel.channelKey in selectedKeys,
                            onCheckedChange = { checked ->
                                selectedKeys = if (checked) {
                                    selectedKeys + channel.channelKey
                                } else {
                                    selectedKeys - channel.channelKey
                                }
                            },
                            onConfirmSuggested = {
                                onConfirm(
                                    channel.channelKey,
                                    channel.autoCountry ?: channel.suggestedCountries.singleOrNull(),
                                    channel.autoLanguage ?: channel.suggestedLanguages.singleOrNull(),
                                    channel.advertisedQuality ?: channel.suggestedQualities.singleOrNull(),
                                    channel.effectiveGenres.ifEmpty { null },
                                    null
                                )
                            },
                            onEdit = { editingChannel = channel },
                            onLeaveUnclassified = { onLeaveUnclassified(channel.channelKey) },
                            onSkip = { onSkip(channel.channelKey) },
                            onPlay = { onPlayChannel(channel) }
                        )
                    }
                }
            }
        } else {
            if (duplicateCandidates.isEmpty()) {
                EmptyStateView(
                    title = "No duplicate feeds detected",
                    message = "Regional, country, and language variants are preserved separately. Potential duplicates appear only when strong identity evidence matches.",
                    icon = Icons.AutoMirrored.Rounded.MergeType
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(duplicateCandidates, key = { it.pairKey }) { candidate ->
                        DuplicateCard(
                            candidate = candidate,
                            onMerge = { onMergeDuplicate(candidate) },
                            onKeepBoth = { onDismissDuplicate(candidate) }
                        )
                    }
                }
            }
        }
    }

    editingChannel?.let { channel ->
        ChannelClassificationDialog(
            channel = channel,
            onDismiss = { editingChannel = null },
            onSave = { name, c, l, q, g ->
                onConfirm(channel.channelKey, c, l, q, g, name)
                editingChannel = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewChannelCard(
    channel: ChannelEntity,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onConfirmSuggested: () -> Unit,
    onEdit: () -> Unit,
    onLeaveUnclassified: () -> Unit,
    onSkip: () -> Unit,
    onPlay: () -> Unit
) {
    val hasSingleSuggestion =
        (channel.autoCountry != null || channel.suggestedCountries.size == 1) ||
            (channel.autoLanguage != null || channel.suggestedLanguages.size == 1) ||
            (channel.advertisedQuality != null || channel.suggestedQualities.size == 1)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("review_card_${channel.originalId}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Checkbox(checked = checked, onCheckedChange = onCheckedChange)
                ChannelLogoBox(
                    channelName = channel.name,
                    logoUrl = channel.logoUrl,
                    modifier = Modifier.size(54.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = channel.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Confidence: ${channel.overallConfidence} (${channel.confidenceScore}%)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
                IconButton(onClick = onPlay) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Preview channel",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Suggested values
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val cText = channel.autoCountry
                    ?: channel.suggestedCountries.takeIf { it.isNotEmpty() }?.joinToString(" / ")
                    ?: "Unknown"
                val lText = channel.autoLanguage
                    ?: channel.suggestedLanguages.takeIf { it.isNotEmpty() }?.joinToString(" / ")
                    ?: "Unknown"
                val qText = channel.detectedQuality
                    ?: channel.advertisedQuality
                    ?: channel.suggestedQualities.takeIf { it.isNotEmpty() }?.joinToString(" / ")
                    ?: "Unknown"

                MetadataPill(text = "Country: $cText", containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                MetadataPill(text = "Language: $lText", containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                MetadataPill(text = "Quality: $qText", containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
            }

            // Why we are asking
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(16.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = channel.uncertaintyReason ?: "Limited metadata available.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (channel.evidence.isNotBlank()) {
                            Text(
                                text = "Evidence: ${channel.evidence}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Actions
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (hasSingleSuggestion) {
                    Button(
                        onClick = onConfirmSuggested,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        )
                    ) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Confirm")
                    }
                }
                OutlinedButton(
                    onClick = onEdit,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Rounded.Edit, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Edit")
                }
                TextButton(onClick = onLeaveUnclassified) {
                    Text("Leave Unclassified")
                }
                TextButton(onClick = onSkip) {
                    Text("Skip")
                }
            }
        }
    }
}

@Composable
private fun DuplicateCard(
    candidate: DuplicateCandidate,
    onMerge: () -> Unit,
    onKeepBoth: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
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
                Icon(Icons.AutoMirrored.Rounded.MergeType, null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = candidate.confidenceLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = "${candidate.primary.name}  ⇄  ${candidate.secondary.name}",
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                text = candidate.reason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onMerge, shape = RoundedCornerShape(10.dp)) {
                    Text("Merge Feeds")
                }
                OutlinedButton(onClick = onKeepBoth, shape = RoundedCornerShape(10.dp)) {
                    Text("Keep Both Separate")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChannelClassificationDialog(
    channel: ChannelEntity,
    onDismiss: () -> Unit,
    onSave: (name: String, country: String?, language: String?, quality: String?, genres: List<String>?) -> Unit
) {
    var editedName by remember(channel.channelKey) { mutableStateOf(channel.name) }
    var selectedCountry by remember(channel.channelKey) {
        mutableStateOf(
            channel.effectiveCountry
                ?: channel.suggestedCountries.firstOrNull()
                ?: ClassificationEngine.UNKNOWN
        )
    }
    var selectedLanguage by remember(channel.channelKey) {
        mutableStateOf(
            channel.effectiveLanguage
                ?: channel.suggestedLanguages.firstOrNull()
                ?: ClassificationEngine.UNKNOWN
        )
    }
    var selectedQuality by remember(channel.channelKey) {
        mutableStateOf(
            channel.effectiveQuality
                ?: channel.suggestedQualities.firstOrNull()
                ?: ClassificationEngine.UNKNOWN
        )
    }
    var selectedGenres by remember(channel.channelKey) {
        mutableStateOf(channel.effectiveGenres.toSet())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Channel") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                OutlinedTextField(
                    value = editedName,
                    onValueChange = { editedName = it },
                    label = { Text("Channel name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_channel_name_input")
                )

                Text(
                    "Country",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOf(ClassificationEngine.UNKNOWN) + ClassificationEngine.KNOWN_COUNTRIES).forEach { c ->
                        FilterChip(
                            selected = selectedCountry == c,
                            onClick = { selectedCountry = c },
                            label = { Text(c) }
                        )
                    }
                }

                Text(
                    "Language (independent from country)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOf(ClassificationEngine.UNKNOWN) + ClassificationEngine.KNOWN_LANGUAGES).forEach { l ->
                        FilterChip(
                            selected = selectedLanguage == l,
                            onClick = { selectedLanguage = l },
                            label = { Text(l) }
                        )
                    }
                }

                Text(
                    "Video Quality",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOf(ClassificationEngine.UNKNOWN) + ClassificationEngine.QUALITY_CATEGORIES).forEach { q ->
                        FilterChip(
                            selected = selectedQuality == q,
                            onClick = { selectedQuality = q },
                            label = { Text(q) }
                        )
                    }
                }

                Text(
                    "Categories / Genres",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ClassificationEngine.GENRE_CATEGORIES.forEach { g ->
                        val active = g in selectedGenres
                        FilterChip(
                            selected = active,
                            onClick = {
                                selectedGenres = if (active) selectedGenres - g else selectedGenres + g
                            },
                            label = { Text(g) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalName = editedName.trim().ifBlank { channel.name }
                    onSave(
                        finalName,
                        selectedCountry.takeIf { it != ClassificationEngine.UNKNOWN },
                        selectedLanguage.takeIf { it != ClassificationEngine.UNKNOWN },
                        selectedQuality.takeIf { it != ClassificationEngine.UNKNOWN },
                        selectedGenres.toList()
                    )
                },
                modifier = Modifier.testTag("save_channel_edits_button")
            ) {
                Text("Save & Lock")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
