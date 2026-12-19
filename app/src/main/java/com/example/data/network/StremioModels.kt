package com.example.data.network

import com.example.data.classification.ClassificationEngine

/**
 * Strongly typed domain models matching the actual Stremio Add-on Protocol.
 */
data class StremioResource(
    val name: String,
    val types: List<String>? = null,
    val idPrefixes: List<String>? = null
) {
    fun supportsType(type: String, fallbackTypes: List<String>): Boolean {
        val allowed = types ?: fallbackTypes
        return allowed.any { it.equals(type, ignoreCase = true) }
    }

    fun supportsId(itemId: String, fallbackPrefixes: List<String>): Boolean {
        val prefixes = idPrefixes ?: fallbackPrefixes
        if (prefixes.isEmpty()) return true
        return prefixes.any { itemId.startsWith(it) }
    }
}

data class CatalogExtra(
    val name: String,
    val isRequired: Boolean = false,
    val options: List<String> = emptyList(),
    val optionsLimit: Int? = null
)

data class StremioCatalogDef(
    val type: String,
    val id: String,
    val name: String,
    val extra: List<CatalogExtra> = emptyList()
) {
    val supportsSearch: Boolean
        get() = extra.any { it.name.equals("search", ignoreCase = true) }

    val supportsSkipPagination: Boolean
        get() = extra.any { it.name.equals("skip", ignoreCase = true) }

    val supportsGenre: Boolean
        get() = extra.any { it.name.equals("genre", ignoreCase = true) }

    val supportsDate: Boolean
        get() = extra.any {
            it.name.equals("date", ignoreCase = true) ||
                it.name.equals("calendar", ignoreCase = true)
        }

    val genreOptions: List<String>
        get() = extra.firstOrNull { it.name.equals("genre", ignoreCase = true) }?.options.orEmpty()

    val hasRequiredExtraWithoutOptions: Boolean
        get() = extra.any { it.isRequired && it.options.isEmpty() && !it.name.equals("skip", ignoreCase = true) }

    val isLiveTvType: Boolean
        get() = LIVE_TV_TYPES.contains(type.lowercase())

    companion object {
        val LIVE_TV_TYPES = setOf("tv", "channel")
    }
}

data class StremioBehaviorHints(
    val adult: Boolean = false,
    val p2p: Boolean = false,
    val configurable: Boolean = false,
    val configurationRequired: Boolean = false,
    val hasEpg: Boolean = false
)

data class StremioManifest(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val logo: String? = null,
    val resources: List<StremioResource> = emptyList(),
    val types: List<String> = emptyList(),
    val catalogs: List<StremioCatalogDef> = emptyList(),
    val idPrefixes: List<String> = emptyList(),
    val behaviorHints: StremioBehaviorHints = StremioBehaviorHints()
) {
    val liveTvTypes: List<String>
        get() = types.filter { it.lowercase() in StremioCatalogDef.LIVE_TV_TYPES }
            .ifEmpty {
                catalogs.filter { it.isLiveTvType }.map { it.type }.distinct()
            }

    val liveTvCatalogs: List<StremioCatalogDef>
        get() = catalogs.filter { it.isLiveTvType }

    val nonLiveTvCatalogs: List<StremioCatalogDef>
        get() = catalogs.filter { !it.isLiveTvType }

    val hasCatalogResource: Boolean
        get() = resources.any { it.name.equals("catalog", ignoreCase = true) }

    val hasMetaResource: Boolean
        get() = resources.any { it.name.equals("meta", ignoreCase = true) }

    val hasStreamResource: Boolean
        get() = resources.any { it.name.equals("stream", ignoreCase = true) }

    fun supportsMetaFor(type: String, id: String): Boolean {
        val res = resources.firstOrNull { it.name.equals("meta", ignoreCase = true) } ?: return false
        return res.supportsType(type, types) && res.supportsId(id, idPrefixes)
    }

    fun supportsStreamFor(type: String, id: String): Boolean {
        val res = resources.firstOrNull { it.name.equals("stream", ignoreCase = true) } ?: return false
        return res.supportsType(type, types) && res.supportsId(id, idPrefixes)
    }

    val supportsEpg: Boolean
        get() = behaviorHints.hasEpg || liveTvCatalogs.any { it.supportsDate }
}

data class ManifestCompatibilityReport(
    val manifest: StremioManifest,
    val manifestUrl: String,
    val baseUrl: String,
    val isHttps: Boolean,
    val isCompatible: Boolean,
    val incompatibilityReason: String? = null,
    val warnings: List<String> = emptyList(),
    val supportedResourceNames: List<String>,
    val liveTvCatalogs: List<StremioCatalogDef>,
    val skippedCatalogsCount: Int,
    val supportsMeta: Boolean,
    val supportsStream: Boolean,
    val supportsEpg: Boolean
)

