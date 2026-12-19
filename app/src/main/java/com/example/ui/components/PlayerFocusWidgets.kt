package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.player.CastUiState

/**
 * Single-focus-target icon button with unmistakable high-contrast TV D-pad focus ring.
 */
@Composable
fun PlayerFocusIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    testTag: String? = null
) {
    var isFocused by remember { mutableStateOf(false) }
    val focusRing = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(if (isFocused) focusRing.copy(alpha = 0.28f) else Color.Transparent)
            .border(
                width = if (isFocused) 2.5.dp else 0.dp,
                color = if (isFocused) focusRing else Color.Transparent,
                shape = CircleShape
            )
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick, onClickLabel = contentDescription)
            .let { if (testTag != null) it.testTag(testTag) else it },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (isFocused) Color.White else tint,
            modifier = Modifier.size(24.dp)
        )
    }
}

/**
 * Single-focus-target pill button for Resolution, Audio Language, and Sources inside the player.
 */
@Composable
fun PlayerFocusPill(
    icon: ImageVector,
    iconContentDescription: String,
    label: String,
    containerColor: Color,
    contentColor: Color,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null
) {
    var isFocused by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(99.dp),
        color = if (isFocused) accentColor.copy(alpha = 0.35f) else containerColor,
        border = BorderStroke(
            width = if (isFocused) 2.5.dp else 1.dp,
            color = if (isFocused) Color.White else accentColor.copy(alpha = 0.7f)
        ),
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(99.dp))
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick, onClickLabel = iconContentDescription)
            .let { if (testTag != null) it.testTag(testTag) else it }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = iconContentDescription,
                tint = if (isFocused) Color.White else accentColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (isFocused) Color.White else contentColor,
                maxLines = 1
            )
        }
    }
}

/**
 * D-pad focus-aware selectable row used inside PlayerScreen side drawers.
 */
@Composable
fun PlayerDrawerItemSurface(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val primary = MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = when {
            isFocused -> MaterialTheme.colorScheme.surfaceContainerHighest
            selected -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceContainer
        },
        border = when {
            isFocused -> BorderStroke(2.5.dp, primary)
            selected -> BorderStroke(1.dp, primary)
            else -> null
        },
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
    ) {
        content()
    }
}

/**
 * Remote controller overlay displayed on the phone when actively casting live TV to a TV.
 */
@Composable
fun ActiveCastOverlay(
    castState: CastUiState,
    channelName: String,
    onTogglePlayPause: () -> Unit,
    onToggleMute: () -> Unit,
    onStop: () -> Unit,
    onSwitchChannel: (Int) -> Unit,
    onOpenCastSheet: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.86f))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassPanel(
            modifier = Modifier.fillMaxWidth(0.92f),
            borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CastConnected,
                    contentDescription = "Casting to TV",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp)
                )
                Text(
                    text = "Casting to ${castState.connectedDeviceName ?: "TV"}",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = castState.activeChannelTitle ?: channelName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (castState.hasCustomHeadersWarning) {
                    Text(
                        text = "Tip: If the TV doesn't start, this stream uses custom headers — use Screen Cast instead.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
                castState.errorMessage?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { onSwitchChannel(-1) }) {
                        Icon(Icons.Rounded.SkipPrevious, "Previous channel")
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onTogglePlayPause)
                    ) {
                        Icon(
                            imageVector = if (castState.remoteIsPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (castState.remoteIsPlaying) "Pause on TV" else "Play on TV",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    IconButton(onClick = { onSwitchChannel(1) }) {
                        Icon(Icons.Rounded.SkipNext, "Next channel")
                    }
                    IconButton(onClick = onToggleMute) {
                        Icon(
                            imageVector = if (castState.remoteIsMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = if (castState.remoteIsMuted) "Unmute TV" else "Mute TV"
                        )
                    }
                    IconButton(onClick = onStop) {
                        Icon(Icons.Rounded.Stop, "Stop casting")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onOpenCastSheet, shape = RoundedCornerShape(10.dp)) {
                        Text("Change TV")
                    }
                    Spacer(Modifier.width(2.dp))
                    OutlinedButton(
                        onClick = onDisconnect,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("Disconnect")
                    }
                }
            }
        }
    }
}
