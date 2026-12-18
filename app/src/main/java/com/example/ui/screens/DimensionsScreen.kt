package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.example.data.classification.ClassificationEngine
import com.example.ui.components.DimensionTile
import com.example.ui.components.EmptyStateView

enum class DimensionKind(val title: String, val icon: ImageVector) {
    COUNTRY("Countries", Icons.Rounded.Public),
    LANGUAGE("Languages", Icons.Rounded.Language),
    CATEGORY("Categories", Icons.Rounded.Category)
}

@Composable
fun DimensionsScreen(
    kind: DimensionKind,
    entries: List<Pair<String, Int>>,
    onSelectEntry: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (entries.isEmpty()) {
        EmptyStateView(
            title = "No ${kind.title.lowercase()} discovered",
            message = "Categories appear dynamically from your connected add-on's reliable metadata or confirmed classifications.",
            icon = kind.icon,
            modifier = modifier
        )
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 185.dp),
        contentPadding = PaddingValues(20.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize()
    ) {
        items(entries, key = { "${kind.name}_${it.first}" }) { (label, count) ->
            val accent = when {
                label == ClassificationEngine.UNKNOWN -> MaterialTheme.colorScheme.tertiary
                kind == DimensionKind.COUNTRY -> MaterialTheme.colorScheme.secondary
                else -> MaterialTheme.colorScheme.primary
            }
            DimensionTile(
                title = label,
                subtitle = "$count channel${if (count == 1) "" else "s"}",
                icon = kind.icon,
                accentColor = accent,
                onClick = { onSelectEntry(label) }
            )
        }
    }
}
