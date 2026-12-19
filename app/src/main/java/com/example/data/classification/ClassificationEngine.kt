package com.example.data.classification

import com.example.data.network.StremioMetaItem
import java.util.Locale

enum class ConfidenceLevel(val scoreThreshold: Int, val label: String) {
    HIGH(80, "High confidence"),
    MEDIUM(45, "Medium confidence"),
    LOW(0, "Low confidence")
}

enum class ClassificationStatus {
    AUTO_HIGH,
    REVIEW_REQUIRED,
    USER_CONFIRMED,
    USER_UNCLASSIFIED,
    USER_SKIPPED
}

data class ChannelClassificationResult(
    val country: String?,
    val suggestedCountries: List<String>,
    val countryConfidence: ConfidenceLevel,
    val countryScore: Int,
    val language: String?,
    val suggestedLanguages: List<String>,
    val languageConfidence: ConfidenceLevel,
    val languageScore: Int,
    val advertisedQuality: String?,
    val suggestedQualities: List<String>,
    val qualityConfidence: ConfidenceLevel,
    val qualityScore: Int,
    val genres: List<String>,
    val overallConfidence: ConfidenceLevel,
    val overallScore: Int,
    val status: ClassificationStatus,
    val evidence: String,
    val uncertaintyReason: String?
)

/**
 * Exact, evidence-based channel classifier.
 *
 * Quality rules (per user specification):
 * - 2160 / 4K / UHD -> "UHD / 4K"
 * - 1080 / 1080p / 1080i / FHD / Full HD -> "FHD"
 * - 720 / 720p / HD -> "HD"
 * - Under 720 (576 / 540 / 480 / 360 / 240) or SD -> "SD"
 * - No quality token in name or explicit metadata -> null (leave unassigned for manual edit!)
 */
object ClassificationEngine {

    const val UNKNOWN = "Unknown"

    val KNOWN_COUNTRIES = listOf(
        "India", "United Kingdom", "United States", "Pakistan", "Bangladesh",
        "United Arab Emirates", "Saudi Arabia", "Sri Lanka", "Australia", "Canada",
        "Germany", "France", "Spain", "Italy", "Netherlands", "Qatar", "Kuwait",
        "Malaysia", "Singapore", "New Zealand", "South Africa", "Turkey", "Japan",
        "South Korea", "Brazil", "Mexico", "International"
    )

    val ALLOWED_LANGUAGES = listOf("Telugu", "Hindi", "English")
    private val ALLOWED_LANGUAGES_SET = setOf("telugu", "hindi", "english")

    /** User-facing language list (only Telugu, Hindi, and English per user preference). */
    val KNOWN_LANGUAGES = ALLOWED_LANGUAGES

    /** Internal full list kept to accurately identify and exclude other languages before import. */
    private val ALL_KNOWN_LANGUAGES = listOf(
        "Hindi", "Telugu", "Tamil", "Malayalam", "Kannada", "Bengali",
        "Marathi", "Gujarati", "Punjabi", "Odia", "Bhojpuri", "Assamese",
        "Urdu", "English", "Arabic", "French", "Spanish", "German",
        "Italian", "Portuguese", "Dutch", "Turkish", "Japanese", "Korean",
        "Sinhala", "Malay", "Russian", "Polish", "Romanian", "Greek",
        "Persian", "Thai", "Vietnamese", "Indonesian", "Chinese", "Hebrew",
        "Swedish", "Norwegian", "Danish", "Finnish", "Czech", "Hungarian",
        "Ukrainian", "International"
    )

    private val ALLOWED_LANGUAGE_TOKEN_REGEX = Regex(
        """\b(telugu|hindi|english)\b""",
        RegexOption.IGNORE_CASE
    )

    private val EXCLUDED_LANGUAGE_TOKEN_REGEX = Regex(
        """\b(tamil|malayalam|kannada|bengali|bangla|marathi|gujarati|punjabi|odia|oriya|bhojpuri|assamese|urdu|arabic|french|spanish|german|italian|portuguese|dutch|turkish|japanese|korean|sinhala|malay|russian|polish|romanian|greek|persian|farsi|thai|vietnamese|indonesian|chinese|mandarin|cantonese|hebrew|swedish|norwegian|danish|finnish|czech|hungarian|ukrainian|tagalog|nepali|konkani|manipuri)\b""",
        RegexOption.IGNORE_CASE
    )

