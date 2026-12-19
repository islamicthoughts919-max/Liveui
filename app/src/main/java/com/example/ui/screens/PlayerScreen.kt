package com.example.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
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
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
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
import androidx.compose.material.icons.rounded.ZoomIn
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.data.db.ChannelEntity
import com.example.data.db.ProgrammeEntity
import com.example.data.network.StremioStream
import com.example.data.prefs.AspectRatioMode
import com.example.player.CastManager
import com.example.player.CastUiState
import com.example.player.PlayerController
import com.example.ui.ActivePlayerState
import com.example.ui.streamAttemptKey
import com.example.ui.components.ActiveCastOverlay
import com.example.ui.components.ChannelLogoBox
import com.example.ui.components.GlassPanel
import com.example.ui.components.LiveBadge
import com.example.ui.components.LocalIsTv
import com.example.ui.components.MetadataPill
import com.example.ui.components.PlayerDrawerItemSurface
import com.example.ui.components.PlayerFocusIconButton
import com.example.ui.components.PlayerFocusPill
import com.example.ui.components.QualityBadge
import com.example.ui.theme.GlassChromeSurface
import com.example.ui.theme.LiveCrimson
import com.example.ui.theme.glassBorderBrush
import com.example.ui.theme.glassFillBrush
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private enum class PlayerOverlaySheet {
    NONE,
    CHANNELS,
    STREAMS,
    RESOLUTION,
    ZOOM,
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
    onStreamFailed: (channelKey: String, stream: StremioStream?, reason: String) -> Unit,
    onEditClassification: (ChannelEntity) -> Unit = {},
    onChannelOptions: (ChannelEntity) -> Unit = {},
    castManager: CastManager? = null,
    castState: CastUiState = CastUiState(),
    onOpenCastDialog: () -> Unit = {},
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val isTv = LocalIsTv.current
    val rootFocusRequester = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }
    val drawerCloseFocusRequester = remember { FocusRequester() }
    val errorRetryFocusRequester = remember { FocusRequester() }

    var controlsVisible by remember { mutableStateOf(true) }
    var activeSheet by remember { mutableStateOf(PlayerOverlaySheet.NONE) }
    var isLandscapeForced by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var playPauseFocused by remember { mutableStateOf(false) }
    var zoomState by remember { mutableStateOf(VideoZoomState()) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var zoomHudTick by remember { mutableIntStateOf(0) }
    var zoomHudVisible by remember { mutableStateOf(false) }

    val latestPlayerState by rememberUpdatedState(playerState)
    val latestZoomState by rememberUpdatedState(zoomState)
    val latestActiveSheet by rememberUpdatedState(activeSheet)
    val latestIsCasting by rememberUpdatedState(castState.isConnected)
    val latestOnResolutionDetected by rememberUpdatedState(onResolutionDetected)
    val latestOnStreamStartedSuccessfully by rememberUpdatedState(onStreamStartedSuccessfully)
    val latestOnStreamFailed by rememberUpdatedState(onStreamFailed)

    // Reset manual zoom cleanly when switching channels
    LaunchedEffect(playerState.channel.channelKey) {
        zoomState = VideoZoomState()
        zoomHudVisible = false
    }

    // Brief floating zoom HUD while pinching, double-tapping, or adjusting zoom
    LaunchedEffect(zoomHudTick) {
        if (zoomHudTick > 0) {
            zoomHudVisible = true
            delay(1400)
            zoomHudVisible = false
        }
    }

    val controller = remember(context) {
        PlayerController(
            context = context,
            okHttpClient = okHttpClient,
            onResolutionDetected = { q, res ->
                latestOnResolutionDetected(latestPlayerState.channel.channelKey, q, res)
            },
            onStreamStartedSuccessfully = {
                latestPlayerState.selectedStream?.let { stream ->
                    latestOnStreamStartedSuccessfully(latestPlayerState.channel.channelKey, stream)
                }
            },
            onStreamFailed = { stream, reason ->
                latestOnStreamFailed(latestPlayerState.channel.channelKey, stream, reason)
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

    // Play locally OR cast to connected TV when stream changes or Cast connects/disconnects
    LaunchedEffect(castState.isConnected, playerState.selectedStream?.url, playerState.selectedStream?.index) {
        val stream = playerState.selectedStream
        if (stream != null) {
            if (castState.isConnected && castManager != null) {
                controller.stop()
                if (castState.activeStreamUrl != stream.url) {
                    castManager.castStream(playerState.channel, stream)
                }
            } else {
                controller.playStream(stream)
            }
        } else {
            controller.stop()
        }
    }

    val isAutoTryingAnother = playerState.isSwitchingStream ||
        (playerState.tryingSourceMessage != null &&
            playerState.resolutionError == null &&
            playerState.allStreamsExhaustedError == null)
    val errorText = when {
        playerState.resolutionError != null -> playerState.resolutionError
        playerState.allStreamsExhaustedError != null -> playerState.allStreamsExhaustedError
        isAutoTryingAnother -> null
        else -> null
    }

    // Auto-hide controls after 5s while playing smoothly; resets on every remote/key interaction
    LaunchedEffect(controlsVisible, playback.isPlaying, activeSheet, interactionTick, castState.isConnected, errorText) {
        if (controlsVisible && playback.isPlaying && activeSheet == PlayerOverlaySheet.NONE &&
            errorText == null && !isAutoTryingAnother && !castState.isConnected
        ) {
            delay(5000)
            controlsVisible = false
        }
    }

    // Deterministic focus handoff between hidden player root, controls overlay, drawers, and error card
    LaunchedEffect(controlsVisible, activeSheet, errorText != null, playerState.isResolving, castState.isConnected) {
        if (castState.isConnected) return@LaunchedEffect
        delay(60)
        when {
            activeSheet != PlayerOverlaySheet.NONE -> runCatching { drawerCloseFocusRequester.requestFocus() }
            errorText != null && !playerState.isResolving -> runCatching { errorRetryFocusRequester.requestFocus() }
            controlsVisible -> runCatching { playPauseFocusRequester.requestFocus() }
            else -> runCatching { rootFocusRequester.requestFocus() }
        }
    }

    // Back closes overlay sheets first before exiting player
    BackHandler {
        if (activeSheet != PlayerOverlaySheet.NONE) {
            activeSheet = PlayerOverlaySheet.NONE
            controlsVisible = true
            interactionTick++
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
            .clipToBounds()
            .onSizeChanged { containerSize = it }
            .focusRequester(rootFocusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (controlsVisible) {
                    interactionTick++
                }
                when (keyEvent.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_CHANNEL_UP -> {
                        onSwitchChannel(-1)
                        controlsVisible = true
                        interactionTick++
                        true
                    }
                    KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                        onSwitchChannel(1)
                        controlsVisible = true
                        interactionTick++
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        if (!controlsVisible && activeSheet == PlayerOverlaySheet.NONE && !castState.isConnected) {
                            onSwitchChannel(-1)
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (!controlsVisible && activeSheet == PlayerOverlaySheet.NONE && !castState.isConnected) {
                            onSwitchChannel(1)
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_DPAD_LEFT,
                    KeyEvent.KEYCODE_DPAD_RIGHT,
                    KeyEvent.KEYCODE_MENU,
                    KeyEvent.KEYCODE_INFO -> {
                        if (!controlsVisible && activeSheet == PlayerOverlaySheet.NONE) {
                            controlsVisible = true
                            interactionTick++
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        if (castState.isConnected) castManager?.toggleRemotePlayPause()
                        else controller.togglePlayPause()
                        controlsVisible = true
                        interactionTick++
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY -> {
                        if (castState.isConnected) castManager?.toggleRemotePlayPause()
                        else if (!playback.isPlaying) controller.togglePlayPause()
                        controlsVisible = true
                        interactionTick++
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                        if (castState.isConnected) castManager?.toggleRemotePlayPause()
                        else if (playback.isPlaying) controller.togglePlayPause()
                        controlsVisible = true
                        interactionTick++
                        true
                    }
                    else -> false
                }
            }
            .pointerInput(activeSheet, castState.isConnected) {
                detectTapGestures(
                    onTap = {
                        if (activeSheet != PlayerOverlaySheet.NONE) {
                            activeSheet = PlayerOverlaySheet.NONE
                        } else {
                            controlsVisible = !controlsVisible
                        }
                    },
                    onDoubleTap = { tapOffset ->
                        if (activeSheet == PlayerOverlaySheet.NONE && !castState.isConnected &&
                            containerSize.width > 0 && containerSize.height > 0
                        ) {
                            zoomState = toggleDoubleTapZoom(
                                current = latestZoomState,
                                tapX = tapOffset.x,
                                tapY = tapOffset.y,
                                containerWidth = containerSize.width.toFloat(),
                                containerHeight = containerSize.height.toFloat()
                            )
                            zoomHudTick++
                        }
                    }
                )
            }
            .pointerInput(playerState.playlist.size) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var totalDragX = 0f
                    var totalDragY = 0f
                    var didZoomOrPan = false
                    var sawMultiTouch = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount == 0) break
                        if (latestActiveSheet != PlayerOverlaySheet.NONE || latestIsCasting) continue

                        if (pressedCount >= 2) {
                            sawMultiTouch = true
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = true)
                            if (containerSize.width > 0 && containerSize.height > 0 &&
                                (zoomChange != 1f || panChange != Offset.Zero)
                            ) {
                                zoomState = applyZoomChange(
                                    current = latestZoomState,
                                    zoomFactor = zoomChange,
                                    panX = panChange.x,
                                    panY = panChange.y,
                                    containerWidth = containerSize.width.toFloat(),
                                    containerHeight = containerSize.height.toFloat(),
                                    centroidX = centroid.x,
                                    centroidY = centroid.y
                                )
                                zoomHudTick++
                                didZoomOrPan = true
                                event.changes.forEach { it.consume() }
                            }
                        } else {
                            val panChange = event.calculatePan()
                            if (latestZoomState.isZoomed && !sawMultiTouch) {
                                if (panChange != Offset.Zero && containerSize.width > 0 && containerSize.height > 0) {
                                    zoomState = applyZoomChange(
                                        current = latestZoomState,
                                        zoomFactor = 1f,
                                        panX = panChange.x,
                                        panY = panChange.y,
                                        containerWidth = containerSize.width.toFloat(),
                                        containerHeight = containerSize.height.toFloat()
                                    )
                                    didZoomOrPan = true
                                    event.changes.forEach { it.consume() }
                                }
                            } else if (!sawMultiTouch) {
                                totalDragX += panChange.x
                                totalDragY += panChange.y
                            }
                        }
                    }

                    if (!didZoomOrPan && !sawMultiTouch && latestActiveSheet == PlayerOverlaySheet.NONE &&
                        !latestIsCasting && !latestZoomState.isZoomed &&
                        abs(totalDragX) > 140f && abs(totalDragX) > abs(totalDragY) * 1.35f
                    ) {
                        if (totalDragX > 0f) onSwitchChannel(-1) else onSwitchChannel(1)
                    }
                }
            }
            .testTag("player_root")
    ) {
        // Real Media3 ExoPlayer video surface (TextureView-backed for smooth hardware zoom & clipping)
        AndroidView(
            factory = { ctx ->
                (LayoutInflater.from(ctx).inflate(R.layout.view_player_texture, null) as PlayerView).apply {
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
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .graphicsLayer {
                    scaleX = zoomState.scale
                    scaleY = zoomState.scale
                    translationX = zoomState.offsetX
                    translationY = zoomState.offsetY
                }
        )

        // Floating VLC/MX-style Zoom HUD badge shown briefly during pinch, double-tap, or stepper zoom
        AnimatedVisibility(
            visible = zoomHudVisible && !castState.isConnected && activeSheet == PlayerOverlaySheet.NONE,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 74.dp)
        ) {
            ZoomHudPill(scale = zoomState.scale)
        }

        // Active Cast-to-TV remote controller overlay when casting from mobile
        if (castState.isConnected && castManager != null) {
            ActiveCastOverlay(
                castState = castState,
                channelName = playerState.channel.name,
                onTogglePlayPause = { castManager.toggleRemotePlayPause() },
                onToggleMute = { castManager.toggleRemoteMute() },
                onStop = { castManager.stopRemotePlayback() },
                onSwitchChannel = onSwitchChannel,
                onOpenCastSheet = onOpenCastDialog,
                onDisconnect = { castManager.disconnect() },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Loading / Buffering / Automatic Failover indicator
        val showLoadingIndicator = !castState.isConnected && errorText == null &&
            (playerState.isResolving || playerState.isSwitchingStream || playback.isBuffering || isAutoTryingAnother)
        if (showLoadingIndicator) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = GlassChromeSurface,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp)
                    .border(1.dp, glassBorderBrush(accent = MaterialTheme.colorScheme.primary), RoundedCornerShape(20.dp))
                    .testTag("player_loading_indicator")
            ) {
                Column(
                    modifier = Modifier
                        .background(glassFillBrush(Color.White.copy(alpha = 0.08f), Color.Transparent))
                        .padding(horizontal = 22.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = when {
                            playerState.isResolving -> "Resolving live streams…"
                            !playerState.tryingSourceMessage.isNullOrBlank() -> playerState.tryingSourceMessage
                            else -> "Buffering…"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.testTag("player_trying_source_text")
                    )
                    if (!playerState.isResolving && playerState.failedStreamKeys.isNotEmpty() && playerState.playableStreams.size > 1) {
                        val remaining = (playerState.playableStreams.size - playerState.failedStreamKeys.size).coerceAtLeast(0)
                        Text(
                            text = "${playerState.failedStreamKeys.size} failed • $remaining remaining",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.76f)
                        )
                    }
                }
            }
        }

        // Error overlay (shown only after all available stream sources are exhausted or resolution failed)
        if (!castState.isConnected && errorText != null && !playerState.isResolving && !playerState.isSwitchingStream) {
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
                                onClick = { onRetry() },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .focusRequester(errorRetryFocusRequester)
                            ) {
                                Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (playerState.playableStreams.size > 1) "Retry All" else "Retry")
                            }
                            if (playerState.playableStreams.size > 1) {
                                OutlinedButton(
                                    onClick = { activeSheet = PlayerOverlaySheet.STREAMS },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Switch Stream (${playerState.playableStreams.size})")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Controls overlay (hidden while a side drawer is open so TV D-pad stays strictly inside the drawer)
        AnimatedVisibility(
            visible = controlsVisible && activeSheet == PlayerOverlaySheet.NONE && !castState.isConnected,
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
                    PlayerFocusIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        onClick = onClose,
                        testTag = "player_back_button"
                    )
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
                    if (!isTv && castManager != null) {
                        PlayerFocusIconButton(
                            icon = if (castState.isConnected) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                            contentDescription = if (castState.isConnected) "Cast connected" else "Cast to TV",
                            tint = if (castState.isConnected) MaterialTheme.colorScheme.primary else Color.White,
                            onClick = onOpenCastDialog,
                            testTag = "player_cast_button"
                        )
                    }
                    PlayerFocusIconButton(
                        icon = Icons.Rounded.Edit,
                        contentDescription = "Edit channel details",
                        onClick = { onEditClassification(playerState.channel) },
                        testTag = "player_edit_classification_button"
                    )
                    PlayerFocusIconButton(
                        icon = if (playerState.channel.isFavourite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "Toggle favourite",
                        tint = if (playerState.channel.isFavourite) LiveCrimson else Color.White,
                        onClick = { onToggleFavourite(playerState.channel) }
                    )
                    PlayerFocusIconButton(
                        icon = Icons.Rounded.MoreVert,
                        contentDescription = "More channel options (hide or delete)",
                        onClick = { onChannelOptions(playerState.channel) },
                        testTag = "player_channel_options_button"
                    )
                    if (!isTv) {
                        PlayerFocusIconButton(
                            icon = Icons.Rounded.ScreenRotation,
                            contentDescription = "Toggle landscape orientation",
                            onClick = {
                                isLandscapeForced = !isLandscapeForced
                                (context as? Activity)?.requestedOrientation = if (isLandscapeForced) {
                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                } else {
                                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                                }
                            }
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
                            PlayerFocusIconButton(
                                icon = Icons.Rounded.SkipPrevious,
                                contentDescription = "Previous channel",
                                onClick = {
                                    interactionTick++
                                    onSwitchChannel(-1)
                                },
                                testTag = "player_prev_channel"
                            )
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                border = if (playPauseFocused) BorderStroke(3.dp, Color.White) else null,
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .focusRequester(playPauseFocusRequester)
                                    .onFocusChanged { playPauseFocused = it.isFocused }
                                    .clickable {
                                        interactionTick++
                                        controller.togglePlayPause()
                                    }
                                    .testTag("player_play_pause")
                            ) {
                                Icon(
                                    imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (playback.isPlaying) "Pause" else "Play",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(11.dp)
                                )
                            }
                            PlayerFocusIconButton(
                                icon = Icons.Rounded.SkipNext,
                                contentDescription = "Next channel",
                                onClick = {
                                    interactionTick++
                                    onSwitchChannel(1)
                                },
                                testTag = "player_next_channel"
                            )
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
                                PlayerFocusPill(
                                    icon = Icons.Rounded.HighQuality,
                                    iconContentDescription = "Select resolution",
                                    label = resLabel,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.9f),
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    accentColor = MaterialTheme.colorScheme.secondary,
                                    onClick = { activeSheet = PlayerOverlaySheet.RESOLUTION },
                                    testTag = "player_resolution_button"
                                )
                            }
                            if (playback.audioTracks.size > 1) {
                                val activeAudio = playback.audioTracks.firstOrNull { it.isSelected }
                                val audioLabel = activeAudio?.label?.take(12) ?: "Audio"
                                PlayerFocusPill(
                                    icon = Icons.Rounded.Audiotrack,
                                    iconContentDescription = "Change audio language",
                                    label = audioLabel,
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.9f),
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                    accentColor = MaterialTheme.colorScheme.tertiary,
                                    onClick = { activeSheet = PlayerOverlaySheet.AUDIO },
                                    testTag = "player_audio_language_button"
                                )
                            }
                            if (playerState.playableStreams.isNotEmpty()) {
                                val selectedIdx = playerState.playableStreams.indexOfFirst { stream ->
                                    val sel = playerState.selectedStream
                                    sel != null && stream.index == sel.index && stream.url == sel.url
                                }.takeIf { it >= 0 }
                                val srcLabel = if (playerState.playableStreams.size > 1 && selectedIdx != null) {
                                    "Src ${selectedIdx + 1}/${playerState.playableStreams.size}"
                                } else {
                                    "Sources"
                                }
                                PlayerFocusPill(
                                    icon = Icons.Rounded.Tune,
                                    iconContentDescription = "Change stream source",
                                    label = srcLabel,
                                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    accentColor = MaterialTheme.colorScheme.primary,
                                    onClick = { activeSheet = PlayerOverlaySheet.STREAMS },
                                    testTag = "player_streams_button"
                                )
                            }
                            PlayerFocusIconButton(
                                icon = if (playback.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = "Mute",
                                onClick = {
                                    interactionTick++
                                    controller.toggleMute()
                                }
                            )
                            if (!isTv) {
                                Slider(
                                    value = if (playback.isMuted) 0f else playback.volume,
                                    onValueChange = { controller.setVolume(it) },
                                    modifier = Modifier.width(80.dp)
                                )
                            }
                            if (playback.subtitleTracks.isNotEmpty()) {
                                PlayerFocusIconButton(
                                    icon = Icons.Rounded.Subtitles,
                                    contentDescription = "Subtitles",
                                    onClick = { activeSheet = PlayerOverlaySheet.SUBTITLES }
                                )
                            }
                            if (playerState.upcomingProgrammes.isNotEmpty()) {
                                PlayerFocusIconButton(
                                    icon = Icons.Rounded.Schedule,
                                    contentDescription = "Programme guide",
                                    onClick = { activeSheet = PlayerOverlaySheet.EPG }
                                )
                            }
                            PlayerFocusPill(
                                icon = Icons.Rounded.ZoomIn,
                                iconContentDescription = "Manual video zoom: ${formatZoomLabel(zoomState.scale)}",
                                label = if (zoomState.isZoomed) formatZoomLabel(zoomState.scale) else "Zoom",
                                containerColor = if (zoomState.isZoomed) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.9f)
                                } else {
                                    Color.White.copy(alpha = 0.14f)
                                },
                                contentColor = if (zoomState.isZoomed) MaterialTheme.colorScheme.onPrimary else Color.White,
                                accentColor = MaterialTheme.colorScheme.primary,
                                onClick = { activeSheet = PlayerOverlaySheet.ZOOM },
                                testTag = "player_zoom_button"
                            )
                            PlayerFocusIconButton(
                                icon = Icons.Rounded.AspectRatio,
                                contentDescription = "Aspect ratio: ${aspectRatioMode.label}",
                                onClick = {
                                    interactionTick++
                                    val modes = AspectRatioMode.entries
                                    val next = modes[(modes.indexOf(aspectRatioMode) + 1) % modes.size]
                                    onAspectRatioChange(next)
                                }
                            )
                            PlayerFocusIconButton(
                                icon = Icons.AutoMirrored.Rounded.List,
                                contentDescription = "Channel list",
                                onClick = { activeSheet = PlayerOverlaySheet.CHANNELS },
                                testTag = "player_channel_list_button"
                            )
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
                    PlayerOverlaySheet.ZOOM -> "Zoom & Screen Fit"
                    PlayerOverlaySheet.AUDIO -> "Audio Language"
                    PlayerOverlaySheet.SUBTITLES -> "Subtitles"
                    PlayerOverlaySheet.EPG -> "Programme Guide"
                    PlayerOverlaySheet.NONE -> ""
                },
                closeFocusRequester = drawerCloseFocusRequester,
                onClose = {
                    activeSheet = PlayerOverlaySheet.NONE
                    controlsVisible = true
                    interactionTick++
                },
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
                                PlayerDrawerItemSurface(
                                    selected = isCurrent,
                                    onClick = {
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
                                val key = streamAttemptKey(stream)
                                val sel = playerState.selectedStream
                                val isSelected = sel != null && sel.index == stream.index && sel.url == stream.url
                                val isFailed = key in playerState.failedStreamKeys
                                val isTrying = isSelected && (playerState.isSwitchingStream || playback.isBuffering || !playerState.tryingSourceMessage.isNullOrBlank())
                                PlayerDrawerItemSurface(
                                    selected = isSelected,
                                    onClick = {
                                        onSelectStream(stream)
                                        activeSheet = PlayerOverlaySheet.NONE
                                    },
                                    modifier = Modifier.testTag("stream_source_item_${stream.index}")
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
                                            if (isFailed) {
                                                MetadataPill(
                                                    text = "FAILED",
                                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                                    contentColor = MaterialTheme.colorScheme.error
                                                )
                                            } else if (isTrying) {
                                                MetadataPill(
                                                    text = "TRYING",
                                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                                )
                                            } else if (isSelected) {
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
                                    PlayerDrawerItemSurface(
                                        selected = playback.isVideoAuto,
                                        onClick = {
                                            controller.selectVideoTrack(null)
                                            activeSheet = PlayerOverlaySheet.NONE
                                        },
                                        modifier = Modifier.testTag("resolution_option_auto")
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
                                    PlayerDrawerItemSurface(
                                        selected = selected,
                                        onClick = {
                                            controller.selectVideoTrack(vt)
                                            activeSheet = PlayerOverlaySheet.NONE
                                        },
                                        modifier = Modifier.testTag("resolution_option_${vt.height}p")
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
                                    PlayerDrawerItemSurface(
                                        selected = isCurrent,
                                        onClick = {
                                            onSelectStream(stream)
                                            activeSheet = PlayerOverlaySheet.NONE
                                        },
                                        modifier = Modifier.testTag("quality_feed_${stream.qualityBadge}")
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
                                    PlayerDrawerItemSurface(
                                        selected = isCurrent,
                                        onClick = {
                                            if (!isCurrent) onSelectChannel(ch)
                                            activeSheet = PlayerOverlaySheet.NONE
                                        },
                                        modifier = Modifier.testTag("sibling_edition_${ch.originalId}")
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

                    PlayerOverlaySheet.ZOOM -> {
                        ZoomDrawerContent(
                            zoomState = zoomState,
                            aspectRatioMode = aspectRatioMode,
                            onSetZoom = { target ->
                                zoomState = setAbsoluteZoom(
                                    current = zoomState,
                                    targetScale = target,
                                    containerWidth = containerSize.width.toFloat(),
                                    containerHeight = containerSize.height.toFloat()
                                )
                                zoomHudTick++
                            },
                            onResetZoom = {
                                zoomState = VideoZoomState()
                                zoomHudTick++
                            },
                            onPan = { dx, dy ->
                                zoomState = nudgeZoomPan(
                                    current = zoomState,
                                    dxFraction = dx,
                                    dyFraction = dy,
                                    containerWidth = containerSize.width.toFloat(),
                                    containerHeight = containerSize.height.toFloat()
                                )
                            },
                            onCenterPan = {
                                zoomState = zoomState.copy(offsetX = 0f, offsetY = 0f)
                            },
                            onAspectRatioChange = onAspectRatioChange
                        )
                    }

                    PlayerOverlaySheet.AUDIO -> {
                        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(playback.audioTracks, key = { it.id }) { opt ->
                                PlayerDrawerItemSurface(
                                    selected = opt.isSelected,
                                    onClick = {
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
                                PlayerDrawerItemSurface(
                                    selected = playback.subtitlesDisabled,
                                    onClick = {
                                        controller.selectSubtitleTrack(null)
                                        activeSheet = PlayerOverlaySheet.NONE
                                    }
                                ) {
                                    Text("Off", modifier = Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            items(playback.subtitleTracks, key = { it.id }) { opt ->
                                PlayerDrawerItemSurface(
                                    selected = opt.isSelected,
                                    onClick = {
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
        shape = RoundedCornerShape(14.dp),
        color = Color(0x99090E1C),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, glassBorderBrush(topAlpha = 0.22f, accentAlpha = 0.14f), RoundedCornerShape(14.dp))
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
    closeFocusRequester: FocusRequester,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier
            .fillMaxHeight()
            .width(320.dp)
            .focusGroup()
            .border(
                width = 1.dp,
                brush = glassBorderBrush(topAlpha = 0.24f, accentAlpha = 0.16f),
                shape = RoundedCornerShape(0.dp)
            ),
        color = GlassChromeSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(glassFillBrush(Color.White.copy(alpha = 0.06f), Color.Transparent))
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
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                PlayerFocusIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Close overlay",
                    tint = MaterialTheme.colorScheme.onSurface,
                    onClick = onClose,
                    modifier = Modifier.focusRequester(closeFocusRequester),
                    testTag = "drawer_close_button"
                )
            }
            content()
        }
    }
}
