package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.prefs.AspectRatioMode
import com.example.ui.components.LocalIsTv
import com.example.ui.components.PlayerDrawerItemSurface
import com.example.ui.components.PlayerFocusIconButton
import com.example.ui.components.PlayerFocusPill
import com.example.ui.theme.GlassChromeSurface
import com.example.ui.theme.glassBorderBrush
import com.example.ui.theme.glassFillBrush
import java.util.Locale
import kotlin.math.abs

const val MIN_VIDEO_ZOOM = 1f
const val MAX_VIDEO_ZOOM = 4f
const val ZOOM_STEP = 0.25f
val VIDEO_ZOOM_PRESETS = listOf(1f, 1.25f, 1.5f, 2f, 3f)

data class VideoZoomState(
    val scale: Float = MIN_VIDEO_ZOOM,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f
) {
    val isZoomed: Boolean get() = scale > 1.02f
}

internal fun clampVideoZoom(scale: Float): Float =
    scale.coerceIn(MIN_VIDEO_ZOOM, MAX_VIDEO_ZOOM)

internal fun clampVideoOffset(offset: Float, scale: Float, containerSize: Float): Float {
    if (containerSize <= 0f || scale <= MIN_VIDEO_ZOOM) return 0f
    val maxOffset = ((scale - 1f) * containerSize) / 2f
    return offset.coerceIn(-maxOffset, maxOffset)
}

internal fun applyZoomChange(
    current: VideoZoomState,
    zoomFactor: Float,
    panX: Float,
    panY: Float,
    containerWidth: Float,
    containerHeight: Float,
    centroidX: Float = containerWidth / 2f,
    centroidY: Float = containerHeight / 2f
): VideoZoomState {
    val safeCurrentScale = current.scale.coerceAtLeast(MIN_VIDEO_ZOOM)
    val newScale = clampVideoZoom(safeCurrentScale * zoomFactor)
    if (newScale <= 1.005f) return VideoZoomState()

    val scaleRatio = newScale / safeCurrentScale
    val focalX = centroidX - (containerWidth / 2f)
    val focalY = centroidY - (containerHeight / 2f)

    val rawOffsetX = (current.offsetX - focalX) * scaleRatio + focalX + panX
    val rawOffsetY = (current.offsetY - focalY) * scaleRatio + focalY + panY

    return VideoZoomState(
        scale = newScale,
        offsetX = clampVideoOffset(rawOffsetX, newScale, containerWidth),
        offsetY = clampVideoOffset(rawOffsetY, newScale, containerHeight)
    )
}

internal fun setAbsoluteZoom(
    current: VideoZoomState,
    targetScale: Float,
    containerWidth: Float,
    containerHeight: Float
): VideoZoomState {
    val clamped = clampVideoZoom(targetScale)
    if (clamped <= 1.005f) return VideoZoomState()
    val factor = clamped / current.scale.coerceAtLeast(MIN_VIDEO_ZOOM)
    return applyZoomChange(
        current = current,
        zoomFactor = factor,
        panX = 0f,
        panY = 0f,
        containerWidth = containerWidth,
        containerHeight = containerHeight
    )
}

internal fun toggleDoubleTapZoom(
    current: VideoZoomState,
    tapX: Float,
    tapY: Float,
    containerWidth: Float,
    containerHeight: Float,
    targetZoom: Float = 2f
): VideoZoomState {
    return if (current.isZoomed) {
        VideoZoomState()
    } else {
        applyZoomChange(
            current = VideoZoomState(),
            zoomFactor = targetZoom,
            panX = 0f,
            panY = 0f,
            containerWidth = containerWidth,
            containerHeight = containerHeight,
            centroidX = tapX,
            centroidY = tapY
        )
    }
}

internal fun nudgeZoomPan(
    current: VideoZoomState,
    dxFraction: Float,
    dyFraction: Float,
    containerWidth: Float,
    containerHeight: Float
): VideoZoomState {
    if (!current.isZoomed) return VideoZoomState()
    return VideoZoomState(
        scale = current.scale,
        offsetX = clampVideoOffset(current.offsetX + containerWidth * dxFraction, current.scale, containerWidth),
        offsetY = clampVideoOffset(current.offsetY + containerHeight * dyFraction, current.scale, containerHeight)
    )
}

internal fun formatZoomLabel(scale: Float): String {
    val clamped = clampVideoZoom(scale)
    val hundredths = ((clamped * 100f) + 0.5f).toInt()
    return when {
        hundredths % 10 == 0 -> String.format(Locale.US, "%.1f×", hundredths / 100f)
        else -> String.format(Locale.US, "%.2f×", hundredths / 100f)
    }
}