data class StremioProgramme(
    val id: String,
    val title: String,
    val description: String? = null,
    val startTimeMs: Long? = null,
    val endTimeMs: Long? = null,
    val thumbnail: String? = null
)

data class StremioMetaItem(
    val id: String,
    val type: String,
    val name: String,
    val logo: String? = null,
    val poster: String? = null,
    val background: String? = null,
    val description: String? = null,
    val country: String? = null,
    val countryCode: String? = null,
    val language: String? = null,
    val languages: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    val quality: String? = null,
    val releaseInfo: String? = null,
    val website: String? = null,
    val programmes: List<StremioProgramme> = emptyList(),
    val rawExtraHints: Map<String, String> = emptyMap(),
    val sourceCatalogId: String? = null,
    val sourceCatalogName: String? = null
) {
    val bestLogoUrl: String?
        get() = listOf(logo, poster, background)
            .firstOrNull { UrlValidator.isSafeHttpUrl(it) }
}

enum class StreamSourceType {
    DIRECT_HLS,
    DIRECT_DASH,
    DIRECT_MP4,
    DIRECT_OTHER,
    YOUTUBE,
    TORRENT,
    EXTERNAL_URL,
    UNSUPPORTED
}

data class StremioStream(
    val index: Int,
    val name: String? = null,
    val title: String? = null,
    val description: String? = null,
    val url: String? = null,
    val ytId: String? = null,
    val infoHash: String? = null,
    val externalUrl: String? = null,
    val requestHeaders: Map<String, String> = emptyMap(),
    val notWebReady: Boolean = false,
    val sourceType: StreamSourceType = StreamSourceType.UNSUPPORTED,
    val sourceOriginLabel: String? = null
) {
    val isPlayableInternally: Boolean
        get() = sourceType == StreamSourceType.DIRECT_HLS ||
            sourceType == StreamSourceType.DIRECT_DASH ||
            sourceType == StreamSourceType.DIRECT_MP4 ||
            sourceType == StreamSourceType.DIRECT_OTHER

    val displayLabel: String
        get() {
            val cleanedName = name?.trim()?.takeIf { it.isNotEmpty() }
            val cleanedDesc = (description ?: title)?.trim()?.replace("\n", " • ")?.takeIf { it.isNotEmpty() }
            return when {
                cleanedName != null && cleanedDesc != null && !cleanedDesc.equals(cleanedName, true) ->
                    "$cleanedName — $cleanedDesc"
                cleanedName != null -> cleanedName
                cleanedDesc != null -> cleanedDesc
                !sourceOriginLabel.isNullOrBlank() -> sourceOriginLabel
                else -> "Source ${index + 1}"
            }
        }

    val isHttps: Boolean
        get() = UrlValidator.isHttpsUrl(url)

    val qualityBadge: String?
        get() = ClassificationEngine.parseQualityFromChannelName(
            listOfNotNull(name, title, description, sourceOriginLabel).joinToString(" ")
        )

    val resolutionRank: Int
        get() = when (qualityBadge) {
            "UHD / 4K" -> 4
            "FHD" -> 3
            "HD" -> 2
            "SD" -> 1
            else -> 0
        }

    val streamFormatBadge: String
        get() = when (sourceType) {
            StreamSourceType.DIRECT_HLS -> "HLS"
            StreamSourceType.DIRECT_DASH -> "DASH"
            StreamSourceType.DIRECT_MP4 -> "MP4"
            StreamSourceType.DIRECT_OTHER -> "HTTP"
            StreamSourceType.YOUTUBE -> "YouTube"
            StreamSourceType.TORRENT -> "Torrent"
            StreamSourceType.EXTERNAL_URL -> "External"
            StreamSourceType.UNSUPPORTED -> "Unsupported"
        }

    val incompatibleReason: String?
        get() = when (sourceType) {
            StreamSourceType.YOUTUBE -> "YouTube streams cannot be played inside the built-in Live TV player."
            StreamSourceType.TORRENT -> "Torrent/P2P streams are not supported by the built-in direct player."
            StreamSourceType.EXTERNAL_URL -> "This source only provides an external web link instead of a direct video stream."
            StreamSourceType.UNSUPPORTED -> "This source does not contain a compatible HTTP/HTTPS video stream URL."
            else -> null
        }
}
