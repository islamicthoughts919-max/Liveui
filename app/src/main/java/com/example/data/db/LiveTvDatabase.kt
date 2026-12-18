package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        AddonEntity::class,
        ChannelEntity::class,
        ProgrammeEntity::class,
        DismissedDuplicateEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class LiveTvDatabase : RoomDatabase() {
    abstract fun addonDao(): AddonDao
    abstract fun channelDao(): ChannelDao
    abstract fun programmeDao(): ProgrammeDao
    abstract fun duplicateDao(): DuplicateDao

    companion object {
        fun build(context: Context): LiveTvDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                LiveTvDatabase::class.java,
                "live_tv.db"
            ).build()
        }
    }
}
