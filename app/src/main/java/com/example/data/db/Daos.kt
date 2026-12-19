package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class BouquetChannelLink(
    val channelKey: String,
    val bouquetKey: String
)

@Dao
interface AddonDao {
    @Query("SELECT * FROM addons ORDER BY createdAtMs ASC")
    fun observeAllAddons(): Flow<List<AddonEntity>>

    @Query("SELECT * FROM addons ORDER BY createdAtMs ASC")
    suspend fun getAllAddons(): List<AddonEntity>

    @Query("SELECT * FROM addons WHERE addonId = :addonId LIMIT 1")
    suspend fun getAddonById(addonId: String): AddonEntity?

    @Query("SELECT * FROM addons WHERE manifestUrl = :url LIMIT 1")
    suspend fun getAddonByUrl(url: String): AddonEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAddon(addon: AddonEntity)

    @Query("DELETE FROM addons WHERE addonId = :addonId")
    suspend fun deleteAddon(addonId: String)

    @Query("DELETE FROM addons")
    suspend fun deleteAllAddons()
}

@Dao
interface BouquetDao {
    @Query("SELECT * FROM bouquets ORDER BY isIndiaPriority DESC, orderIndex ASC, displayName COLLATE NOCASE ASC")
    fun observeAllBouquets(): Flow<List<BouquetEntity>>

    @Query("SELECT * FROM bouquets WHERE addonId = :addonId ORDER BY orderIndex ASC")
    suspend fun getBouquetsForAddon(addonId: String): List<BouquetEntity>

    @Query("SELECT * FROM bouquets WHERE bouquetKey = :bouquetKey LIMIT 1")
    suspend fun getBouquetByKey(bouquetKey: String): BouquetEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBouquets(bouquets: List<BouquetEntity>)

    @Query("DELETE FROM bouquets WHERE bouquetKey = :bouquetKey")
    suspend fun deleteBouquet(bouquetKey: String)

    @Query("DELETE FROM bouquets WHERE bouquetKey IN (:bouquetKeys)")
    suspend fun deleteBouquets(bouquetKeys: List<String>)

    @Query("DELETE FROM bouquets WHERE addonId = :addonId")
    suspend fun deleteBouquetsForAddon(addonId: String)

    @Query("DELETE FROM bouquets")
    suspend fun deleteAllBouquets()
}

@Dao
interface ChannelDao {
    @Query("SELECT * FROM channels WHERE mergedIntoKey IS NULL AND isHidden = 0 ORDER BY name COLLATE NOCASE ASC LIMIT :limit OFFSET :offset")
    suspend fun getVisibleChannelsPage(limit: Int, offset: Int): List<ChannelEntity>

    @Query("SELECT COUNT(*) FROM channels WHERE mergedIntoKey IS NULL AND isHidden = 0")
    suspend fun countVisibleChannels(): Int

    /** Tiny single-row query so Room emits updates without loading the full table through one CursorWindow. */
    @Query("SELECT COUNT(*) * 1000003 + COALESCE(SUM(isFavourite), 0) * 31 + COALESCE(SUM(isHidden), 0) * 997 + COALESCE(MAX(updatedAtMs), 0) FROM channels")
    fun observeChannelsChangeToken(): Flow<Long>

    @Query("SELECT COUNT(*) FROM channels WHERE mergedIntoKey IS NULL AND isHidden = 1")
    fun observeHiddenChannelsCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM channels WHERE mergedIntoKey IS NULL AND isHidden = 1")
    suspend fun countHiddenChannels(): Int

    @Query("SELECT * FROM channels WHERE mergedIntoKey IS NULL AND isHidden = 1 ORDER BY name COLLATE NOCASE ASC LIMIT :limit OFFSET :offset")
    suspend fun getHiddenChannelsPage(limit: Int, offset: Int): List<ChannelEntity>

    @Query("SELECT * FROM channels WHERE mergedIntoKey IS NULL AND isHidden = 0 ORDER BY name COLLATE NOCASE ASC")
    fun observeVisibleChannels(): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE mergedIntoKey IS NULL AND isHidden = 0")
    suspend fun getVisibleChannels(): List<ChannelEntity>

    @Query("SELECT * FROM channels WHERE addonId = :addonId LIMIT :limit OFFSET :offset")
    suspend fun getChannelsForAddonPage(addonId: String, limit: Int, offset: Int): List<ChannelEntity>

    @Query("SELECT * FROM channels WHERE addonId = :addonId")
    suspend fun getChannelsForAddon(addonId: String): List<ChannelEntity>

    @Query("SELECT * FROM channels WHERE channelKey = :key LIMIT 1")
    suspend fun getChannelByKey(key: String): ChannelEntity?

    @Query("SELECT * FROM channels WHERE channelKey = :key LIMIT 1")
    fun observeChannelByKey(key: String): Flow<ChannelEntity?>

