package com.example.data.network

import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Flexible, pure-Kotlin Moshi parser for real-world Stremio Add-on Protocol responses.
 * Handles polymorphic fields (e.g. resources as strings or objects, legacy extraSupported,
 * mixed stream objects) without crashing on malformed or unexpected fields.
 * Safe for pure JVM unit tests (no Android org.json stubs).
 */
class StremioJsonParser {
    private val moshi: Moshi = Moshi.Builder().build()
    private val mapType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    private val mapAdapter: JsonAdapter<Map<String, Any?>> = moshi.adapter(mapType)

    fun parseManifest(rawJson: String): Result<StremioManifest> = runCatching {
        val root = mapAdapter.fromJson(rawJson)
            ?: throw IllegalArgumentException("Manifest response is empty or not a JSON object.")

        val id = root.stringValue("id")?.trim().orEmpty()
        val name = root.stringValue("name")?.trim().orEmpty()
        val version = root.stringValue("version")?.trim().orEmpty()

        val missing = buildList {
            if (id.isEmpty()) add("id")
            if (name.isEmpty()) add("name")
            if (version.isEmpty()) add("version")
        }
        if (missing.isNotEmpty()) {
            throw IllegalArgumentException(
                "Manifest is missing required Stremio fields: ${missing.joinToString(", ")}."
            )
        }

        val description = root.stringValue("description")?.trim().orEmpty()
        val logo = root.stringValue("logo")?.takeIf { UrlValidator.isSafeHttpUrl(it) }
        val types = root.stringList("types")
        val idPrefixes = root.stringList("idPrefixes")
        val resources = parseResources(root["resources"])
        val catalogs = parseCatalogs(root["catalogs"])
        val behaviorHints = parseBehaviorHints(root["behaviorHints"])

        StremioManifest(
            id = id,
            name = name,
            version = version,
            description = description,
            logo = logo,
            resources = resources,
            types = types,
            catalogs = catalogs,
            idPrefixes = idPrefixes,
            behaviorHints = behaviorHints
        )
    }

    fun evaluateCompatibility(
        manifest: StremioManifest,
        validation: UrlValidationResult.Valid
    ): ManifestCompatibilityReport {
        val warnings = mutableListOf<String>()
        validation.warningMessage?.let { warnings.add(it) }

        val liveCatalogs = manifest.liveTvCatalogs
        val skipped = manifest.nonLiveTvCatalogs.size
        val hasCatalog = manifest.hasCatalogResource || liveCatalogs.isNotEmpty()
        val hasStream = manifest.hasStreamResource
        val hasMeta = manifest.hasMetaResource

        if (manifest.behaviorHints.configurationRequired) {
            warnings.add("This add-on indicates configuration is required before use. Some catalogs may return empty results.")
        }
        if (manifest.behaviorHints.p2p) {
            warnings.add("This add-on may return peer-to-peer/torrent sources which cannot play inside the built-in player.")
        }
        if (!hasMeta) {
            warnings.add("This add-on does not expose a separate metadata resource; channel details will come from catalog entries.")
        }
        if (skipped > 0) {
            warnings.add("$skipped non-Live TV catalog(s) (e.g., movies or series) will be skipped automatically.")
        }

        val incompatibilityReason = when {
            manifest.resources.isEmpty() ->
                "Incompatible add-on: manifest declares no resources (catalog, meta, or stream)."
            !hasCatalog ->
                "Incompatible add-on: does not expose a 'catalog' resource to discover Live TV channels."
            !hasStream ->
                "Incompatible add-on: does not expose a 'stream' resource required for video playback."
            liveCatalogs.isEmpty() -> {
                val foundTypes = manifest.types.ifEmpty { manifest.catalogs.map { it.type }.distinct() }
                val typeDesc = if (foundTypes.isEmpty()) "none" else foundTypes.joinToString(", ")
                "Incompatible add-on: no Live TV catalogs found (supported Live TV types: 'tv', 'channel'; found: $typeDesc)."
            }
            !manifest.resources.firstOrNull { it.name.equals("stream", true) }
                .let { res -> res != null && manifest.liveTvTypes.any { t -> res.supportsType(t, manifest.types) } } ->
                "Incompatible add-on: the 'stream' resource does not support any Live TV content type (${manifest.liveTvTypes.joinToString(", ")})."
            else -> null
        }

        return ManifestCompatibilityReport(
            manifest = manifest,
            manifestUrl = validation.manifestUrl,
            baseUrl = validation.baseUrl,
            isHttps = validation.isHttps,
            isCompatible = incompatibilityReason == null,
            incompatibilityReason = incompatibilityReason,
            warnings = warnings,
            supportedResourceNames = manifest.resources.map { it.name }.distinct(),
            liveTvCatalogs = liveCatalogs,
            skippedCatalogsCount = skipped,
            supportsMeta = hasMeta,
            supportsStream = hasStream,
            supportsEpg = manifest.supportsEpg
        )
    }

