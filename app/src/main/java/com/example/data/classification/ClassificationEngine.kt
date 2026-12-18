package com.example.data.classification

import com.example.data.network.StremioMetaItem
import java.util.Locale

enum class ConfidenceLevel(val scoreThreshold: Int, val label: String) {
    HIGH(80, "High confidence"),
    MEDIUM(45, "Medium confidence"),
    LOW(0, "Low confidence")
}

enum class ClassificationStatus {
    AUTO_HIGH,        // High-confidence metadata, assigned automatically (editable)
    REVIEW_REQUIRED,  // Medium or Low confidence, awaiting user decision
    USER_CONFIRMED,   // Explicitly confirmed or edited by user (never overwritten on refresh)
    USER_UNCLASSIFIED,// Explicitly left unclassified by user
    USER_SKIPPED      // Temporarily skipped (still reachable under All Channels)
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
 * Conservative, evidence-based channel classifier.
 *
 * Principles enforced:
 * - Country and language are ALWAYS classified independently.
 * - Never assumes country solely from channel name, logo, or language.
 * - Never labels a channel HD just because it looks premium.
 * - High confidence requires explicit, unambiguous metadata or reliable ISO codes.
 * - Uncertain/conflicting metadata is routed to REVIEW_REQUIRED rather than silently assigned.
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

    val KNOWN_LANGUAGES = listOf(
        "English", "Hindi", "Telugu", "Tamil", "Malayalam", "Kannada", "Bengali",
        "Urdu", "Arabic", "French", "Spanish", "German", "Italian", "Portuguese",
        "Dutch", "Turkish", "Japanese", "Korean", "Punjabi", "Marathi", "Gujarati",
        "Sinhala", "Malay", "International"
    )

    val QUALITY_CATEGORIES = listOf(
        "UHD / 4K", "Full HD / 1080p", "HD / 720p", "SD"
    )

    val GENRE_CATEGORIES = listOf(
        "News", "Sports", "Entertainment", "Movies", "Music", "Kids",
        "Documentary", "Religious", "General entertainment", "Regional", "International"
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
        "religious" to "Religious",
        "religion" to "Religious",
        "devotional" to "Religious",
        "spiritual" to "Religious",
        "general" to "General entertainment",
        "general entertainment" to "General entertainment",
        "lifestyle" to "Entertainment",
        "regional" to "Regional",
        "international" to "International"
    )

