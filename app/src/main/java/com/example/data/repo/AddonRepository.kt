package com.example.data.repo

import com.example.data.classification.BroadcastMappingEngine
import com.example.data.classification.ClassificationEngine
import com.example.data.classification.ClassificationStatus
import com.example.data.db.AddonDao
import com.example.data.db.AddonEntity
import com.example.data.db.BouquetDao
import com.example.data.db.BouquetEntity
import com.example.data.db.ChannelDao
import com.example.data.db.ChannelEntity
import com.example.data.db.ChannelSourceDao
import com.example.data.db.ChannelSourceEntity
import com.example.data.db.DuplicateDao
import com.example.data.db.ProgrammeDao
import com.example.data.db.ProgrammeEntity
import com.example.data.network.ManifestCompatibilityReport
import com.example.data.network.StremioApiClient
import com.example.data.network.StremioCatalogDef
import com.example.data.network.StremioMetaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AddonImportSummary(
    val addon: AddonEntity,
    val discoveredChannels: Int,
    val bouquetCount: Int,
    val consolidatedCount: Int,
    val newlyAddedCount: Int,
    val updatedCount: Int,
    val removedCandidateCount: Int,
    val reviewRequiredCount: Int,
    val excludedByLanguageCount: Int = 0,
    val warnings: List<String>
)

private data class DiscoveredBouquetItem(
    val bouquetKey: String,
    val bouquetDisplayName: String,
    val catalog: StremioCatalogDef,
    val genreOption: String?,
    val meta: StremioMetaItem
)