    fun parseCatalogMetas(
        rawJson: String,
        catalog: StremioCatalogDef
    ): Result<List<StremioMetaItem>> = runCatching {
        val root = mapAdapter.fromJson(rawJson)
            ?: throw IllegalArgumentException("Catalog response is empty or invalid JSON.")
        val rawMetas = root.mapList("metas")
        rawMetas.mapNotNull { map ->
            parseMetaMap(map, fallbackType = catalog.type, catalog = catalog)
        }
    }

    fun parseMetaResponse(
        rawJson: String,
        fallbackType: String,
        fallbackId: String
    ): Result<StremioMetaItem?> = runCatching {
        val root = mapAdapter.fromJson(rawJson)
            ?: throw IllegalArgumentException("Meta response is empty or invalid JSON.")
        val metaMap = root.nestedMap("meta") ?: return@runCatching null
        parseMetaMap(metaMap, fallbackType = fallbackType, catalog = null, fallbackId = fallbackId)
    }

    fun parseStreams(rawJson: String): Result<List<StremioStream>> = runCatching {
        val root = mapAdapter.fromJson(rawJson)
            ?: throw IllegalArgumentException("Stream response is empty or invalid JSON.")
        val rawStreams = root.mapList("streams")
        rawStreams.mapIndexed { index, map ->
            val url = map.stringValue("url")?.trim()?.takeIf { it.isNotEmpty() }
            val ytId = map.stringValue("ytId")?.trim()?.takeIf { it.isNotEmpty() }
            val infoHash = map.stringValue("infoHash")?.trim()?.takeIf { it.isNotEmpty() }
            val externalUrl = map.stringValue("externalUrl")?.trim()?.takeIf { it.isNotEmpty() }
            val name = map.stringValue("name")
            val title = map.stringValue("title")
            val description = map.stringValue("description")

            val hints = map.nestedMap("behaviorHints")
            val notWebReady = hints?.get("notWebReady") as? Boolean ?: false
            val proxyHeaders = hints?.nestedMap("proxyHeaders")
            val requestHeaders = buildMap<String, String> {
                proxyHeaders?.nestedMap("request")?.forEach { (k, v) ->
                    if (v is String && k.isNotBlank() && v.isNotBlank()) {
                        // Do not allow CRLF header injection
                        if (!k.contains('\r') && !k.contains('\n') && !v.contains('\r') && !v.contains('\n')) {
                            put(k.trim(), v.trim())
                        }
                    }
                }
                map.nestedMap("headers")?.forEach { (k, v) ->
                    if (v is String && k.isNotBlank() && v.isNotBlank()) {
                        if (!k.contains('\r') && !k.contains('\n') && !v.contains('\r') && !v.contains('\n')) {
                            putIfAbsent(k.trim(), v.trim())
                        }
                    }
                }
            }

            val sourceType = classifyStreamSource(url, ytId, infoHash, externalUrl)
            StremioStream(
                index = index,
                name = name,
                title = title,
                description = description,
                url = url,
                ytId = ytId,
                infoHash = infoHash,
                externalUrl = externalUrl,
                requestHeaders = requestHeaders,
                notWebReady = notWebReady,
                sourceType = sourceType
            )
        }
    }

    fun classifyStreamSource(
        url: String?,
        ytId: String?,
        infoHash: String?,
        externalUrl: String?
    ): StreamSourceType {
        if (!url.isNullOrBlank() && UrlValidator.isSafeHttpUrl(url)) {
            val pathOnly = url.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
            return when {
                pathOnly.endsWith(".m3u8") || pathOnly.contains("/hls/") || pathOnly.endsWith(".m3u") ->
                    StreamSourceType.DIRECT_HLS
                pathOnly.endsWith(".mpd") || pathOnly.contains("/dash/") ->
                    StreamSourceType.DIRECT_DASH
                pathOnly.endsWith(".mp4") || pathOnly.endsWith(".mkv") || pathOnly.endsWith(".webm") ->
                    StreamSourceType.DIRECT_MP4
                else -> StreamSourceType.DIRECT_OTHER
            }
        }
        return when {
            !ytId.isNullOrBlank() -> StreamSourceType.YOUTUBE
            !infoHash.isNullOrBlank() -> StreamSourceType.TORRENT
            !externalUrl.isNullOrBlank() -> StreamSourceType.EXTERNAL_URL
            else -> StreamSourceType.UNSUPPORTED
        }
    }

