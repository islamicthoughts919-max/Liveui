package com.example.data.repo

import com.example.data.classification.ClassificationEngine
import com.example.data.classification.ClassificationStatus
import com.example.data.db.AddonDao
import com.example.data.db.AddonEntity
import com.example.data.db.ChannelDao
import com.example.data.db.ChannelEntity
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
    val newlyAddedCount: Int,
    val updatedCount: Int,
    val removedCandidateCount: Int,
    val reviewRequiredCount: Int,
    val warnings: List<String>
)

class AddonRepository(
    private val apiClient: StremioApiClient,
    private val addonDao: AddonDao,
    private val channelDao: ChannelDao,
    private val programmeDao: ProgrammeDao,
    private val duplicateDao: DuplicateDao
) {
    val addons: Flow<List<AddonEntity>> = addonDao.observeAllAddons()

    suspend fun validateManifest(rawUrl: String): Result<ManifestCompatibilityReport> {
        return apiClient.fetchAndValidateManifest(rawUrl)
    }

    suspend fun importAddon(
        report: ManifestCompatibilityReport,
        customName: String? = null,
        enrichMeta: Boolean = true,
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

        onProgress("Discovering Live TV catalogs…")
        val collectedItems = linkedMapOf<String, StremioMetaItem>()
        val warnings = report.warnings.toMutableList()
        val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

        for (catalog in report.liveTvCatalogs) {
            onProgress("Loading catalog: ${catalog.name}")
            if (catalog.hasRequiredExtraWithoutOptions) {
                warnings.add("Skipped catalog '${catalog.name}' because it requires an unsupported input parameter.")
                continue
            }
            val catalogItems = fetchFullCatalog(
                baseUrl = report.baseUrl,
                catalog = catalog,
                dateIso = if (catalog.supportsDate) todayIso else null
            ).getOrElse { err ->
                warnings.add("Catalog '${catalog.name}' could not be read: ${err.message}")
                emptyList()
            }

            for (item in catalogItems) {
                if (item.type.lowercase(Locale.ROOT) !in StremioCatalogDef.LIVE_TV_TYPES) continue
                val key = "${item.type.lowercase(Locale.ROOT)}::${item.id}"
                collectedItems.putIfAbsent(key, item)
            }
        }

        if (collectedItems.isEmpty() && existingAddon != null) {
            // Preserve previously imported catalog if refresh returned empty/failed!
            val failedAddon = existingAddon.copy(
                lastSyncStatus = "Sync warning",
                lastError = "No channels returned during refresh. Previously imported channels were preserved."
            )
            addonDao.upsertAddon(failedAddon)
            return@withContext Result.failure(
                IllegalStateException("Refresh returned no Live TV channels. Existing channels were preserved.")
            )
        }

        // Bounded concurrent metadata enrichment for items lacking metadata when meta resource is supported
        val enrichedItems = if (enrichMeta && manifest.hasMetaResource && collectedItems.isNotEmpty()) {
            onProgress("Enriching channel metadata (${collectedItems.size} found)…")
            enrichItemsBounded(
                baseUrl = report.baseUrl,
                manifestSupportsMeta = { type, id -> manifest.supportsMetaFor(type, id) },
                items = collectedItems.values.toList()
            )
        } else {
            collectedItems.values.toList()
        }

        // Merge with existing channels for this add-on, preserving favourites, watch history,
        // last working stream, and ALL user-confirmed classifications!
        val existingByKey = channelDao.getChannelsForAddon(resolvedAddonId).associateBy { it.channelKey }
        val now = System.currentTimeMillis()
        var newlyAdded = 0
        var updated = 0
        var reviewRequired = 0
        val seenKeys = mutableSetOf<String>()
        val programmeEntities = mutableListOf<ProgrammeEntity>()

        val entitiesToUpsert = enrichedItems.map { meta ->
            val channelKey = ChannelEntity.buildKey(resolvedAddonId, meta.type, meta.id)
            seenKeys.add(channelKey)
            val existing = existingByKey[channelKey]
            val classified = ClassificationEngine.classify(meta)

            if (existing == null) newlyAdded++ else updated++

            // Preserve user-confirmed values unconditionally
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

            // Collect real EPG programmes only if startTime & endTime exist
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
                originalId = meta.id, // preserved verbatim
                contentType = meta.type, // preserved verbatim
                name = meta.name,
                logoUrl = meta.bestLogoUrl ?: existing?.logoUrl,
                description = meta.description ?: existing?.description,
                sourceCatalogId = meta.sourceCatalogId ?: existing?.sourceCatalogId,
                sourceCatalogName = meta.sourceCatalogName ?: existing?.sourceCatalogName,
                rawCountry = meta.country,
                rawCountryCode = meta.countryCode,
                rawLanguage = meta.languages.joinToString(", ").ifBlank { meta.language },
                genresCsv = meta.genres.joinToString("|"),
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
                evidence = classified.evidence,
                uncertaintyReason = classified.uncertaintyReason,
                // Preserved user overrides:
                userConfirmed = existing?.userConfirmed ?: false,
                userCountry = existing?.userCountry,
                userLanguage = existing?.userLanguage,
                userQuality = existing?.userQuality,
                userGenresCsv = existing?.userGenresCsv,
                // Preserved library state:
                isFavourite = existing?.isFavourite ?: false,
                lastWatchedAtMs = existing?.lastWatchedAtMs,
                watchCount = existing?.watchCount ?: 0,
                lastWorkingStreamIndex = existing?.lastWorkingStreamIndex,
                lastWorkingStreamLabel = existing?.lastWorkingStreamLabel,
                lastWorkingStreamUrl = existing?.lastWorkingStreamUrl,
                lastPlayFailureReason = existing?.lastPlayFailureReason,
                mergedIntoKey = existing?.mergedIntoKey,
                missingFromLatestSync = false,
                importedAtMs = existing?.importedAtMs ?: now,
                updatedAtMs = now
            )
        }

        // Flag channels missing from latest sync instead of silently deleting them!
        val missingEntities = existingByKey.values
            .filter { it.channelKey !in seenKeys && it.mergedIntoKey == null }
            .map { it.copy(missingFromLatestSync = true, updatedAtMs = now) }

        onProgress("Saving catalogue locally…")
        if (entitiesToUpsert.isNotEmpty()) {
            channelDao.upsertChannels(entitiesToUpsert)
        }
        if (missingEntities.isNotEmpty()) {
            channelDao.upsertChannels(missingEntities)
        }
        if (programmeEntities.isNotEmpty()) {
            programmeDao.upsertProgrammes(programmeEntities)
        }

        val addonEntity = AddonEntity(
            addonId = resolvedAddonId,
            stremioId = manifest.id,
            name = manifest.name,
            customName = customName?.takeIf { it.isNotBlank() } ?: existingAddon?.customName,
            version = manifest.version,
            description = manifest.description,
            manifestUrl = report.manifestUrl,
            baseUrl = report.baseUrl,
            logoUrl = manifest.logo,
            isHttps = report.isHttps,
            supportsMeta = report.supportsMeta,
            supportsStream = report.supportsStream,
            supportsEpg = report.supportsEpg || programmeEntities.isNotEmpty(),
            resourcesJson = report.supportedResourceNames.joinToString(", "),
            typesJson = manifest.liveTvTypes.joinToString(", "),
            catalogsCount = report.liveTvCatalogs.size,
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
                newlyAddedCount = newlyAdded,
                updatedCount = updated,
                removedCandidateCount = missingEntities.size,
                reviewRequiredCount = reviewRequired,
                warnings = warnings
            )
        )
    }

    suspend fun refreshAddon(
        addon: AddonEntity,
        enrichMeta: Boolean = true,
        onProgress: (String) -> Unit = {}
    ): Result<AddonImportSummary> = withContext(Dispatchers.IO) {
        onProgress("Connecting to ${addon.displayName}…")
        val reportResult = apiClient.fetchAndValidateManifest(addon.manifestUrl)
        if (reportResult.isFailure) {
            val errorMsg = reportResult.exceptionOrNull()?.message ?: "Unable to reach add-on."
            // Preserve existing imported channels and record the failure cleanly!
            addonDao.upsertAddon(
                addon.copy(
                    lastSyncStatus = "Offline",
                    lastError = errorMsg
                )
            )
            return@withContext Result.failure(reportResult.exceptionOrNull()!!)
        }
        importAddon(
            report = reportResult.getOrThrow(),
            customName = addon.customName,
            enrichMeta = enrichMeta,
            onProgress = onProgress
        )
    }

    suspend fun removeAddon(addonId: String) = withContext(Dispatchers.IO) {
        channelDao.deleteChannelsForAddon(addonId)
        addonDao.deleteAddon(addonId)
    }

    suspend fun resetAllData() = withContext(Dispatchers.IO) {
        programmeDao.deleteAll()
        duplicateDao.deleteAll()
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
        val maxPages = 10 // Safety bound against infinite pagination loops
        var page = 0

        // If catalog declares genre options and has a required genre extra, iterate options
        val genreExtra = catalog.extra.firstOrNull { it.name.equals("genre", true) && it.isRequired && it.options.isNotEmpty() }
        if (genreExtra != null) {
            for (genreOption in genreExtra.options.take(20)) {
                val res = apiClient.fetchCatalogPage(baseUrl, catalog, genre = genreOption, dateIso = dateIso)
                res.getOrNull()?.forEach { all.putIfAbsent("${it.type}::${it.id}", it) }
            }
            return Result.success(all.values.toList())
        }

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
        // Limit upfront auto-enrichment to 60 channels lacking country/language/logo metadata
        // so large 1000-channel catalogs remain fast; remaining channels fetch meta on demand!
        val candidateIds = items
            .filter { manifestSupportsMeta(it.type, it.id) }
            .filter { it.country.isNullOrBlank() || it.language.isNullOrBlank() || it.bestLogoUrl == null }
            .take(60)
            .map { "${it.type}::${it.id}" }
            .toSet()

        items.map { item ->
            val key = "${item.type}::${item.id}"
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
