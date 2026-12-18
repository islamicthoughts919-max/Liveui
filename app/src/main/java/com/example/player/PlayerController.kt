package com.example.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.example.data.classification.ClassificationEngine
import com.example.data.network.StremioStream
import com.example.data.network.StreamSourceType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

data class TrackOption(
    val id: String,
    val label: String,
    val language: String?,
    val groupIndex: Int,
    val trackIndex: Int,
    val isSelected: Boolean,
    val trackGroup: Tracks.Group
)

data class PlayerPlaybackState(
    val isBuffering: Boolean = false,
    val isPlaying: Boolean = false,
    val isMuted: Boolean = false,
    val volume: Float = 1f,
    val errorMessage: String? = null,
    val detectedWidth: Int = 0,
    val detectedHeight: Int = 0,
    val detectedQualityLabel: String? = null,
    val audioTracks: List<TrackOption> = emptyList(),
    val subtitleTracks: List<TrackOption> = emptyList(),
    val subtitlesDisabled: Boolean = false
) {
    val resolutionText: String?
        get() = if (detectedWidth > 0 && detectedHeight > 0) "${detectedWidth}×${detectedHeight}" else null
}

/**
 * Encapsulates AndroidX Media3 ExoPlayer with custom header support via OkHttpDataSource,
 * actual playback resolution detection, audio/subtitle track switching, and clean diagnostics.
 */
