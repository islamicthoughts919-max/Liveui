package com.example

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.LiveTvDatabase
import com.example.data.db.AddonEntity
import com.example.data.db.BouquetEntity
import com.example.data.db.ChannelEntity
import com.example.data.db.ChannelSourceEntity
import com.example.ui.AppDestination
import com.example.ui.BroadcastScanState
import com.example.ui.ChannelFilterState
import com.example.ui.LiveTvUiState
import com.example.ui.screens.BouquetsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LiveTvScreen
import com.example.ui.screens.ReviewCenterScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.LiveTvTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StartupCrashTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun mainActivity_completesInitialLoadAndRendersWithoutCrash() {
        val caught = java.util.concurrent.atomic.AtomicReference<Throwable?>(null)
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> caught.set(e) }
        try {
            val deadline = System.currentTimeMillis() + 8000L
            var loaded = false
            while (System.currentTimeMillis() < deadline && !loaded) {
                composeRule.waitForIdle()
                val err = caught.get()
                if (err != null) throw AssertionError("Uncaught background crash on startup!", err)
                val app = composeRule.activity.application as LiveTvApplication
                val hasContent = try {
                    kotlinx.coroutines.runBlocking {
                        app.container.addonRepository.addons.first()
                        true
                    }
                } catch (e: Throwable) {
                    throw AssertionError("Room DB failed on startup!", e)
                }
                if (hasContent) loaded = true
                Thread.sleep(100)
            }
            composeRule.waitForIdle()
            val err = caught.get()
            if (err != null) throw AssertionError("Uncaught background crash on startup!", err)
            assertTrue("Expected initial load to complete", loaded)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(prevHandler)
        }
    }

    @Test
    fun roomDatabase_migration1To2_withExistingRows_succeeds() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val dbName = "migration_rows_test.db"
            context.deleteDatabase(dbName)

            val config = SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `addons` (
                                `addonId` TEXT NOT NULL,
                                `stremioId` TEXT NOT NULL,
                                `name` TEXT NOT NULL,
                                `customName` TEXT,
                                `version` TEXT NOT NULL,
                                `description` TEXT NOT NULL,
                                `manifestUrl` TEXT NOT NULL,
                                `baseUrl` TEXT NOT NULL,
                                `logoUrl` TEXT,
                                `isHttps` INTEGER NOT NULL,
                                `supportsMeta` INTEGER NOT NULL,
                                `supportsStream` INTEGER NOT NULL,
                                `supportsEpg` INTEGER NOT NULL,
                                `resourcesJson` TEXT NOT NULL,
                                `typesJson` TEXT NOT NULL,
                                `catalogsCount` INTEGER NOT NULL,
                                `channelCount` INTEGER NOT NULL,
                                `lastSyncTimeMs` INTEGER,
                                `lastSyncStatus` TEXT NOT NULL,
                                `lastError` TEXT,
                                `createdAtMs` INTEGER NOT NULL,
                                PRIMARY KEY(`addonId`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_addons_manifestUrl` ON `addons` (`manifestUrl`)")
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `channels` (
                                `channelKey` TEXT NOT NULL,
                                `addonId` TEXT NOT NULL,
                                `originalId` TEXT NOT NULL,
                                `contentType` TEXT NOT NULL,
                                `name` TEXT NOT NULL,
                                `logoUrl` TEXT,
                                `description` TEXT,
                                `sourceCatalogId` TEXT,
                                `sourceCatalogName` TEXT,
                                `rawCountry` TEXT,
                                `rawCountryCode` TEXT,
                                `rawLanguage` TEXT,
                                `genresCsv` TEXT NOT NULL,
                                `autoCountry` TEXT,
                                `suggestedCountriesCsv` TEXT NOT NULL,
                                `countryConfidence` TEXT NOT NULL,
                                `autoLanguage` TEXT,
                                `suggestedLanguagesCsv` TEXT NOT NULL,
                                `languageConfidence` TEXT NOT NULL,
                                `advertisedQuality` TEXT,
                                `suggestedQualitiesCsv` TEXT NOT NULL,
                                `detectedQuality` TEXT,
                                `detectedResolution` TEXT,
                                `overallConfidence` TEXT NOT NULL,
                                `confidenceScore` INTEGER NOT NULL,
                                `classificationStatus` TEXT NOT NULL,
                                `evidence` TEXT NOT NULL,
                                `uncertaintyReason` TEXT,
                                `userConfirmed` INTEGER NOT NULL,
                                `userCountry` TEXT,
                                `userLanguage` TEXT,
                                `userQuality` TEXT,
                                `userGenresCsv` TEXT,
                                `isFavourite` INTEGER NOT NULL,
                                `lastWatchedAtMs` INTEGER,
                                `watchCount` INTEGER NOT NULL,
                                `lastWorkingStreamIndex` INTEGER,
                                `lastWorkingStreamLabel` TEXT,
                                `lastWorkingStreamUrl` TEXT,
                                `lastPlayFailureReason` TEXT,
                                `mergedIntoKey` TEXT,
                                `missingFromLatestSync` INTEGER NOT NULL,
                                `importedAtMs` INTEGER NOT NULL,
                                `updatedAtMs` INTEGER NOT NULL,
                                PRIMARY KEY(`channelKey`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_channels_addonId` ON `channels` (`addonId`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_channels_originalId` ON `channels` (`originalId`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_channels_isFavourite` ON `channels` (`isFavourite`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_channels_classificationStatus` ON `channels` (`classificationStatus`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_channels_lastWatchedAtMs` ON `channels` (`lastWatchedAtMs`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_channels_name` ON `channels` (`name`)")
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `programmes` (
                                `programmeKey` TEXT NOT NULL,
                                `channelKey` TEXT NOT NULL,
                                `title` TEXT NOT NULL,
                                `description` TEXT,
                                `startTimeMs` INTEGER NOT NULL,
                                `endTimeMs` INTEGER NOT NULL,
                                `thumbnailUrl` TEXT,
                                PRIMARY KEY(`programmeKey`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_programmes_channelKey` ON `programmes` (`channelKey`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_programmes_startTimeMs` ON `programmes` (`startTimeMs`)")
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `dismissed_duplicates` (
                                `pairKey` TEXT NOT NULL,
                                `dismissedAtMs` INTEGER NOT NULL,
                                PRIMARY KEY(`pairKey`)
                            )
                            """.trimIndent()
                        )
                        // Insert sample v1 rows!
                        db.execSQL(
                            """
                            INSERT INTO `addons` VALUES ('a1', 'org.test', 'Test IPTV', NULL, '1.0', 'desc', 'https://example.com/manifest.json', 'https://example.com', NULL, 1, 0, 1, 0, '[]', '["tv"]', 1, 1, 1000, 'Connected', NULL, 1000)
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            INSERT INTO `channels` VALUES ('a1::tv::1', 'a1', '1', 'tv', 'Star Plus HD', NULL, NULL, 'cat1', 'India', 'India', 'IN', 'Hindi', 'Entertainment', 'India', 'India', 'HIGH', 'Hindi', 'Hindi', 'HIGH', 'HD', 'HD', NULL, NULL, 'HIGH', 90, 'AUTO_HIGH', 'test', NULL, 0, NULL, NULL, NULL, NULL, 1, 1000, 1, NULL, NULL, NULL, NULL, NULL, 0, 1000, 1000)
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
            FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase.close()

            val db = Room.databaseBuilder(context, LiveTvDatabase::class.java, dbName)
                .addMigrations(LiveTvDatabase.MIGRATION_1_2, LiveTvDatabase.MIGRATION_2_3)
                .allowMainThreadQueries()
                .build()
            val channels = db.channelDao().getVisibleChannels()
            assertEquals(1, channels.size)
            assertEquals("Star Plus HD", channels.first().name)
            assertEquals(1, channels.first().sourceCount)
            assertTrue(channels.first().isFavourite)
            db.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun broadcastMappingEngine_handlesBracketedAndPrefixedNamesWithoutRegexError() {
        val cases = listOf(
            "[IN] Star Plus (HD) {4K}" to "star plus",
            "IND | Aaj Tak 1080p [Backup]" to "aaj tak",
            "IN: Colors TV 720p" to "colors",
            "UK - BBC News (50fps) FHD" to "bbc news",
            "&TV HD" to "and tv"
        )
        for ((input, expectedContains) in cases) {
            val out = com.example.data.classification.BroadcastMappingEngine.normalizeBaseChannelName(input)
            assertTrue("Expected '$out' for '$input' to contain '$expectedContains'", out.contains(expectedContains))
        }
    }

    @Test
    fun largeLibrary_sanitizesOversizedBlobsAndLoadsAllPagesSafely() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val dbName = "cursor_window_test.db"
            context.deleteDatabase(dbName)

            val db = Room.databaseBuilder(context, LiveTvDatabase::class.java, dbName)
                .addMigrations(LiveTvDatabase.MIGRATION_1_2, LiveTvDatabase.MIGRATION_2_3)
                .addCallback(object : androidx.room.RoomDatabase.Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        super.onOpen(db)
                        LiveTvDatabase.sanitizeOversizedBlobs(db)
                    }
                })
                .allowMainThreadQueries()
                .build()

            val hugeLogo = "data:image/png;base64," + "A".repeat(120_000)
            val longDesc = "D".repeat(5_000)
            val channels = (1..420).map { i ->
                ChannelEntity(
                    channelKey = "a1::tv::$i",
                    addonId = "a1",
                    originalId = "$i",
                    contentType = "tv",
                    name = "Channel %03d HD".format(i),
                    logoUrl = if (i == 317) hugeLogo else "https://example.com/logo/$i.png",
                    description = if (i == 317) longDesc else "Short description",
                    evidence = if (i == 317) "E".repeat(1_000) else "exact",
                    uncertaintyReason = if (i == 317) "U".repeat(1_000) else null,
                    bouquetKey = "b1"
                )
            }
            val sources = (1..420).map { i ->
                ChannelSourceEntity(
                    sourceKey = "src::$i",
                    channelKey = "a1::tv::$i",
                    addonId = "a1",
                    addonName = "Test IPTV",
                    bouquetKey = "b1",
                    bouquetName = "India",
                    originalId = "$i",
                    contentType = "tv",
                    rawName = "Channel %03d HD".format(i),
                    qualityTag = "HD"
                )
            }
            db.channelDao().upsertChannels(channels)
            db.channelSourceDao().upsertSources(sources)
            db.close()

            // Reopen to trigger onOpen blob sanitization on the pre-existing oversized DB
            val reopened = Room.databaseBuilder(context, LiveTvDatabase::class.java, dbName)
                .addMigrations(LiveTvDatabase.MIGRATION_1_2, LiveTvDatabase.MIGRATION_2_3)
                .addCallback(object : androidx.room.RoomDatabase.Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        super.onOpen(db)
                        LiveTvDatabase.sanitizeOversizedBlobs(db)
                    }
                })
                .allowMainThreadQueries()
                .build()

            val repo = com.example.data.repo.ChannelRepository(
                apiClient = com.example.data.network.StremioApiClient(),
                addonDao = reopened.addonDao(),
                bouquetDao = reopened.bouquetDao(),
                channelDao = reopened.channelDao(),
                channelSourceDao = reopened.channelSourceDao(),
                programmeDao = reopened.programmeDao(),
                duplicateDao = reopened.duplicateDao()
            )
            val loadedChannels = repo.loadAllVisibleChannelsPaged()
            val loadedLinks = repo.loadAllBouquetLinksPaged()
            assertEquals(420, loadedChannels.size)
            assertEquals(420, loadedLinks.size)

            val row317 = loadedChannels.first { it.originalId == "317" }
            assertEquals(null, row317.logoUrl)
            assertEquals(300, row317.description?.length)
            assertEquals(300, row317.evidence.length)
            assertEquals(300, row317.uncertaintyReason?.length)

            val normalRow = loadedChannels.first { it.originalId == "1" }
            assertEquals("https://example.com/logo/1.png", normalRow.logoUrl)

            reopened.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun channelHideRestoreAndDelete_workCorrectly() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val dbName = "hide_delete_test.db"
            context.deleteDatabase(dbName)

            val db = Room.databaseBuilder(context, LiveTvDatabase::class.java, dbName)
                .addMigrations(LiveTvDatabase.MIGRATION_1_2, LiveTvDatabase.MIGRATION_2_3)
                .allowMainThreadQueries()
                .build()

            val ch1 = ChannelEntity(channelKey = "a1::tv::1", addonId = "a1", originalId = "1", contentType = "tv", name = "Channel One")
            val ch2 = ChannelEntity(channelKey = "a1::tv::2", addonId = "a1", originalId = "2", contentType = "tv", name = "Channel Two")
            val ch3 = ChannelEntity(channelKey = "a1::tv::3", addonId = "a1", originalId = "3", contentType = "tv", name = "Channel Three", mergedIntoKey = "a1::tv::2")
            db.channelDao().upsertChannels(listOf(ch1, ch2, ch3))
            db.channelSourceDao().upsertSources(
                listOf(
                    ChannelSourceEntity("s1", ch1.channelKey, "a1", "Test", "b1", "India", "1", "tv", ch1.name),
                    ChannelSourceEntity("s2", ch2.channelKey, "a1", "Test", "b1", "India", "2", "tv", ch2.name)
                )
            )

            val repo = com.example.data.repo.ChannelRepository(
                apiClient = com.example.data.network.StremioApiClient(),
                addonDao = db.addonDao(),
                bouquetDao = db.bouquetDao(),
                channelDao = db.channelDao(),
                channelSourceDao = db.channelSourceDao(),
                programmeDao = db.programmeDao(),
                duplicateDao = db.duplicateDao()
            )

            // Hide channel 1
            repo.setChannelHidden(ch1.channelKey, true)
            assertEquals(1, repo.loadAllVisibleChannelsPaged().size)
            assertEquals(1, repo.loadAllHiddenChannelsPaged().size)
            assertEquals(1, repo.hiddenChannelsCount.first())
            assertEquals(ch1.channelKey, repo.loadAllHiddenChannelsPaged().first().channelKey)

            // Restore channel 1
            repo.setChannelHidden(ch1.channelKey, false)
            assertEquals(2, repo.loadAllVisibleChannelsPaged().size)
            assertEquals(0, repo.hiddenChannelsCount.first())

            // Hide both then restore all
            repo.setChannelHidden(ch1.channelKey, true)
            repo.setChannelHidden(ch2.channelKey, true)
            assertEquals(0, repo.loadAllVisibleChannelsPaged().size)
            assertEquals(2, repo.hiddenChannelsCount.first())
            repo.unhideAllChannels()
            assertEquals(2, repo.loadAllVisibleChannelsPaged().size)

            // Delete channel 2 removes it, its sources, and merged child ch3
            repo.deleteChannel(ch2.channelKey)
            val remaining = repo.loadAllVisibleChannelsPaged()
            assertEquals(1, remaining.size)
            assertEquals(ch1.channelKey, remaining.first().channelKey)
            assertEquals(0, db.channelSourceDao().getSourcesForChannel(ch2.channelKey).size)
            assertEquals(null, db.channelDao().getChannelByKey(ch3.channelKey))

            db.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun languageFilter_onlyKeepsTeluguHindiEnglishAndUntagged() {
        val ce = com.example.data.classification.ClassificationEngine
        assertEquals(listOf("Telugu", "Hindi", "English"), ce.KNOWN_LANGUAGES)

        // Allowed
        assertTrue(!ce.shouldExcludeByLanguage("Telugu", listOf("Telugu"), "ETV Telugu"))
        assertTrue(!ce.shouldExcludeByLanguage("Hindi", listOf("Hindi"), "Star Plus HD"))
        assertTrue(!ce.shouldExcludeByLanguage("English", listOf("English"), "BBC World News"))
        assertTrue(!ce.shouldExcludeByLanguage(null, emptyList(), "Some Live Channel"))
        assertTrue(!ce.shouldExcludeByLanguage(null, listOf("Tamil", "Hindi"), "Movie Mix"))

        // Excluded
        assertTrue(ce.shouldExcludeByLanguage("Tamil", listOf("Tamil"), "Sun TV"))
        assertTrue(ce.shouldExcludeByLanguage("Arabic", listOf("Arabic"), "Al Jazeera"))
        assertTrue(ce.shouldExcludeByLanguage(null, emptyList(), "Star Sports 1 Tamil"))
        assertTrue(ce.shouldExcludeByLanguage(null, emptyList(), "News 24", "Clown IPTV · Malayalam"))
        assertTrue(ce.shouldExcludeByLanguage(null, listOf("Spanish", "Portuguese"), "Sports EU"))
        assertTrue(ce.isExcludedLanguageLabel("Tamil"))
        assertTrue(ce.isExcludedLanguageLabel("Arabic Channels"))
        assertTrue(!ce.isExcludedLanguageLabel("India"))
        assertTrue(!ce.isExcludedLanguageLabel("Telugu"))
    }

    @Test
    fun editChannelName_updatesAndLocksChannel() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val dbName = "rename_channel_test.db"
            context.deleteDatabase(dbName)

            val db = Room.databaseBuilder(context, LiveTvDatabase::class.java, dbName)
                .addMigrations(LiveTvDatabase.MIGRATION_1_2, LiveTvDatabase.MIGRATION_2_3)
                .allowMainThreadQueries()
                .build()

            val original = ChannelEntity(
                channelKey = "a1::tv::10",
                addonId = "a1",
                originalId = "10",
                contentType = "tv",
                name = "[IN] ETV HD Raw"
            )
            db.channelDao().upsertChannels(listOf(original))

            val repo = com.example.data.repo.ChannelRepository(
                apiClient = com.example.data.network.StremioApiClient(),
                addonDao = db.addonDao(),
                bouquetDao = db.bouquetDao(),
                channelDao = db.channelDao(),
                channelSourceDao = db.channelSourceDao(),
                programmeDao = db.programmeDao(),
                duplicateDao = db.duplicateDao()
            )
            repo.confirmClassification(
                channelKey = original.channelKey,
                country = "India",
                language = "Telugu",
                quality = "HD",
                genres = listOf("Entertainment"),
                name = "ETV Telugu HD"
            )
            val saved = db.channelDao().getChannelByKey(original.channelKey)!!
            assertEquals("ETV Telugu HD", saved.name)
            assertEquals("India", saved.effectiveCountry)
            assertEquals("Telugu", saved.effectiveLanguage)
            assertEquals("HD", saved.effectiveQuality)
            assertTrue(saved.userConfirmed)

            db.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun bulkDeleteBouquetDeleteAndStreamQualityBadges_workCorrectly() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val dbName = "bulk_bouquet_delete_test.db"
            context.deleteDatabase(dbName)

            val db = Room.databaseBuilder(context, LiveTvDatabase::class.java, dbName)
                .addMigrations(LiveTvDatabase.MIGRATION_1_2, LiveTvDatabase.MIGRATION_2_3)
                .allowMainThreadQueries()
                .build()

            db.bouquetDao().upsertBouquets(
                listOf(
                    BouquetEntity(bouquetKey = "b1", addonId = "a1", addonName = "Test", contentType = "tv", catalogId = "c1", catalogName = "Bouquet One", displayName = "Test (tv) · Bouquet One", channelCount = 2),
                    BouquetEntity(bouquetKey = "b2", addonId = "a1", addonName = "Test", contentType = "tv", catalogId = "c2", catalogName = "Bouquet Two", displayName = "Test (tv) · Bouquet Two", channelCount = 2)
                )
            )
            // Verify default preference keeps ALL channels at initial load
            assertTrue(!com.example.data.prefs.UserPreferences().onlyTeluguHindiEnglish)

            val exclusive1 = ChannelEntity(channelKey = "a1::tv::1", addonId = "a1", originalId = "1", contentType = "tv", name = "Exclusive One", bouquetKey = "b1", sourceCount = 1)
            val exclusive2 = ChannelEntity(channelKey = "a1::tv::2", addonId = "a1", originalId = "2", contentType = "tv", name = "Exclusive Two", bouquetKey = "b1", sourceCount = 1)
            val shared = ChannelEntity(channelKey = "a1::tv::3", addonId = "a1", originalId = "3", contentType = "tv", name = "Shared Channel", bouquetKey = "b1", sourceCount = 2)
            val bulkA = ChannelEntity(channelKey = "a1::tv::4", addonId = "a1", originalId = "4", contentType = "tv", name = "Bulk A", bouquetKey = "b2", sourceCount = 1)
            val bulkB = ChannelEntity(channelKey = "a1::tv::5", addonId = "a1", originalId = "5", contentType = "tv", name = "Bulk B", bouquetKey = "b2", sourceCount = 1)
            db.channelDao().upsertChannels(listOf(exclusive1, exclusive2, shared, bulkA, bulkB))
            db.channelSourceDao().upsertSources(
                listOf(
                    ChannelSourceEntity("s1", exclusive1.channelKey, "a1", "Test", "b1", "Bouquet One", "1", "tv", exclusive1.name),
                    ChannelSourceEntity("s2", exclusive2.channelKey, "a1", "Test", "b1", "Bouquet One", "2", "tv", exclusive2.name),
                    ChannelSourceEntity("s3a", shared.channelKey, "a1", "Test", "b1", "Bouquet One", "3a", "tv", shared.name),
                    ChannelSourceEntity("s3b", shared.channelKey, "a1", "Test", "b2", "Bouquet Two", "3b", "tv", shared.name),
                    ChannelSourceEntity("s4", bulkA.channelKey, "a1", "Test", "b2", "Bouquet Two", "4", "tv", bulkA.name),
                    ChannelSourceEntity("s5", bulkB.channelKey, "a1", "Test", "b2", "Bouquet Two", "5", "tv", bulkB.name)
                )
            )

            val repo = com.example.data.repo.ChannelRepository(
                apiClient = com.example.data.network.StremioApiClient(),
                addonDao = db.addonDao(),
                bouquetDao = db.bouquetDao(),
                channelDao = db.channelDao(),
                channelSourceDao = db.channelSourceDao(),
                programmeDao = db.programmeDao(),
                duplicateDao = db.duplicateDao()
            )

            // Bulk hide & bulk delete
            repo.hideChannels(listOf(bulkA.channelKey, bulkB.channelKey))
            assertEquals(2, repo.hiddenChannelsCount.first())
            repo.deleteChannels(listOf(bulkA.channelKey, bulkB.channelKey))
            assertEquals(0, repo.hiddenChannelsCount.first())
            assertEquals(null, db.channelDao().getChannelByKey(bulkA.channelKey))
            assertEquals(null, db.channelDao().getChannelByKey(bulkB.channelKey))
            assertEquals(0, db.channelSourceDao().getSourcesForChannel(bulkA.channelKey).size)

            // Bouquet delete removes b1 and exclusive1/exclusive2, preserves shared with updated count & bouquetKey
            val deletedCount = repo.deleteBouquet("b1")
            assertEquals(2, deletedCount)
            assertEquals(null, db.bouquetDao().getBouquetByKey("b1"))
            assertEquals(null, db.channelDao().getChannelByKey(exclusive1.channelKey))
            assertEquals(null, db.channelDao().getChannelByKey(exclusive2.channelKey))
            val updatedShared = db.channelDao().getChannelByKey(shared.channelKey)!!
            assertEquals(1, updatedShared.sourceCount)
            assertEquals("b2", updatedShared.bouquetKey)

            db.close()
            context.deleteDatabase(dbName)
        }

        // Stream quality badge & resolution rank detection
        val s4k = com.example.data.network.StremioStream(0, name = "Star Sports 4K", url = "https://example.com/4k.m3u8", sourceType = com.example.data.network.StreamSourceType.DIRECT_HLS)
        val sFhd = com.example.data.network.StremioStream(1, name = "Star Sports 1080p", url = "https://example.com/fhd.m3u8", sourceType = com.example.data.network.StreamSourceType.DIRECT_HLS)
        val sHd = com.example.data.network.StremioStream(2, name = "Star Sports HD 720p", url = "https://example.com/hd.m3u8", sourceType = com.example.data.network.StreamSourceType.DIRECT_HLS)
        val sSd = com.example.data.network.StremioStream(3, name = "Star Sports 480p", url = "https://example.com/sd.m3u8", sourceType = com.example.data.network.StreamSourceType.DIRECT_HLS)
        val sNone = com.example.data.network.StremioStream(4, name = "Star Sports Feed", url = "https://example.com/feed.m3u8", sourceType = com.example.data.network.StreamSourceType.DIRECT_HLS)

        assertEquals("UHD / 4K", s4k.qualityBadge)
        assertEquals(4, s4k.resolutionRank)
        assertEquals("FHD", sFhd.qualityBadge)
        assertEquals(3, sFhd.resolutionRank)
        assertEquals("HD", sHd.qualityBadge)
        assertEquals(2, sHd.resolutionRank)
        assertEquals("SD", sSd.qualityBadge)
        assertEquals(1, sSd.resolutionRank)
        assertEquals(null, sNone.qualityBadge)
        assertEquals(0, sNone.resolutionRank)
    }
}
