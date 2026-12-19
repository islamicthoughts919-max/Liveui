package com.example.player

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.example.data.db.ChannelEntity
import com.example.data.network.StremioStream
import com.example.data.network.StreamSourceType
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.images.WebImage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class CastDeviceInfo(
    val id: String,
    val name: String,
    val description: String?,
    val isSelected: Boolean,
    val isConnecting: Boolean
)

data class CastUiState(
    val isCastFrameworkAvailable: Boolean = false,
    val isScanning: Boolean = false,
    val availableDevices: List<CastDeviceInfo> = emptyList(),
    val isConnecting: Boolean = false,
    val isConnected: Boolean = false,
    val connectedDeviceName: String? = null,
    val activeChannelTitle: String? = null,
    val activeStreamUrl: String? = null,
    val remoteIsPlaying: Boolean = false,
    val remoteIsMuted: Boolean = false,
    val hasCustomHeadersWarning: Boolean = false,
    val errorMessage: String? = null
)

/**
 * Manages real Google Cast discovery & playback via MediaRouter and CastContext,
 * with graceful fallback helpers for Miracast / system Screen Cast and external DLNA apps.
 */
class CastManager(context: Context) {
    private val appContext = context.applicationContext

    private val _state = MutableStateFlow(CastUiState())
    val state: StateFlow<CastUiState> = _state.asStateFlow()

    private var castContext: CastContext? = null
    private var mediaRouter: MediaRouter? = null
    private var routeSelector: MediaRouteSelector? = null
    private var callbackRegistered = false
    private var listenerRegistered = false

    private var pendingCastChannel: ChannelEntity? = null
    private var pendingCastStream: StremioStream? = null
    private var trackedRemoteClient: RemoteMediaClient? = null

    private val remoteClientCallback = object : RemoteMediaClient.Callback() {
        override fun onStatusUpdated() {
            syncRemoteMediaStatus()
        }

        override fun onMetadataUpdated() {
            syncRemoteMediaStatus()
        }
    }