    val QUALITY_CATEGORIES = listOf(
        "UHD / 4K", "FHD", "HD", "SD"
    )

    val GENRE_CATEGORIES = listOf(
        "News", "Sports", "Entertainment", "Movies", "Music", "Kids",
        "Documentary", "Religious", "Lifestyle", "Business", "General entertainment",
        "Regional", "International"
    )

    private val COUNTRY_CODE_MAP = mapOf(
        "IN" to "India", "IND" to "India",
        "GB" to "United Kingdom", "UK" to "United Kingdom", "GBR" to "United Kingdom",
        "US" to "United States", "USA" to "United States",
        "PK" to "Pakistan", "PAK" to "Pakistan",
        "BD" to "Bangladesh", "BGD" to "Bangladesh",
        "AE" to "United Arab Emirates", "UAE" to "United Arab Emirates", "ARE" to "United Arab Emirates",
        "SA" to "Saudi Arabia", "KSA" to "Saudi Arabia", "SAU" to "Saudi Arabia",
        "LK" to "Sri Lanka", "LKA" to "Sri Lanka",
        "AU" to "Australia", "AUS" to "Australia",
        "CA" to "Canada", "CAN" to "Canada",
        "DE" to "Germany", "DEU" to "Germany",
        "FR" to "France", "FRA" to "France",
        "ES" to "Spain", "ESP" to "Spain",
        "IT" to "Italy", "ITA" to "Italy",
        "NL" to "Netherlands", "NLD" to "Netherlands",
        "QA" to "Qatar", "QAT" to "Qatar",
        "KW" to "Kuwait", "KWT" to "Kuwait",
        "MY" to "Malaysia", "MYS" to "Malaysia",
        "SG" to "Singapore", "SGP" to "Singapore",
        "NZ" to "New Zealand", "NZL" to "New Zealand",
        "ZA" to "South Africa", "ZAF" to "South Africa",
        "TR" to "Turkey", "TUR" to "Turkey",
        "JP" to "Japan", "JPN" to "Japan",
        "KR" to "South Korea", "KOR" to "South Korea",
        "BR" to "Brazil", "BRA" to "Brazil",
        "MX" to "Mexico", "MEX" to "Mexico",
        "INT" to "International", "WW" to "International"
    )

    private val COUNTRY_NAME_ALIASES = mapOf(
        "india" to "India",
        "united kingdom" to "United Kingdom",
        "uk" to "United Kingdom",
        "britain" to "United Kingdom",
        "great britain" to "United Kingdom",
        "england" to "United Kingdom",
        "united states" to "United States",
        "usa" to "United States",
        "us" to "United States",
        "u.s." to "United States",
        "u.s.a." to "United States",
        "america" to "United States",
        "pakistan" to "Pakistan",
        "bangladesh" to "Bangladesh",
        "united arab emirates" to "United Arab Emirates",
        "uae" to "United Arab Emirates",
        "saudi arabia" to "Saudi Arabia",
        "ksa" to "Saudi Arabia",
        "sri lanka" to "Sri Lanka",
        "australia" to "Australia",
        "canada" to "Canada",
        "germany" to "Germany",
        "france" to "France",
        "spain" to "Spain",
        "italy" to "Italy",
        "netherlands" to "Netherlands",
        "qatar" to "Qatar",
        "kuwait" to "Kuwait",
        "malaysia" to "Malaysia",
        "singapore" to "Singapore",
        "new zealand" to "New Zealand",
        "south africa" to "South Africa",
        "turkey" to "Turkey",
        "japan" to "Japan",
        "south korea" to "South Korea",
        "brazil" to "Brazil",
        "mexico" to "Mexico",
        "international" to "International",
        "global" to "International",
        "worldwide" to "International"
    )

