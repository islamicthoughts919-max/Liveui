package com.example.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.liveTvDataStore by preferencesDataStore(name = "live_tv_preferences")

enum class AspectRatioMode(val label: String) {
    FIT("Fit"),
    FILL("Fill"),
    ZOOM("Zoom"),
    RATIO_16_9("16:9"),
    RATIO_4_3("4:3")
}

data class UserPreferences(
    val defaultQualityPreference: String = "Auto",
    val aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT,
    val autoPlayNextChannel: Boolean = false,
    val rememberLastChannel: Boolean = true,
    val lastChannelKey: String? = null,
    val includeUnknownInFilters: Boolean = false,
    val autoEnrichMetadata: Boolean = true,
    val requireConfirmationForMediumConfidence: Boolean = true,
    val onlyTeluguHindiEnglish: Boolean = false
)

class AppPreferences(private val context: Context) {

    private object Keys {
        val DEFAULT_QUALITY = stringPreferencesKey("default_quality")
        val ASPECT_RATIO = stringPreferencesKey("aspect_ratio")
        val AUTO_PLAY_NEXT = booleanPreferencesKey("auto_play_next")
        val REMEMBER_LAST = booleanPreferencesKey("remember_last_channel")
        val LAST_CHANNEL_KEY = stringPreferencesKey("last_channel_key")
        val INCLUDE_UNKNOWN = booleanPreferencesKey("include_unknown_in_filters")
        val AUTO_ENRICH_META = booleanPreferencesKey("auto_enrich_meta")
        val CONFIRM_MEDIUM = booleanPreferencesKey("confirm_medium_confidence")
        val ONLY_TE_HI_EN = booleanPreferencesKey("only_telugu_hindi_english")
    }

    val preferences: Flow<UserPreferences> = context.liveTvDataStore.data
        .catch { err ->
            if (err is IOException) emit(emptyPreferences()) else throw err
        }
        .map { prefs ->
        val aspectRaw = prefs[Keys.ASPECT_RATIO]
        val aspect = AspectRatioMode.entries.firstOrNull { it.name == aspectRaw } ?: AspectRatioMode.FIT
        UserPreferences(
            defaultQualityPreference = prefs[Keys.DEFAULT_QUALITY] ?: "Auto",
            aspectRatioMode = aspect,
            autoPlayNextChannel = prefs[Keys.AUTO_PLAY_NEXT] ?: false,
            rememberLastChannel = prefs[Keys.REMEMBER_LAST] ?: true,
            lastChannelKey = prefs[Keys.LAST_CHANNEL_KEY],
            includeUnknownInFilters = prefs[Keys.INCLUDE_UNKNOWN] ?: false,
            autoEnrichMetadata = prefs[Keys.AUTO_ENRICH_META] ?: true,
            requireConfirmationForMediumConfidence = prefs[Keys.CONFIRM_MEDIUM] ?: true,
            onlyTeluguHindiEnglish = prefs[Keys.ONLY_TE_HI_EN] ?: false
        )
    }

    suspend fun setDefaultQuality(quality: String) {
        context.liveTvDataStore.edit { it[Keys.DEFAULT_QUALITY] = quality }
    }

    suspend fun setAspectRatio(mode: AspectRatioMode) {
        context.liveTvDataStore.edit { it[Keys.ASPECT_RATIO] = mode.name }
    }

    suspend fun setAutoPlayNext(enabled: Boolean) {
        context.liveTvDataStore.edit { it[Keys.AUTO_PLAY_NEXT] = enabled }
    }

    suspend fun setRememberLastChannel(enabled: Boolean) {
        context.liveTvDataStore.edit { it[Keys.REMEMBER_LAST] = enabled }
    }

    suspend fun setLastChannelKey(channelKey: String?) {
        context.liveTvDataStore.edit {
            if (channelKey == null) it.remove(Keys.LAST_CHANNEL_KEY)
            else it[Keys.LAST_CHANNEL_KEY] = channelKey
        }
    }

    suspend fun setIncludeUnknownInFilters(enabled: Boolean) {
        context.liveTvDataStore.edit { it[Keys.INCLUDE_UNKNOWN] = enabled }
    }

    suspend fun setAutoEnrichMetadata(enabled: Boolean) {
        context.liveTvDataStore.edit { it[Keys.AUTO_ENRICH_META] = enabled }
    }

    suspend fun setConfirmMediumConfidence(enabled: Boolean) {
        context.liveTvDataStore.edit { it[Keys.CONFIRM_MEDIUM] = enabled }
    }

    suspend fun setOnlyTeluguHindiEnglish(enabled: Boolean) {
        context.liveTvDataStore.edit { it[Keys.ONLY_TE_HI_EN] = enabled }
    }

    suspend fun resetAll() {
        context.liveTvDataStore.edit { it.clear() }
    }
}