    fun classify(meta: StremioMetaItem): ChannelClassificationResult {
        val evidenceParts = mutableListOf<String>()
        val uncertaintyParts = mutableListOf<String>()

        // --- 1. COUNTRY (Strictly independent from language!) ---
        val countryEval = evaluateCountry(meta)
        evidenceParts.addAll(countryEval.evidence)
        if (countryEval.confidence != ConfidenceLevel.HIGH) {
            countryEval.reason?.let { uncertaintyParts.add(it) }
        }

        // --- 2. LANGUAGE (Strictly independent from country!) ---
        val languageEval = evaluateLanguage(meta)
        evidenceParts.addAll(languageEval.evidence)
        if (languageEval.confidence != ConfidenceLevel.HIGH) {
            languageEval.reason?.let { uncertaintyParts.add(it) }
        }

        // --- 3. VIDEO QUALITY (Evidence-based only; never assume HD) ---
        val qualityEval = evaluateQuality(meta)
        evidenceParts.addAll(qualityEval.evidence)
        if (qualityEval.confidence == ConfidenceLevel.MEDIUM) {
            qualityEval.reason?.let { uncertaintyParts.add(it) }
        }

        // --- 4. GENRES (Only from reliable metadata) ---
        val genres = normalizeGenres(meta)
        if (genres.isNotEmpty()) {
            evidenceParts.add("Metadata genres: ${genres.joinToString(", ")}")
        }

        // Overall status is conservative:
        // Country and Language must BOTH be high confidence (or explicitly unambiguous) to skip review;
        // if quality is ambiguous (e.g., name says HD without source metadata), still flag for review.
        val needsReview = countryEval.confidence != ConfidenceLevel.HIGH ||
            languageEval.confidence != ConfidenceLevel.HIGH ||
            qualityEval.confidence == ConfidenceLevel.MEDIUM

        val overallScore = (countryEval.score * 0.45 + languageEval.score * 0.40 + qualityEval.score * 0.15).toInt()
        val overallConfidence = when {
            !needsReview -> ConfidenceLevel.HIGH
            countryEval.score >= 45 || languageEval.score >= 45 || qualityEval.score >= 45 -> ConfidenceLevel.MEDIUM
            else -> ConfidenceLevel.LOW
        }

        val status = if (needsReview) {
            ClassificationStatus.REVIEW_REQUIRED
        } else {
            ClassificationStatus.AUTO_HIGH
        }

        return ChannelClassificationResult(
            country = if (countryEval.confidence == ConfidenceLevel.HIGH) countryEval.value else null,
            suggestedCountries = countryEval.suggestions,
            countryConfidence = countryEval.confidence,
            countryScore = countryEval.score,
            language = if (languageEval.confidence == ConfidenceLevel.HIGH) languageEval.value else null,
            suggestedLanguages = languageEval.suggestions,
            languageConfidence = languageEval.confidence,
            languageScore = languageEval.score,
            advertisedQuality = if (qualityEval.confidence == ConfidenceLevel.HIGH) qualityEval.value else null,
            suggestedQualities = qualityEval.suggestions,
            qualityConfidence = qualityEval.confidence,
            qualityScore = qualityEval.score,
            genres = genres,
            overallConfidence = overallConfidence,
            overallScore = overallScore,
            status = status,
            evidence = evidenceParts.ifEmpty { listOf("No explicit origin, language, or quality metadata provided by add-on.") }
                .joinToString(" • "),
            uncertaintyReason = if (needsReview) {
                uncertaintyParts.ifEmpty {
                    listOf("The add-on provides limited metadata and the channel name does not establish its origin or language.")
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

    private fun evaluateCountry(meta: StremioMetaItem): FieldEval {
        val codeResolved = meta.countryCode?.trim()?.uppercase(Locale.ROOT)?.let { COUNTRY_CODE_MAP[it] }
        val fieldResolved = meta.country?.trim()?.let { raw ->
            COUNTRY_NAME_ALIASES[raw.lowercase(Locale.ROOT)]
                ?: COUNTRY_CODE_MAP[raw.uppercase(Locale.ROOT)]
                ?: raw.takeIf { it.length in 3..32 && !it.contains(',') }
        }

        // Case 1: Both explicit code and explicit field agree -> HIGH
        if (codeResolved != null && fieldResolved != null) {
            return if (codeResolved.equals(fieldResolved, ignoreCase = true)) {
                FieldEval(
                    value = codeResolved,
                    suggestions = listOf(codeResolved),
                    confidence = ConfidenceLevel.HIGH,
                    score = 98,
                    evidence = listOf("Explicit country metadata: $codeResolved (${meta.countryCode})")
                )
            } else {
                FieldEval(
                    value = null,
                    suggestions = listOf(codeResolved, fieldResolved).distinct(),
                    confidence = ConfidenceLevel.MEDIUM,
                    score = 50,
                    evidence = listOf("Conflicting country metadata: code=${meta.countryCode}, field=${meta.country}"),
                    reason = "Country code (${meta.countryCode}) and country field (${meta.country}) conflict."
                )
            }
        }

        // Case 2: Explicit ISO country code -> HIGH
        if (codeResolved != null) {
            return FieldEval(
                value = codeResolved,
                suggestions = listOf(codeResolved),
                confidence = ConfidenceLevel.HIGH,
                score = 95,
                evidence = listOf("Explicit ISO country code: ${meta.countryCode} -> $codeResolved")
            )
        }

        // Case 3: Explicit unambiguous country metadata field -> HIGH
        if (fieldResolved != null) {
            return FieldEval(
                value = fieldResolved,
                suggestions = listOf(fieldResolved),
                confidence = ConfidenceLevel.HIGH,
                score = 90,
                evidence = listOf("Explicit country field: $fieldResolved")
            )
        }

        // Case 4: Multiple comma-separated countries in metadata -> MEDIUM (ask user)
        if (!meta.country.isNullOrBlank() && meta.country.contains(',')) {
            val parts = meta.country.split(',').mapNotNull { p ->
                val cleaned = p.trim()
                COUNTRY_NAME_ALIASES[cleaned.lowercase(Locale.ROOT)] ?: COUNTRY_CODE_MAP[cleaned.uppercase(Locale.ROOT)] ?: cleaned.takeIf { it.isNotEmpty() }
            }.distinct()
            if (parts.isNotEmpty()) {
                return FieldEval(
                    value = null,
                    suggestions = parts,
                    confidence = ConfidenceLevel.MEDIUM,
                    score = 55,
                    evidence = listOf("Multiple countries listed in metadata: ${parts.joinToString(" / ")}"),
                    reason = "More than one country is listed in the add-on metadata."
                )
            }
        }

        // Case 5: Check catalog name / group hints conservatively -> MEDIUM only (never auto-assign from catalog name!)
        val catalogHint = listOfNotNull(meta.sourceCatalogName, meta.rawExtraHints["region"], meta.rawExtraHints["group"])
            .joinToString(" ")
        val hintedCountries = KNOWN_COUNTRIES.filter { c ->
            c != "International" && Regex("\\b${Regex.escape(c)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(catalogHint)
        }
        if (hintedCountries.isNotEmpty()) {
            return FieldEval(
                value = null,
                suggestions = hintedCountries.distinct(),
                confidence = ConfidenceLevel.MEDIUM,
                score = 50,
                evidence = listOf("Catalog/group hint mentions: ${hintedCountries.joinToString(" / ")}"),
                reason = "Only the catalog or group label mentions a country; explicit channel origin metadata is missing."
            )
        }

        // Case 6: Never guess country from channel name, logo, or language -> LOW
        return FieldEval(
            value = null,
            suggestions = emptyList(),
            confidence = ConfidenceLevel.LOW,
            score = 10,
            evidence = emptyList(),
            reason = "Country metadata is not supplied by the add-on."
        )
    }

    private fun evaluateLanguage(meta: StremioMetaItem): FieldEval {
        val rawLangs = meta.languages.ifEmpty { listOfNotNull(meta.language) }
        val normalized = rawLangs.mapNotNull { raw ->
            val clean = raw.trim()
            if (clean.isEmpty()) return@mapNotNull null
            val lower = clean.lowercase(Locale.ROOT)
            LANGUAGE_CODE_MAP[lower]
                ?: KNOWN_LANGUAGES.firstOrNull { it.equals(clean, ignoreCase = true) }
                ?: clean.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
        }.distinct()

        return when {
            normalized.size == 1 -> {
                val lang = normalized.first()
                FieldEval(
                    value = lang,
                    suggestions = listOf(lang),
                    confidence = ConfidenceLevel.HIGH,
                    score = 92,
                    evidence = listOf("Explicit language metadata: $lang")
                )
            }
            normalized.size > 1 -> FieldEval(
                value = null,
                suggestions = normalized,
                confidence = ConfidenceLevel.MEDIUM,
                score = 55,
                evidence = listOf("Multiple languages listed: ${normalized.joinToString(" / ")}"),
                reason = "More than one broadcast language is listed in metadata."
            )
            else -> {
                // Weak check only in explicit description or catalog name -> MEDIUM at best
                val hintText = listOfNotNull(meta.sourceCatalogName, meta.rawExtraHints["group"]).joinToString(" ")
                val hinted = KNOWN_LANGUAGES.filter { lang ->
                    lang != "International" && Regex("\\b${Regex.escape(lang)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(hintText)
                }
                if (hinted.isNotEmpty()) {
                    FieldEval(
                        value = null,
                        suggestions = hinted.distinct(),
                        confidence = ConfidenceLevel.MEDIUM,
                        score = 48,
                        evidence = listOf("Catalog hint mentions language: ${hinted.joinToString(" / ")}"),
                        reason = "Language is inferred only from the catalog label, not explicit channel metadata."
                    )
                } else {
                    FieldEval(
                        value = null,
                        suggestions = emptyList(),
                        confidence = ConfidenceLevel.LOW,
                        score = 10,
                        evidence = emptyList(),
                        reason = "Language metadata is not supplied by the add-on."
                    )
                }
            }
        }
    }

    private fun evaluateQuality(meta: StremioMetaItem): FieldEval {
        // Explicit quality/resolution metadata field -> HIGH
        val explicit = parseQualityToken(meta.quality)
        if (explicit != null) {
            return FieldEval(
                value = explicit,
                suggestions = listOf(explicit),
                confidence = ConfidenceLevel.HIGH,
                score = 90,
                evidence = listOf("Explicit quality metadata: ${meta.quality} -> $explicit")
            )
        }

        // Only explicit resolution tags in channel name (e.g. "1080p", "4K", "UHD", "720p", "HD", "SD") -> MEDIUM (conservative!)
        val nameToken = parseQualityTokenFromName(meta.name)
        if (nameToken != null) {
            return FieldEval(
                value = null,
                suggestions = listOf(nameToken),
                confidence = ConfidenceLevel.MEDIUM,
                score = 50,
                evidence = listOf("Channel name includes quality label '$nameToken' (unverified until stream resolves)"),
                reason = "Quality tag appears only in the channel name; actual stream resolution has not been verified."
            )
        }

        return FieldEval(
            value = null,
            suggestions = emptyList(),
            confidence = ConfidenceLevel.LOW,
            score = 0,
            evidence = emptyList()
        )
    }

    fun parseQualityToken(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val s = raw.lowercase(Locale.ROOT)
        return when {
            s.contains("2160") || s.contains("4k") || s.contains("uhd") -> "UHD / 4K"
            s.contains("1080") || s.contains("fhd") || s.contains("full hd") || s.contains("fullhd") -> "Full HD / 1080p"
            s.contains("720") || Regex("\\bhd\\b").containsMatchIn(s) -> "HD / 720p"
            s.contains("480") || s.contains("576") || s.contains("360") || Regex("\\bsd\\b").containsMatchIn(s) -> "SD"
            else -> null
        }
    }

    private fun parseQualityTokenFromName(name: String): String? {
        val patterns = listOf(
            Regex("\\b(4K|UHD|2160p)\\b", RegexOption.IGNORE_CASE) to "UHD / 4K",
            Regex("\\b(FHD|1080p|Full\\s*HD)\\b", RegexOption.IGNORE_CASE) to "Full HD / 1080p",
            Regex("\\b(720p|HD)\\b", RegexOption.IGNORE_CASE) to "HD / 720p",
            Regex("\\b(480p|576p|SD)\\b", RegexOption.IGNORE_CASE) to "SD"
        )
        return patterns.firstOrNull { (regex, _) -> regex.containsMatchIn(name) }?.second
    }

    fun qualityFromVideoDimensions(width: Int, height: Int): String? {
        if (width <= 0 || height <= 0) return null
        val maxSide = maxOf(width, height)
        val minSide = minOf(width, height)
        return when {
            minSide >= 2000 || maxSide >= 3500 -> "UHD / 4K"
            minSide >= 1000 || maxSide >= 1800 -> "Full HD / 1080p"
            minSide >= 680 || maxSide >= 1200 -> "HD / 720p"
            else -> "SD"
        }
    }

    private fun normalizeGenres(meta: StremioMetaItem): List<String> {
        val raw = buildList {
            addAll(meta.genres)
            meta.rawExtraHints["category"]?.let { add(it) }
        }
        return raw.mapNotNull { g ->
            val trimmed = g.trim()
            if (trimmed.isEmpty()) return@mapNotNull null
            GENRE_NORMALIZATION[trimmed.lowercase(Locale.ROOT)]
                ?: trimmed.takeIf { it.equals("Regional", true) || it.equals("International", true) }
        }.distinct()
    }
}
