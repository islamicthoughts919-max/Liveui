package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.classification.ClassificationStatus

@Entity(
    tableName = "addons",
    indices = [Index(value = ["manifestUrl"], unique = true)]
)
data class AddonEntity(
    @PrimaryKey val addonId: String,
    val stremioId: String,
    val name: String,
    val customName: String? = null,
    val version: String,
    val description: String,
    val manifestUrl: String,
    val baseUrl: String,
    val logoUrl: String? = null,
    val isHttps: Boolean = true,
    val supportsMeta: Boolean = false,
    val supportsStream: Boolean = true,
    val supportsEpg: Boolean = false,
    val resourcesJson: String = "",
    val typesJson: String = "",
    val catalogsCount: Int = 0,
    val channelCount: Int = 0,
    val lastSyncTimeMs: Long? = null,
    val lastSyncStatus: String = "Connected",
    val lastError: String? = null,
    val createdAtMs: Long = System.currentTimeMillis()
) {
    val displayName: String
        get() = customName?.takeIf { it.isNotBlank() } ?: name
}

/**
 * Represents a bouquet (catalog or genre slice declared in an add-on manifest),
 * displayed in the numbered Bouquets browser: "01 Addon (tv) · India   26"
 */
@Entity(
    tableName = "bouquets",
    indices = [Index(value = ["addonId"])]
)
data class BouquetEntity(
    @PrimaryKey val bouquetKey: String,
    val addonId: String,
    val addonName: String,
    val contentType: String,
    val catalogId: String,
    val catalogName: String,
    val genreOption: String? = null,
    val displayName: String,
    val channelCount: Int = 0,
    val isIndiaPriority: Boolean = false,
    val orderIndex: Int = 0
)