    private val LANGUAGE_CODE_MAP = mapOf(
        "en" to "English", "eng" to "English",
        "hi" to "Hindi", "hin" to "Hindi",
        "te" to "Telugu", "tel" to "Telugu",
        "ta" to "Tamil", "tam" to "Tamil",
        "ml" to "Malayalam", "mal" to "Malayalam",
        "kn" to "Kannada", "kan" to "Kannada",
        "bn" to "Bengali", "ben" to "Bengali",
        "ur" to "Urdu", "urd" to "Urdu",
        "ar" to "Arabic", "ara" to "Arabic",
        "fr" to "French", "fra" to "French", "fre" to "French",
        "es" to "Spanish", "spa" to "Spanish",
        "de" to "German", "deu" to "German", "ger" to "German",
        "it" to "Italian", "ita" to "Italian",
        "pt" to "Portuguese", "por" to "Portuguese",
        "nl" to "Dutch", "nld" to "Dutch", "dut" to "Dutch",
        "tr" to "Turkish", "tur" to "Turkish",
        "ja" to "Japanese", "jpn" to "Japanese",
        "ko" to "Korean", "kor" to "Korean",
        "pa" to "Punjabi", "pan" to "Punjabi",
        "mr" to "Marathi", "mar" to "Marathi",
        "gu" to "Gujarati", "guj" to "Gujarati",
        "or" to "Odia", "ori" to "Odia", "ory" to "Odia",
        "as" to "Assamese", "asm" to "Assamese",
        "bho" to "Bhojpuri",
        "si" to "Sinhala", "sin" to "Sinhala",
        "ms" to "Malay", "msa" to "Malay", "may" to "Malay",
        "mul" to "International"
    )

    private val GENRE_NORMALIZATION = mapOf(
        "news" to "News",
        "breaking news" to "News",
        "current affairs" to "News",
        "sport" to "Sports",
        "sports" to "Sports",
        "cricket" to "Sports",
        "football" to "Sports",
        "entertainment" to "Entertainment",
        "movie" to "Movies",
        "movies" to "Movies",
        "cinema" to "Movies",
        "film" to "Movies",
        "films" to "Movies",
        "music" to "Music",
        "kids" to "Kids",
        "children" to "Kids",
        "animation" to "Kids",
        "cartoon" to "Kids",
        "documentary" to "Documentary",
        "documentaries" to "Documentary",
        "science" to "Documentary",
        "nature" to "Documentary",
        "history" to "Documentary",
        "education" to "Documentary",
        "religious" to "Religious",
        "religion" to "Religious",
        "devotional" to "Religious",
        "spiritual" to "Religious",
        "business" to "Business",
        "finance" to "Business",
        "lifestyle" to "Lifestyle",
        "cooking" to "Lifestyle",
        "travel" to "Lifestyle",
        "general" to "General entertainment",
        "general entertainment" to "General entertainment",
        "regional" to "Regional",
        "international" to "International"
    )

    fun resolveCountryCode(code: String?): String? {
        if (code.isNullOrBlank()) return null
        return COUNTRY_CODE_MAP[code.trim().uppercase(Locale.ROOT)]
    }

    fun resolveLanguageCode(code: String?): String? {
        if (code.isNullOrBlank()) return null
        val lower = code.trim().lowercase(Locale.ROOT)
        return LANGUAGE_CODE_MAP[lower]
            ?: ALL_KNOWN_LANGUAGES.firstOrNull { it.equals(code.trim(), ignoreCase = true) }
    }

    /**
     * True for Telugu, Hindi, English, or unknown/untagged languages.
     * False for any other clearly identified language (e.g. Tamil, Malayalam, Arabic, Spanish).
     */
    fun isAllowedLanguage(language: String?): Boolean {
        if (language.isNullOrBlank()) return true
        val lower = language.trim().lowercase(Locale.ROOT)
        if (lower == UNKNOWN.lowercase(Locale.ROOT) || lower == "international") return true
        return lower in ALLOWED_LANGUAGES_SET
    }

    /** True when a bouquet/genre label explicitly names an excluded language and no allowed language. */
    fun isExcludedLanguageLabel(label: String?): Boolean {
        if (label.isNullOrBlank()) return false
        return EXCLUDED_LANGUAGE_TOKEN_REGEX.containsMatchIn(label) &&
            !ALLOWED_LANGUAGE_TOKEN_REGEX.containsMatchIn(label)
    }

