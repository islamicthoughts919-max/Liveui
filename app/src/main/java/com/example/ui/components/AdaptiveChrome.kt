package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.AppDestination
import com.example.ui.theme.GlassChromeSurface
import com.example.ui.theme.glassBorderBrush
import com.example.ui.theme.glassFillBrush

private data class NavItemSpec(
    val destination: AppDestination,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val ALL_NAV_ITEMS = listOf(
    NavItemSpec(AppDestination.HOME, Icons.Rounded.Home, Icons.Outlined.Home),
    NavItemSpec(AppDestination.BOUQUETS, Icons.Rounded.Layers, Icons.Outlined.Layers),
    NavItemSpec(AppDestination.LIVE_TV, Icons.Rounded.LiveTv, Icons.Outlined.LiveTv),
    NavItemSpec(AppDestination.COUNTRIES, Icons.Rounded.Public, Icons.Outlined.Public),
    NavItemSpec(AppDestination.LANGUAGES, Icons.Rounded.Language, Icons.Outlined.Language),
    NavItemSpec(AppDestination.CATEGORIES, Icons.Rounded.Category, Icons.Outlined.Category),
    NavItemSpec(AppDestination.FAVOURITES, Icons.Rounded.Favorite, Icons.Outlined.FavoriteBorder),
    NavItemSpec(AppDestination.SEARCH, Icons.Rounded.Search, Icons.Outlined.Search),
    NavItemSpec(AppDestination.ADDONS, Icons.Rounded.Extension, Icons.Outlined.Extension),
    NavItemSpec(AppDestination.SETTINGS, Icons.Rounded.Settings, Icons.Outlined.Settings)
)

private val MOBILE_BOTTOM_ITEMS = listOf(
    NavItemSpec(AppDestination.HOME, Icons.Rounded.Home, Icons.Outlined.Home),
    NavItemSpec(AppDestination.LIVE_TV, Icons.Rounded.LiveTv, Icons.Outlined.LiveTv),
    NavItemSpec(AppDestination.FAVOURITES, Icons.Rounded.Favorite, Icons.Outlined.FavoriteBorder),
    NavItemSpec(AppDestination.SEARCH, Icons.Rounded.Search, Icons.Outlined.Search),
    NavItemSpec(AppDestination.ADDONS, Icons.Rounded.Extension, Icons.Outlined.Extension)
)

/**
 * Left-side navigation rail for Android TV and wide/tablet screens.
 */
@Composable
fun TvNavigationRail(
    current: AppDestination,
    reviewCount: Int,
    onSelect: (AppDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .width(210.dp)
            .fillMaxHeight()
            .border(
                width = 0.75.dp,
                brush = glassBorderBrush(topAlpha = 0.18f, accentAlpha = 0.10f),
                shape = RoundedCornerShape(0.dp)
            ),
        color = GlassChromeSurface,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Brand wordmark
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LiveTv,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = "Live TV",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(10.dp))

            ALL_NAV_ITEMS.forEach { spec ->
                RailNavItem(
                    label = spec.destination.label,
                    icon = if (current == spec.destination) spec.selectedIcon else spec.unselectedIcon,
                    selected = current == spec.destination,
                    badgeCount = 0,
                    onClick = { onSelect(spec.destination) },
                    testTag = "rail_${spec.destination.name.lowercase()}"
                )
            }

            if (reviewCount > 0) {
                Spacer(Modifier.height(8.dp))
                RailNavItem(
                    label = "Review",
                    icon = if (current == AppDestination.REVIEW) Icons.Rounded.RateReview else Icons.Outlined.RateReview,
                    selected = current == AppDestination.REVIEW,
                    badgeCount = reviewCount,
                    badgeColor = MaterialTheme.colorScheme.tertiary,
                    onClick = { onSelect(AppDestination.REVIEW) },
                    testTag = "rail_review"
                )
            }
        }
    }
}

@Composable
private fun RailNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    badgeCount: Int,
    onClick: () -> Unit,
    testTag: String,
    badgeColor: Color = MaterialTheme.colorScheme.primary
) {
    var focused by remember { mutableStateOf(false) }
    val bg = when {
        selected -> MaterialTheme.colorScheme.primaryContainer
        focused -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> Color.Transparent
    }
    val fg = when {
        selected -> MaterialTheme.colorScheme.primary
        focused -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(
                width = if (focused) 2.dp else if (selected) 1.dp else 0.dp,
                brush = if (focused) {
                    glassBorderBrush(accent = MaterialTheme.colorScheme.primary, topAlpha = 0.9f, accentAlpha = 0.9f)
                } else if (selected) {
                    glassBorderBrush(accent = MaterialTheme.colorScheme.primary, topAlpha = 0.30f, accentAlpha = 0.28f)
                } else {
                    glassBorderBrush(topAlpha = 0f, accentAlpha = 0f)
                },
                shape = RoundedCornerShape(12.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = fg, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (badgeCount > 0) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(badgeColor)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            }
        }
    }
}

/**
 * Compact Material 3 bottom navigation bar for handheld mobile screens.
 */
@Composable
fun MobileBottomNavBar(
    current: AppDestination,
    onSelect: (AppDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(glassBorderBrush(topAlpha = 0.24f, accentAlpha = 0.14f))
        )
        NavigationBar(
            modifier = Modifier.fillMaxWidth(),
            containerColor = Color.Transparent,
            tonalElevation = 0.dp,
            windowInsets = WindowInsets(0, 0, 0, 0)
        ) {
        MOBILE_BOTTOM_ITEMS.forEach { spec ->
            val selected = current == spec.destination
            NavigationBarItem(
                selected = selected,
                onClick = { onSelect(spec.destination) },
                icon = {
                    Icon(
                        imageVector = if (selected) spec.selectedIcon else spec.unselectedIcon,
                        contentDescription = spec.destination.label
                    )
                },
                label = {
                    Text(
                        text = spec.destination.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                ),
                modifier = Modifier.testTag("bottom_${spec.destination.name.lowercase()}")
            )
        }
    }
    }
}

/**
 * Drawer content on mobile exposing all 9 navigation destinations + Review Required.
 */
@Composable
fun MobileDrawerContent(
    current: AppDestination,
    reviewCount: Int,
    onSelect: (AppDestination) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(270.dp)
            .background(GlassChromeSurface)
            .background(glassFillBrush(Color.White.copy(alpha = 0.08f), Color.Transparent))
            .border(
                width = 0.75.dp,
                brush = glassBorderBrush(topAlpha = 0.22f, accentAlpha = 0.14f),
                shape = RoundedCornerShape(0.dp)
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.LiveTv,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column {
                Text("Live TV", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                Text("Stremio Add-on Player", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(12.dp))
        ALL_NAV_ITEMS.forEach { spec ->
            RailNavItem(
                label = spec.destination.label,
                icon = if (current == spec.destination) spec.selectedIcon else spec.unselectedIcon,
                selected = current == spec.destination,
                badgeCount = 0,
                onClick = { onSelect(spec.destination) },
                testTag = "drawer_${spec.destination.name.lowercase()}"
            )
        }
        if (reviewCount > 0) {
            Spacer(Modifier.height(8.dp))
            RailNavItem(
                label = "Review Required",
                icon = Icons.Rounded.RateReview,
                selected = current == AppDestination.REVIEW,
                badgeCount = reviewCount,
                badgeColor = MaterialTheme.colorScheme.tertiary,
                onClick = { onSelect(AppDestination.REVIEW) },
                testTag = "drawer_review"
            )
        }
    }
}