    @Query("SELECT * FROM channels WHERE mergedIntoKey IS NULL AND isHidden = 0 AND missingFromLatestSync = 1 ORDER BY name COLLATE NOCASE ASC LIMIT 200")
    fun observeRemovedCandidates(): Flow<List<ChannelEntity>>

    @Query("UPDATE channels SET logoUrl = NULL WHERE logoUrl IS NOT NULL AND (length(logoUrl) > 1024 OR logoUrl LIKE 'data:%')")
    suspend fun stripOversizedLogos()

    @Query("UPDATE channels SET description = substr(description, 1, 300) WHERE description IS NOT NULL AND length(description) > 300")
    suspend fun trimOversizedDescriptions()

    @Query("UPDATE channels SET evidence = substr(evidence, 1, 300) WHERE length(evidence) > 300")
    suspend fun trimOversizedEvidence()

    @Query("UPDATE channels SET uncertaintyReason = substr(uncertaintyReason, 1, 300) WHERE uncertaintyReason IS NOT NULL AND length(uncertaintyReason) > 300")
    suspend fun trimOversizedUncertainty()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChannels(channels: List<ChannelEntity>)

    @Update
    suspend fun updateChannel(channel: ChannelEntity)

    @Query("UPDATE channels SET isFavourite = :favourite WHERE channelKey = :key")
    suspend fun setFavourite(key: String, favourite: Boolean)

    @Query("UPDATE channels SET isHidden = :hidden, updatedAtMs = :updatedAtMs WHERE channelKey = :key")
    suspend fun setHidden(key: String, hidden: Boolean, updatedAtMs: Long = System.currentTimeMillis())

    @Query("UPDATE channels SET isHidden = :hidden, updatedAtMs = :updatedAtMs WHERE channelKey IN (:keys)")
    suspend fun setHiddenBatch(keys: List<String>, hidden: Boolean, updatedAtMs: Long = System.currentTimeMillis())

    @Query("UPDATE channels SET isHidden = 0, updatedAtMs = :updatedAtMs WHERE isHidden = 1")
    suspend fun unhideAllChannels(updatedAtMs: Long = System.currentTimeMillis())

    @Query("UPDATE channels SET lastWatchedAtMs = :timestampMs, watchCount = watchCount + 1, lastPlayFailureReason = NULL WHERE channelKey = :key")
    suspend fun recordWatched(key: String, timestampMs: Long)

    @Query("UPDATE channels SET lastWatchedAtMs = NULL, watchCount = 0")
    suspend fun clearAllRecentlyWatched()

    @Query("UPDATE channels SET lastWorkingStreamIndex = :index, lastWorkingStreamLabel = :label, lastWorkingStreamUrl = :url, lastPlayFailureReason = NULL WHERE channelKey = :key")
    suspend fun rememberWorkingStream(key: String, index: Int, label: String, url: String)

    @Query("UPDATE channels SET lastPlayFailureReason = :reason WHERE channelKey = :key")
    suspend fun recordPlayFailure(key: String, reason: String?)

    @Query("UPDATE channels SET detectedQuality = :quality, detectedResolution = :resolution WHERE channelKey = :key")
    suspend fun updateDetectedQuality(key: String, quality: String, resolution: String)

    @Query(
        """
        UPDATE channels SET
            name = :name,
            userConfirmed = 1,
            userCountry = :country,
            userLanguage = :language,
            userQuality = :quality,
            userGenresCsv = :genresCsv,
            classificationStatus = :status,
            updatedAtMs = :updatedAtMs
        WHERE channelKey = :key
        """
    )
    suspend fun saveUserClassification(
        key: String,
        name: String,
        country: String?,
        language: String?,
        quality: String?,
        genresCsv: String?,
        status: String,
        updatedAtMs: Long = System.currentTimeMillis()
    )

    @Query("UPDATE channels SET classificationStatus = :status, updatedAtMs = :updatedAtMs WHERE channelKey = :key")
    suspend fun updateClassificationStatus(
        key: String,
        status: String,
        updatedAtMs: Long = System.currentTimeMillis()
    )

    @Query("UPDATE channels SET mergedIntoKey = :targetKey WHERE channelKey = :secondaryKey")
    suspend fun mergeChannel(secondaryKey: String, targetKey: String)

    @Query("UPDATE channels SET sourceCount = :count WHERE channelKey = :channelKey")
    suspend fun updateSourceCount(channelKey: String, count: Int)

    @Query("UPDATE channels SET missingFromLatestSync = 0 WHERE channelKey IN (:keys)")
    suspend fun keepRemovedChannels(keys: List<String>)

    @Query("DELETE FROM channels WHERE missingFromLatestSync = 1")
    suspend fun deleteAllRemovedChannels()

    @Query("DELETE FROM channels WHERE channelKey = :key")
    suspend fun deleteChannelByKey(key: String)

