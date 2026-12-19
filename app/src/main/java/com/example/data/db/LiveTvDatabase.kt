package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        AddonEntity::class,
        BouquetEntity::class,
        ChannelEntity::class,
        ChannelSourceEntity::class,
        ProgrammeEntity::class,
        DismissedDuplicateEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class LiveTvDatabase : RoomDatabase() {
    abstract fun addonDao(): AddonDao
    abstract fun bouquetDao(): BouquetDao
    abstract fun channelDao(): ChannelDao
    abstract fun channelSourceDao(): ChannelSourceDao
    abstract fun programmeDao(): ProgrammeDao
    abstract fun duplicateDao(): DuplicateDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `bouquets` (
                        `bouquetKey` TEXT NOT NULL,
                        `addonId` TEXT NOT NULL,
                        `addonName` TEXT NOT NULL,
                        `contentType` TEXT NOT NULL,
                        `catalogId` TEXT NOT NULL,
                        `catalogName` TEXT NOT NULL,
                        `genreOption` TEXT,
                        `displayName` TEXT NOT NULL,
                        `channelCount` INTEGER NOT NULL,
                        `isIndiaPriority` INTEGER NOT NULL,
                        `orderIndex` INTEGER NOT NULL,
                        PRIMARY KEY(`bouquetKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bouquets_addonId` ON `bouquets` (`addonId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `channel_sources` (
                        `sourceKey` TEXT NOT NULL,
                        `channelKey` TEXT NOT NULL,
                        `addonId` TEXT NOT NULL,
                        `addonName` TEXT NOT NULL,
                        `bouquetKey` TEXT,
                        `bouquetName` TEXT,
                        `originalId` TEXT NOT NULL,
                        `contentType` TEXT NOT NULL,
                        `rawName` TEXT NOT NULL,
                        `qualityTag` TEXT,
                        PRIMARY KEY(`sourceKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_channel_sources_channelKey` ON `channel_sources` (`channelKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_channel_sources_addonId` ON `channel_sources` (`addonId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_channel_sources_bouquetKey` ON `channel_sources` (`bouquetKey`)")

                val existingColumns = mutableSetOf<String>()
                db.query("PRAGMA table_info(`channels`)").use { cursor ->
                    val nameIdx = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) {
                        if (nameIdx >= 0) {
                            existingColumns.add(cursor.getString(nameIdx))
                        }
                    }
                }
                if ("normalizedName" !in existingColumns) {
                    db.execSQL("ALTER TABLE `channels` ADD COLUMN `normalizedName` TEXT NOT NULL DEFAULT ''")
                }
                if ("officialName" !in existingColumns) {
                    db.execSQL("ALTER TABLE `channels` ADD COLUMN `officialName` TEXT")
                }
                if ("mappingSource" !in existingColumns) {
                    db.execSQL("ALTER TABLE `channels` ADD COLUMN `mappingSource` TEXT")
                }
                if ("bouquetKey" !in existingColumns) {
                    db.execSQL("ALTER TABLE `channels` ADD COLUMN `bouquetKey` TEXT")
                }
                if ("sourceCount" !in existingColumns) {
                    db.execSQL("ALTER TABLE `channels` ADD COLUMN `sourceCount` INTEGER NOT NULL DEFAULT 1")
                }
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_channels_normalizedName` ON `channels` (`normalizedName`)")
            }
        }

        fun build(context: Context): LiveTvDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                LiveTvDatabase::class.java,
                "live_tv.db"
            )
                .addMigrations(MIGRATION_1_2)
                .fallbackToDestructiveMigration(dropAllTables = true)
                .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                .build()
        }
    }
}
