package com.example.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.db.ChannelEntity
import com.example.data.db.ProgrammeEntity
import com.example.data.network.StremioStream
import com.example.data.prefs.AspectRatioMode
import com.example.player.PlayerController
import com.example.ui.ActivePlayerState
import com.example.ui.components.ChannelLogoBox
import com.example.ui.components.GlassPanel
import com.example.ui.components.LiveBadge
import com.example.ui.components.MetadataPill
import com.example.ui.components.QualityBadge
import com.example.ui.theme.LiveCrimson
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class PlayerOverlaySheet {
    NONE,
    CHANNELS,
    STREAMS,
    RESOLUTION,
    AUDIO,
    SUBTITLES,
    EPG
}

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    playerState: ActivePlayerState,
    okHttpClient: OkHttpClient,
    aspectRatioMode: AspectRatioMode,
    onAspectRatioChange: (AspectRatioMode) -> Unit,
    onToggleFavourite: (ChannelEntity) -> Unit,
    onSwitchChannel: (Int) -> Unit,
    onSelectChannel: (ChannelEntity) -> Unit,
    onSelectStream: (StremioStream) -> Unit,
    onRetry: () -> Unit,
    onResolutionDetected: (channelKey: String, quality: String, resolution: String) -> Unit,
    onStreamStartedSuccessfully: (channelKey: String, stream: StremioStream) -> Unit,
    onStreamFailed: (channelKey: String, reason: String) -> Unit,
    onEditClassification: (ChannelEntity) -> Unit = {},
    onChannelOptions: (ChannelEntity) -> Unit = {},
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val focusRequester = remember { FocusRequester() }

    var controlsVisible by remember { mutableStateOf(true) }
    var activeSheet by remember { mutableStateOf(PlayerOverlaySheet.NONE) }
    var isLandscapeForced by remember { mutableStateOf(false) }
    var swipeAccumulator by remember { mutableFloatStateOf(0f) }

    val controller = remember(context) {
        PlayerController(
            context = context,
            okHttpClient = okHttpClient,
            onResolutionDetected = { q, res ->
                onResolutionDetected(playerState.channel.channelKey, q, res)
            },
            onStreamStartedSuccessfully = {
                playerState.selectedStream?.let { stream ->
                    onStreamStartedSuccessfully(playerState.channel.channelKey, stream)
                }
            },
            onStreamFailed = { reason ->
                onStreamFailed(playerState.channel.channelKey, reason)
            }
        )
    }
    val playback by controller.state.collectAsStateWithLifecycle()

    // Keep screen awake during active live TV playback & clean up ExoPlayer properly
    DisposableEffect(controller) {
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            controller.release()
            if (isLandscapeForced) {
                (context as? Activity)?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    // Play selected stream when resolved or switched
    LaunchedEffect(playerState.selectedStream?.url, playerState.selectedStream?.index) {
        val stream = playerState.selectedStream
        if (stream != null) {
            controller.playStream(stream)
        } else {
            controller.stop()
        }
    }

    // Auto-hide controls after 5s while playing smoothly
    LaunchedEffect(controlsVisible, playback.isPlaying, activeSheet) {
        if (controlsVisible && playback.isPlaying && activeSheet == PlayerOverlaySheet.NONE &&
            playback.errorMessage == null && playerState.resolutionError == null
        ) {
            delay(5000)
            controlsVisible = false
        }
    }

    // Ensure D-pad events reach the player root immediately
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    // Back closes overlay sheets first before exiting player
    BackHandler {
        if (activeSheet != PlayerOverlaySheet.NONE) {
            activeSheet = PlayerOverlaySheet.NONE
        } else {
            onClose()
        }
    }

    val currentTimeMs = System.currentTimeMillis()
    val currentProgramme = playerState.upcomingProgrammes.firstOrNull {
        currentTimeMs in it.startTimeMs..it.endTimeMs
    }
    val nextProgramme = playerState.upcomingProgrammes.firstOrNull {
        it.startTimeMs > (currentProgramme?.endTimeMs ?: currentTimeMs)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (keyEvent.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_CHANNEL_UP -> {
                        onSwitchChannel(-1)
                        controlsVisible = true
                        true
                    }
                    KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                        onSwitchChannel(1)
                        controlsVisible = true
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        if (!controlsVisible && activeSheet == PlayerOverlaySheet.NONE) {
                            onSwitchChannel(-1)
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (!controlsVisible && activeSheet == PlayerOverlaySheet.NONE) {
                            onSwitchChannel(1)
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER -> {
                        if (!controlsVisible && activeSheet == PlayerOverlaySheet.NONE) {
                            controlsVisible = true
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        controller.togglePlayPause()
                        controlsVisible = true
                        true
                    }
                    else -> false
                }
            }
            .pointerInput(activeSheet) {
                detectTapGestures(
                    onTap = {
                        if (activeSheet != PlayerOverlaySheet.NONE) {
                            activeSheet = PlayerOverlaySheet.NONE
                        } else {
                            controlsVisible = !controlsVisible
                        }
                    }
                )
            }
            .pointerInput(playerState.playlist.size) {
                detectHorizontalDragGestures(
                    onDragStart = { swipeAccumulator = 0f },
                    onHorizontalDrag = { _, dragAmount -> swipeAccumulator += dragAmount },
                    onDragEnd = {
                        if (activeSheet == PlayerOverlaySheet.NONE) {
                            if (swipeAccumulator > 140f) onSwitchChannel(-1)
                            else if (swipeAccumulator < -140f) onSwitchChannel(1)
                        }
                        swipeAccumulator = 0f
                    }
                )
            }
            .testTag("player_root")
    ) {
        // Real Media3 ExoPlayer video surface
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = controller.exoPlayer
                    useController = false
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                }
            },
            update = { pv ->
                pv.resizeMode = when (aspectRatioMode) {
                    AspectRatioMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    AspectRatioMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    AspectRatioMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    AspectRatioMode.RATIO_16_9 -> AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH
                    AspectRatioMode.RATIO_4_3 -> AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Loading / Buffering indicator
        if (playerState.isResolving || (playback.isBuffering && playback.errorMessage == null && playerState.resolutionError == null)) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(44.dp)
                )
                Text(
                    text = if (playerState.isResolving) "Resolving live stream…" else "Buffering…",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White
                )
            }
        }

        // Error overlay with Retry + Stream Switch (when multiple sources exist)
        val errorText = playerState.resolutionError ?: playback.errorMessage
        if (errorText != null && !playerState.isResolving) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                GlassPanel(
                    modifier = Modifier.fillMaxWidth(0.9f),
                    borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = "Playback error",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(38.dp)
                        )
                        Text(
                            text = "Unable to play ${playerState.channel.name}",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = errorText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    val stream = playerState.selectedStream
                                    if (stream != null) controller.playStream(stream)
                                    else onRetry()
                                },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Retry")
                            }
                            if (playerState.playableStreams.size > 1) {
                                OutlinedButton(
                                    onClick = { activeSheet = PlayerOverlaySheet.STREAMS },
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Switch Stream (${playerState.playableStreams.size})")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Controls overlay
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.78f),
                            0.28f to Color.Transparent,
                            0.68f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.88f)
                        )
                    )
            ) {
                // Top bar: Back, Channel info, detected quality, Favourite, Rotate
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("player_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                    ChannelLogoBox(
                        channelName = playerState.channel.name,
                        logoUrl = playerState.channel.logoUrl,
                        modifier = Modifier.size(40.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = playerState.channel.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            LiveBadge()
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            playerState.channel.effectiveCountry?.let { MetadataPill(text = it) }
                            playerState.channel.effectiveLanguage?.let { MetadataPill(text = it) }
                            // Distinguish actual detected playback resolution from advertised quality!
                            playback.detectedQualityLabel?.let { detected ->
                                QualityBadge(quality = detected)
                            } ?: playerState.channel.effectiveQuality?.let { adv ->
                                QualityBadge(quality = adv)
                            }
                            playback.resolutionText?.let { res ->
                                MetadataPill(text = res)
                            }
                            if (playerState.channel.sourceCount > 1) {
                                MetadataPill(
                                    text = "${playerState.channel.sourceCount} sources",
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                                    contentColor = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = { onEditClassification(playerState.channel) },
                        modifier = Modifier.testTag("player_edit_classification_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit channel details",
                            tint = Color.White
                        )
                    }
                    IconButton(onClick = { onToggleFavourite(playerState.channel) }) {
                        Icon(
                            imageVector = if (playerState.channel.isFavourite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = "Toggle favourite",
                            tint = if (playerState.channel.isFavourite) LiveCrimson else Color.White
                        )
                    }
                    IconButton(
                        onClick = { onChannelOptions(playerState.channel) },
                        modifier = Modifier.testTag("player_channel_options_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "More channel options (hide or delete)",
                            tint = Color.White
                        )
                    }
                    IconButton(
                        onClick = {
                            isLandscapeForced = !isLandscapeForced
                            (context as? Activity)?.requestedOrientation = if (isLandscapeForced) {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ScreenRotation,
                            contentDescription = "Toggle landscape orientation",
                            tint = Color.White
                        )
                    }
                }

                // Bottom bar: Real EPG strip (when present), Transport & Channel Switch, Tracks, Aspect Ratio, Streams
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (currentProgramme != null) {
                        ProgrammeStrip(
                            current = currentProgramme,
                            next = nextProgramme,
                            nowMs = currentTimeMs,
                            onClick = { activeSheet = PlayerOverlaySheet.EPG }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Prev / Play-Pause / Next channel
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(
                                onClick = { onSwitchChannel(-1) },
                                modifier = Modifier.testTag("player_prev_channel")
                            ) {
                                Icon(Icons.Rounded.SkipPrevious, "Previous channel", tint = Color.White)
                            }
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clickable { controller.togglePlayPause() }
                                    .testTag("player_play_pause")
                            ) {
                                Icon(
                                    imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (playback.isPlaying) "Pause" else "Play",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                            IconButton(
                                onClick = { onSwitchChannel(1) },
                                modifier = Modifier.testTag("player_next_channel")
                            ) {
                                Icon(Icons.Rounded.SkipNext, "Next channel", tint = Color.White)
                            }
                        }

                        // Scrollable utility buttons with Resolution, Audio Language & Sources pills
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)
                        ) {
                            val qualityVariants = remember(playerState.playableStreams) {
                                playerState.playableStreams
                                    .filter { it.qualityBadge != null }
                                    .sortedByDescending { it.resolutionRank }
                                    .distinctBy { it.qualityBadge }
                            }
                            val siblingEditions = remember(playerState.channel, playerState.playlist) {
                                val norm = playerState.channel.normalizedName
                                if (norm.length < 2) emptyList()
                                else {
                                    playerState.playlist
                                        .filter { it.normalizedName == norm }
                                        .sortedWith(
                                            compareByDescending<ChannelEntity> {
                                                when (it.effectiveQuality) {
                                                    "UHD / 4K" -> 4
                                                    "FHD" -> 3
                                                    "HD" -> 2
                                                    "SD" -> 1
                                                    else -> 0
                                                }
                                            }.thenBy { it.name.lowercase() }
                                        )
                                }
                            }
                            val canSelectResolution = playback.videoTracks.size > 1 ||
                                qualityVariants.size > 1 ||
                                siblingEditions.size > 1
                            if (canSelectResolution) {
                                val resLabel = when {
                                    !playback.isVideoAuto -> playback.detectedQualityLabel
                                        ?: playback.videoTracks.firstOrNull { it.isSelected }?.qualityTag
                                        ?: "Quality"
                                    else -> playerState.selectedStream?.qualityBadge
                                        ?: playerState.channel.effectiveQuality
                                        ?: playback.detectedQualityLabel
                                        ?: "Auto"
                                }
                                Surface(
                                    shape = RoundedCornerShape(99.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.9f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f)),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .clickable { activeSheet = PlayerOverlaySheet.RESOLUTION }
                                        .testTag("player_resolution_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.HighQuality,
                                            contentDescription = "Select resolution",
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = resLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            if (playback.audioTracks.size > 1) {
                                val activeAudio = playback.audioTracks.firstOrNull { it.isSelected }
                                val audioLabel = activeAudio?.label?.take(12) ?: "Audio"
                                Surface(
                                    shape = RoundedCornerShape(99.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.9f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.7f)),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .clickable { activeSheet = PlayerOverlaySheet.AUDIO }
                                        .testTag("player_audio_language_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Audiotrack,
                                            contentDescription = "Change audio language",
                                            tint = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = audioLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            if (playerState.playableStreams.isNotEmpty()) {
                                val selectedIdx = playerState.playableStreams.indexOfFirst {
                                    it.index == playerState.selectedStream?.index && it.url == playerState.selectedStream?.url
                                }.takeIf { it >= 0 }
                                val srcLabel = if (playerState.playableStreams.size > 1 && selectedIdx != null) {
                                    "Src ${selectedIdx + 1}/${playerState.playableStreams.size}"
                                } else {
                                    "Sources"
                                }
                                Surface(
                                    shape = RoundedCornerShape(99.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .clickable { activeSheet = PlayerOverlaySheet.STREAMS }
                                        .testTag("player_streams_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Tune,
                                            contentDescription = "Change stream source",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = srcLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            IconButton(onClick = { controller.toggleMute() }) {
                                Icon(
                                    imageVector = if (playback.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                    contentDescription = "Mute",
                                    tint = Color.White
                                )
                            }
                            Slider(
                                value = if (playback.isMuted) 0f else playback.volume,
                                onValueChange = { controller.setVolume(it) },
                                modifier = Modifier.width(80.dp)
                            )
                            if (playback.subtitleTracks.isNotEmpty()) {
                                IconButton(onClick = { activeSheet = PlayerOverlaySheet.SUBTITLES }) {
                                    Icon(Icons.Rounded.Subtitles, "Subtitles", tint = Color.White)
                                }
                            }
                            if (playerState.upcomingProgrammes.isNotEmpty()) {
                                IconButton(onClick = { activeSheet = PlayerOverlaySheet.EPG }) {
                                    Icon(Icons.Rounded.Schedule, "Programme guide", tint = Color.White)
                                }
                            }
                            IconButton(
                                onClick = {
                                    val modes = AspectRatioMode.entries
                                    val next = modes[(modes.indexOf(aspectRatioMode) + 1) % modes.size]
                                    onAspectRatioChange(next)
                                }
                            ) {
                                Icon(Icons.Rounded.AspectRatio, "Aspect ratio: ${aspectRatioMode.label}", tint = Color.White)
                            }
                            IconButton(
                                onClick = { activeSheet = PlayerOverlaySheet.CHANNELS },
                                modifier = Modifier.testTag("player_channel_list_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.List, "Channel list", tint = Color.White)
                            }
                        }
                    }
                }
            }
        }

        // Right-side overlay drawers for Channels, Streams, Resolution, Audio, Subtitles, and Real EPG
        if (activeSheet != PlayerOverlaySheet.NONE) {
            OverlayDrawer(
                title = when (activeSheet) {
                    PlayerOverlaySheet.CHANNELS -> "Channels (${playerState.playlist.size})"
                    PlayerOverlaySheet.STREAMS -> "Stream Sources (${playerState.playableStreams.size})"
                    PlayerOverlaySheet.RESOLUTION -> "Select Resolution"
                    PlayerOverlaySheet.AUDIO -> "Audio Language"
                    PlayerOverlaySheet.SUBTITLES -> "Subtitles"
                    PlayerOverlaySheet.EPG -> "Programme Guide"
                    PlayerOverlaySheet.NONE -> ""
                },
                onClose = { activeSheet = PlayerOverlaySheet.NONE },
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                when (activeSheet) {
                    PlayerOverlaySheet.CHANNELS -> {
                        LazyColumn(
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(playerState.playlist, key = { it.channelKey }) { ch ->
                                val isCurrent = ch.channelKey == playerState.channel.channelKey
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onSelectChannel(ch)
                                            activeSheet = PlayerOverlaySheet.NONE
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        ChannelLogoBox(ch.name, ch.logoUrl, Modifier.size(38.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                ch.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val meta = listOfNotNull(ch.effectiveCountry, ch.effectiveLanguage, ch.effectiveQuality)
                                                .joinToString(" • ")
                                            if (meta.isNotEmpty()) {
                                                Text(
                                                    meta,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    PlayerOverlaySheet.STREAMS -> {
                        LazyColumn(
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(playerState.playableStreams, key = { "stream_${it.index}_${it.url}" }) { stream ->
                                val isSelected = playerState.selectedStream?.index == stream.index &&
                                    playerState.selectedStream?.url == stream.url
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainer,
                                    border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onSelectStream(stream)
                                            activeSheet = PlayerOverlaySheet.NONE
                                        }
                                        .testTag("stream_source_item_${stream.index}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            stream.qualityBadge?.let { q ->
                                                QualityBadge(quality = q)
                                            }
                                            MetadataPill(text = stream.streamFormatBadge, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                                            MetadataPill(
                                                text = if (stream.isHttps) "HTTPS" else "HTTP",
                                                containerColor = if (stream.isHttps) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
                                                contentColor = if (stream.isHttps) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary
                                            )
                                            if (isSelected) {
                                                MetadataPill(
                                                    text = "PLAYING",
                                                    containerColor = MaterialTheme.colorScheme.primary,
                                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                                )
                                            }
                                        }
                                        stream.sourceOriginLabel?.takeIf { it.isNotBlank() }?.let { origin ->
                                            Text(
                                                text = origin,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = stream.displayLabel,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }

                    PlayerOverlaySheet.RESOLUTION -> {
                        val qualityVariants = remember(playerState.playableStreams) {
                            playerState.playableStreams
                                .filter { it.qualityBadge != null }
                                .sortedByDescending { it.resolutionRank }
                                .distinctBy { it.qualityBadge }
                        }
                        val siblingEditions = remember(playerState.channel, playerState.playlist) {
                            val norm = playerState.channel.normalizedName
                            if (norm.length < 2) emptyList()
                            else {
                                playerState.playlist
                                    .filter { it.normalizedName == norm }
                                    .sortedWith(
                                        compareByDescending<ChannelEntity> {
                                            when (it.effectiveQuality) {
                                                "UHD / 4K" -> 4
                                                "FHD" -> 3
                                                "HD" -> 2
                                                "SD" -> 1
                                                else -> 0
                                            }
                                        }.thenBy { it.name.lowercase() }
                                    )
                            }
                        }
                        LazyColumn(
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (playback.videoTracks.size > 1) {
                                item {
                                    Text(
                                        text = "Video Tracks (Current Stream)",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                }
                                item {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (playback.isVideoAuto) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                controller.selectVideoTrack(null)
                                                activeSheet = PlayerOverlaySheet.NONE
                                            }
                                            .testTag("resolution_option_auto")
                                    ) {
                                        Text(
                                            text = "Auto (Adaptive)" + (playback.detectedQualityLabel?.let { " • $it" } ?: ""),
                                            modifier = Modifier.padding(14.dp),
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }
                                items(playback.videoTracks, key = { it.id }) { vt ->
                                    val selected = !playback.isVideoAuto && vt.isSelected
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                controller.selectVideoTrack(vt)
                                                activeSheet = PlayerOverlaySheet.NONE
                                            }
                                            .testTag("resolution_option_${vt.height}p")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(vt.label, style = MaterialTheme.typography.bodyMedium)
                                            if (selected) {
                                                MetadataPill(
                                                    text = "ACTIVE",
                                                    containerColor = MaterialTheme.colorScheme.primary,
                                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (qualityVariants.size > 1) {
                                item {
                                    Text(
                                        text = "Channel Quality Feeds",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(
                                            start = 4.dp,
                                            end = 4.dp,
                                            top = if (playback.videoTracks.size > 1) 10.dp else 2.dp,
                                            bottom = 2.dp
                                        )
                                    )
                                }
                                items(qualityVariants, key = { "qv_${it.qualityBadge}_${it.url}" }) { stream ->
                                    val isCurrent = playerState.selectedStream?.url == stream.url &&
                                        playerState.selectedStream?.index == stream.index
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                        border = if (isCurrent) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onSelectStream(stream)
                                                activeSheet = PlayerOverlaySheet.NONE
                                            }
                                            .testTag("quality_feed_${stream.qualityBadge}")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                stream.qualityBadge?.let { QualityBadge(quality = it) }
                                                MetadataPill(text = stream.streamFormatBadge)
                                                if (isCurrent) {
                                                    MetadataPill(
                                                        text = "PLAYING",
                                                        containerColor = MaterialTheme.colorScheme.primary,
                                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                                    )
                                                }
                                            }
                                            Text(
                                                text = stream.displayLabel,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                            if (siblingEditions.size > 1) {
                                item {
                                    Text(
                                        text = "Other Quality Editions",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(
                                            start = 4.dp,
                                            end = 4.dp,
                                            top = if (playback.videoTracks.size > 1 || qualityVariants.size > 1) 10.dp else 2.dp,
                                            bottom = 2.dp
                                        )
                                    )
                                }
                                items(siblingEditions, key = { "sib_${it.channelKey}" }) { ch ->
                                    val isCurrent = ch.channelKey == playerState.channel.channelKey
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                        border = if (isCurrent) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                if (!isCurrent) onSelectChannel(ch)
                                                activeSheet = PlayerOverlaySheet.NONE
                                            }
                                            .testTag("sibling_edition_${ch.originalId}")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                ch.effectiveQuality?.let { QualityBadge(quality = it) }
                                                ch.effectiveLanguage?.let { MetadataPill(text = it) }
                                                if (isCurrent) {
                                                    MetadataPill(
                                                        text = "PLAYING",
                                                        containerColor = MaterialTheme.colorScheme.primary,
                                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                                    )
                                                }
                                            }
                                            Text(
                                                text = ch.name,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    PlayerOverlaySheet.AUDIO -> {
                        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(playback.audioTracks, key = { it.id }) { opt ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (opt.isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            controller.selectAudioTrack(opt)
                                            activeSheet = PlayerOverlaySheet.NONE
                                        }
                                ) {
                                    Text(opt.label, modifier = Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }

                    PlayerOverlaySheet.SUBTITLES -> {
                        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (playback.subtitlesDisabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            controller.selectSubtitleTrack(null)
                                            activeSheet = PlayerOverlaySheet.NONE
                                        }
                                ) {
                                    Text("Off", modifier = Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            items(playback.subtitleTracks, key = { it.id }) { opt ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (opt.isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            controller.selectSubtitleTrack(opt)
                                            activeSheet = PlayerOverlaySheet.NONE
                                        }
                                ) {
                                    Text(opt.label, modifier = Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }

                    PlayerOverlaySheet.EPG -> {
                        val fmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
                        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(playerState.upcomingProgrammes, key = { it.programmeKey }) { prog ->
                                val isNow = currentTimeMs in prog.startTimeMs..prog.endTimeMs
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isNow) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = "${fmt.format(Date(prog.startTimeMs))} – ${fmt.format(Date(prog.endTimeMs))}" +
                                                if (isNow) "  •  NOW" else "",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isNow) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(prog.title, style = MaterialTheme.typography.titleSmall)
                                        prog.description?.let { desc ->
                                            Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    PlayerOverlaySheet.NONE -> Unit
                }
            }
        }
    }
}

@Composable
private fun ProgrammeStrip(
    current: ProgrammeEntity,
    next: ProgrammeEntity?,
    nowMs: Long,
    onClick: () -> Unit
) {
    val fmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val duration = (current.endTimeMs - current.startTimeMs).coerceAtLeast(1L)
    val progress = ((nowMs - current.startTimeMs).toFloat() / duration.toFloat()).coerceIn(0f, 1f)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.Black.copy(alpha = 0.58f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "NOW: ${current.title}",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${fmt.format(Date(current.startTimeMs))}–${fmt.format(Date(current.endTimeMs))}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.78f)
                )
            }
            LinearProgressIndicator(
                progress = { progress },
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color.White.copy(alpha = 0.22f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(99.dp))
            )
            if (next != null) {
                Text(
                    text = "NEXT (${fmt.format(Date(next.startTimeMs))}): ${next.title}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun OverlayDrawer(
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier
            .fillMaxHeight()
            .width(320.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close overlay")
                }
            }
            content()
        }
    }
}