    @Query("DELETE FROM channels WHERE channelKey IN (:keys)")
    suspend fun deleteChannelsByKeys(keys: List<String>)

    @Query("DELETE FROM channels WHERE mergedIntoKey = :targetKey")
    suspend fun deleteMergedIntoChannel(targetKey: String)

    @Query("DELETE FROM channels WHERE mergedIntoKey IN (:targetKeys)")
    suspend fun deleteMergedIntoChannels(targetKeys: List<String>)

    @Query("UPDATE channels SET bouquetKey = :newBouquetKey WHERE channelKey = :channelKey")
    suspend fun updateBouquetKey(channelKey: String, newBouquetKey: String?)

    @Query("SELECT channelKey FROM channels WHERE bouquetKey = :bouquetKey")
    suspend fun getChannelKeysWithPrimaryBouquet(bouquetKey: String): List<String>

    @Query("SELECT channelKey FROM channels WHERE bouquetKey IN (:bouquetKeys)")
    suspend fun getChannelKeysWithPrimaryBouquets(bouquetKeys: List<String>): List<String>

    @Query("DELETE FROM channels WHERE addonId = :addonId")
    suspend fun deleteChannelsForAddon(addonId: String)

    @Query("DELETE FROM channels")
    suspend fun deleteAllChannels()
}

@Dao
interface ChannelSourceDao {
    @Query("SELECT * FROM channel_sources WHERE channelKey = :channelKey ORDER BY qualityTag DESC, addonName ASC")
    suspend fun getSourcesForChannel(channelKey: String): List<ChannelSourceEntity>

    @Query("SELECT * FROM channel_sources WHERE bouquetKey = :bouquetKey")
    suspend fun getSourcesForBouquet(bouquetKey: String): List<ChannelSourceEntity>

    @Query("SELECT * FROM channel_sources WHERE bouquetKey IN (:bouquetKeys)")
    suspend fun getSourcesForBouquets(bouquetKeys: List<String>): List<ChannelSourceEntity>

    @Query("SELECT COUNT(*) FROM channel_sources")
    fun observeSourcesChangeToken(): Flow<Int>

    @Query("SELECT COUNT(*) FROM channel_sources WHERE bouquetKey IS NOT NULL")
    suspend fun countBouquetLinks(): Int

    @Query("SELECT channelKey, bouquetKey FROM channel_sources WHERE bouquetKey IS NOT NULL ORDER BY sourceKey ASC LIMIT :limit OFFSET :offset")
    suspend fun getBouquetLinksPage(limit: Int, offset: Int): List<BouquetChannelLink>

    @Query("SELECT * FROM channel_sources")
    fun observeAllSources(): Flow<List<ChannelSourceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSources(sources: List<ChannelSourceEntity>)

    @Query("UPDATE channel_sources SET channelKey = :targetKey WHERE channelKey = :oldKey")
    suspend fun reassignSources(oldKey: String, targetKey: String)

    @Query("DELETE FROM channel_sources WHERE channelKey = :channelKey")
    suspend fun deleteSourcesForChannel(channelKey: String)

    @Query("DELETE FROM channel_sources WHERE channelKey IN (:channelKeys)")
    suspend fun deleteSourcesForChannels(channelKeys: List<String>)

    @Query("DELETE FROM channel_sources WHERE bouquetKey = :bouquetKey")
    suspend fun deleteSourcesForBouquet(bouquetKey: String)

    @Query("DELETE FROM channel_sources WHERE bouquetKey IN (:bouquetKeys)")
    suspend fun deleteSourcesForBouquets(bouquetKeys: List<String>)

    @Query("DELETE FROM channel_sources WHERE addonId = :addonId")
    suspend fun deleteSourcesForAddon(addonId: String)

    @Query("DELETE FROM channel_sources")
    suspend fun deleteAllSources()
}

@Dao
interface ProgrammeDao {
    @Query("SELECT * FROM programmes WHERE channelKey = :channelKey AND endTimeMs >= :nowMs ORDER BY startTimeMs ASC")
    fun observeUpcomingProgrammes(channelKey: String, nowMs: Long): Flow<List<ProgrammeEntity>>

    @Query("SELECT * FROM programmes WHERE channelKey = :channelKey ORDER BY startTimeMs ASC")
    suspend fun getProgrammesForChannel(channelKey: String): List<ProgrammeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgrammes(programmes: List<ProgrammeEntity>)

    @Query("DELETE FROM programmes WHERE channelKey = :channelKey")
    suspend fun deleteForChannel(channelKey: String)

    @Query("DELETE FROM programmes")
    suspend fun deleteAll()
}

@Dao
interface DuplicateDao {
    @Query("SELECT pairKey FROM dismissed_duplicates")
    fun observeDismissedKeys(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun dismissPair(entity: DismissedDuplicateEntity)

    @Query("DELETE FROM dismissed_duplicates")
    suspend fun deleteAll()
}
