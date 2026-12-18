package com.example

import com.example.data.classification.ClassificationEngine
import com.example.data.classification.ClassificationStatus
import com.example.data.classification.ConfidenceLevel
import com.example.data.classification.DuplicateDetector
import com.example.data.db.ChannelEntity
import com.example.data.network.StremioCatalogDef
import com.example.data.network.StremioJsonParser
import com.example.data.network.StremioMetaItem
import com.example.data.network.StreamSourceType
import com.example.data.network.UrlValidationResult
import com.example.data.network.UrlValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StremioProtocolAndClassificationTest {

    private val parser = StremioJsonParser()

    @Test
    fun urlValidator_normalizesLegacyStremioScheme() {
        val result = UrlValidator.validateManifestUrl("stremio://tv-addon.example.com/manifest.json")
        assertTrue(result is UrlValidationResult.Valid)
        val valid = result as UrlValidationResult.Valid
        assertEquals("https://tv-addon.example.com/manifest.json", valid.manifestUrl)
        assertTrue(valid.isHttps)
        assertTrue(valid.convertedFromLegacyStremioScheme)
    }

    @Test
    fun urlValidator_rejectsM3uPlaylistsAndDangerousSchemes() {
        assertTrue(UrlValidator.validateManifestUrl("https://example.com/channels.m3u") is UrlValidationResult.Invalid)
        assertTrue(UrlValidator.validateManifestUrl("https://example.com/live.m3u8") is UrlValidationResult.Invalid)
        assertTrue(UrlValidator.validateManifestUrl("javascript:alert(1)") is UrlValidationResult.Invalid)
        assertTrue(UrlValidator.validateManifestUrl("file:///etc/passwd") is UrlValidationResult.Invalid)
    }

    @Test
    fun manifestParser_handlesPolymorphicResourcesAndRejectsNonLiveTvAddon() {
        val movieOnlyJson = """
            {
              "id": "org.example.movies",
              "name": "Movie Addon",
              "version": "1.2.0",
              "description": "Movies only",
              "resources": ["catalog", {"name": "stream", "types": ["movie"], "idPrefixes": ["tt"]}],
              "types": ["movie", "series"],
              "catalogs": [{"type": "movie", "id": "top", "name": "Top Movies"}]
            }
        """.trimIndent()
        val manifest = parser.parseManifest(movieOnlyJson).getOrThrow()
        val validUrl = UrlValidator.validateManifestUrl("https://movies.example.com/manifest.json") as UrlValidationResult.Valid
        val report = parser.evaluateCompatibility(manifest, validUrl)
        assertFalse(report.isCompatible)
        assertNotNull(report.incompatibilityReason)
    }

    @Test
    fun manifestParser_acceptsValidLiveTvAddonWithObjectResources() {
        val tvJson = """
            {
              "id": "org.example.livetv",
              "name": "Global Live TV",
              "version": "2.0.1",
              "description": "Live broadcast channels",
              "resources": [
                "catalog",
                {"name": "meta", "types": ["tv"], "idPrefixes": ["ch_"]},
                {"name": "stream", "types": ["tv"], "idPrefixes": ["ch_"]}
              ],
              "types": ["tv", "movie"],
              "catalogs": [
                {"type": "tv", "id": "live_main", "name": "Live Channels", "extra": [{"name": "skip"}]},
                {"type": "movie", "id": "vod_movies", "name": "VOD Movies"}
              ],
              "behaviorHints": {"hasEpg": true}
            }
        """.trimIndent()
        val manifest = parser.parseManifest(tvJson).getOrThrow()
        val validUrl = UrlValidator.validateManifestUrl("https://tv.example.com/manifest.json") as UrlValidationResult.Valid
        val report = parser.evaluateCompatibility(manifest, validUrl)
        assertTrue(report.isCompatible)
        assertEquals(1, report.liveTvCatalogs.size)
        assertEquals(1, report.skippedCatalogsCount)
        assertTrue(report.supportsMeta)
        assertTrue(report.supportsStream)
        assertTrue(report.supportsEpg)
    }

    @Test
    fun streamParser_classifiesDirectYoutubeTorrentAndExternalProperly() {
        val streamsJson = """
            {
              "streams": [
                {"name": "HD Feed", "url": "https://cdn.example.com/live/stream.m3u8", "behaviorHints": {"proxyHeaders": {"request": {"Referer": "https://example.com"}}}},
                {"name": "DASH Feed", "url": "https://cdn.example.com/live/manifest.mpd"},
                {"name": "YouTube Live", "ytId": "dQw4w9WgXcQ"},
                {"name": "P2P Mirror", "infoHash": "0123456789abcdef"},
                {"name": "Website", "externalUrl": "https://watch.example.com"}
              ]
            }
        """.trimIndent()
        val streams = parser.parseStreams(streamsJson).getOrThrow()
        assertEquals(5, streams.size)
        assertEquals(StreamSourceType.DIRECT_HLS, streams[0].sourceType)
        assertTrue(streams[0].isPlayableInternally)
        assertEquals("https://example.com", streams[0].requestHeaders["Referer"])
        assertEquals(StreamSourceType.DIRECT_DASH, streams[1].sourceType)
        assertEquals(StreamSourceType.YOUTUBE, streams[2].sourceType)
        assertFalse(streams[2].isPlayableInternally)
        assertEquals(StreamSourceType.TORRENT, streams[3].sourceType)
        assertFalse(streams[3].isPlayableInternally)
        assertEquals(StreamSourceType.EXTERNAL_URL, streams[4].sourceType)
        assertFalse(streams[4].isPlayableInternally)
    }

    @Test
    fun classificationEngine_isConservativeAndClassifiesCountryAndLanguageIndependently() {
        // Explicit country & language -> HIGH confidence auto assignment
        val explicit = StremioMetaItem(
            id = "ch_1",
            type = "tv",
            name = "Example News",
            country = "India",
            countryCode = "IN",
            language = "te",
            quality = "1080p",
            genres = listOf("News")
        )
        val resExplicit = ClassificationEngine.classify(explicit)
        assertEquals(ClassificationStatus.AUTO_HIGH, resExplicit.status)
        assertEquals("India", resExplicit.country)
        assertEquals("Telugu", resExplicit.language)
        assertEquals("Full HD / 1080p", resExplicit.advertisedQuality)
        assertEquals(listOf("News"), resExplicit.genres)

        // Language English does NOT imply country UK/US
        val langOnly = StremioMetaItem(
            id = "ch_2",
            type = "tv",
            name = "Example Sports Network HD",
            language = "English"
        )
        val resLangOnly = ClassificationEngine.classify(langOnly)
        assertEquals(ClassificationStatus.REVIEW_REQUIRED, resLangOnly.status)
        assertNull(resLangOnly.country)
        assertEquals("English", resLangOnly.language)
        assertEquals(ConfidenceLevel.MEDIUM, resLangOnly.qualityConfidence)
        assertNull(resLangOnly.advertisedQuality) // Not auto-finalized solely from name
    }

    @Test
    fun duplicateDetector_preservesDistinctCountryAndLanguageFeeds() {
        val chIndia = ChannelEntity(
            channelKey = "a::tv::1", addonId = "a", originalId = "1", contentType = "tv",
            name = "Star Sports", autoCountry = "India", autoLanguage = "Hindi"
        )
        val chUk = ChannelEntity(
            channelKey = "b::tv::2", addonId = "b", originalId = "2", contentType = "tv",
            name = "Star Sports", autoCountry = "United Kingdom", autoLanguage = "English"
        )
        val chExactDup = ChannelEntity(
            channelKey = "b::tv::1", addonId = "b", originalId = "1", contentType = "tv",
            name = "Star Sports HD", autoCountry = "India", autoLanguage = "Hindi"
        )
        val candidates = DuplicateDetector.findCandidates(listOf(chIndia, chUk, chExactDup), emptySet())
        assertEquals(1, candidates.size)
        assertEquals(chIndia.channelKey, candidates.first().primary.channelKey)
        assertEquals(chExactDup.channelKey, candidates.first().secondary.channelKey)
    }

    @Test
    fun catalogParser_preservesOriginalIdsAndRequiresRealEpgTimestamps() {
        val catalog = StremioCatalogDef(type = "tv", id = "main", name = "Main TV")
        val json = """
            {
              "metas": [
                {
                  "id": "orig:tv/123",
                  "type": "tv",
                  "name": "Channel One",
                  "videos": [
                    {"id": "p1", "title": "Fake No Times"},
                    {"id": "p2", "title": "Real Show", "startTime": 1700000000, "endTime": 1700003600}
                  ]
                }
              ]
            }
        """.trimIndent()
        val items = parser.parseCatalogMetas(json, catalog).getOrThrow()
        assertEquals(1, items.size)
        assertEquals("orig:tv/123", items.first().id)
        assertEquals(1, items.first().programmes.size)
        assertEquals("Real Show", items.first().programmes.first().title)
    }
}