    private val routeCallback = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) {
            refreshRoutes()
        }

        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) {
            refreshRoutes()
        }

        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) {
            refreshRoutes()
        }

        override fun onRouteSelected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) {
            refreshRoutes()
        }

        override fun onRouteUnselected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) {
            refreshRoutes()
        }
    }

    private val sessionListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarting(session: CastSession) {
            _state.update {
                it.copy(
                    isConnecting = true,
                    errorMessage = null,
                    connectedDeviceName = session.castDevice?.friendlyName ?: it.connectedDeviceName
                )
            }
        }

        override fun onSessionStarted(session: CastSession, sessionId: String) {
            attachRemoteClient(session)
            _state.update {
                it.copy(
                    isConnecting = false,
                    isConnected = true,
                    connectedDeviceName = session.castDevice?.friendlyName ?: "TV",
                    errorMessage = null
                )
            }
            val ch = pendingCastChannel
            val stream = pendingCastStream
            if (ch != null && stream != null) {
                pendingCastChannel = null
                pendingCastStream = null
                loadStreamOnSession(session, ch, stream)
            } else {
                syncRemoteMediaStatus()
            }
        }

        override fun onSessionStartFailed(session: CastSession, error: Int) {
            pendingCastChannel = null
            pendingCastStream = null
            _state.update {
                it.copy(
                    isConnecting = false,
                    isConnected = false,
                    errorMessage = "Could not connect to TV (error $error). Make sure both devices are on the same Wi-Fi."
                )
            }
        }

        override fun onSessionResuming(session: CastSession, sessionId: String) {
            _state.update { it.copy(isConnecting = true) }
        }

        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) {
            attachRemoteClient(session)
            _state.update {
                it.copy(
                    isConnecting = false,
                    isConnected = true,
                    connectedDeviceName = session.castDevice?.friendlyName ?: "TV",
                    errorMessage = null
                )
            }
            syncRemoteMediaStatus()
        }

        override fun onSessionResumeFailed(session: CastSession, error: Int) {
            _state.update { it.copy(isConnecting = false, isConnected = false) }
        }

        override fun onSessionEnding(session: CastSession) = Unit

        override fun onSessionEnded(session: CastSession, error: Int) {
            detachRemoteClient()
            _state.update {
                it.copy(
                    isConnecting = false,
                    isConnected = false,
                    connectedDeviceName = null,
                    activeChannelTitle = null,
                    activeStreamUrl = null,
                    remoteIsPlaying = false,
                    hasCustomHeadersWarning = false
                )
            }
            refreshRoutes()
        }

        override fun onSessionSuspended(session: CastSession, reason: Int) {
            _state.update { it.copy(isConnecting = true) }
        }
    }

    init {
        initializeSafely()
    }

    private fun initializeSafely() {
        val playServicesAvailable = runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(appContext) == ConnectionResult.SUCCESS
        }.getOrDefault(false)
        if (!playServicesAvailable) {
            _state.update { it.copy(isCastFrameworkAvailable = false) }
            return
        }

        val ctxResult = runCatching { CastContext.getSharedInstance(appContext) }
        val castCtx = ctxResult.getOrNull()
        val routerResult = runCatching { MediaRouter.getInstance(appContext) }
        val router = routerResult.getOrNull()
        val selector = runCatching {
            MediaRouteSelector.Builder()
                .addControlCategory(
                    CastMediaControlIntent.categoryForCast(
                        CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID
                    )
                )
                .build()
        }.getOrNull()

        if (castCtx != null && router != null && selector != null) {
            castContext = castCtx
            mediaRouter = router
            routeSelector = selector
            runCatching {
                castCtx.sessionManager.addSessionManagerListener(sessionListener, CastSession::class.java)
                listenerRegistered = true
            }
            _state.update { it.copy(isCastFrameworkAvailable = true) }
            val existingSession = runCatching { castCtx.sessionManager.currentCastSession }.getOrNull()
            if (existingSession?.isConnected == true) {
                attachRemoteClient(existingSession)
                _state.update {
                    it.copy(
                        isConnected = true,
                        connectedDeviceName = existingSession.castDevice?.friendlyName ?: "TV"
                    )
                }
                syncRemoteMediaStatus()
            }
            refreshRoutes()
        } else {
            _state.update { it.copy(isCastFrameworkAvailable = false) }
        }
    }

    fun startDiscovery() {
        val router = mediaRouter ?: return
        val selector = routeSelector ?: return
        if (!callbackRegistered) {
            runCatching {
                router.addCallback(selector, routeCallback, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
                callbackRegistered = true
            }
        }
        _state.update { it.copy(isScanning = true, errorMessage = null) }
        refreshRoutes()
    }

    fun stopDiscovery() {
        val router = mediaRouter ?: return
        if (callbackRegistered) {
            runCatching { router.removeCallback(routeCallback) }
            callbackRegistered = false
        }
        _state.update { it.copy(isScanning = false) }
    }

    fun refreshRoutes() {
        val router = mediaRouter ?: return
        val selector = routeSelector ?: return
        val devices = runCatching {
            router.routes
                .filter { route ->
                    !route.isDefault &&
                        route.isEnabled &&
                        route.matchesSelector(selector)
                }
                .map { route ->
                    CastDeviceInfo(
                        id = route.id,
                        name = route.name,
                        description = route.description?.takeIf { it.isNotBlank() },
                        isSelected = route.isSelected,
                        isConnecting = route.connectionState == MediaRouter.RouteInfo.CONNECTION_STATE_CONNECTING
                    )
                }
                .distinctBy { it.id }
                .sortedBy { it.name.lowercase() }
        }.getOrDefault(emptyList())

        _state.update { it.copy(availableDevices = devices) }
    }

    fun selectDevice(
        device: CastDeviceInfo,
        channel: ChannelEntity? = null,
        stream: StremioStream? = null
    ) {
        val router = mediaRouter ?: return
        val route = router.routes.firstOrNull { it.id == device.id } ?: run {
            _state.update { it.copy(errorMessage = "Device '${device.name}' is no longer available.") }
            refreshRoutes()
            return
        }

        pendingCastChannel = channel
        pendingCastStream = stream

        val currentSession = runCatching { castContext?.sessionManager?.currentCastSession }.getOrNull()
        if (route.isSelected && currentSession?.isConnected == true) {
            if (channel != null && stream != null) {
                loadStreamOnSession(currentSession, channel, stream)
            }
            return
        }

        _state.update {
            it.copy(
                isConnecting = true,
                connectedDeviceName = device.name,
                errorMessage = null
            )
        }
        runCatching { router.selectRoute(route) }
            .onFailure { err ->
                _state.update {
                    it.copy(
                        isConnecting = false,
                        errorMessage = err.message ?: "Unable to connect to ${device.name}."
                    )
                }
            }
    }

    fun castStream(channel: ChannelEntity, stream: StremioStream): Boolean {
        val session = runCatching { castContext?.sessionManager?.currentCastSession }.getOrNull()
        if (session?.isConnected != true) return false
        loadStreamOnSession(session, channel, stream)
        return true
    }

    private fun loadStreamOnSession(session: CastSession, channel: ChannelEntity, stream: StremioStream) {
        val url = stream.url
        if (url.isNullOrBlank()) {
            _state.update { it.copy(errorMessage = "This channel does not have a direct castable stream URL.") }
            return
        }
        val remote = session.remoteMediaClient ?: run {
            _state.update { it.copy(errorMessage = "TV player is still initializing. Please try again.") }
            return
        }
        attachRemoteClient(session)

        val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_TV_SHOW).apply {
            putString(MediaMetadata.KEY_TITLE, channel.name)
            val subtitle = listOfNotNull(
                channel.effectiveCountry,
                channel.effectiveLanguage,
                stream.qualityBadge ?: channel.effectiveQuality
            ).joinToString(" • ").ifBlank { "Live TV" }
            putString(MediaMetadata.KEY_SUBTITLE, subtitle)
            channel.logoUrl?.takeIf { it.startsWith("http") }?.let { logo ->
                runCatching { addImage(WebImage(Uri.parse(logo))) }
            }
        }

        val mimeType = resolveMimeType(stream)
        val mediaInfo = MediaInfo.Builder(url)
            .setStreamType(MediaInfo.STREAM_TYPE_LIVE)
            .setContentType(mimeType)
            .setMetadata(metadata)
            .build()

        val loadRequest = MediaLoadRequestData.Builder()
            .setMediaInfo(mediaInfo)
            .setAutoplay(true)
            .build()

        val hasHeaders = stream.requestHeaders.isNotEmpty()
        _state.update {
            it.copy(
                activeChannelTitle = channel.name,
                activeStreamUrl = url,
                remoteIsPlaying = true,
                hasCustomHeadersWarning = hasHeaders,
                errorMessage = null
            )
        }

        runCatching {
            remote.load(loadRequest).setResultCallback { result ->
                if (!result.status.isSuccess) {
                    val hint = if (hasHeaders) {
                        " This stream requires custom headers that Chromecast can't pass — try Screen Cast instead."
                    } else ""
                    _state.update {
                        it.copy(
                            remoteIsPlaying = false,
                            errorMessage = "TV could not start this stream (status ${result.status.statusCode}).$hint"
                        )
                    }
                }
            }
        }.onFailure { err ->
            _state.update {
                it.copy(
                    remoteIsPlaying = false,
                    errorMessage = err.message ?: "Failed to load stream on TV."
                )
            }
        }
    }

    fun toggleRemotePlayPause() {
        val remote = runCatching { castContext?.sessionManager?.currentCastSession?.remoteMediaClient }.getOrNull() ?: return
        runCatching {
            if (remote.isPlaying) remote.pause() else remote.play()
        }
    }

    fun toggleRemoteMute() {
        val session = runCatching { castContext?.sessionManager?.currentCastSession }.getOrNull() ?: return
        runCatching {
            val nextMute = !session.isMute
            session.isMute = nextMute
            _state.update { it.copy(remoteIsMuted = nextMute) }
        }
    }

    fun stopRemotePlayback() {
        val remote = runCatching { castContext?.sessionManager?.currentCastSession?.remoteMediaClient }.getOrNull() ?: return
        runCatching {
            remote.stop()
            _state.update {
                it.copy(
                    remoteIsPlaying = false,
                    activeChannelTitle = null,
                    activeStreamUrl = null
                )
            }
        }
    }

    fun disconnect() {
        pendingCastChannel = null
        pendingCastStream = null
        runCatching { castContext?.sessionManager?.endCurrentSession(true) }
        detachRemoteClient()
        _state.update {
            it.copy(
                isConnecting = false,
                isConnected = false,
                connectedDeviceName = null,
                activeChannelTitle = null,
                activeStreamUrl = null,
                remoteIsPlaying = false,
                hasCustomHeadersWarning = false,
                errorMessage = null
            )
        }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun release() {
        stopDiscovery()
        detachRemoteClient()
        if (listenerRegistered) {
            runCatching {
                castContext?.sessionManager?.removeSessionManagerListener(sessionListener, CastSession::class.java)
            }
            listenerRegistered = false
        }
    }

    private fun attachRemoteClient(session: CastSession) {
        val client = session.remoteMediaClient
        if (trackedRemoteClient === client) return
        detachRemoteClient()
        trackedRemoteClient = client
        runCatching { client?.registerCallback(remoteClientCallback) }
    }

    private fun detachRemoteClient() {
        runCatching { trackedRemoteClient?.unregisterCallback(remoteClientCallback) }
        trackedRemoteClient = null
    }

    private fun syncRemoteMediaStatus() {
        val session = runCatching { castContext?.sessionManager?.currentCastSession }.getOrNull() ?: return
        val remote = session.remoteMediaClient
        val mediaStatus = remote?.mediaStatus
        val playerState = mediaStatus?.playerState
        val isPlaying = playerState == MediaStatus.PLAYER_STATE_PLAYING ||
            playerState == MediaStatus.PLAYER_STATE_BUFFERING
        val title = mediaStatus?.mediaInfo?.metadata?.getString(MediaMetadata.KEY_TITLE)
        val url = mediaStatus?.mediaInfo?.contentId
        val muted = runCatching { session.isMute }.getOrDefault(false)
        _state.update {
            it.copy(
                remoteIsPlaying = isPlaying,
                remoteIsMuted = muted,
                activeChannelTitle = title ?: it.activeChannelTitle,
                activeStreamUrl = url ?: it.activeStreamUrl
            )
        }
    }

    companion object {
        fun resolveMimeType(stream: StremioStream): String = when (stream.sourceType) {
            StreamSourceType.DIRECT_HLS -> "application/x-mpegURL"
            StreamSourceType.DIRECT_DASH -> "application/dash+xml"
            StreamSourceType.DIRECT_MP4 -> "video/mp4"
            StreamSourceType.DIRECT_OTHER -> {
                val lower = stream.url?.lowercase().orEmpty()
                when {
                    lower.contains(".m3u8") -> "application/x-mpegURL"
                    lower.contains(".mpd") -> "application/dash+xml"
                    lower.contains(".mp4") -> "video/mp4"
                    lower.contains(".ts") -> "video/mp2t"
                    else -> "video/*"
                }
            }
            else -> "video/*"
        }

        fun openSystemCastSettings(context: Context): Boolean {
            val intent = Intent(Settings.ACTION_CAST_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return try {
                context.startActivity(intent)
                true
            } catch (_: ActivityNotFoundException) {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }.isSuccess
            }
        }

        fun openInExternalCastApp(context: Context, channel: ChannelEntity, stream: StremioStream): Boolean {
            val url = stream.url ?: return false
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(url), resolveMimeType(stream))
                putExtra("title", channel.name)
                putExtra(Intent.EXTRA_TITLE, channel.name)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return try {
                context.startActivity(
                    Intent.createChooser(intent, "Cast ${channel.name} with…")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
        }
    }
}
