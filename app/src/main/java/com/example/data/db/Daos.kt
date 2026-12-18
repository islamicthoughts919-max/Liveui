package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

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
interface ChannelDao {
    @Query("SELECT * FROM channels WHERE mergedIntoKey IS NULL ORDER BY name COLLATE NOCASE ASC")
    fun observeVisibleChannels(): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE addonId = :addonId")
    suspend fun getChannelsForAddon(addonId: String): List<ChannelEntity>

    @Query("SELECT * FROM channels WHERE channelKey = :key LIMIT 1")
    suspend fun getChannelByKey(key: String): ChannelEntity?

    @Query("SELECT * FROM channels WHERE channelKey = :key LIMIT 1")
    fun observeChannelByKey(key: String): Flow<ChannelEntity?>

    @Query("SELECT * FROM channels WHERE mergedIntoKey IS NULL AND missingFromLatestSync = 1 ORDER BY name COLLATE NOCASE ASC")
    fun observeRemovedCandidates(): Flow<List<ChannelEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChannels(channels: List<ChannelEntity>)

    @Update
    suspend fun updateChannel(channel: ChannelEntity)

    @Query("UPDATE channels SET isFavourite = :favourite WHERE channelKey = :key")
    suspend fun setFavourite(key: String, favourite: Boolean)

    @Query("UPDATE channels SET lastWatchedAtMs = :timestampMs, watchCount = watchCount + 1, lastPlayFailureReason = NULL WHERE channelKey = :key")
    suspend fun recordWatched(key: String, timestampMs: Long)

    @Query("UPDATE channels SET lastWorkingStreamIndex = :index, lastWorkingStreamLabel = :label, lastWorkingStreamUrl = :url, lastPlayFailureReason = NULL WHERE channelKey = :key")
    suspend fun rememberWorkingStream(key: String, index: Int, label: String, url: String)

    @Query("UPDATE channels SET lastPlayFailureReason = :reason WHERE channelKey = :key")
    suspend fun recordPlayFailure(key: String, reason: String?)

    @Query("UPDATE channels SET detectedQuality = :quality, detectedResolution = :resolution WHERE channelKey = :key")
    suspend fun updateDetectedQuality(key: String, quality: String, resolution: String)

    @Query(
        """
        UPDATE channels SET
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

    @Query("UPDATE channels SET missingFromLatestSync = 0 WHERE channelKey IN (:keys)")
    suspend fun keepRemovedChannels(keys: List<String>)

    @Query("DELETE FROM channels WHERE missingFromLatestSync = 1")
    suspend fun deleteAllRemovedChannels()

    @Query("DELETE FROM channels WHERE addonId = :addonId")
    suspend fun deleteChannelsForAddon(addonId: String)

    @Query("DELETE FROM channels")
    suspend fun deleteAllChannels()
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
