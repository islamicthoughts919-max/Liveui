package com.example.data.repo

import com.example.data.classification.ClassificationStatus
import com.example.data.db.AddonDao
import com.example.data.db.ChannelDao
import com.example.data.db.ChannelEntity
import com.example.data.db.DismissedDuplicateEntity
import com.example.data.db.DuplicateDao
import com.example.data.db.ProgrammeDao
import com.example.data.db.ProgrammeEntity
import com.example.data.network.StremioApiClient
import com.example.data.network.StremioStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

sealed class StreamResolutionResult {
    data class Ready(
        val allStreams: List<StremioStream>,
        val playableStreams: List<StremioStream>,
        val incompatibleStreams: List<StremioStream>,
        val preferredStream: StremioStream
    ) : StreamResolutionResult()

    data class NoPlayableStream(
        val message: String,
        val incompatibleStreams: List<StremioStream> = emptyList()
    ) : StreamResolutionResult()

    data class Error(val message: String) : StreamResolutionResult()
}

class ChannelRepository(
    private val apiClient: StremioApiClient,
    private val addonDao: AddonDao,
    private val channelDao: ChannelDao,
    private val programmeDao: ProgrammeDao,
    private val duplicateDao: DuplicateDao
) {
    val visibleChannels: Flow<List<ChannelEntity>> = channelDao.observeVisibleChannels()
    val removedCandidates: Flow<List<ChannelEntity>> = channelDao.observeRemovedCandidates()
    val dismissedDuplicates: Flow<List<String>> = duplicateDao.observeDismissedKeys()

    fun observeChannel(channelKey: String): Flow<ChannelEntity?> = channelDao.observeChannelByKey(channelKey)

    fun observeUpcomingProgrammes(channelKey: String, nowMs: Long = System.currentTimeMillis()): Flow<List<ProgrammeEntity>> =
        programmeDao.observeUpcomingProgrammes(channelKey, nowMs)

    suspend fun toggleFavourite(channel: ChannelEntity) = withContext(Dispatchers.IO) {
        channelDao.setFavourite(channel.channelKey, !channel.isFavourite)
    }

    suspend fun recordWatched(channelKey: String) = withContext(Dispatchers.IO) {
        channelDao.recordWatched(channelKey, System.currentTimeMillis())
    }

    suspend fun rememberWorkingStream(channelKey: String, stream: StremioStream) = withContext(Dispatchers.IO) {
        val url = stream.url ?: return@withContext
        channelDao.rememberWorkingStream(channelKey, stream.index, stream.displayLabel, url)
    }

    suspend fun recordPlayFailure(channelKey: String, reason: String?) = withContext(Dispatchers.IO) {
        channelDao.recordPlayFailure(channelKey, reason)
    }

    suspend fun updateDetectedQuality(channelKey: String, quality: String, resolution: String) =
        withContext(Dispatchers.IO) {
            channelDao.updateDetectedQuality(channelKey, quality, resolution)
        }

    suspend fun confirmClassification(
        channelKey: String,
        country: String?,
        language: String?,
        quality: String?,
        genres: List<String>? = null
    ) = withContext(Dispatchers.IO) {
        channelDao.saveUserClassification(
            key = channelKey,
            country = country?.takeIf { it.isNotBlank() && !it.equals("Unknown", true) },
            language = language?.takeIf { it.isNotBlank() && !it.equals("Unknown", true) },
            quality = quality?.takeIf { it.isNotBlank() && !it.equals("Unknown", true) },
            genresCsv = genres?.joinToString("|"),
            status = ClassificationStatus.USER_CONFIRMED.name
        )
    }

    suspend fun leaveUnclassified(channelKey: String) = withContext(Dispatchers.IO) {
        channelDao.saveUserClassification(
            key = channelKey,
            country = null,
            language = null,
            quality = null,
            genresCsv = null,
            status = ClassificationStatus.USER_UNCLASSIFIED.name
        )
    }

    suspend fun skipReview(channelKey: String) = withContext(Dispatchers.IO) {
        channelDao.updateClassificationStatus(
            key = channelKey,
            status = ClassificationStatus.USER_SKIPPED.name
        )
    }

    suspend fun mergeDuplicate(primaryKey: String, secondaryKey: String) = withContext(Dispatchers.IO) {
        channelDao.mergeChannel(secondaryKey, primaryKey)
    }

    suspend fun dismissDuplicate(pairKey: String) = withContext(Dispatchers.IO) {
        duplicateDao.dismissPair(DismissedDuplicateEntity(pairKey))
    }

    suspend fun keepRemovedChannels(keys: List<String>) = withContext(Dispatchers.IO) {
        if (keys.isNotEmpty()) channelDao.keepRemovedChannels(keys)
    }

    suspend fun deleteAllRemovedChannels() = withContext(Dispatchers.IO) {
        channelDao.deleteAllRemovedChannels()
    }

    /**
     * Resolves streams for a single channel strictly on demand.
     * Uses the exact original channel ID as videoId (including when metadata contains programme videos).
     * Prioritizes direct HTTPS streams over HTTP, and respects the user's last working stream.
     */
    suspend fun resolveStreams(channel: ChannelEntity): StreamResolutionResult = withContext(Dispatchers.IO) {
        val addon = addonDao.getAddonById(channel.addonId)
            ?: return@withContext StreamResolutionResult.Error("The source add-on for this channel is no longer connected.")

        val streamsResult = apiClient.fetchStreams(
            baseUrl = addon.baseUrl,
            type = channel.contentType,
            channelId = channel.originalId
        )

        if (streamsResult.isFailure) {
            val message = streamsResult.exceptionOrNull()?.message
                ?: "Unable to reach the add-on stream endpoint."
            return@withContext StreamResolutionResult.Error(message)
        }

        val allStreams = streamsResult.getOrThrow()
        if (allStreams.isEmpty()) {
            return@withContext StreamResolutionResult.NoPlayableStream(
                message = "The add-on returned no stream sources for ${channel.name}."
            )
        }

        // Prioritize direct HTTPS streams over HTTP while preserving relative order
        val playable = allStreams.filter { it.isPlayableInternally }
            .sortedByDescending { if (it.isHttps) 1 else 0 }
        val incompatible = allStreams.filterNot { it.isPlayableInternally }

        if (playable.isEmpty()) {
            val typesDesc = incompatible.map { it.streamFormatBadge }.distinct().joinToString(", ")
            return@withContext StreamResolutionResult.NoPlayableStream(
                message = "No compatible direct HTTP/HTTPS streams returned (found: $typesDesc). These cannot play inside the built-in player.",
                incompatibleStreams = incompatible
            )
        }

        // Recall last working stream if still offered by the add-on
        val preferred = playable.firstOrNull {
            !channel.lastWorkingStreamUrl.isNullOrBlank() && it.url == channel.lastWorkingStreamUrl
        } ?: playable.first()

        StreamResolutionResult.Ready(
            allStreams = allStreams,
            playableStreams = playable,
            incompatibleStreams = incompatible,
            preferredStream = preferred
        )
    }

    /**
     * Fetches fresh meta/EPG on demand when the user opens a channel and the add-on declares meta/EPG.
     */
    suspend fun refreshChannelMetaAndEpg(channel: ChannelEntity) = withContext(Dispatchers.IO) {
        val addon = addonDao.getAddonById(channel.addonId) ?: return@withContext
        if (!addon.supportsMeta) return@withContext
        val detail = apiClient.fetchMeta(addon.baseUrl, channel.contentType, channel.originalId).getOrNull()
            ?: return@withContext

        if (detail.programmes.isNotEmpty()) {
            val entities = detail.programmes.mapNotNull { prog ->
                val start = prog.startTimeMs ?: return@mapNotNull null
                val end = prog.endTimeMs ?: return@mapNotNull null
                ProgrammeEntity(
                    programmeKey = "${channel.channelKey}::${prog.id}::$start",
                    channelKey = channel.channelKey,
                    title = prog.title,
                    description = prog.description,
                    startTimeMs = start,
                    endTimeMs = end,
                    thumbnailUrl = prog.thumbnail
                )
            }
            if (entities.isNotEmpty()) {
                programmeDao.deleteForChannel(channel.channelKey)
                programmeDao.upsertProgrammes(entities)
            }
        }
    }
}
