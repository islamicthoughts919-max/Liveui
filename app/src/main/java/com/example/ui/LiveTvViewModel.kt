package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.classification.ClassificationEngine
import com.example.data.classification.ClassificationStatus
import com.example.data.classification.DuplicateCandidate
import com.example.data.classification.DuplicateDetector
import com.example.data.db.AddonEntity
import com.example.data.db.ChannelEntity
import com.example.data.db.ProgrammeEntity
import com.example.data.network.ManifestCompatibilityReport
import com.example.data.network.StremioStream
import com.example.data.prefs.AppPreferences
import com.example.data.prefs.AspectRatioMode
import com.example.data.prefs.UserPreferences
import com.example.data.repo.AddonImportSummary
import com.example.data.repo.AddonRepository
import com.example.data.repo.ChannelRepository
import com.example.data.repo.StreamResolutionResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppDestination(val label: String) {
    HOME("Home"),
    LIVE_TV("Live TV"),
    COUNTRIES("Countries"),
    LANGUAGES("Languages"),
    CATEGORIES("Categories"),
    FAVOURITES("Favourites"),
    SEARCH("Search"),
    REVIEW("Review"),
    ADDONS("Add-ons"),
    SETTINGS("Settings")
}

enum class ChannelSortOrder(val label: String) {
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)"),
    RECENTLY_WATCHED("Recently Watched"),
    QUALITY("Quality (Highest)"),
    CONFIDENCE("Confidence")
}

data class ChannelFilterState(
    val country: String? = null,
    val language: String? = null,
    val quality: String? = null,
    val genre: String? = null,
    val addonId: String? = null,
    val includeUnknown: Boolean = false,
    val sortOrder: ChannelSortOrder = ChannelSortOrder.NAME_ASC
) {
    val activeFilterCount: Int
        get() = listOfNotNull(country, language, quality, genre, addonId).size
}

sealed class ConnectionStepState {
    data object Idle : ConnectionStepState()
    data class Validating(val status: String) : ConnectionStepState()
    data class SummaryReady(val report: ManifestCompatibilityReport) : ConnectionStepState()
    data class Incompatible(val report: ManifestCompatibilityReport) : ConnectionStepState()
    data class Importing(val message: String) : ConnectionStepState()
    data class Imported(val summary: AddonImportSummary) : ConnectionStepState()
    data class Error(val message: String) : ConnectionStepState()
}

data class ActivePlayerState(
    val channel: ChannelEntity,
    val playlist: List<ChannelEntity>,
    val isResolving: Boolean = true,
    val resolutionError: String? = null,
    val playableStreams: List<StremioStream> = emptyList(),
    val incompatibleStreams: List<StremioStream> = emptyList(),
    val selectedStream: StremioStream? = null,
    val upcomingProgrammes: List<ProgrammeEntity> = emptyList()
)

data class LiveTvUiState(
    val addons: List<AddonEntity> = emptyList(),
    val channels: List<ChannelEntity> = emptyList(),
    val removedCandidates: List<ChannelEntity> = emptyList(),
    val duplicateCandidates: List<DuplicateCandidate> = emptyList(),
    val preferences: UserPreferences = UserPreferences(),
    val isInitialLoaded: Boolean = false
) {
    val favourites: List<ChannelEntity>
        get() = channels.filter { it.isFavourite }

    val recentlyWatched: List<ChannelEntity>
        get() = channels.filter { it.lastWatchedAtMs != null }
            .sortedByDescending { it.lastWatchedAtMs }
            .take(20)

    val reviewRequiredChannels: List<ChannelEntity>
        get() = channels.filter { it.needsReview }

    val hdChannels: List<ChannelEntity>
        get() = channels.filter {
            val q = it.effectiveQuality
            q == "UHD / 4K" || q == "Full HD / 1080p" || q == "HD / 720p"
        }

    val sdChannels: List<ChannelEntity>
        get() = channels.filter { it.effectiveQuality == "SD" }

    val countryCounts: List<Pair<String, Int>>
        get() = channels
            .groupBy { it.effectiveCountry ?: ClassificationEngine.UNKNOWN }
            .map { (k, v) -> k to v.size }
            .sortedWith(compareBy<Pair<String, Int>> { it.first == ClassificationEngine.UNKNOWN }.thenByDescending { it.second }.thenBy { it.first })

    val languageCounts: List<Pair<String, Int>>
        get() = channels
            .groupBy { it.effectiveLanguage ?: ClassificationEngine.UNKNOWN }
            .map { (k, v) -> k to v.size }
            .sortedWith(compareBy<Pair<String, Int>> { it.first == ClassificationEngine.UNKNOWN }.thenByDescending { it.second }.thenBy { it.first })

    val genreCounts: List<Pair<String, Int>>
        get() = channels
            .flatMap { ch -> ch.effectiveGenres.map { g -> g to ch.channelKey } }
            .groupBy { it.first }
            .map { (g, list) -> g to list.map { it.second }.distinct().size }
            .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })

    val availableQualities: List<Pair<String, Int>>
        get() = channels
            .groupBy { it.effectiveQuality ?: ClassificationEngine.UNKNOWN }
            .map { (q, list) -> q to list.size }
            .sortedWith(compareBy {
                when (it.first) {
                    "UHD / 4K" -> 0
                    "Full HD / 1080p" -> 1
                    "HD / 720p" -> 2
                    "SD" -> 3
                    else -> 4
                }
            })

    val hasAnyEpg: Boolean
        get() = addons.any { it.supportsEpg }
}

