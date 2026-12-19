package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Hd
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.Sd
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.classification.ClassificationEngine
import com.example.data.db.ChannelEntity
import com.example.ui.AppDestination
import com.example.ui.LiveTvUiState
import com.example.ui.components.ChannelCard
import com.example.ui.components.ChannelLogoBox
import com.example.ui.components.DimensionTile
import com.example.ui.components.EmptyStateView
import com.example.ui.components.LiveBadge
import com.example.ui.components.MetadataPill
import com.example.ui.components.QualityBadge
import com.example.ui.components.SectionHeader
import com.example.ui.theme.glassBorderBrush
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color

@Composable
fun HomeScreen(
    state: LiveTvUiState,
    onPlayChannel: (ChannelEntity, List<ChannelEntity>) -> Unit,
    onToggleFavourite: (ChannelEntity) -> Unit,
    onChannelLongClick: (ChannelEntity) -> Unit = {},
    onNavigate: (AppDestination) -> Unit,
    onFilterCountry: (String) -> Unit,
    onFilterLanguage: (String) -> Unit,
    onFilterGenre: (String) -> Unit,
    onFilterQuality: (String) -> Unit,
    onClearRecent: () -> Unit,
    onOpenBouquet: (String, String) -> Unit,
    onAddAddon: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (state.channels.isEmpty()) {
        EmptyStateView(
            title = "No Live TV channels yet",
            message = "Your connected add-ons have not returned any Live TV channels yet. Add or refresh an add-on to begin.",
            icon = Icons.Rounded.LiveTv,
            actionLabel = "Manage Add-ons",
            onAction = onAddAddon,
            modifier = modifier
        )
        return
    }

    val continueChannel = state.recentlyWatched.firstOrNull()
    val countriesKnown = state.countryCounts.filter { it.first != ClassificationEngine.UNKNOWN }
    val languagesKnown = state.languageCounts.filter { it.first != ClassificationEngine.UNKNOWN }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp)
    ) {
        // Continue Watching hero banner (only shown when user has watched something)
        if (continueChannel != null) {
            item(key = "continue_watching") {
                ContinueWatchingHero(
                    channel = continueChannel,
                    onPlay = { onPlayChannel(continueChannel, state.recentlyWatched) },
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }
        }

        // No. 1 Priority: India Live TV spotlight shelf
        if (state.indianChannels.isNotEmpty()) {
            item(key = "india_priority_shelf") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "India Live TV",
                        count = state.indianChannels.size,
                        actionLabel = "Browse India",
                        onAction = { onFilterCountry("India") }
                    )
                    ChannelHorizontalShelf(
                        channels = state.indianChannels.take(16),
                        onPlayChannel = { ch -> onPlayChannel(ch, state.indianChannels) },
                        onToggleFavourite = onToggleFavourite,
                        onLongClick = onChannelLongClick
                    )
                }
            }
        }

        // Review Required banner (only shown when channels actually need confirmation)
        if (state.reviewRequiredChannels.isNotEmpty()) {
            item(key = "review_banner") {
                ReviewRequiredBanner(
                    count = state.reviewRequiredChannels.size,
                    duplicateCount = state.duplicateCandidates.size,
                    onOpenReview = { onNavigate(AppDestination.REVIEW) },
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }
        }

        // Bouquets quick preview (links to full numbered BOUQUETS browser)
        if (state.bouquets.isNotEmpty()) {
            item(key = "bouquets_preview") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "Bouquets",
                        count = state.bouquets.size,
                        actionLabel = "See all (${state.bouquets.size})",
                        onAction = { onNavigate(AppDestination.BOUQUETS) }
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(state.bouquets.take(10), key = { "b_${it.bouquetKey}" }) { b ->
                            DimensionTile(
                                title = b.displayName,
                                subtitle = "${b.channelCount} channels",
                                icon = Icons.Rounded.Public,
                                accentColor = if (b.isIndiaPriority) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                                onClick = { onOpenBouquet(b.bouquetKey, b.displayName) },
                                modifier = Modifier.width(260.dp)
                            )
                        }
                    }
                }
            }
        }

        // Recently Watched with Clear Recent button
        if (state.recentlyWatched.isNotEmpty()) {
            item(key = "recently_watched") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "Recently Watched",
                        count = state.recentlyWatched.size,
                        actionLabel = "Clear Recent",
                        onAction = onClearRecent
                    )
                    ChannelHorizontalShelf(
                        channels = state.recentlyWatched,
                        onPlayChannel = { ch -> onPlayChannel(ch, state.recentlyWatched) },
                        onToggleFavourite = onToggleFavourite,
                        onLongClick = onChannelLongClick
                    )
                }
            }
        }

        // Favourites
        if (state.favourites.isNotEmpty()) {
            item(key = "favourites") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "Favourites",
                        count = state.favourites.size,
                        actionLabel = "See all",
                        onAction = { onNavigate(AppDestination.FAVOURITES) }
                    )
                    ChannelHorizontalShelf(
                        channels = state.favourites.take(12),
                        onPlayChannel = { ch -> onPlayChannel(ch, state.favourites) },
                        onToggleFavourite = onToggleFavourite,
                        onLongClick = onChannelLongClick
                    )
                }
            }
        }

        // All Channels preview
        item(key = "all_channels") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader(
                    title = "All Channels",
                    count = state.channels.size,
                    actionLabel = "Browse all",
                    onAction = { onNavigate(AppDestination.LIVE_TV) }
                )
                ChannelHorizontalShelf(
                    channels = state.channels.take(16),
                    onPlayChannel = { ch -> onPlayChannel(ch, state.channels) },
                    onToggleFavourite = onToggleFavourite,
                    onLongClick = onChannelLongClick
                )
            }
        }

        // Popular Categories (only if genres exist)
        if (state.genreCounts.isNotEmpty()) {
            item(key = "popular_categories") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "Popular Categories",
                        actionLabel = "All categories",
                        onAction = { onNavigate(AppDestination.CATEGORIES) }
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(state.genreCounts.take(10), key = { "genre_${it.first}" }) { (genre, count) ->
                            DimensionTile(
                                title = genre,
                                subtitle = "$count channel${if (count == 1) "" else "s"}",
                                icon = Icons.Rounded.Category,
                                onClick = { onFilterGenre(genre) },
                                modifier = Modifier.width(200.dp)
                            )
                        }
                    }
                }
            }
        }

        // Countries (only shown when known countries exist)
        if (countriesKnown.isNotEmpty()) {
            item(key = "countries") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "Countries",
                        count = countriesKnown.size,
                        actionLabel = "All countries",
                        onAction = { onNavigate(AppDestination.COUNTRIES) }
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(countriesKnown.take(10), key = { "country_${it.first}" }) { (country, count) ->
                            DimensionTile(
                                title = country,
                                subtitle = "$count channel${if (count == 1) "" else "s"}",
                                icon = Icons.Rounded.Public,
                                accentColor = MaterialTheme.colorScheme.secondary,
                                onClick = { onFilterCountry(country) },
                                modifier = Modifier.width(200.dp)
                            )
                        }
                    }
                }
            }
        }

        // Languages (only shown when known languages exist)
        if (languagesKnown.isNotEmpty()) {
            item(key = "languages") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "Languages",
                        count = languagesKnown.size,
                        actionLabel = "All languages",
                        onAction = { onNavigate(AppDestination.LANGUAGES) }
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(languagesKnown.take(10), key = { "lang_${it.first}" }) { (lang, count) ->
                            DimensionTile(
                                title = lang,
                                subtitle = "$count channel${if (count == 1) "" else "s"}",
                                icon = Icons.Rounded.Language,
                                onClick = { onFilterLanguage(lang) },
                                modifier = Modifier.width(190.dp)
                            )
                        }
                    }
                }
            }
        }

        // HD Channels (only shown when evidence-based HD/FHD/4K channels exist)
        if (state.hdChannels.isNotEmpty()) {
            item(key = "hd_channels") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "HD Channels",
                        count = state.hdChannels.size,
                        actionLabel = "Filter HD",
                        onAction = { onFilterQuality("HD") }
                    )
                    ChannelHorizontalShelf(
                        channels = state.hdChannels.take(12),
                        onPlayChannel = { ch -> onPlayChannel(ch, state.hdChannels) },
                        onToggleFavourite = onToggleFavourite,
                        onLongClick = onChannelLongClick
                    )
                }
            }
        }

        // SD Channels (only shown when evidence-based SD channels exist)
        if (state.sdChannels.isNotEmpty()) {
            item(key = "sd_channels") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "SD Channels",
                        count = state.sdChannels.size,
                        actionLabel = "Filter SD",
                        onAction = { onFilterQuality("SD") }
                    )
                    ChannelHorizontalShelf(
                        channels = state.sdChannels.take(12),
                        onPlayChannel = { ch -> onPlayChannel(ch, state.sdChannels) },
                        onToggleFavourite = onToggleFavourite,
                        onLongClick = onChannelLongClick
                    )
                }
            }
        }

        // Quick quality pills row if neither HD nor SD shelf appeared, keep clean without inventing data
        if (state.hdChannels.isEmpty() && state.sdChannels.isEmpty()) {
            item(key = "quality_hint") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Rounded.Hd, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "Video quality categories appear once explicit metadata is supplied or actual stream resolution is detected during playback.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContinueWatchingHero(
    channel: ChannelEntity,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onPlay)
            .border(
                width = if (isFocused) 2.5.dp else 1.dp,
                brush = if (isFocused) {
                    Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primary))
                } else {
                    glassBorderBrush(accent = MaterialTheme.colorScheme.primary, topAlpha = 0.34f, accentAlpha = 0.28f)
                },
                shape = RoundedCornerShape(24.dp)
            )
            .testTag("continue_watching_hero"),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.62f)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            Color.White.copy(alpha = 0.06f)
                        )
                    )
                )
                .padding(20.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                ChannelLogoBox(
                    channelName = channel.name,
                    logoUrl = channel.logoUrl,
                    modifier = Modifier.size(84.dp)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LiveBadge()
                        Text(
                            text = "Continue Watching",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = channel.name,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        channel.effectiveCountry?.let { MetadataPill(text = it) }
                        channel.effectiveLanguage?.let { MetadataPill(text = it) }
                        channel.effectiveQuality?.let { QualityBadge(quality = it) }
                    }
                }
                Button(
                    onClick = onPlay,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Watch")
                }
            }
        }
    }
}