    private fun parseResources(raw: Any?): List<StremioResource> {
        val list = raw as? List<*> ?: return emptyList()
        return list.mapNotNull { item ->
            when (item) {
                is String -> item.trim().takeIf { it.isNotEmpty() }?.let { StremioResource(name = it) }
                is Map<*, *> -> {
                    val map = item.entries.associate { (k, v) -> k.toString() to v }
                    val name = map.stringValue("name")?.trim()?.takeIf { it.isNotEmpty() }
                        ?: return@mapNotNull null
                    val resTypes = map.stringList("types").ifEmpty { null }
                    val resPrefixes = map.stringList("idPrefixes").ifEmpty { null }
                    StremioResource(name = name, types = resTypes, idPrefixes = resPrefixes)
                }
                else -> null
            }
        }
    }

    private fun parseCatalogs(raw: Any?): List<StremioCatalogDef> {
        val list = raw as? List<*> ?: return emptyList()
        return list.mapNotNull { item ->
            val rawMap = item as? Map<*, *> ?: return@mapNotNull null
            val map = rawMap.entries.associate { (k, v) -> k.toString() to v }
            val type = map.stringValue("type")?.trim()?.takeIf { it.isNotEmpty() }
                ?: return@mapNotNull null
            val id = map.stringValue("id")?.trim()?.takeIf { it.isNotEmpty() }
                ?: return@mapNotNull null
            val name = map.stringValue("name")?.trim()?.takeIf { it.isNotEmpty() } ?: id

            val extras = mutableListOf<CatalogExtra>()
            val rawExtra = map["extra"] as? List<*>
            rawExtra?.forEach { extraItem ->
                val eMap = (extraItem as? Map<*, *>)?.entries
                    ?.associate { (k, v) -> k.toString() to v } ?: return@forEach
                val extraName = eMap.stringValue("name")?.trim()?.takeIf { it.isNotEmpty() }
                    ?: return@forEach
                val isRequired = eMap["isRequired"] as? Boolean ?: false
                val options = eMap.stringList("options")
                val limit = (eMap["optionsLimit"] as? Number)?.toInt()
                extras.add(CatalogExtra(extraName, isRequired, options, limit))
            }

            // Legacy v2 extraSupported / extraRequired support
            if (extras.isEmpty()) {
                val supported = map.stringList("extraSupported")
                val required = map.stringList("extraRequired").toSet()
                val legacyGenres = map.stringList("genres")
                supported.forEach { extraName ->
                    val opts = if (extraName.equals("genre", true)) legacyGenres else emptyList()
                    extras.add(
                        CatalogExtra(
                            name = extraName,
                            isRequired = extraName in required,
                            options = opts
                        )
                    )
                }
            }

            StremioCatalogDef(type = type, id = id, name = name, extra = extras)
        }
    }

    private fun parseBehaviorHints(raw: Any?): StremioBehaviorHints {
        val map = (raw as? Map<*, *>)?.entries?.associate { (k, v) -> k.toString() to v }
            ?: return StremioBehaviorHints()
        return StremioBehaviorHints(
            adult = map["adult"] as? Boolean ?: false,
            p2p = map["p2p"] as? Boolean ?: false,
            configurable = map["configurable"] as? Boolean ?: false,
            configurationRequired = map["configurationRequired"] as? Boolean ?: false,
            hasEpg = map["hasEpg"] as? Boolean ?: false || map["epg"] as? Boolean ?: false
        )
    }