class LiveTvViewModel(
    private val addonRepository: AddonRepository,
    private val channelRepository: ChannelRepository,
    private val appPreferences: AppPreferences
) : ViewModel() {

    val uiState: StateFlow<LiveTvUiState> = combine(
        addonRepository.addons,
        channelRepository.visibleChannels,
        channelRepository.removedCandidates,
        channelRepository.dismissedDuplicates,
        appPreferences.preferences
    ) { addons, channels, removed, dismissed, prefs ->
        val candidates = DuplicateDetector.findCandidates(channels, dismissed.toSet())
        LiveTvUiState(
            addons = addons,
            channels = channels,
            removedCandidates = removed,
            duplicateCandidates = candidates,
            preferences = prefs,
            isInitialLoaded = true
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LiveTvUiState()
    )

    private val _connectionState = MutableStateFlow<ConnectionStepState>(ConnectionStepState.Idle)
    val connectionState: StateFlow<ConnectionStepState> = _connectionState.asStateFlow()

    private val _filterState = MutableStateFlow(ChannelFilterState())
    val filterState: StateFlow<ChannelFilterState> = _filterState.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _activePlayer = MutableStateFlow<ActivePlayerState?>(null)
    val activePlayer: StateFlow<ActivePlayerState?> = _activePlayer.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _refreshingAddonId = MutableStateFlow<String?>(null)
    val refreshingAddonId: StateFlow<String?> = _refreshingAddonId.asStateFlow()

    private val _showAddAddonDialog = MutableStateFlow(false)
    val showAddAddonDialog: StateFlow<Boolean> = _showAddAddonDialog.asStateFlow()

    private var currentEpgJob: kotlinx.coroutines.Job? = null

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun openAddAddonDialog() {
        _connectionState.value = ConnectionStepState.Idle
        _showAddAddonDialog.value = true
    }

    fun closeAddAddonDialog() {
        _showAddAddonDialog.value = false
        _connectionState.value = ConnectionStepState.Idle
    }

    fun resetConnectionState() {
        _connectionState.value = ConnectionStepState.Idle
    }

    fun validateAddonUrl(rawUrl: String) {
        viewModelScope.launch {
            _connectionState.value = ConnectionStepState.Validating("Validating manifest URL and capabilities…")
            val result = addonRepository.validateManifest(rawUrl)
            result.fold(
                onSuccess = { report ->
                    _connectionState.value = if (report.isCompatible) {
                        ConnectionStepState.SummaryReady(report)
                    } else {
                        ConnectionStepState.Incompatible(report)
                    }
                },
                onFailure = { error ->
                    _connectionState.value = ConnectionStepState.Error(
                        error.message ?: "Unable to connect to add-on manifest."
                    )
                }
            )
        }
    }

    fun importValidatedAddon(report: ManifestCompatibilityReport, customName: String?) {
        viewModelScope.launch {
            _connectionState.value = ConnectionStepState.Importing("Starting Live TV discovery…")
            val result = addonRepository.importAddon(
                report = report,
                customName = customName,
                enrichMeta = uiState.value.preferences.autoEnrichMetadata,
                onProgress = { msg ->
                    _connectionState.value = ConnectionStepState.Importing(msg)
                }
            )
            result.fold(
                onSuccess = { summary ->
                    _connectionState.value = ConnectionStepState.Imported(summary)
                    _showAddAddonDialog.value = false
                    _statusMessage.value =
                        "Connected ${summary.addon.displayName}: ${summary.discoveredChannels} Live TV channel(s) imported."
                },
                onFailure = { error ->
                    _connectionState.value = ConnectionStepState.Error(
                        error.message ?: "Failed to import channels from add-on."
                    )
                }
            )
        }
    }

    fun refreshAddon(addon: AddonEntity) {
        if (_refreshingAddonId.value != null) return
        viewModelScope.launch {
            _refreshingAddonId.value = addon.addonId
            val res = addonRepository.refreshAddon(
                addon = addon,
                enrichMeta = uiState.value.preferences.autoEnrichMetadata
            )
            res.fold(
                onSuccess = { summary ->
                    val suffix = if (summary.removedCandidateCount > 0) {
                        " (${summary.removedCandidateCount} no longer listed)"
                    } else ""
                    _statusMessage.value =
                        "Refreshed ${addon.displayName}: ${summary.newlyAddedCount} new, ${summary.updatedCount} updated$suffix."
                },
                onFailure = { err ->
                    _statusMessage.value =
                        "Refresh failed for ${addon.displayName}: ${err.message}. Existing channels kept."
                }
            )
            _refreshingAddonId.value = null
        }
    }

    fun refreshAllAddons() {
        viewModelScope.launch {
            val list = uiState.value.addons
            if (list.isEmpty()) {
                _statusMessage.value = "No add-ons connected yet."
                return@launch
            }
            for (addon in list) {
                _refreshingAddonId.value = addon.addonId
                addonRepository.refreshAddon(
                    addon = addon,
                    enrichMeta = uiState.value.preferences.autoEnrichMetadata
                )
            }
            _refreshingAddonId.value = null
            _statusMessage.value = "Finished refreshing ${list.size} add-on(s)."
        }
    }

    fun removeAddon(addon: AddonEntity) {
        viewModelScope.launch {
            addonRepository.removeAddon(addon.addonId)
            _statusMessage.value = "Removed ${addon.displayName}."
        }
    }

    fun keepRemovedChannels(keys: List<String>) {
        viewModelScope.launch {
            channelRepository.keepRemovedChannels(keys)
            _statusMessage.value = "Kept ${keys.size} channel(s) in your library."
        }
    }

    fun deleteAllRemovedChannels() {
        viewModelScope.launch {
            channelRepository.deleteAllRemovedChannels()
            _statusMessage.value = "Removed channels that are no longer present in the add-on."
        }
    }

    // --- Filtering & Search ---

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun updateFilters(transform: (ChannelFilterState) -> ChannelFilterState) {
        _filterState.update(transform)
    }

    fun clearFilters() {
        _filterState.value = ChannelFilterState(
            includeUnknown = uiState.value.preferences.includeUnknownInFilters
        )
    }

    fun filterChannels(
        source: List<ChannelEntity>,
        filters: ChannelFilterState,
        query: String = ""
    ): List<ChannelEntity> {
        val q = query.trim().lowercase()
        val filtered = source.filter { ch ->
            // Combined AND filtering: unclassified channels are excluded from confirmed filters
            // unless the user explicitly enables Unknown or picks Unknown specifically.
            val countryMatch = when (val target = filters.country) {
                null -> true
                ClassificationEngine.UNKNOWN -> ch.effectiveCountry == null
                else -> ch.effectiveCountry?.equals(target, true) == true ||
                    (filters.includeUnknown && ch.effectiveCountry == null)
            }
            if (!countryMatch) return@filter false

            val langMatch = when (val target = filters.language) {
                null -> true
                ClassificationEngine.UNKNOWN -> ch.effectiveLanguage == null
                else -> ch.effectiveLanguage?.equals(target, true) == true ||
                    (filters.includeUnknown && ch.effectiveLanguage == null)
            }
            if (!langMatch) return@filter false

            val qualityMatch = when (val target = filters.quality) {
                null -> true
                ClassificationEngine.UNKNOWN -> ch.effectiveQuality == null
                "HD" -> ch.effectiveQuality in setOf("UHD / 4K", "Full HD / 1080p", "HD / 720p") ||
                    (filters.includeUnknown && ch.effectiveQuality == null)
                else -> ch.effectiveQuality?.equals(target, true) == true ||
                    (filters.includeUnknown && ch.effectiveQuality == null)
            }
            if (!qualityMatch) return@filter false

            val genreMatch = when (val target = filters.genre) {
                null -> true
                else -> ch.effectiveGenres.any { it.equals(target, true) }
            }
            if (!genreMatch) return@filter false

            val addonMatch = filters.addonId == null || ch.addonId == filters.addonId
            if (!addonMatch) return@filter false

            if (q.isEmpty()) return@filter true
            ch.name.lowercase().contains(q) ||
                (ch.effectiveCountry?.lowercase()?.contains(q) == true) ||
                (ch.effectiveLanguage?.lowercase()?.contains(q) == true) ||
                ch.effectiveGenres.any { it.lowercase().contains(q) } ||
                (ch.description?.lowercase()?.contains(q) == true)
        }

        return when (filters.sortOrder) {
            ChannelSortOrder.NAME_ASC -> filtered.sortedBy { it.name.lowercase() }
            ChannelSortOrder.NAME_DESC -> filtered.sortedByDescending { it.name.lowercase() }
            ChannelSortOrder.RECENTLY_WATCHED -> filtered.sortedByDescending { it.lastWatchedAtMs ?: 0L }
            ChannelSortOrder.QUALITY -> filtered.sortedBy {
                when (it.effectiveQuality) {
                    "UHD / 4K" -> 0
                    "Full HD / 1080p" -> 1
                    "HD / 720p" -> 2
                    "SD" -> 3
                    else -> 4
                }
            }
            ChannelSortOrder.CONFIDENCE -> filtered.sortedByDescending { it.confidenceScore }
        }
    }

    // --- Channel Actions & Classification Review ---

    fun toggleFavourite(channel: ChannelEntity) {
        viewModelScope.launch {
            channelRepository.toggleFavourite(channel)
            _activePlayer.update { state ->
                if (state?.channel?.channelKey == channel.channelKey) {
                    state.copy(channel = state.channel.copy(isFavourite = !state.channel.isFavourite))
                } else state
            }
        }
    }

    fun confirmClassification(
        channelKey: String,
        country: String?,
        language: String?,
        quality: String?,
        genres: List<String>? = null
    ) {
        viewModelScope.launch {
            channelRepository.confirmClassification(channelKey, country, language, quality, genres)
            _statusMessage.value = "Classification saved and locked across refreshes."
        }
    }

    fun bulkConfirmChannels(channels: List<ChannelEntity>) {
        viewModelScope.launch {
            var count = 0
            for (ch in channels) {
                val c = ch.suggestedCountries.singleOrNull() ?: ch.autoCountry
                val l = ch.suggestedLanguages.singleOrNull() ?: ch.autoLanguage
                val q = ch.suggestedQualities.singleOrNull() ?: ch.advertisedQuality
                if (c != null || l != null || q != null) {
                    channelRepository.confirmClassification(ch.channelKey, c, l, q, ch.effectiveGenres.ifEmpty { null })
                    count++
                }
            }
            _statusMessage.value = "Confirmed classification for $count channel(s)."
        }
    }

    fun leaveUnclassified(channelKey: String) {
        viewModelScope.launch {
            channelRepository.leaveUnclassified(channelKey)
        }
    }

    fun skipReview(channelKey: String) {
        viewModelScope.launch {
            channelRepository.skipReview(channelKey)
        }
    }

    fun mergeDuplicate(candidate: DuplicateCandidate) {
        viewModelScope.launch {
            channelRepository.mergeDuplicate(candidate.primary.channelKey, candidate.secondary.channelKey)
            _statusMessage.value = "Merged duplicate feed into ${candidate.primary.name}."
        }
    }

    fun dismissDuplicate(candidate: DuplicateCandidate) {
        viewModelScope.launch {
            channelRepository.dismissDuplicate(candidate.pairKey)
        }
    }

    // --- Built-in Player & On-Demand Stream Resolution ---

    fun openChannel(channel: ChannelEntity, playlist: List<ChannelEntity> = uiState.value.channels) {
        val resolvedList = if (playlist.any { it.channelKey == channel.channelKey }) playlist else listOf(channel) + playlist
        _activePlayer.value = ActivePlayerState(
            channel = channel,
            playlist = resolvedList,
            isResolving = true
        )
        viewModelScope.launch {
            channelRepository.recordWatched(channel.channelKey)
            if (uiState.value.preferences.rememberLastChannel) {
                appPreferences.setLastChannelKey(channel.channelKey)
            }
        }
        resolveCurrentChannelStream(channel)
        observeEpgForChannel(channel)
    }

    fun closePlayer() {
        currentEpgJob?.cancel()
        _activePlayer.value = null
    }

    fun retryCurrentChannel() {
        val current = _activePlayer.value?.channel ?: return
        resolveCurrentChannelStream(current)
    }

    fun switchChannel(delta: Int) {
        val state = _activePlayer.value ?: return
        if (state.playlist.size <= 1) return
        val idx = state.playlist.indexOfFirst { it.channelKey == state.channel.channelKey }
        val nextIdx = if (idx == -1) 0 else (idx + delta + state.playlist.size) % state.playlist.size
        openChannel(state.playlist[nextIdx], state.playlist)
    }

    fun selectStream(stream: StremioStream) {
        _activePlayer.update { state ->
            state?.copy(selectedStream = stream, resolutionError = null)
        }
    }

    fun onStreamStartedSuccessfully(channelKey: String, stream: StremioStream) {
        viewModelScope.launch {
            channelRepository.rememberWorkingStream(channelKey, stream)
        }
    }

    fun onResolutionDetected(channelKey: String, quality: String, resolution: String) {
        viewModelScope.launch {
            channelRepository.updateDetectedQuality(channelKey, quality, resolution)
        }
    }

    fun onStreamPlaybackFailed(channelKey: String, reason: String) {
        viewModelScope.launch {
            channelRepository.recordPlayFailure(channelKey, reason)
        }
    }

    private fun resolveCurrentChannelStream(channel: ChannelEntity) {
        viewModelScope.launch {
            _activePlayer.update { state ->
                if (state?.channel?.channelKey == channel.channelKey) {
                    state.copy(isResolving = true, resolutionError = null, selectedStream = null)
                } else state
            }

            when (val result = channelRepository.resolveStreams(channel)) {
                is StreamResolutionResult.Ready -> {
                    _activePlayer.update { state ->
                        if (state?.channel?.channelKey == channel.channelKey) {
                            state.copy(
                                isResolving = false,
                                playableStreams = result.playableStreams,
                                incompatibleStreams = result.incompatibleStreams,
                                selectedStream = result.preferredStream,
                                resolutionError = null
                            )
                        } else state
                    }
                }
                is StreamResolutionResult.NoPlayableStream -> {
                    _activePlayer.update { state ->
                        if (state?.channel?.channelKey == channel.channelKey) {
                            state.copy(
                                isResolving = false,
                                playableStreams = emptyList(),
                                incompatibleStreams = result.incompatibleStreams,
                                selectedStream = null,
                                resolutionError = result.message
                            )
                        } else state
                    }
                }
                is StreamResolutionResult.Error -> {
                    _activePlayer.update { state ->
                        if (state?.channel?.channelKey == channel.channelKey) {
                            state.copy(
                                isResolving = false,
                                playableStreams = emptyList(),
                                selectedStream = null,
                                resolutionError = result.message
                            )
                        } else state
                    }
                }
            }
        }
    }

    private fun observeEpgForChannel(channel: ChannelEntity) {
        currentEpgJob?.cancel()
        currentEpgJob = viewModelScope.launch {
            // Try refreshing real EPG if add-on declares meta/EPG
            launch { channelRepository.refreshChannelMetaAndEpg(channel) }
            channelRepository.observeUpcomingProgrammes(channel.channelKey).collect { list ->
                _activePlayer.update { state ->
                    if (state?.channel?.channelKey == channel.channelKey) {
                        state.copy(upcomingProgrammes = list)
                    } else state
                }
            }
        }
    }

    // --- Settings Preferences ---

    fun setDefaultQuality(q: String) {
        viewModelScope.launch { appPreferences.setDefaultQuality(q) }
    }

    fun setAspectRatio(mode: AspectRatioMode) {
        viewModelScope.launch { appPreferences.setAspectRatio(mode) }
    }

    fun setAutoPlayNext(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setAutoPlayNext(enabled) }
    }

    fun setRememberLastChannel(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setRememberLastChannel(enabled) }
    }

    fun setIncludeUnknownInFilters(enabled: Boolean) {
        viewModelScope.launch {
            appPreferences.setIncludeUnknownInFilters(enabled)
            _filterState.update { it.copy(includeUnknown = enabled) }
        }
    }

    fun setAutoEnrichMetadata(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setAutoEnrichMetadata(enabled) }
    }

    fun setConfirmMediumConfidence(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setConfirmMediumConfidence(enabled) }
    }

    fun resetAllAppData() {
        viewModelScope.launch {
            closePlayer()
            addonRepository.resetAllData()
            appPreferences.resetAll()
            _connectionState.value = ConnectionStepState.Idle
            _filterState.value = ChannelFilterState()
            _searchQuery.value = ""
            _statusMessage.value = "All add-ons, channels, and preferences have been reset."
        }
    }

    class Factory(
        private val addonRepository: AddonRepository,
        private val channelRepository: ChannelRepository,
        private val appPreferences: AppPreferences
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LiveTvViewModel(addonRepository, channelRepository, appPreferences) as T
        }
    }
}
