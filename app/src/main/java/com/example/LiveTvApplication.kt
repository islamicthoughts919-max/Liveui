package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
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

class LiveTvApplication : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient { container.apiClient.okHttpClient }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("channel_logos"))
                    .maxSizeBytes(50L * 1024L * 1024L)
                    .build()
            }
            .allowRgb565(true)
            .crossfade(false)
            .respectCacheHeaders(false)
            .build()
    }
}
