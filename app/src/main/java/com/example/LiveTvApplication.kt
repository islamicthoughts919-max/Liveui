package com.example

import android.app.Application
import com.example.data.db.LiveTvDatabase
import com.example.data.network.StremioApiClient
import com.example.data.prefs.AppPreferences
import com.example.data.repo.AddonRepository
import com.example.data.repo.ChannelRepository

class AppContainer(application: Application) {
    val apiClient = StremioApiClient()
    val database = LiveTvDatabase.build(application)
    val preferences = AppPreferences(application)
    val addonRepository = AddonRepository(
        apiClient = apiClient,
        addonDao = database.addonDao(),
        bouquetDao = database.bouquetDao(),
        channelDao = database.channelDao(),
        channelSourceDao = database.channelSourceDao(),
        programmeDao = database.programmeDao(),
        duplicateDao = database.duplicateDao()
    )
    val channelRepository = ChannelRepository(
        apiClient = apiClient,
        addonDao = database.addonDao(),
        bouquetDao = database.bouquetDao(),
        channelDao = database.channelDao(),
        channelSourceDao = database.channelSourceDao(),
        programmeDao = database.programmeDao(),
        duplicateDao = database.duplicateDao()
    )
}

class LiveTvApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