    /**
     * Determines whether a channel should be excluded under the Telugu/Hindi/English-only rule.
     * Never excludes channels whose language is unknown/untagged unless the channel/bouquet name
     * explicitly names an excluded language (and no allowed language).
     */
    fun shouldExcludeByLanguage(
        detectedLanguage: String?,
        suggestedLanguages: List<String>,
        channelName: String,
        bouquetOrCatalogName: String? = null
    ): Boolean {
        if (!detectedLanguage.isNullOrBlank() && !isAllowedLanguage(detectedLanguage)) {
            return true
        }
        if (suggestedLanguages.isNotEmpty() && suggestedLanguages.none { isAllowedLanguage(it) }) {
            return true
        }
        if (detectedLanguage.isNullOrBlank()) {
            val combined = listOfNotNull(channelName, bouquetOrCatalogName).joinToString(" ")
            if (EXCLUDED_LANGUAGE_TOKEN_REGEX.containsMatchIn(combined) &&
                !ALLOWED_LANGUAGE_TOKEN_REGEX.containsMatchIn(combined)
            ) {
                return true
            }
        }
        return false
    }

    fun normalizeGenre(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        return GENRE_NORMALIZATION[trimmed.lowercase(Locale.ROOT)]
    }

    fun classify(meta: StremioMetaItem): ChannelClassificationResult {
        val evidenceParts = mutableListOf<String>()
        val uncertaintyParts = mutableListOf<String>()

        // 1. Official broadcast mapping check (Indian channels #1 priority!)
        val curatedMatch = BroadcastMappingEngine.matchCurated(meta.name)

        // 2. Country (independent from language)
        val countryEval = evaluateCountry(meta, curatedMatch)
        evidenceParts.addAll(countryEval.evidence)
        if (countryEval.confidence != ConfidenceLevel.HIGH) {
            countryEval.reason?.let { uncertaintyParts.add(it) }
        }

        // 3. Language (independent from country)
        val languageEval = evaluateLanguage(meta, curatedMatch)
        evidenceParts.addAll(languageEval.evidence)
        if (languageEval.confidence != ConfidenceLevel.HIGH) {
            languageEval.reason?.let { uncertaintyParts.add(it) }
        }

        // 4. Quality — STRICTLY from explicit metadata OR explicit resolution/HD/SD written in the name!
        //    If no quality is written in the name or metadata, leave null (unassigned).
        val qualityEval = evaluateQuality(meta)
        evidenceParts.addAll(qualityEval.evidence)

        // 5. Genres (explicit metadata + curated official broadcast category)
        val genres = buildList {
            addAll(normalizeGenres(meta))
            curatedMatch?.category?.let { add(it) }
        }.distinct()
        if (genres.isNotEmpty()) {
            evidenceParts.add("Category: ${genres.joinToString(", ")}")
        }

        val needsReview = countryEval.confidence != ConfidenceLevel.HIGH ||
            languageEval.confidence != ConfidenceLevel.HIGH

        val overallScore = (countryEval.score * 0.45 + languageEval.score * 0.40 + qualityEval.score * 0.15).toInt()
        val overallConfidence = when {
            !needsReview -> ConfidenceLevel.HIGH
            countryEval.score >= 45 || languageEval.score >= 45 -> ConfidenceLevel.MEDIUM
            else -> ConfidenceLevel.LOW
        }

        val status = if (needsReview) ClassificationStatus.REVIEW_REQUIRED else ClassificationStatus.AUTO_HIGH

        return ChannelClassificationResult(
            country = if (countryEval.confidence == ConfidenceLevel.HIGH) countryEval.value else null,
            suggestedCountries = countryEval.suggestions,
            countryConfidence = countryEval.confidence,
            countryScore = countryEval.score,
            language = if (languageEval.confidence == ConfidenceLevel.HIGH) languageEval.value else null,
            suggestedLanguages = languageEval.suggestions,
            languageConfidence = languageEval.confidence,
            languageScore = languageEval.score,
            advertisedQuality = qualityEval.value,
            suggestedQualities = qualityEval.suggestions,
            qualityConfidence = qualityEval.confidence,
            qualityScore = qualityEval.score,
            genres = genres,
            overallConfidence = overallConfidence,
            overallScore = overallScore,
            status = status,
            evidence = evidenceParts.ifEmpty { listOf("No explicit origin, language, or quality metadata provided.") }
                .joinToString(" • "),
            uncertaintyReason = if (needsReview) {
                uncertaintyParts.ifEmpty {
                    listOf("Run the Broadcast Mapper or edit manually to confirm country and language.")
                }.joinToString(" ")
            } else {
                null
            }
        )
    }

