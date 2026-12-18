package com.example.data.classification

import com.example.data.db.ChannelEntity
import java.util.Locale

data class DuplicateCandidate(
    val pairKey: String,
    val primary: ChannelEntity,
    val secondary: ChannelEntity,
    val reason: String,
    val confidenceLabel: String
)

/**
 * Intelligent duplicate detector.
 * - Never merges two channels merely because their names look similar.
 * - Preserves channels representing different countries, regions, languages, or broadcast feeds.
 * - Surfaces potential duplicates for explicit user confirmation instead of silently collapsing them.
 */
object DuplicateDetector {

    fun findCandidates(
        channels: List<ChannelEntity>,
        dismissedPairKeys: Set<String>
    ): List<DuplicateCandidate> {
        if (channels.size < 2) return emptyList()

        val grouped = channels.groupBy { normalizeNameForComparison(it.name) }
        val candidates = mutableListOf<DuplicateCandidate>()

        for ((normalized, group) in grouped) {
            if (normalized.length < 3 || group.size < 2) continue
            for (i in group.indices) {
                for (j in i + 1 until group.size) {
                    val a = group[i]
                    val b = group[j]
                    val key = canonicalPairKey(a.channelKey, b.channelKey)
                    if (key in dismissedPairKeys) continue
                    if (a.mergedIntoKey != null || b.mergedIntoKey != null) continue

                    // Different countries -> distinct regional feeds, DO NOT suggest merging
                    val countryA = a.effectiveCountry
                    val countryB = b.effectiveCountry
                    if (countryA != null && countryB != null && !countryA.equals(countryB, true)) {
                        continue
                    }

                    // Different languages -> distinct language feeds, DO NOT suggest merging
                    val langA = a.effectiveLanguage
                    val langB = b.effectiveLanguage
                    if (langA != null && langB != null && !langA.equals(langB, true)) {
                        continue
                    }

                    // Require strong evidence beyond name similarity:
                    // Same raw channelId across add-ons OR same normalized name + matching logo URL OR matching country+language
                    val sameOriginalId = a.originalId == b.originalId && a.addonId != b.addonId
                    val sameLogo = !a.logoUrl.isNullOrBlank() && a.logoUrl == b.logoUrl
                    val sameCountryAndLang = countryA != null && countryB != null &&
                        countryA.equals(countryB, true) &&
                        langA != null && langB != null && langA.equals(langB, true)

                    when {
                        sameOriginalId -> candidates.add(
                            DuplicateCandidate(
                                pairKey = key,
                                primary = a,
                                secondary = b,
                                reason = "Both add-ons expose the exact same channel ID ('${a.originalId}').",
                                confidenceLabel = "Strong ID match"
                            )
                        )
                        sameLogo || sameCountryAndLang -> candidates.add(
                            DuplicateCandidate(
                                pairKey = key,
                                primary = a,
                                secondary = b,
                                reason = buildString {
                                    append("Same channel name")
                                    if (sameLogo) append(" and identical logo URL")
                                    if (sameCountryAndLang) append(" with matching country ($countryA) and language ($langA)")
                                    append(".")
                                },
                                confidenceLabel = "Metadata match"
                            )
                        )
                    }
                }
            }
        }
        return candidates
    }

    fun canonicalPairKey(keyA: String, keyB: String): String {
        return if (keyA <= keyB) "$keyA||$keyB" else "$keyB||$keyA"
    }

    fun normalizeNameForComparison(name: String): String {
        return name.lowercase(Locale.ROOT)
            .replace(Regex("\\b(hd|fhd|uhd|4k|sd|tv|live|channel|1080p|720p)\\b"), "")
            .replace(Regex("[^a-z0-9]"), "")
            .trim()
    }
}