@Composable
fun ZoomHudPill(
    scale: Float,
    modifier: Modifier = Modifier
) {
    val percent = ((clampVideoZoom(scale) * 100f) + 0.5f).toInt()
    Surface(
        shape = RoundedCornerShape(99.dp),
        color = GlassChromeSurface,
        modifier = modifier
            .border(1.dp, glassBorderBrush(accent = MaterialTheme.colorScheme.primary), RoundedCornerShape(99.dp))
            .testTag("player_zoom_hud")
    ) {
        Row(
            modifier = Modifier
                .background(glassFillBrush(Color.White.copy(alpha = 0.08f), Color.Transparent))
                .padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ZoomIn,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = if (scale <= 1.02f) "1.0× (Fit)" else "${formatZoomLabel(scale)}  ($percent%)",
                style = MaterialTheme.typography.titleSmall,
                color = Color.White
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ZoomDrawerContent(
    zoomState: VideoZoomState,
    aspectRatioMode: AspectRatioMode,
    onSetZoom: (Float) -> Unit,
    onResetZoom: () -> Unit,
    onPan: (dxFraction: Float, dyFraction: Float) -> Unit,
    onCenterPan: () -> Unit,
    onAspectRatioChange: (AspectRatioMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val isTv = LocalIsTv.current
    val percent = ((clampVideoZoom(zoomState.scale) * 100f) + 0.5f).toInt()

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = formatZoomLabel(zoomState.scale),
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "$percent% • ${if (isTv) "Use -/+ or presets" else "Pinch or double-tap video"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        PlayerFocusPill(
                            icon = Icons.Rounded.RestartAlt,
                            iconContentDescription = "Reset zoom",
                            label = "Reset",
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            accentColor = MaterialTheme.colorScheme.primary,
                            onClick = onResetZoom,
                            testTag = "zoom_reset_button"
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PlayerFocusIconButton(
                            icon = Icons.Rounded.Remove,
                            contentDescription = "Zoom out",
                            tint = MaterialTheme.colorScheme.onSurface,
                            onClick = { onSetZoom(zoomState.scale - ZOOM_STEP) },
                            testTag = "zoom_out_button"
                        )
                        if (!isTv) {
                            Slider(
                                value = zoomState.scale,
                                onValueChange = { onSetZoom(it) },
                                valueRange = MIN_VIDEO_ZOOM..MAX_VIDEO_ZOOM,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("zoom_slider")
                            )
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                            Text(
                                text = "$percent%",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.weight(1f))
                        }
                        PlayerFocusIconButton(
                            icon = Icons.Rounded.Add,
                            contentDescription = "Zoom in",
                            tint = MaterialTheme.colorScheme.onSurface,
                            onClick = { onSetZoom(zoomState.scale + ZOOM_STEP) },
                            testTag = "zoom_in_button"
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = "Quick Zoom Presets",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VIDEO_ZOOM_PRESETS.forEach { preset ->
                    val isSelected = abs(zoomState.scale - preset) < 0.05f
                    PlayerFocusPill(
                        icon = Icons.Rounded.ZoomIn,
                        iconContentDescription = "Set zoom ${formatZoomLabel(preset)}",
                        label = formatZoomLabel(preset),
                        containerColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        accentColor = MaterialTheme.colorScheme.primary,
                        onClick = { onSetZoom(preset) },
                        testTag = "zoom_preset_${(preset * 100).toInt()}"
                    )
                }
            }
        }

        if (zoomState.isZoomed) {
            item {
                Text(
                    text = "Pan Frame",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        PlayerFocusIconButton(
                            icon = Icons.Rounded.KeyboardArrowUp,
                            contentDescription = "Pan up",
                            tint = MaterialTheme.colorScheme.onSurface,
                            onClick = { onPan(0f, 0.14f) },
                            testTag = "zoom_pan_up"
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PlayerFocusIconButton(
                                icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = "Pan left",
                                tint = MaterialTheme.colorScheme.onSurface,
                                onClick = { onPan(0.14f, 0f) },
                                testTag = "zoom_pan_left"
                            )
                            PlayerFocusIconButton(
                                icon = Icons.Rounded.CenterFocusStrong,
                                contentDescription = "Center video",
                                tint = MaterialTheme.colorScheme.primary,
                                onClick = onCenterPan,
                                testTag = "zoom_pan_center"
                            )
                            PlayerFocusIconButton(
                                icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Pan right",
                                tint = MaterialTheme.colorScheme.onSurface,
                                onClick = { onPan(-0.14f, 0f) },
                                testTag = "zoom_pan_right"
                            )
                        }
                        PlayerFocusIconButton(
                            icon = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Pan down",
                            tint = MaterialTheme.colorScheme.onSurface,
                            onClick = { onPan(0f, -0.14f) },
                            testTag = "zoom_pan_down"
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = "Screen Fit / Aspect Ratio",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AspectRatioMode.entries.forEach { mode ->
                    val selected = mode == aspectRatioMode
                    PlayerDrawerItemSurface(
                        selected = selected,
                        onClick = { onAspectRatioChange(mode) },
                        modifier = Modifier.testTag("aspect_ratio_${mode.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (selected) {
                                Text(
                                    text = "ACTIVE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