class AddonRepository(
    private val apiClient: StremioApiClient,
    private val addonDao: AddonDao,
    private val bouquetDao: BouquetDao,
    private val channelDao: ChannelDao,
    private val channelSourceDao: ChannelSourceDao,
    private val programmeDao: ProgrammeDao,
    private val duplicateDao: DuplicateDao
) {
    val addons: Flow<List<AddonEntity>> = addonDao.observeAllAddons()
    val bouquets: Flow<List<BouquetEntity>> = bouquetDao.observeAllBouquets()

    suspend fun validateManifest(rawUrl: String): Result<ManifestCompatibilityReport> {
        return apiClient.fetchAndValidateManifest(rawUrl)
    }

    suspend fun importAddon(
        report: ManifestCompatibilityReport,
        customName: String? = null,
        enrichMeta: Boolean = true,
        onlyAllowedLanguages: Boolean = true,
        onProgress: (String) -> Unit = {}
    ): Result<AddonImportSummary> = withContext(Dispatchers.IO) {
        if (!report.isCompatible) {
            return@withContext Result.failure(
                IllegalStateException(report.incompatibilityReason ?: "Add-on is not a compatible Live TV provider.")
            )
        }

        val manifest = report.manifest
        val addonId = computeAddonKey(manifest.id, report.manifestUrl)
        val existingAddon = addonDao.getAddonById(addonId) ?: addonDao.getAddonByUrl(report.manifestUrl)
        val resolvedAddonId = existingAddon?.addonId ?: addonId
        val addonDisplayName = customName?.takeIf { it.isNotBlank() } ?: existingAddon?.displayName ?: manifest.name

        onProgress("Discovering Live TV bouquets…")
        val warnings = report.warnings.toMutableList()
        val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

        val bouquetEntities = mutableListOf<BouquetEntity>()
        val discoveredEntries = mutableListOf<DiscoveredBouquetItem>()
        val uniqueMetaById = linkedMapOf<String, StremioMetaItem>()
        var bouquetIndex = 0
        val semaphore = Semaphore(4)

        for (catalog in report.liveTvCatalogs) {
            if (catalog.hasRequiredExtraWithoutOptions) {
                warnings.add("Skipped catalog '${catalog.name}' because it requires an unsupported input parameter.")
                continue
            }

            val genreOptions = catalog.genreOptions.filterNot { opt ->
                onlyAllowedLanguages && ClassificationEngine.isExcludedLanguageLabel(opt)
            }
            if (catalog.genreOptions.isNotEmpty() && genreOptions.isEmpty()) {
                continue
            }
            if (genreOptions.isNotEmpty()) {
                // Treat every declared genre option as its own bouquet (like "Clown IPTV (tv) · India   26")
                onProgress("Scanning ${genreOptions.size} bouquets in ${catalog.name}…")
                val results = coroutineScope {
                    genreOptions.mapIndexed { idx, genreOpt ->
                        async {
                            semaphore.withPermit {
                                val res = apiClient.fetchCatalogPage(
                                    baseUrl = report.baseUrl,
                                    catalog = catalog,
                                    genre = genreOpt,
                                    dateIso = if (catalog.supportsDate) todayIso else null
                                )
                                Triple(idx, genreOpt, res)
                            }
                        }
                    }.awaitAll()
                }
                for ((_, genreOpt, res) in results.sortedBy { it.first }) {
                    val items = res.getOrNull().orEmpty()
                        .filter { it.type.lowercase(Locale.ROOT) in StremioCatalogDef.LIVE_TV_TYPES }
                    if (items.isEmpty()) continue
                    val bKey = "$resolvedAddonId::${catalog.type.lowercase()}::${catalog.id}::$genreOpt"
                    val isIndia = genreOpt.contains("india", ignoreCase = true)
                    val display = "$addonDisplayName (${catalog.type}) · $genreOpt"
                    bouquetEntities.add(
                        BouquetEntity(
                            bouquetKey = bKey,
                            addonId = resolvedAddonId,
                            addonName = addonDisplayName,
                            contentType = catalog.type,
                            catalogId = catalog.id,
                            catalogName = catalog.name,
                            genreOption = genreOpt,
                            displayName = display,
                            channelCount = items.size,
                            isIndiaPriority = isIndia,
                            orderIndex = bouquetIndex++
                        )
                    )
                    items.forEach { item ->
                        discoveredEntries.add(DiscoveredBouquetItem(bKey, display, catalog, genreOpt, item))
                        uniqueMetaById.putIfAbsent("${item.type.lowercase()}::${item.id}", item)
                    }
                }
            } else {
                onProgress("Loading bouquet: ${catalog.name}")
                val items = fetchFullCatalog(
                    baseUrl = report.baseUrl,
                    catalog = catalog,
                    dateIso = if (catalog.supportsDate) todayIso else null
                ).getOrElse { err ->
                    warnings.add("Catalog '${catalog.name}' could not be read: ${err.message}")
                    emptyList()
                }.filter { it.type.lowercase(Locale.ROOT) in StremioCatalogDef.LIVE_TV_TYPES }

                if (items.isNotEmpty()) {
                    val bKey = "$resolvedAddonId::${catalog.type.lowercase()}::${catalog.id}"
                    val isIndia = catalog.name.contains("india", ignoreCase = true) ||
                        catalog.id.contains("india", ignoreCase = true)
                    val display = "$addonDisplayName (${catalog.type}) · ${catalog.name}"
                    bouquetEntities.add(
                        BouquetEntity(
                            bouquetKey = bKey,
                            addonId = resolvedAddonId,
                            addonName = addonDisplayName,
                            contentType = catalog.type,
                            catalogId = catalog.id,
                            catalogName = catalog.name,
                            genreOption = null,
                            displayName = display,
                            channelCount = items.size,
                            isIndiaPriority = isIndia,
                            orderIndex = bouquetIndex++
                        )
                    )
                    items.forEach { item ->
                        discoveredEntries.add(DiscoveredBouquetItem(bKey, display, catalog, null, item))
                        uniqueMetaById.putIfAbsent("${item.type.lowercase()}::${item.id}", item)
                    }
                }
            }
        }

        if (uniqueMetaById.isEmpty() && existingAddon != null) {
            val failedAddon = existingAddon.copy(
                lastSyncStatus = "Sync warning",
                lastError = "No channels returned during refresh. Previously imported channels were preserved."
            )
            addonDao.upsertAddon(failedAddon)
            return@withContext Result.failure(
                IllegalStateException("Refresh returned no Live TV channels. Existing channels were preserved.")
            )
        }

        // Bounded meta enrichment for items missing metadata
        val enrichedByKey = if (enrichMeta && manifest.hasMetaResource && uniqueMetaById.isNotEmpty()) {
            onProgress("Enriching channel metadata (${uniqueMetaById.size} unique)…")
            enrichItemsBounded(
                baseUrl = report.baseUrl,
                manifestSupportsMeta = { type, id -> manifest.supportsMetaFor(type, id) },
                items = uniqueMetaById.values.toList()
            ).associateBy { "${it.type.lowercase()}::${it.id}" }
        } else {
            uniqueMetaById
        }

        val existingByKey = loadChannelsForAddonPaged(resolvedAddonId).associateBy { it.channelKey }
        val now = System.currentTimeMillis()
        var newlyAdded = 0
        var updated = 0
        var reviewRequired = 0
        var excludedByLanguage = 0
        val seenKeys = mutableSetOf<String>()
        val programmeEntities = mutableListOf<ProgrammeEntity>()
        val sourceEntities = mutableListOf<ChannelSourceEntity>()

        // Track first bouquet key per unique item id
        val firstBouquetByMetaKey = mutableMapOf<String, String>()
        discoveredEntries.forEach { entry ->
            val mk = "${entry.meta.type.lowercase()}::${entry.meta.id}"
            firstBouquetByMetaKey.putIfAbsent(mk, entry.bouquetKey)
        }

        val keptMetaKeys = mutableSetOf<String>()
        val entitiesToUpsert = enrichedByKey.values.mapNotNull { meta ->
            val channelKey = ChannelEntity.buildKey(resolvedAddonId, meta.type, meta.id)
            val existing = existingByKey[channelKey]
            val classified = ClassificationEngine.classify(meta)

            if (onlyAllowedLanguages && existing?.userConfirmed != true &&
                ClassificationEngine.shouldExcludeByLanguage(
                    detectedLanguage = classified.language,
                    suggestedLanguages = classified.suggestedLanguages,
                    channelName = meta.name,
                    bouquetOrCatalogName = meta.sourceCatalogName
                )
            ) {
                excludedByLanguage++
                return@mapNotNull null
            }

            seenKeys.add(channelKey)
            val metaKey = "${meta.type.lowercase()}::${meta.id}"
            keptMetaKeys.add(metaKey)
            val normalizedName = BroadcastMappingEngine.normalizeBaseChannelName(meta.name)
            val curated = BroadcastMappingEngine.matchCurated(meta.name)

            if (existing == null) newlyAdded++ else updated++

            val preserveUser = existing?.userConfirmed == true
            val effectiveStatus = when {
                preserveUser -> existing!!.classificationStatus
                existing?.classificationStatus == ClassificationStatus.USER_SKIPPED.name ->
                    ClassificationStatus.USER_SKIPPED.name
                existing?.classificationStatus == ClassificationStatus.USER_UNCLASSIFIED.name ->
                    ClassificationStatus.USER_UNCLASSIFIED.name
                else -> classified.status.name
            }

            if (!preserveUser && effectiveStatus == ClassificationStatus.REVIEW_REQUIRED.name) {
                reviewRequired++
            }

            meta.programmes.forEach { prog ->
                val start = prog.startTimeMs ?: return@forEach
                val end = prog.endTimeMs ?: return@forEach
                programmeEntities.add(
                    ProgrammeEntity(
                        programmeKey = "$channelKey::${prog.id}::$start",
                        channelKey = channelKey,
                        title = prog.title,
                        description = prog.description,
                        startTimeMs = start,
                        endTimeMs = end,
                        thumbnailUrl = prog.thumbnail
                    )
                )
            }

            ChannelEntity(
                channelKey = channelKey,
                addonId = resolvedAddonId,
                originalId = meta.id,
                contentType = meta.type,
                name = if (existing?.userConfirmed == true) existing.name else meta.name,
                normalizedName = normalizedName,
                officialName = curated?.officialName ?: existing?.officialName,
                mappingSource = curated?.source ?: existing?.mappingSource,
                logoUrl = sanitizeLogoUrl(meta.bestLogoUrl) ?: sanitizeLogoUrl(existing?.logoUrl),
                description = (meta.description ?: existing?.description)?.take(300),
                sourceCatalogId = meta.sourceCatalogId ?: existing?.sourceCatalogId,
                sourceCatalogName = meta.sourceCatalogName ?: existing?.sourceCatalogName,
                bouquetKey = firstBouquetByMetaKey[metaKey] ?: existing?.bouquetKey,
                sourceCount = existing?.sourceCount ?: 1,
                rawCountry = meta.country,
                rawCountryCode = meta.countryCode,
                rawLanguage = meta.languages.joinToString(", ").ifBlank { meta.language },
                genresCsv = classified.genres.joinToString("|"),
                autoCountry = classified.country,
                suggestedCountriesCsv = classified.suggestedCountries.joinToString("|"),
                countryConfidence = classified.countryConfidence.name,
                autoLanguage = classified.language,
                suggestedLanguagesCsv = classified.suggestedLanguages.joinToString("|"),
                languageConfidence = classified.languageConfidence.name,
                advertisedQuality = classified.advertisedQuality,
                suggestedQualitiesCsv = classified.suggestedQualities.joinToString("|"),
                detectedQuality = existing?.detectedQuality,
                detectedResolution = existing?.detectedResolution,
                overallConfidence = classified.overallConfidence.name,
                confidenceScore = classified.overallScore,
                classificationStatus = effectiveStatus,
                evidence = classified.evidence.take(300),
                uncertaintyReason = classified.uncertaintyReason?.take(300),
                userConfirmed = existing?.userConfirmed ?: false,
                userCountry = existing?.userCountry,
                userLanguage = existing?.userLanguage,
                userQuality = existing?.userQuality,
                userGenresCsv = existing?.userGenresCsv,
                isFavourite = existing?.isFavourite ?: false,
                isHidden = existing?.isHidden ?: false,
                lastWatchedAtMs = existing?.lastWatchedAtMs,
                watchCount = existing?.watchCount ?: 0,
                lastWorkingStreamIndex = existing?.lastWorkingStreamIndex,
                lastWorkingStreamLabel = existing?.lastWorkingStreamLabel,
                lastWorkingStreamUrl = existing?.lastWorkingStreamUrl,
                lastPlayFailureReason = existing?.lastPlayFailureReason,
                mergedIntoKey = null, // Re-evaluated during consolidation below
                missingFromLatestSync = false,
                importedAtMs = existing?.importedAtMs ?: now,
                updatedAtMs = now
            )
        }

        // Record every bouquet-level source link for kept channels only
        val keptCountByBouquet = mutableMapOf<String, Int>()
        discoveredEntries.forEach { entry ->
            val mk = "${entry.meta.type.lowercase()}::${entry.meta.id}"
            if (mk !in keptMetaKeys) return@forEach
            val channelKey = ChannelEntity.buildKey(resolvedAddonId, entry.meta.type, entry.meta.id)
            val sourceKey = "$channelKey::${entry.bouquetKey}"
            keptCountByBouquet[entry.bouquetKey] = (keptCountByBouquet[entry.bouquetKey] ?: 0) + 1
            sourceEntities.add(
                ChannelSourceEntity(
                    sourceKey = sourceKey,
                    channelKey = channelKey,
                    addonId = resolvedAddonId,
                    addonName = addonDisplayName,
                    bouquetKey = entry.bouquetKey,
                    bouquetName = entry.bouquetDisplayName,
                    originalId = entry.meta.id,
                    contentType = entry.meta.type,
                    rawName = entry.meta.name,
                    qualityTag = ClassificationEngine.parseQualityFromChannelName(entry.meta.name)
                )
            )
        }

        val finalBouquets = bouquetEntities.mapNotNull { b ->
            val count = keptCountByBouquet[b.bouquetKey] ?: 0
            if (count == 0) null else b.copy(channelCount = count)
        }

        val missingEntities = existingByKey.values
            .filter { it.channelKey !in seenKeys && it.mergedIntoKey == null && !it.isHidden }
            .map { it.copy(missingFromLatestSync = true, updatedAtMs = now) }

        onProgress("Saving bouquets & consolidating sources…")
        bouquetDao.deleteBouquetsForAddon(resolvedAddonId)
        if (finalBouquets.isNotEmpty()) {
            finalBouquets.chunked(400).forEach { bouquetDao.upsertBouquets(it) }
        }
        if (entitiesToUpsert.isNotEmpty()) {
            entitiesToUpsert.chunked(400).forEach { channelDao.upsertChannels(it) }
        }
        if (missingEntities.isNotEmpty()) {
            missingEntities.chunked(400).forEach { channelDao.upsertChannels(it) }
        }
        if (sourceEntities.isNotEmpty()) {
            sourceEntities.chunked(500).forEach { channelSourceDao.upsertSources(it) }
        }
        if (programmeEntities.isNotEmpty()) {
            programmeEntities.chunked(400).forEach { programmeDao.upsertProgrammes(it) }
        }

        // Automatically combine duplicate channel names across ALL sources into 1 channel!
        val consolidatedCount = consolidateAllChannelsInternal()

        val addonEntity = AddonEntity(
            addonId = resolvedAddonId,
            stremioId = manifest.id,
            name = manifest.name,
            customName = customName?.takeIf { it.isNotBlank() } ?: existingAddon?.customName,
            version = manifest.version,
            description = manifest.description.take(400),
            manifestUrl = report.manifestUrl,
            baseUrl = report.baseUrl,
            logoUrl = sanitizeLogoUrl(manifest.logo),
            isHttps = report.isHttps,
            supportsMeta = report.supportsMeta,
            supportsStream = report.supportsStream,
            supportsEpg = report.supportsEpg || programmeEntities.isNotEmpty(),
            resourcesJson = report.supportedResourceNames.joinToString(", "),
            typesJson = manifest.liveTvTypes.joinToString(", "),
            catalogsCount = finalBouquets.size.coerceAtLeast(report.liveTvCatalogs.size),
            channelCount = entitiesToUpsert.size,
            lastSyncTimeMs = now,
            lastSyncStatus = if (warnings.isEmpty()) "Synced" else "Synced with notices",
            lastError = null,
            createdAtMs = existingAddon?.createdAtMs ?: now
        )
        addonDao.upsertAddon(addonEntity)

        Result.success(
            AddonImportSummary(
                addon = addonEntity,
                discoveredChannels = entitiesToUpsert.size,
                bouquetCount = finalBouquets.size,
                consolidatedCount = consolidatedCount,
                newlyAddedCount = newlyAdded,
                updatedCount = updated,
                removedCandidateCount = missingEntities.size,
                reviewRequiredCount = reviewRequired,
                excludedByLanguageCount = excludedByLanguage,
                warnings = warnings
            )
        )
    }

    /**
     * Combines multiple channel records sharing the exact same normalized base name
     * into 1 single visible channel while reassigning ALL linked sources to it.
     * Prioritizes user-confirmed, favourited, higher-quality, and Indian entries as primary.
     */
    suspend fun consolidateAllChannelsInternal(): Int = withContext(Dispatchers.IO) {
        val visible = loadAllVisibleChannelsPaged()
        val grouped = visible
            .filter { it.normalizedName.length >= 2 }
            .groupBy { it.normalizedName }

        var mergedTotal = 0
        for ((_, group) in grouped) {
            if (group.size < 2) {
                val single = group.first()
                val sources = channelSourceDao.getSourcesForChannel(single.channelKey)
                val distinctCount = sources.map { "${it.addonId}|${it.originalId}" }.distinct().size.coerceAtLeast(1)
                if (single.sourceCount != distinctCount) {
                    channelDao.updateSourceCount(single.channelKey, distinctCount)
                }
                continue
            }

            // Pick best primary record (keep user confirmation, favourite, logo, India priority, highest quality)
            val sorted = group.sortedWith(
                compareByDescending<ChannelEntity> { it.userConfirmed }
                    .thenByDescending { it.isFavourite }
                    .thenByDescending { it.isIndianChannel }
                    .thenByDescending { !it.logoUrl.isNullOrBlank() }
                    .thenByDescending {
                        when (it.effectiveQuality) {
                            "UHD / 4K" -> 4
                            "FHD" -> 3
                            "HD" -> 2
                            "SD" -> 1
                            else -> 0
                        }
                    }
                    .thenByDescending { it.watchCount }
                    .thenBy { it.importedAtMs }
            )

            val primary = sorted.first()
            for (secondary in sorted.drop(1)) {
                channelSourceDao.reassignSources(secondary.channelKey, primary.channelKey)
                channelDao.mergeChannel(secondary.channelKey, primary.channelKey)
                mergedTotal++
            }

            val allSources = channelSourceDao.getSourcesForChannel(primary.channelKey)
            val count = allSources.map { "${it.addonId}|${it.originalId}" }.distinct().size.coerceAtLeast(1)
            channelDao.updateSourceCount(primary.channelKey, count)
        }
        mergedTotal
    }

    private fun sanitizeLogoUrl(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        if (trimmed.length > 1024 || trimmed.startsWith("data:", ignoreCase = true)) return null
        return trimmed
    }

    private suspend fun loadAllVisibleChannelsPaged(): List<ChannelEntity> {
        val total = channelDao.countVisibleChannels()
        if (total == 0) return emptyList()
        val result = ArrayList<ChannelEntity>(total)
        val pageSize = 200
        var offset = 0
        while (offset < total) {
            val page = runCatching {
                channelDao.getVisibleChannelsPage(pageSize, offset)
            }.getOrDefault(emptyList())
            if (page.isEmpty()) break
            result.addAll(page)
            offset += pageSize
        }
        return result
    }

    private suspend fun loadChannelsForAddonPaged(addonId: String): List<ChannelEntity> {
        val result = mutableListOf<ChannelEntity>()
        val pageSize = 200
        var offset = 0
        while (true) {
            val page = runCatching {
                channelDao.getChannelsForAddonPage(addonId, pageSize, offset)
            }.getOrDefault(emptyList())
            if (page.isEmpty()) break
            result.addAll(page)
            if (page.size < pageSize) break
            offset += pageSize
        }
        return result
    }

    suspend fun refreshAddon(
        addon: AddonEntity,
        enrichMeta: Boolean = true,
        onlyAllowedLanguages: Boolean = true,
        onProgress: (String) -> Unit = {}
    ): Result<AddonImportSummary> = withContext(Dispatchers.IO) {
        onProgress("Connecting to ${addon.displayName}…")
        val reportResult = apiClient.fetchAndValidateManifest(addon.manifestUrl)
        if (reportResult.isFailure) {
            val errorMsg = reportResult.exceptionOrNull()?.message ?: "Unable to reach add-on."
            addonDao.upsertAddon(addon.copy(lastSyncStatus = "Offline", lastError = errorMsg))
            return@withContext Result.failure(reportResult.exceptionOrNull()!!)
        }
        importAddon(
            report = reportResult.getOrThrow(),
            customName = addon.customName,
            enrichMeta = enrichMeta,
            onlyAllowedLanguages = onlyAllowedLanguages,
            onProgress = onProgress
        )
    }

    suspend fun removeAddon(addonId: String) = withContext(Dispatchers.IO) {
        channelSourceDao.deleteSourcesForAddon(addonId)
        bouquetDao.deleteBouquetsForAddon(addonId)
        channelDao.deleteChannelsForAddon(addonId)
        addonDao.deleteAddon(addonId)
    }

    suspend fun resetAllData() = withContext(Dispatchers.IO) {
        programmeDao.deleteAll()
        duplicateDao.deleteAll()
        channelSourceDao.deleteAllSources()
        bouquetDao.deleteAllBouquets()
        channelDao.deleteAllChannels()
        addonDao.deleteAllAddons()
    }

    private suspend fun fetchFullCatalog(
        baseUrl: String,
        catalog: StremioCatalogDef,
        dateIso: String?
    ): Result<List<StremioMetaItem>> {
        val all = linkedMapOf<String, StremioMetaItem>()
        var skip = 0
        val maxPages = 15
        var page = 0

        while (page < maxPages) {
            val result = apiClient.fetchCatalogPage(
                baseUrl = baseUrl,
                catalog = catalog,
                skip = skip,
                dateIso = dateIso
            )
            if (result.isFailure) {
                return if (page == 0) result else Result.success(all.values.toList())
            }
            val batch = result.getOrThrow()
            if (batch.isEmpty()) break

            val prevCount = all.size
            batch.forEach { all.putIfAbsent("${it.type}::${it.id}", it) }
            if (all.size == prevCount || !catalog.supportsSkipPagination) break

            skip += batch.size
            page++
        }
        return Result.success(all.values.toList())
    }

    private suspend fun enrichItemsBounded(
        baseUrl: String,
        manifestSupportsMeta: (String, String) -> Boolean,
        items: List<StremioMetaItem>
    ): List<StremioMetaItem> = coroutineScope {
        val semaphore = Semaphore(4)
        val candidateIds = items
            .filter { manifestSupportsMeta(it.type, it.id) }
            .filter { it.country.isNullOrBlank() || it.language.isNullOrBlank() || it.bestLogoUrl == null }
            .take(80)
            .map { "${it.type.lowercase()}::${it.id}" }
            .toSet()

        items.map { item ->
            val key = "${item.type.lowercase()}::${item.id}"
            if (key !in candidateIds) {
                async { item }
            } else {
                async {
                    semaphore.withPermit {
                        val meta = apiClient.fetchMeta(baseUrl, item.type, item.id).getOrNull()
                        if (meta == null) item else mergeMeta(item, meta)
                    }
                }
            }
        }.awaitAll()
    }

    private fun mergeMeta(catalogItem: StremioMetaItem, detail: StremioMetaItem): StremioMetaItem {
        return catalogItem.copy(
            name = detail.name.ifBlank { catalogItem.name },
            logo = detail.logo ?: catalogItem.logo,
            poster = detail.poster ?: catalogItem.poster,
            background = detail.background ?: catalogItem.background,
            description = detail.description ?: catalogItem.description,
            country = detail.country ?: catalogItem.country,
            countryCode = detail.countryCode ?: catalogItem.countryCode,
            language = detail.language ?: catalogItem.language,
            languages = detail.languages.ifEmpty { catalogItem.languages },
            genres = detail.genres.ifEmpty { catalogItem.genres },
            quality = detail.quality ?: catalogItem.quality,
            programmes = detail.programmes.ifEmpty { catalogItem.programmes },
            rawExtraHints = catalogItem.rawExtraHints + detail.rawExtraHints
        )
    }

    private fun computeAddonKey(stremioId: String, manifestUrl: String): String {
        val raw = "$stremioId|$manifestUrl"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        val shortHash = digest.take(6).joinToString("") { "%02x".format(it) }
        val safePrefix = stremioId.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(20)
        return "${safePrefix}_$shortHash"
    }
}