    private fun parseMetaMap(
        map: Map<String, Any?>,
        fallbackType: String,
        catalog: StremioCatalogDef?,
        fallbackId: String? = null
    ): StremioMetaItem? {
        // Preserve original channel ID and content type verbatim
        val id = map.stringValue("id")?.takeIf { it.isNotEmpty() } ?: fallbackId ?: return null
        val type = map.stringValue("type")?.takeIf { it.isNotEmpty() } ?: fallbackType
        val name = map.stringValue("name")?.trim()?.takeIf { it.isNotEmpty() } ?: id

        val logo = map.stringValue("logo")
        val poster = map.stringValue("poster")
        val background = map.stringValue("background")
        val description = map.stringValue("description")?.trim()?.takeIf { it.isNotEmpty() }

        val country = map.stringValue("country")?.trim()?.takeIf { it.isNotEmpty() }
        val countryCode = (map.stringValue("countryCode") ?: map.stringValue("country_code"))
            ?.trim()?.takeIf { it.isNotEmpty() }

        val langSingle = map.stringValue("language")?.trim()?.takeIf { it.isNotEmpty() }
        val langsList = map.stringList("languages")
            .ifEmpty { map.stringList("language") }
        val resolvedLanguages = buildList {
            langSingle?.let { add(it) }
            addAll(langsList)
        }.distinct()

        val genres = map.stringList("genres")
            .ifEmpty { map.stringList("genre") }
        val quality = (map.stringValue("quality") ?: map.stringValue("resolution"))
            ?.trim()?.takeIf { it.isNotEmpty() }
        val releaseInfo = map.stringValue("releaseInfo")?.trim()?.takeIf { it.isNotEmpty() }
        val website = map.stringValue("website")?.trim()?.takeIf { UrlValidator.isSafeHttpUrl(it) }

        val programmes = parseProgrammes(map["videos"])
        val extraHints = buildMap {
            map.stringValue("category")?.let { put("category", it) }
            map.stringValue("group")?.let { put("group", it) }
            map.stringValue("region")?.let { put("region", it) }
            map.stringValue("network")?.let { put("network", it) }
        }

        return StremioMetaItem(
            id = id,
            type = type,
            name = name,
            logo = logo,
            poster = poster,
            background = background,
            description = description,
            country = country,
            countryCode = countryCode,
            language = langSingle ?: resolvedLanguages.firstOrNull(),
            languages = resolvedLanguages,
            genres = genres,
            quality = quality,
            releaseInfo = releaseInfo,
            website = website,
            programmes = programmes,
            rawExtraHints = extraHints,
            sourceCatalogId = catalog?.id,
            sourceCatalogName = catalog?.name
        )
    }

    private fun parseProgrammes(raw: Any?): List<StremioProgramme> {
        val list = raw as? List<*> ?: return emptyList()
        return list.mapNotNull { item ->
            val vMap = (item as? Map<*, *>)?.entries?.associate { (k, v) -> k.toString() to v }
                ?: return@mapNotNull null
            val title = vMap.stringValue("title")?.trim()
                ?: vMap.stringValue("name")?.trim()
                ?: return@mapNotNull null
            val id = vMap.stringValue("id")?.takeIf { it.isNotEmpty() } ?: title
            val startMs = parseTimeMs(vMap["startTime"] ?: vMap["start"] ?: vMap["released"])
            val endMs = parseTimeMs(vMap["endTime"] ?: vMap["end"])
            val desc = vMap.stringValue("overview") ?: vMap.stringValue("description")
            val thumb = vMap.stringValue("thumbnail")?.takeIf { UrlValidator.isSafeHttpUrl(it) }
            // Only keep programme entries that have actual start/end times (no fabricated schedules)
            if (startMs == null || endMs == null || endMs <= startMs) return@mapNotNull null
            StremioProgramme(
                id = id,
                title = title,
                description = desc,
                startTimeMs = startMs,
                endTimeMs = endMs,
                thumbnail = thumb
            )
        }.sortedBy { it.startTimeMs }
    }

    private fun parseTimeMs(raw: Any?): Long? {
        return when (raw) {
            is Number -> {
                val n = raw.toLong()
                // Distinguish unix seconds vs milliseconds
                if (n < 10_000_000_000L) n * 1000L else n
            }
            is String -> {
                val s = raw.trim()
                s.toLongOrNull()?.let { n ->
                    return if (n < 10_000_000_000L) n * 1000L else n
                }
                ISO_FORMATS.forEach { pattern ->
                    try {
                        val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                            timeZone = TimeZone.getTimeZone("UTC")
                        }
                        val parsed = sdf.parse(s)
                        if (parsed != null) return parsed.time
                    } catch (_: Exception) {
                        // Try next format
                    }
                }
                null
            }
            else -> null
        }
    }

    private fun Map<String, Any?>.stringValue(key: String): String? {
        val v = this[key] ?: return null
        return when (v) {
            is String -> v
            is Number -> v.toString()
            else -> null
        }
    }

    private fun Map<String, Any?>.stringList(key: String): List<String> {
        val v = this[key] ?: return emptyList()
        return when (v) {
            is List<*> -> v.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
            is String -> v.split(",", ";", "|").map { it.trim() }.filter { it.isNotEmpty() }
            else -> emptyList()
        }
    }

    private fun Map<String, Any?>.nestedMap(key: String): Map<String, Any?>? {
        val raw = this[key] as? Map<*, *> ?: return null
        return raw.entries.associate { (k, v) -> k.toString() to v }
    }

    private fun Map<String, Any?>.mapList(key: String): List<Map<String, Any?>> {
        val list = this[key] as? List<*> ?: return emptyList()
        return list.mapNotNull { item ->
            (item as? Map<*, *>)?.entries?.associate { (k, v) -> k.toString() to v }
        }
    }

    companion object {
        private val ISO_FORMATS = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSX",
            "yyyy-MM-dd'T'HH:mm:ssX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm"
        )
    }
}
