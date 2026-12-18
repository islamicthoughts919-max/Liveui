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

@Entity(
    tableName = "channels",
    indices = [
        Index(value = ["addonId"]),
        Index(value = ["originalId"]),
        Index(value = ["isFavourite"]),
        Index(value = ["classificationStatus"]),
        Index(value = ["lastWatchedAtMs"]),
        Index(value = ["name"])
    ]
)
data class ChannelEntity(
    /** Composite unique key tied to source add-on + content type + exact original ID */
    @PrimaryKey val channelKey: String,
    val addonId: String,
    val originalId: String,
    val contentType: String,
    val name: String,
    val logoUrl: String? = null,
    val description: String? = null,
    val sourceCatalogId: String? = null,
    val sourceCatalogName: String? = null,

    // Raw metadata from add-on
    val rawCountry: String? = null,
    val rawCountryCode: String? = null,
    val rawLanguage: String? = null,
    val genresCsv: String = "",

    // Auto-classified values (HIGH confidence only) & suggestions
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

    // User-confirmed overrides (preserved across refreshes!)
    val userConfirmed: Boolean = false,
    val userCountry: String? = null,
    val userLanguage: String? = null,
    val userQuality: String? = null,
    val userGenresCsv: String? = null,

    // User library & playback state
    val isFavourite: Boolean = false,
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
    /** Effective country: user confirmation always wins, otherwise high-confidence auto value only. */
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

    /** Effective quality distinguishes detected playback resolution, user confirmation, and advertised metadata. */
    val effectiveQuality: String?
        get() = when {
            userConfirmed && !userQuality.isNullOrBlank() -> userQuality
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

    companion object {
        fun buildKey(addonId: String, type: String, originalId: String): String {
            return "$addonId::${type.lowercase()}::$originalId"
        }
    }
}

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