    private data class FieldEval(
        val value: String?,
        val suggestions: List<String>,
        val confidence: ConfidenceLevel,
        val score: Int,
        val evidence: List<String>,
        val reason: String? = null
    )

    private fun evaluateCountry(meta: StremioMetaItem, curated: BroadcastMatch?): FieldEval {
        val codeResolved = resolveCountryCode(meta.countryCode)
        val fieldResolved = meta.country?.trim()?.let { raw ->
            COUNTRY_NAME_ALIASES[raw.lowercase(Locale.ROOT)]
                ?: COUNTRY_CODE_MAP[raw.uppercase(Locale.ROOT)]
                ?: raw.takeIf { it.length in 3..32 && !it.contains(',') }
        }

        if (codeResolved != null && fieldResolved != null) {
            return if (codeResolved.equals(fieldResolved, ignoreCase = true)) {
                FieldEval(codeResolved, listOf(codeResolved), ConfidenceLevel.HIGH, 98, listOf("Country metadata: $codeResolved"))
            } else {
                FieldEval(
                    null, listOf(codeResolved, fieldResolved).distinct(), ConfidenceLevel.MEDIUM, 50,
                    listOf("Conflicting country metadata: code=${meta.countryCode}, field=${meta.country}"),
                    "Country code and country field disagree."
                )
            }
        }
        if (codeResolved != null) {
            return FieldEval(codeResolved, listOf(codeResolved), ConfidenceLevel.HIGH, 95, listOf("ISO country code: ${meta.countryCode} -> $codeResolved"))
        }
        if (fieldResolved != null) {
            return FieldEval(fieldResolved, listOf(fieldResolved), ConfidenceLevel.HIGH, 90, listOf("Explicit country field: $fieldResolved"))
        }
        if (curated != null) {
            return FieldEval(
                curated.country, listOf(curated.country), ConfidenceLevel.HIGH, 96,
                listOf("Matched official broadcast '${curated.officialName}' (${curated.country})")
            )
        }
        val catalogHint = listOfNotNull(meta.sourceCatalogName, meta.rawExtraHints["region"], meta.rawExtraHints["group"])
            .joinToString(" ")
        val hintedCountries = KNOWN_COUNTRIES.filter { c ->
            c != "International" && Regex("\\b${Regex.escape(c)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(catalogHint)
        }
        if (hintedCountries.isNotEmpty()) {
            return FieldEval(
                null, hintedCountries.distinct(), ConfidenceLevel.MEDIUM, 50,
                listOf("Bouquet/catalog hint: ${hintedCountries.joinToString(" / ")}"),
                "Country appears only in the bouquet/catalog name."
            )
        }
        return FieldEval(null, emptyList(), ConfidenceLevel.LOW, 10, emptyList(), "Country metadata not supplied.")
    }

    private fun evaluateLanguage(meta: StremioMetaItem, curated: BroadcastMatch?): FieldEval {
        val rawLangs = meta.languages.ifEmpty { listOfNotNull(meta.language) }
        val normalized = rawLangs.mapNotNull { raw ->
            val clean = raw.trim()
            if (clean.isEmpty()) return@mapNotNull null
            resolveLanguageCode(clean)
                ?: clean.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
        }.distinct()

        return when {
            normalized.size == 1 -> {
                val lang = normalized.first()
                FieldEval(lang, listOf(lang), ConfidenceLevel.HIGH, 92, listOf("Language metadata: $lang"))
            }
            normalized.size > 1 -> FieldEval(
                null, normalized, ConfidenceLevel.MEDIUM, 55,
                listOf("Multiple languages: ${normalized.joinToString(" / ")}"),
                "More than one language is listed in metadata."
            )
            curated?.language != null -> FieldEval(
                curated.language, listOf(curated.language), ConfidenceLevel.HIGH, 94,
                listOf("Official broadcast language: ${curated.language}")
            )
            else -> FieldEval(null, emptyList(), ConfidenceLevel.LOW, 10, emptyList(), "Language metadata not supplied.")
        }
    }

    private fun evaluateQuality(meta: StremioMetaItem): FieldEval {
        // Explicit metadata quality field first
        val fromMeta = parseQualityToken(meta.quality)
        if (fromMeta != null) {
            return FieldEval(
                fromMeta, listOf(fromMeta), ConfidenceLevel.HIGH, 95,
                listOf("Metadata quality: $fromMeta")
            )
        }
        // Exact rule requested by user: read resolution/HD/SD directly from channel name
        val fromName = parseQualityFromChannelName(meta.name)
        if (fromName != null) {
            return FieldEval(
                fromName, listOf(fromName), ConfidenceLevel.HIGH, 90,
                listOf("Quality from channel name: $fromName")
            )
        }
        // No quality written in name or metadata -> leave NULL (do NOT assign anything!)
        return FieldEval(null, emptyList(), ConfidenceLevel.LOW, 0, emptyList())
    }

    /**
     * Exact user-specified quality extraction from channel names:
     * - 2160 / 4K / UHD -> "UHD / 4K"
     * - 1080 / 1080p / 1080i / FHD / Full HD -> "FHD"
     * - 720 / 720p / HD -> "HD"
     * - Under 720 (576 / 540 / 480 / 360 / 240) / SD -> "SD"
     * - Nothing in name -> null
     */
    fun parseQualityFromChannelName(name: String): String? {
        if (name.isBlank()) return null
        // Check explicit numeric resolutions first (even inside brackets like [1080p] or (720))
        val numericMatch = Regex("(?<!\\d)(2160|1080|720|576|540|480|360|240)[pi]?(?!\\d)", RegexOption.IGNORE_CASE)
            .find(name)
        if (numericMatch != null) {
            val number = numericMatch.groupValues[1].toIntOrNull()
            if (number != null) {
                return when {
                    number >= 2160 -> "UHD / 4K"
                    number >= 1080 -> "FHD"
                    number >= 720 -> "HD"
                    else -> "SD"
                }
            }
        }
        return when {
            Regex("(^|[^A-Za-z0-9])(4K|UHD)([^A-Za-z0-9]|$)", RegexOption.IGNORE_CASE).containsMatchIn(name) -> "UHD / 4K"
            Regex("(^|[^A-Za-z0-9])(FHD|FULL\\s*HD)([^A-Za-z0-9]|$)", RegexOption.IGNORE_CASE).containsMatchIn(name) -> "FHD"
            Regex("(^|[^A-Za-z0-9])HD([^A-Za-z0-9]|$)", RegexOption.IGNORE_CASE).containsMatchIn(name) -> "HD"
            Regex("(^|[^A-Za-z0-9])SD([^A-Za-z0-9]|$)", RegexOption.IGNORE_CASE).containsMatchIn(name) -> "SD"
            else -> null
        }
    }

    fun parseQualityToken(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return parseQualityFromChannelName(raw)
    }

    fun qualityFromVideoDimensions(width: Int, height: Int): String? {
        if (width <= 0 || height <= 0) return null
        val maxSide = maxOf(width, height)
        val minSide = minOf(width, height)
        return when {
            minSide >= 2000 || maxSide >= 3500 -> "UHD / 4K"
            minSide >= 1000 || maxSide >= 1800 -> "FHD"
            minSide >= 680 || maxSide >= 1200 -> "HD"
            else -> "SD"
        }
    }

    private fun normalizeGenres(meta: StremioMetaItem): List<String> {
        val raw = buildList {
            addAll(meta.genres)
            meta.rawExtraHints["category"]?.let { add(it) }
        }
        return raw.mapNotNull { normalizeGenre(it) }.distinct()
    }
}