@OptIn(UnstableApi::class)
class PlayerController(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val onResolutionDetected: (quality: String, resolution: String) -> Unit = { _, _ -> },
    private val onStreamStartedSuccessfully: () -> Unit = {},
    private val onStreamFailed: (String) -> Unit = {}
) {
    private val trackSelector = DefaultTrackSelector(context)
    private var currentHeaders: Map<String, String> = emptyMap()
    private var startedCallbackFired = false

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(context)
        .setTrackSelector(trackSelector)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    private val _state = MutableStateFlow(PlayerPlaybackState())
    val state: StateFlow<PlayerPlaybackState> = _state.asStateFlow()

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val buffering = playbackState == Player.STATE_BUFFERING
            _state.update { it.copy(isBuffering = buffering) }
            if (playbackState == Player.STATE_READY && !startedCallbackFired) {
                startedCallbackFired = true
                _state.update { it.copy(errorMessage = null) }
                onStreamStartedSuccessfully()
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                val label = ClassificationEngine.qualityFromVideoDimensions(videoSize.width, videoSize.height)
                _state.update {
                    it.copy(
                        detectedWidth = videoSize.width,
                        detectedHeight = videoSize.height,
                        detectedQualityLabel = label
                    )
                }
                if (label != null) {
                    onResolutionDetected(label, "${videoSize.width}×${videoSize.height}")
                }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            val audio = mutableListOf<TrackOption>()
            val subtitles = mutableListOf<TrackOption>()

            tracks.groups.forEachIndexed { gIdx, group ->
                when (group.type) {
                    C.TRACK_TYPE_AUDIO -> {
                        for (tIdx in 0 until group.length) {
                            val format = group.getTrackFormat(tIdx)
                            val lang = format.language?.uppercase()
                            val label = format.label
                                ?: lang
                                ?: "Audio ${audio.size + 1}"
                            audio.add(
                                TrackOption(
                                    id = "a_${gIdx}_$tIdx",
                                    label = label,
                                    language = format.language,
                                    groupIndex = gIdx,
                                    trackIndex = tIdx,
                                    isSelected = group.isTrackSelected(tIdx),
                                    trackGroup = group
                                )
                            )
                        }
                    }
                    C.TRACK_TYPE_TEXT -> {
                        for (tIdx in 0 until group.length) {
                            val format = group.getTrackFormat(tIdx)
                            val lang = format.language?.uppercase()
                            val label = format.label
                                ?: lang
                                ?: "Subtitle ${subtitles.size + 1}"
                            subtitles.add(
                                TrackOption(
                                    id = "s_${gIdx}_$tIdx",
                                    label = label,
                                    language = format.language,
                                    groupIndex = gIdx,
                                    trackIndex = tIdx,
                                    isSelected = group.isTrackSelected(tIdx),
                                    trackGroup = group
                                )
                            )
                        }
                    }
                }
            }
            val anySubSelected = subtitles.any { it.isSelected }
            _state.update {
                it.copy(
                    audioTracks = audio,
                    subtitleTracks = subtitles,
                    subtitlesDisabled = !anySubSelected
                )
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val message = diagnosePlaybackError(error)
            _state.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = message
                )
            }
            onStreamFailed(message)
        }
    }

    init {
        exoPlayer.addListener(listener)
    }

    fun playStream(stream: StremioStream) {
        val url = stream.url
        if (url.isNullOrBlank()) {
            val reason = stream.incompatibleReason ?: "No playable stream URL available."
            _state.update { it.copy(errorMessage = reason, isBuffering = false) }
            onStreamFailed(reason)
            return
        }

        startedCallbackFired = false
        currentHeaders = stream.requestHeaders
        _state.update {
            it.copy(
                isBuffering = true,
                errorMessage = null,
                detectedWidth = 0,
                detectedHeight = 0,
                detectedQualityLabel = null
            )
        }

        val dataSourceFactory = OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent(currentHeaders["User-Agent"] ?: currentHeaders["user-agent"] ?: "LiveTV-Android/1.0")
            .apply {
                if (currentHeaders.isNotEmpty()) {
                    setDefaultRequestProperties(currentHeaders)
                }
            }

        val mediaItemBuilder = MediaItem.Builder().setUri(Uri.parse(url))
        when (stream.sourceType) {
            StreamSourceType.DIRECT_HLS -> mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
            StreamSourceType.DIRECT_DASH -> mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
            else -> Unit // Let Media3 sniff MP4/HLS/other formats automatically
        }

        val mediaSource = DefaultMediaSourceFactory(dataSourceFactory)
            .createMediaSource(mediaItemBuilder.build())

        exoPlayer.setMediaSource(mediaSource)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    fun stop() {
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            exoPlayer.play()
        }
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        exoPlayer.volume = clamped
        _state.update { it.copy(volume = clamped, isMuted = clamped == 0f) }
    }

    fun toggleMute() {
        val current = _state.value
        if (current.isMuted) {
            val restore = if (current.volume > 0f) current.volume else 1f
            exoPlayer.volume = restore
            _state.update { it.copy(isMuted = false, volume = restore) }
        } else {
            exoPlayer.volume = 0f
            _state.update { it.copy(isMuted = true) }
        }
    }

    fun selectAudioTrack(option: TrackOption) {
        val params = exoPlayer.trackSelectionParameters.buildUpon()
            .setOverrideForType(
                TrackSelectionOverride(option.trackGroup.mediaTrackGroup, listOf(option.trackIndex))
            )
            .build()
        exoPlayer.trackSelectionParameters = params
    }

    fun selectSubtitleTrack(option: TrackOption?) {
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        if (option == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
        } else {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(
                    TrackSelectionOverride(option.trackGroup.mediaTrackGroup, listOf(option.trackIndex))
                )
        }
        exoPlayer.trackSelectionParameters = builder.build()
    }

    fun release() {
        exoPlayer.removeListener(listener)
        exoPlayer.release()
    }

    private fun diagnosePlaybackError(error: PlaybackException): String {
        val cause = error.cause
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ->
                "Unable to connect to the broadcast server. Check your internet connection or try another source."
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                "Connection timed out while loading the stream. Try again or switch stream sources."
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                "The stream URL returned an HTTP error (${error.localizedMessage ?: "inaccessible"}). The provider may have moved or blocked this stream."
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ->
                "Unsupported stream format. The built-in player could not recognize this stream."
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED ->
                "Video decoder error on this device. Try switching to another stream source."
            PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED ->
                "Unencrypted HTTP playback is blocked by network policy."
            else -> when (cause) {
                is SocketTimeoutException -> "The stream timed out before playback started."
                is UnknownHostException -> "Stream server address could not be resolved."
                is SSLException -> "Secure TLS connection failed for this stream URL."
                is IOException -> "Network error while reading stream data."
                else -> "Playback failed (${error.errorCodeName}). Try retrying or switching streams."
            }
        }
    }
}
