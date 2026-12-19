package com.example.data.repo

import com.example.data.classification.BroadcastMappingEngine
import com.example.data.classification.ClassificationEngine
import com.example.data.classification.ClassificationStatus
import com.example.data.classification.RegistryScanResult
import com.example.data.db.AddonDao
import com.example.data.db.BouquetChannelLink
import com.example.data.db.BouquetDao
import com.example.data.db.ChannelDao
import com.example.data.db.ChannelEntity
import com.example.data.db.ChannelSourceDao
import com.example.data.db.ChannelSourceEntity
import com.example.data.db.DismissedDuplicateEntity
import com.example.data.db.DuplicateDao
import com.example.data.db.ProgrammeDao
import com.example.data.db.ProgrammeEntity
import com.example.data.network.StremioApiClient
import com.example.data.network.StremioStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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
    private val bouquetDao: BouquetDao,
    private val channelDao: ChannelDao,
    private val channelSourceDao: ChannelSourceDao,
    private val programmeDao: ProgrammeDao,
    private val duplicateDao: DuplicateDao
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    val visibleChannels: Flow<List<ChannelEntity>> = channelDao.observeChannelsChangeToken()
        .mapLatest { loadAllVisibleChannelsPaged() }

    @OptIn(ExperimentalCoroutinesApi::class)
    val allBouquetLinks: Flow<List<BouquetChannelLink>> = channelSourceDao.observeSourcesChangeToken()
        .mapLatest { loadAllBouquetLinksPaged() }

    val removedCandidates: Flow<List<ChannelEntity>> = channelDao.observeRemovedCandidates()
    val dismissedDuplicates: Flow<List<String>> = duplicateDao.observeDismissedKeys()
    val hiddenChannelsCount: Flow<Int> = channelDao.observeHiddenChannelsCount()

    /**
     * Reads all visible channels in small 200-row pages so Android's 2MB CursorWindow limit
     * can never crash startup even with thousands of channels or large text fields.
     */
    suspend fun loadAllVisibleChannelsPaged(): List<ChannelEntity> = withContext(Dispatchers.IO) {
        val total = channelDao.countVisibleChannels()
        if (total == 0) return@withContext emptyList()
        val result = ArrayList<ChannelEntity>(total)
        val pageSize = 200
        var offset = 0
        while (offset < total) {
            val page = try {
                channelDao.getVisibleChannelsPage(pageSize, offset)
            } catch (_: Exception) {
                // Retry in smaller chunks down to single rows to isolate any oversized record
                readVisibleChannelsSafely(offset, minOf(pageSize, total - offset))
            }
            if (page.isEmpty()) break
            result.addAll(page)
            offset += pageSize
        }
        result
    }

    private suspend fun readVisibleChannelsSafely(startOffset: Int, count: Int): List<ChannelEntity> {
        val collected = ArrayList<ChannelEntity>(count)
        var pos = startOffset
        val end = startOffset + count
        while (pos < end) {
            val chunk = minOf(20, end - pos)
            val rows = try {
                channelDao.getVisibleChannelsPage(chunk, pos)
            } catch (_: Exception) {
                val singles = mutableListOf<ChannelEntity>()
                for (i in pos until pos + chunk) {
                    runCatching { channelDao.getVisibleChannelsPage(1, i) }
                        .getOrNull()
                        ?.let { singles.addAll(it) }
                }
                singles
            }
            collected.addAll(rows)
            pos += chunk
        }
        return collected
    }

    suspend fun loadAllBouquetLinksPaged(): List<BouquetChannelLink> = withContext(Dispatchers.IO) {
        val total = channelSourceDao.countBouquetLinks()
        if (total == 0) return@withContext emptyList()
        val result = ArrayList<BouquetChannelLink>(total)
        val pageSize = 1000
        var offset = 0
        while (offset < total) {
            val page = runCatching {
                channelSourceDao.getBouquetLinksPage(pageSize, offset)
            }.getOrDefault(emptyList())
            if (page.isEmpty()) break
            result.addAll(page)
            offset += pageSize
        }
        result
    }

    fun observeChannel(channelKey: String): Flow<ChannelEntity?> = channelDao.observeChannelByKey(channelKey)

    fun observeUpcomingProgrammes(channelKey: String, nowMs: Long = System.currentTimeMillis()): Flow<List<ProgrammeEntity>> =
        programmeDao.observeUpcomingProgrammes(channelKey, nowMs)

    suspend fun toggleFavourite(channel: ChannelEntity) = withContext(Dispatchers.IO) {
        channelDao.setFavourite(channel.channelKey, !channel.isFavourite)
    }

    suspend fun setChannelHidden(channelKey: String, hidden: Boolean) = withContext(Dispatchers.IO) {
        channelDao.setHidden(channelKey, hidden)
    }

    suspend fun unhideAllChannels() = withContext(Dispatchers.IO) {
        channelDao.unhideAllChannels()
    }

    suspend fun loadAllHiddenChannelsPaged(): List<ChannelEntity> = withContext(Dispatchers.IO) {
        val total = channelDao.countHiddenChannels()
        if (total == 0) return@withContext emptyList()
        val result = ArrayList<ChannelEntity>(total)
        val pageSize = 200
        var offset = 0
        while (offset < total) {
            val page = runCatching {
                channelDao.getHiddenChannelsPage(pageSize, offset)
            }.getOrDefault(emptyList())
            if (page.isEmpty()) break
            result.addAll(page)
            offset += pageSize
        }
        result
    }

    suspend fun deleteChannel(channelKey: String) = withContext(Dispatchers.IO) {
        channelSourceDao.deleteSourcesForChannel(channelKey)
        programmeDao.deleteForChannel(channelKey)
        channelDao.deleteMergedIntoChannel(channelKey)
        channelDao.deleteChannelByKey(channelKey)
    }

    suspend fun hideChannels(channelKeys: List<String>) = withContext(Dispatchers.IO) {
        if (channelKeys.isEmpty()) return@withContext
        val now = System.currentTimeMillis()
        channelKeys.chunked(400).forEach { batch ->
            channelDao.setHiddenBatch(batch, true, now)
        }
    }

    suspend fun deleteChannels(channelKeys: List<String>) = withContext(Dispatchers.IO) {
        if (channelKeys.isEmpty()) return@withContext
        channelKeys.chunked(400).forEach { batch ->
            channelSourceDao.deleteSourcesForChannels(batch)
            batch.forEach { programmeDao.deleteForChannel(it) }
            channelDao.deleteMergedIntoChannels(batch)
            channelDao.deleteChannelsByKeys(batch)
        }
    }

    /**
     * Deletes one bouquet completely, removing exclusive channels while keeping shared ones.
     */
    suspend fun deleteBouquet(bouquetKey: String): Int = deleteBouquets(listOf(bouquetKey))

    /**
     * Deletes multiple bouquets completely in a single pass.
     * - Removes every channel_source row belonging to any selected bouquet.
     * - Deletes any channel that has NO remaining sources in any other bouquet.
     * - Keeps multi-source channels that still belong to remaining bouquets (and updates their count/bouquetKey).
     * Returns the count of exclusive channels deleted.
     */
    suspend fun deleteBouquets(bouquetKeys: List<String>): Int = withContext(Dispatchers.IO) {
        val distinctKeys = bouquetKeys.distinct()
        if (distinctKeys.isEmpty()) return@withContext 0
        val deletedKeySet = distinctKeys.toSet()

        val affectedKeys = mutableSetOf<String>()
        distinctKeys.chunked(400).forEach { batch ->
            channelSourceDao.getSourcesForBouquets(batch).forEach { affectedKeys.add(it.channelKey) }
            affectedKeys.addAll(channelDao.getChannelKeysWithPrimaryBouquets(batch))
        }

        distinctKeys.chunked(400).forEach { batch ->
            channelSourceDao.deleteSourcesForBouquets(batch)
        }

        val toDelete = mutableListOf<String>()
        for (chKey in affectedKeys) {
            val remaining = channelSourceDao.getSourcesForChannel(chKey)
            if (remaining.isEmpty()) {
                toDelete.add(chKey)
            } else {
                val distinctCount = remaining.map { "${it.addonId}|${it.originalId}" }.distinct().size.coerceAtLeast(1)
                channelDao.updateSourceCount(chKey, distinctCount)
                val ch = channelDao.getChannelByKey(chKey)
                if (ch?.bouquetKey in deletedKeySet) {
                    channelDao.updateBouquetKey(
                        chKey,
                        remaining.firstOrNull { it.bouquetKey != null && it.bouquetKey !in deletedKeySet }?.bouquetKey
                    )
                }
            }
        }

        if (toDelete.isNotEmpty()) {
            deleteChannels(toDelete)
        }
        distinctKeys.chunked(400).forEach { batch ->
            bouquetDao.deleteBouquets(batch)
        }
        toDelete.size
    }

    suspend fun recordWatched(channelKey: String) = withContext(Dispatchers.IO) {
        channelDao.recordWatched(channelKey, System.currentTimeMillis())
    }

    suspend fun clearRecentlyWatched() = withContext(Dispatchers.IO) {
        channelDao.clearAllRecentlyWatched()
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
        genres: List<String>? = null,
        name: String? = null
    ) = withContext(Dispatchers.IO) {
        val current = channelDao.getChannelByKey(channelKey)
        val resolvedName = name?.trim()?.takeIf { it.isNotEmpty() } ?: current?.name ?: return@withContext
        channelDao.saveUserClassification(
            key = channelKey,
            name = resolvedName,
            country = country?.takeIf { it.isNotBlank() && !it.equals("Unknown", true) },
            language = language?.takeIf { it.isNotBlank() && !it.equals("Unknown", true) },
            quality = quality?.takeIf { it.isNotBlank() && !it.equals("Unknown", true) },
            genresCsv = genres?.joinToString("|"),
            status = ClassificationStatus.USER_CONFIRMED.name
        )
    }

    suspend fun leaveUnclassified(channelKey: String) = withContext(Dispatchers.IO) {
        val current = channelDao.getChannelByKey(channelKey) ?: return@withContext
        channelDao.saveUserClassification(
            key = channelKey,
            name = current.name,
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
        channelSourceDao.reassignSources(secondaryKey, primaryKey)
        channelDao.mergeChannel(secondaryKey, primaryKey)
        val count = channelSourceDao.getSourcesForChannel(primaryKey)
            .map { "${it.addonId}|${it.originalId}" }.distinct().size.coerceAtLeast(1)
        channelDao.updateSourceCount(primaryKey, count)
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
     * Dedicated Official Broadcast Mapping Engine scan (India #1 priority).
     * 1. Attempts to fetch the live public IPTV-org official channel registry (HTTPS, no key).
     * 2. Scans ALL visible channels (skipping user-confirmed edits so manual changes are never lost).
     * 3. Maps official broadcast name, country, language, category, and name-based quality (FHD/HD/SD).
     */
    suspend fun runOfficialBroadcastMappingScan(
        onProgress: (done: Int, total: Int, status: String) -> Unit = { _, _, _ -> }
    ): RegistryScanResult = withContext(Dispatchers.IO) {
        val channels = loadAllVisibleChannelsPaged()
        val total = channels.size
        onProgress(0, total, "Connecting to official broadcast registry…")
        val onlineRegistry = BroadcastMappingEngine.fetchOnlineOfficialRegistry(apiClient.okHttpClient)
        val usedOnline = onlineRegistry.isNotEmpty()

        val updates = mutableListOf<ChannelEntity>()
        var matched = 0
        var indianMatched = 0
        var unmatched = 0

        channels.forEachIndexed { idx, ch ->
            if (idx % 10 == 0 || idx == total - 1) {
                onProgress(
                    idx + 1, total,
                    if (usedOnline) "Mapping Indian & global channels against ${onlineRegistry.size} official entries…"
                    else "Mapping channels against curated Indian & global broadcast database…"
                )
            }

            if (ch.userConfirmed) {
                matched++
                if (ch.isIndianChannel) indianMatched++
                return@forEachIndexed
            }

            val match = BroadcastMappingEngine.matchChannel(ch.name, onlineRegistry)
            val nameQuality = ch.advertisedQuality ?: ClassificationEngine.parseQualityFromChannelName(ch.name)

            if (match != null) {
                matched++
                if (match.country.equals("India", ignoreCase = true)) indianMatched++

                val mergedGenres = buildList {
                    addAll(ch.effectiveGenres)
                    match.category?.let { add(it) }
                }.distinct()

                val resolvedLang = match.language ?: ch.autoLanguage
                val status = if (resolvedLang != null) {
                    ClassificationStatus.AUTO_HIGH.name
                } else {
                    ClassificationStatus.REVIEW_REQUIRED.name
                }

                updates.add(
                    ch.copy(
                        normalizedName = BroadcastMappingEngine.normalizeBaseChannelName(ch.name),
                        officialName = match.officialName,
                        mappingSource = match.source,
                        autoCountry = match.country,
                        countryConfidence = "HIGH",
                        autoLanguage = resolvedLang,
                        languageConfidence = if (resolvedLang != null) "HIGH" else ch.languageConfidence,
                        advertisedQuality = nameQuality,
                        genresCsv = mergedGenres.joinToString("|"),
                        overallConfidence = if (resolvedLang != null) "HIGH" else "MEDIUM",
                        confidenceScore = if (resolvedLang != null) 96 else 75,
                        classificationStatus = status,
                        evidence = "Mapped to '${match.officialName}' via ${match.source}",
                        uncertaintyReason = if (resolvedLang == null) "Country verified; please confirm primary language." else null,
                        updatedAtMs = System.currentTimeMillis()
                    )
                )
            } else {
                unmatched++
                // Still ensure name-based quality rule is applied cleanly if missing
                if (nameQuality != ch.advertisedQuality) {
                    updates.add(
                        ch.copy(
                            normalizedName = BroadcastMappingEngine.normalizeBaseChannelName(ch.name),
                            advertisedQuality = nameQuality,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                }
            }
        }

        if (updates.isNotEmpty()) {
            updates.chunked(400).forEach { batch ->
                channelDao.upsertChannels(batch)
            }
        }

        RegistryScanResult(
            scannedCount = total,
            matchedCount = matched,
            indianMatchedCount = indianMatched,
            usedOnlineRegistry = usedOnline,
            registrySize = onlineRegistry.size,
            unmatchedCount = unmatched
        )
    }

    /**
     * Resolves streams across ALL linked sources for a consolidated channel (with bounded concurrency).
     * Tags every stream with its exact add-on / bouquet origin so the player shows all available sources!
     */
    suspend fun resolveStreams(channel: ChannelEntity): StreamResolutionResult = withContext(Dispatchers.IO) {
        val linkedSources = channelSourceDao.getSourcesForChannel(channel.channelKey)
            .distinctBy { "${it.addonId}::${it.contentType.lowercase()}::${it.originalId}" }

        val sourcesToQuery = linkedSources.ifEmpty {
            listOf(
                ChannelSourceEntity(
                    sourceKey = channel.channelKey,
                    channelKey = channel.channelKey,
                    addonId = channel.addonId,
                    addonName = "",
                    bouquetKey = channel.bouquetKey,
                    bouquetName = channel.sourceCatalogName,
                    originalId = channel.originalId,
                    contentType = channel.contentType,
                    rawName = channel.name,
                    qualityTag = channel.advertisedQuality
                )
            )
        }

        val allAddons = addonDao.getAllAddons().associateBy { it.addonId }
        val semaphore = Semaphore(4)
        var lastErrorMsg: String? = null
        val collected = mutableListOf<StremioStream>()

        coroutineScope {
            val responses = sourcesToQuery.map { src ->
                async {
                    semaphore.withPermit {
                        val addon = allAddons[src.addonId] ?: return@withPermit Result.failure(
                            IllegalStateException("Source add-on is no longer connected.")
                        )
                        val originLabel = buildString {
                            val label = src.bouquetName?.takeIf { it.isNotBlank() } ?: addon.displayName
                            append(label)
                            if (!src.qualityTag.isNullOrBlank()) append(" • ${src.qualityTag}")
                        }
                        apiClient.fetchStreams(
                            baseUrl = addon.baseUrl,
                            type = src.contentType,
                            channelId = src.originalId
                        ).map { list ->
                            list.map { stream ->
                                stream.copy(sourceOriginLabel = originLabel)
                            }
                        }
                    }
                }
            }.awaitAll()

            responses.forEach { res ->
                res.fold(
                    onSuccess = { list -> collected.addAll(list) },
                    onFailure = { err -> lastErrorMsg = err.message }
                )
            }
        }

        if (collected.isEmpty()) {
            val err = lastErrorMsg
            return@withContext if (err != null) {
                StreamResolutionResult.Error(err)
            } else {
                StreamResolutionResult.NoPlayableStream(
                    message = "The connected add-on source(s) returned no streams for ${channel.name}."
                )
            }
        }

        // Deduplicate identical direct URLs while preserving distinct sources & reassign clean indices
        val deduped = mutableListOf<StremioStream>()
        val seenUrls = mutableSetOf<String>()
        collected.forEachIndexed { _, stream ->
            val u = stream.url?.trim()
            if (!u.isNullOrBlank()) {
                if (seenUrls.add(u)) {
                    deduped.add(stream.copy(index = deduped.size))
                }
            } else {
                deduped.add(stream.copy(index = deduped.size))
            }
        }

        val playable = deduped.filter { it.isPlayableInternally }
            .sortedByDescending { if (it.isHttps) 1 else 0 }
        val incompatible = deduped.filterNot { it.isPlayableInternally }

        if (playable.isEmpty()) {
            val typesDesc = incompatible.map { it.streamFormatBadge }.distinct().joinToString(", ")
            return@withContext StreamResolutionResult.NoPlayableStream(
                message = "No compatible direct HTTP/HTTPS streams returned (found: $typesDesc). These cannot play inside the built-in player.",
                incompatibleStreams = incompatible
            )
        }

        val preferred = playable.firstOrNull {
            !channel.lastWorkingStreamUrl.isNullOrBlank() && it.url == channel.lastWorkingStreamUrl
        } ?: playable.first()

        StreamResolutionResult.Ready(
            allStreams = deduped,
            playableStreams = playable,
            incompatibleStreams = incompatible,
            preferredStream = preferred
        )
    }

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