@Composable
private fun ReviewRequiredBanner(
    count: Int,
    duplicateCount: Int,
    onOpenReview: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onOpenReview)
            .border(
                width = if (isFocused) 2.5.dp else 1.dp,
                brush = if (isFocused) {
                    Brush.linearGradient(listOf(MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.tertiary))
                } else {
                    glassBorderBrush(accent = MaterialTheme.colorScheme.tertiary, topAlpha = 0.30f, accentAlpha = 0.25f)
                },
                shape = RoundedCornerShape(20.dp)
            )
            .testTag("review_required_banner"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.RateReview,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Review Required ($count)",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = buildString {
                        append("Confirm country, language, or quality for channels with uncertain metadata")
                        if (duplicateCount > 0) append(" • $duplicateCount potential duplicate(s)")
                        append(".")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.tertiary
            ) {
                Text(
                    text = "Review",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onTertiary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun ChannelHorizontalShelf(
    channels: List<ChannelEntity>,
    onPlayChannel: (ChannelEntity) -> Unit,
    onToggleFavourite: (ChannelEntity) -> Unit,
    onLongClick: (ChannelEntity) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(
            items = channels,
            key = { it.channelKey },
            contentType = { "channel_card" }
        ) { channel ->
            ChannelCard(
                channel = channel,
                onClick = { onPlayChannel(channel) },
                onToggleFavourite = { onToggleFavourite(channel) },
                onLongClick = { onLongClick(channel) },
                modifier = Modifier.width(210.dp)
            )
        }
    }
}