@Entity(
    tableName = "channels",
    indices = [
        Index(value = ["addonId"]),
        Index(value = ["originalId"]),
        Index(value = ["isFavourite"]),
        Index(value = ["classificationStatus"]),
        Index(value = ["lastWatchedAtMs"]),
        Index(value = ["name"]),
        Index(value = ["normalizedName"]),
        Index(value = ["isHidden"])
    ]
)
data class ChannelEntity(
    /** Composite unique key tied to source add-on + content type + exact original ID */
    @PrimaryKey val channelKey: String,
    val addonId: String,
    val originalId: String,
    val contentType: String,
    val name: String,
    val normalizedName: String = "",
    val officialName: String? = null,
    val mappingSource: String? = null,
    val logoUrl: String? = null,
    val description: String? = null,
    val sourceCatalogId: String? = null,
    val sourceCatalogName: String? = null,
    val bouquetKey: String? = null,
    val sourceCount: Int = 1,

    // Raw metadata from add-on
    val rawCountry: String? = null,
    val rawCountryCode: String? = null,
    val rawLanguage: String? = null,
    val genresCsv: String = "",

    // Auto-classified values & suggestions
    val autoCountry: String? = null,
    val suggestedCountriesCsv: String = "",
    val countryConfidence: String = "LOW",

    val autoLanguage: String? = null,
    val suggestedLanguagesCsv: String = "",
    val languageConfidence: String = "LOW",

    val advertisedQuality: String? = null,
    val suggestedQualitiesCsv: String = "",
    val detectedQuality: String? = null,
    val detectedResolution: String? = null,

    val overallConfidence: String = "LOW",
    val confidenceScore: Int = 0,
    val classificationStatus: String = ClassificationStatus.REVIEW_REQUIRED.name,
    val evidence: String = "",
    val uncertaintyReason: String? = null,

    // User-confirmed overrides (preserved across refreshes & broadcast scans!)
    val userConfirmed: Boolean = false,
    val userCountry: String? = null,
    val userLanguage: String? = null,
    val userQuality: String? = null,
    val userGenresCsv: String? = null,

    // User library & playback state
    val isFavourite: Boolean = false,
    val isHidden: Boolean = false,
    val lastWatchedAtMs: Long? = null,
    val watchCount: Int = 0,
    val lastWorkingStreamIndex: Int? = null,
    val lastWorkingStreamLabel: String? = null,
    val lastWorkingStreamUrl: String? = null,
    val lastPlayFailureReason: String? = null,

    // Duplicate merge & sync diff state
    val mergedIntoKey: String? = null,
    val missingFromLatestSync: Boolean = false,
    val importedAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    /** Effective country: user confirmation always wins, otherwise mapped/auto value. */
    val effectiveCountry: String?
        get() = when {
            userConfirmed -> userCountry?.takeIf { it.isNotBlank() }
            else -> autoCountry?.takeIf { it.isNotBlank() }
        }

    /** Effective language: independent from country. */
    val effectiveLanguage: String?
        get() = when {
            userConfirmed -> userLanguage?.takeIf { it.isNotBlank() }
            else -> autoLanguage?.takeIf { it.isNotBlank() }
        }

    /** Effective quality: user confirmation > detected playback resolution > explicit name/metadata quality (null if none!). */
    val effectiveQuality: String?
        get() = when {
            userConfirmed -> userQuality?.takeIf { it.isNotBlank() }
            !detectedQuality.isNullOrBlank() -> detectedQuality
            !advertisedQuality.isNullOrBlank() -> advertisedQuality
            else -> null
        }

    val effectiveGenres: List<String>
        get() {
            val csv = if (userConfirmed && userGenresCsv != null) userGenresCsv else genresCsv
            return csv.split("|").map { it.trim() }.filter { it.isNotEmpty() }
        }

    val suggestedCountries: List<String>
        get() = suggestedCountriesCsv.split("|").map { it.trim() }.filter { it.isNotEmpty() }

    val suggestedLanguages: List<String>
        get() = suggestedLanguagesCsv.split("|").map { it.trim() }.filter { it.isNotEmpty() }

    val suggestedQualities: List<String>
        get() = suggestedQualitiesCsv.split("|").map { it.trim() }.filter { it.isNotEmpty() }

    val needsReview: Boolean
        get() = !userConfirmed && classificationStatus == ClassificationStatus.REVIEW_REQUIRED.name

    val isIndianChannel: Boolean
        get() = effectiveCountry?.equals("India", ignoreCase = true) == true ||
            rawCountryCode?.equals("IN", ignoreCase = true) == true ||
            rawCountryCode?.equals("IND", ignoreCase = true) == true

    companion object {
        fun buildKey(addonId: String, type: String, originalId: String): String {
            return "$addonId::${type.lowercase()}::$originalId"
        }
    }
}

/**
 * Links one logical consolidated channel to every add-on/bouquet source that provides it.
 * Enables seamless multi-source stream switching inside the built-in player.
 */
@Entity(
    tableName = "channel_sources",
    indices = [
        Index(value = ["channelKey"]),
        Index(value = ["addonId"]),
        Index(value = ["bouquetKey"])
    ]
)
data class ChannelSourceEntity(
    @PrimaryKey val sourceKey: String,
    val channelKey: String,
    val addonId: String,
    val addonName: String,
    val bouquetKey: String? = null,
    val bouquetName: String? = null,
    val originalId: String,
    val contentType: String,
    val rawName: String,
    val qualityTag: String? = null
)

@Entity(
    tableName = "programmes",
    indices = [Index(value = ["channelKey"]), Index(value = ["startTimeMs"])]
)
data class ProgrammeEntity(
    @PrimaryKey val programmeKey: String,
    val channelKey: String,
    val title: String,
    val description: String? = null,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val thumbnailUrl: String? = null
)

@Entity(tableName = "dismissed_duplicates")
data class DismissedDuplicateEntity(
    @PrimaryKey val pairKey: String,
    val dismissedAtMs: Long = System.currentTimeMillis()
)
