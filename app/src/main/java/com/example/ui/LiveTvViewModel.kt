package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.classification.ClassificationEngine
import com.example.data.classification.DuplicateCandidate
import com.example.data.classification.DuplicateDetector
import com.example.data.classification.RegistryScanResult
import com.example.data.db.AddonEntity
import com.example.data.db.BouquetEntity
import com.example.data.db.ChannelEntity
import com.example.data.db.ChannelSourceEntity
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppDestination(val label: String) {
    HOME("Home"),
    BOUQUETS("Bouquets"),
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

data class NavHistoryEntry(
    val destination: AppDestination,
    val filters: ChannelFilterState = ChannelFilterState(),
    val searchQuery: String = ""
)

data class NavigationState(
    val currentDestination: AppDestination = AppDestination.HOME,
    val backStack: List<NavHistoryEntry> = emptyList()
) {
    val canGoBack: Boolean get() = backStack.isNotEmpty()
}

internal const val MAX_NAV_BACK_STACK = 24

internal fun pushDestination(
    state: NavigationState,
    target: AppDestination,
    currentFilters: ChannelFilterState,
    currentSearchQuery: String
): NavigationState {
    if (target == state.currentDestination) return state
    val entry = NavHistoryEntry(
        destination = state.currentDestination,
        filters = currentFilters,
        searchQuery = currentSearchQuery
    )
    return NavigationState(
        currentDestination = target,
        backStack = (state.backStack + entry).takeLast(MAX_NAV_BACK_STACK)
    )
}

internal fun popDestination(state: NavigationState): Pair<NavigationState, NavHistoryEntry?> {
    if (state.backStack.isEmpty()) return state to null
    val previous = state.backStack.last()
    return NavigationState(
        currentDestination = previous.destination,
        backStack = state.backStack.dropLast(1)
    ) to previous
}

internal fun replaceCurrentDestination(
    state: NavigationState,
    target: AppDestination
): NavigationState {
    val previous = state.backStack.lastOrNull()
    return if (previous?.destination == target) {
        NavigationState(
            currentDestination = target,
            backStack = state.backStack.dropLast(1)
        )
    } else {
        state.copy(currentDestination = target)
    }
}

enum class ChannelSortOrder(val label: String) {
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)"),
    INDIA_FIRST("India First"),
    RECENTLY_WATCHED("Recently Watched"),
    QUALITY("Quality (Highest)"),
    MOST_SOURCES("Most Sources"),
    CONFIDENCE("Confidence")
}

data class ChannelFilterState(
    val country: String? = null,
    val language: String? = null,
    val quality: String? = null,
    val genre: String? = null,
    val addonId: String? = null,
    val bouquetKey: String? = null,
    val bouquetLabel: String? = null,
    val includeUnknown: Boolean = false,
    val sortOrder: ChannelSortOrder = ChannelSortOrder.INDIA_FIRST
) {
    val activeFilterCount: Int
        get() = listOfNotNull(country, language, quality, genre, addonId, bouquetKey).size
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

sealed class BroadcastScanState {
    data object Idle : BroadcastScanState()
    data class Scanning(val done: Int, val total: Int, val status: String) : BroadcastScanState()
    data class Completed(val result: RegistryScanResult) : BroadcastScanState()
}

data class ActivePlayerState(
    val channel: ChannelEntity,
    val playlist: List<ChannelEntity>,
    val isResolving: Boolean = true,
    val resolutionError: String? = null,
    val playableStreams: List<StremioStream> = emptyList(),
    val incompatibleStreams: List<StremioStream> = emptyList(),
    val selectedStream: StremioStream? = null,
    val upcomingProgrammes: List<ProgrammeEntity> = emptyList(),
    val triedStreamKeys: Set<String> = emptySet(),
    val failedStreamKeys: Set<String> = emptySet(),
    val isSwitchingStream: Boolean = false,
    val tryingSourceMessage: String? = null,
    val allStreamsExhaustedError: String? = null
)

internal fun streamAttemptKey(stream: StremioStream): String = "${stream.index}|${stream.url.orEmpty()}"

internal fun formatStreamTryingLabel(stream: StremioStream, position: Int, total: Int, afterFailure: Boolean, failedPosition: Int? = null): String {
    val label = stream.sourceOriginLabel?.takeIf { it.isNotBlank() }
        ?: stream.displayLabel.takeIf { it.isNotBlank() }
        ?: "Stream $position"
    val shortLabel = if (label.length > 44) label.take(43) + "…" else label
    return when {
        afterFailure && failedPosition != null -> "Source $failedPosition/$total not working — trying source $position/$total: $shortLabel"
        total > 1 -> "Trying source $position/$total: $shortLabel"
        else -> "Connecting to $shortLabel…"
    }
}

internal fun nextStreamAfterFailure(
    playableStreams: List<StremioStream>,
    triedStreamKeys: Set<String>,
    failedStreamKey: String?
): StremioStream? {
    val updatedTried = if (failedStreamKey != null) triedStreamKeys + failedStreamKey else triedStreamKeys
    return playableStreams.firstOrNull { streamAttemptKey(it) !in updatedTried }
}

data class LiveTvUiState(
    val addons: List<AddonEntity> = emptyList(),
    val bouquets: List<BouquetEntity> = emptyList(),
    val channels: List<ChannelEntity> = emptyList(),
    val bouquetChannelKeys: Map<String, Set<String>> = emptyMap(),
    val removedCandidates: List<ChannelEntity> = emptyList(),
    val duplicateCandidates: List<DuplicateCandidate> = emptyList(),
    val hiddenCount: Int = 0,
    val preferences: UserPreferences = UserPreferences(),
    val isInitialLoaded: Boolean = false,
    val loadError: String? = null,
    val favourites: List<ChannelEntity> = emptyList(),
    val indianChannels: List<ChannelEntity> = emptyList(),
    val recentlyWatched: List<ChannelEntity> = emptyList(),
    val reviewRequiredChannels: List<ChannelEntity> = emptyList(),
    val hdChannels: List<ChannelEntity> = emptyList(),
    val fhdChannels: List<ChannelEntity> = emptyList(),
    val sdChannels: List<ChannelEntity> = emptyList(),
    val countryCounts: List<Pair<String, Int>> = emptyList(),
    val languageCounts: List<Pair<String, Int>> = emptyList(),
    val genreCounts: List<Pair<String, Int>> = emptyList()
)

private data class ExtraDbBundle(
    val removed: List<ChannelEntity>,
    val dismissed: List<String>,
    val hiddenCount: Int,
    val prefs: UserPreferences
)

class LiveTvViewModel(
    private val addonRepository: AddonRepository,
    private val channelRepository: ChannelRepository,
    private val appPreferences: AppPreferences
) : ViewModel() {

    private val extraBundleFlow = combine(
        channelRepository.removedCandidates,
        channelRepository.dismissedDuplicates,
        channelRepository.hiddenChannelsCount,
        appPreferences.preferences
    ) { removed, dismissed, hiddenCount, prefs -> ExtraDbBundle(removed, dismissed, hiddenCount, prefs) }

    val uiState: StateFlow<LiveTvUiState> = combine(
        addonRepository.addons,
        addonRepository.bouquets,
        channelRepository.visibleChannels,
        channelRepository.allBouquetLinks,
        extraBundleFlow
    ) { addons, bouquets, channels, bouquetLinks, extra ->
        val filteredChannels = if (extra.prefs.onlyTeluguHindiEnglish) {
            channels.filter { ch ->
                ch.userConfirmed || !ClassificationEngine.shouldExcludeByLanguage(
                    detectedLanguage = ch.effectiveLanguage,
                    suggestedLanguages = ch.suggestedLanguages,
                    channelName = ch.name,
                    bouquetOrCatalogName = ch.sourceCatalogName
                )
            }
        } else {
            channels
        }
        val candidates = runCatching {
            DuplicateDetector.findCandidates(filteredChannels, extra.dismissed.toSet())
        }.getOrDefault(emptyList())
        val bouquetMap = mutableMapOf<String, MutableSet<String>>()
        bouquetLinks.forEach { link ->
            bouquetMap.getOrPut(link.bouquetKey) { mutableSetOf() }.add(link.channelKey)
        }
        val favourites = filteredChannels.filter { it.isFavourite }
        val indianChannels = filteredChannels
            .filter { it.isIndianChannel }
            .sortedWith(compareByDescending<ChannelEntity> { it.sourceCount }.thenBy { it.name.lowercase() })
        val recentlyWatched = filteredChannels
            .filter { it.lastWatchedAtMs != null }
            .sortedByDescending { it.lastWatchedAtMs }
            .take(20)
        val reviewRequiredChannels = filteredChannels
            .filter { it.needsReview }
            .sortedByDescending { it.isIndianChannel }
        val hdChannels = filteredChannels.filter {
            val q = it.effectiveQuality
            q == "UHD / 4K" || q == "FHD" || q == "HD"
        }
        val fhdChannels = filteredChannels.filter { it.effectiveQuality == "FHD" }
        val sdChannels = filteredChannels.filter { it.effectiveQuality == "SD" }
        val countryCounts = filteredChannels
            .groupBy { it.effectiveCountry ?: ClassificationEngine.UNKNOWN }
            .map { (k, v) -> k to v.size }
            .sortedWith(
                compareBy<Pair<String, Int>> {
                    when (it.first) {
                        "India" -> 0
                        ClassificationEngine.UNKNOWN -> 2
                        else -> 1
                    }
                }.thenByDescending { it.second }.thenBy { it.first }
            )
        val languageCounts = filteredChannels
            .groupBy { it.effectiveLanguage ?: ClassificationEngine.UNKNOWN }
            .map { (k, v) -> k to v.size }
            .sortedWith(
                compareBy<Pair<String, Int>> { it.first == ClassificationEngine.UNKNOWN }
                    .thenByDescending { it.second }
                    .thenBy { it.first }
            )
        val genreCounts = filteredChannels
            .flatMap { ch -> ch.effectiveGenres.map { g -> g to ch.channelKey } }
            .groupBy { it.first }
            .map { (g, list) -> g to list.map { it.second }.distinct().size }
            .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })

        LiveTvUiState(
            addons = addons,
            bouquets = bouquets,
            channels = filteredChannels,
            bouquetChannelKeys = bouquetMap,
            removedCandidates = extra.removed,
            duplicateCandidates = candidates,
            hiddenCount = extra.hiddenCount,
            preferences = extra.prefs,
            isInitialLoaded = true,
            favourites = favourites,
            indianChannels = indianChannels,
            recentlyWatched = recentlyWatched,
            reviewRequiredChannels = reviewRequiredChannels,
            hdChannels = hdChannels,
            fhdChannels = fhdChannels,
            sdChannels = sdChannels,
            countryCounts = countryCounts,
            languageCounts = languageCounts,
            genreCounts = genreCounts
        )
    }
        .flowOn(Dispatchers.Default)
        .catch { err ->
            emit(
                LiveTvUiState(
                    isInitialLoaded = true,
                    loadError = err.message ?: "Failed to load local database."
                )
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = LiveTvUiState()
        )

    private val _connectionState = MutableStateFlow<ConnectionStepState>(ConnectionStepState.Idle)
    val connectionState: StateFlow<ConnectionStepState> = _connectionState.asStateFlow()

    private val _broadcastScanState = MutableStateFlow<BroadcastScanState>(BroadcastScanState.Idle)
    val broadcastScanState: StateFlow<BroadcastScanState> = _broadcastScanState.asStateFlow()

    private val _filterState = MutableStateFlow(ChannelFilterState())
    val filterState: StateFlow<ChannelFilterState> = _filterState.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _navigationState = MutableStateFlow(NavigationState())
    val navigationState: StateFlow<NavigationState> = _navigationState.asStateFlow()

    fun navigateTo(target: AppDestination, nextFilters: ChannelFilterState? = null) {
        val currentFilters = _filterState.value
        val currentQuery = _searchQuery.value
        _navigationState.update { state ->
            pushDestination(state, target, currentFilters, currentQuery)
        }
        if (nextFilters != null) {
            _filterState.value = nextFilters
        }
    }

    fun navigateBack(): Boolean {
        var popped: NavHistoryEntry? = null
        _navigationState.update { state ->
            val (nextState, entry) = popDestination(state)
            popped = entry
            nextState
        }
        val restored = popped ?: return false
        _filterState.value = restored.filters
        _searchQuery.value = restored.searchQuery
        return true
    }

    fun replaceDestination(target: AppDestination, clearFilters: Boolean = false) {
        _navigationState.update { state -> replaceCurrentDestination(state, target) }
        if (clearFilters) {
            clearFilters()
        }
    }

    private val _activePlayer = MutableStateFlow<ActivePlayerState?>(null)
    val activePlayer: StateFlow<ActivePlayerState?> = _activePlayer.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _refreshingAddonId = MutableStateFlow<String?>(null)
    val refreshingAddonId: StateFlow<String?> = _refreshingAddonId.asStateFlow()

    private val _showAddAddonDialog = MutableStateFlow(false)
    val showAddAddonDialog: StateFlow<Boolean> = _showAddAddonDialog.asStateFlow()

    private val _hiddenChannels = MutableStateFlow<List<ChannelEntity>>(emptyList())
    val hiddenChannels: StateFlow<List<ChannelEntity>> = _hiddenChannels.asStateFlow()

    private val _lastHiddenChannel = MutableStateFlow<ChannelEntity?>(null)
    val lastHiddenChannel: StateFlow<ChannelEntity?> = _lastHiddenChannel.asStateFlow()

    private var currentEpgJob: kotlinx.coroutines.Job? = null
    private var failoverJob: kotlinx.coroutines.Job? = null

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun clearLastHiddenChannel() {
        _lastHiddenChannel.value = null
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
            _connectionState.value = ConnectionStepState.Validating("Validating manifest URL and bouquets…")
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
            _connectionState.value = ConnectionStepState.Importing("Starting bouquet & channel discovery…")
            val result = addonRepository.importAddon(
                report = report,
                customName = customName,
                enrichMeta = uiState.value.preferences.autoEnrichMetadata,
                onlyAllowedLanguages = uiState.value.preferences.onlyTeluguHindiEnglish,
                onProgress = { msg -> _connectionState.value = ConnectionStepState.Importing(msg) }
            )
            result.fold(
                onSuccess = { summary ->
                    _connectionState.value = ConnectionStepState.Imported(summary)
                    _showAddAddonDialog.value = false
                    val mergedNote = if (summary.consolidatedCount > 0) {
                        ", ${summary.consolidatedCount} duplicates combined"
                    } else ""
                    val langNote = if (summary.excludedByLanguageCount > 0) {
                        ", ${summary.excludedByLanguageCount} other-language skipped"
                    } else ""
                    _statusMessage.value =
                        "Connected ${summary.addon.displayName}: ${summary.bouquetCount} bouquet(s), ${summary.discoveredChannels} channel(s)$mergedNote$langNote."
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
                enrichMeta = uiState.value.preferences.autoEnrichMetadata,
                onlyAllowedLanguages = uiState.value.preferences.onlyTeluguHindiEnglish
            )
            res.fold(
                onSuccess = { summary ->
                    val mergedNote = if (summary.consolidatedCount > 0) {
                        ", ${summary.consolidatedCount} combined"
                    } else ""
                    val langNote = if (summary.excludedByLanguageCount > 0) {
                        ", ${summary.excludedByLanguageCount} other-language skipped"
                    } else ""
                    _statusMessage.value =
                        "Refreshed ${addon.displayName}: ${summary.bouquetCount} bouquet(s), ${summary.newlyAddedCount} new$mergedNote$langNote."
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
                    enrichMeta = uiState.value.preferences.autoEnrichMetadata,
                    onlyAllowedLanguages = uiState.value.preferences.onlyTeluguHindiEnglish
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
            _statusMessage.value = "Removed channels no longer present in add-on."
        }
    }

    // --- Dedicated Official Broadcast Mapping Engine & Consolidation ---

    fun runBroadcastMappingScan() {
        if (_broadcastScanState.value is BroadcastScanState.Scanning) return
        viewModelScope.launch {
            val result = channelRepository.runOfficialBroadcastMappingScan { done, total, status ->
                _broadcastScanState.value = BroadcastScanState.Scanning(done, total, status)
            }
            _broadcastScanState.value = BroadcastScanState.Completed(result)
            val srcLabel = if (result.usedOnlineRegistry) "official online registry" else "curated broadcast database"
            _statusMessage.value =
                "Mapped ${result.matchedCount}/${result.scannedCount} channels (${result.indianMatchedCount} Indian) using $srcLabel."
        }
    }

    fun dismissBroadcastScanSummary() {
        _broadcastScanState.value = BroadcastScanState.Idle
    }

    fun consolidateChannelsNow() {
        viewModelScope.launch {
            val merged = addonRepository.consolidateAllChannelsInternal()
            _statusMessage.value = if (merged > 0) {
                "Combined $merged duplicate channel entries into unified multi-source channels."
            } else {
                "All matching channels are already combined."
            }
        }
    }

    fun clearRecentlyWatched() {
        viewModelScope.launch {
            channelRepository.clearRecentlyWatched()
            appPreferences.setLastChannelKey(null)
            _statusMessage.value = "Recently watched history cleared."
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
        query: String = "",
        bouquetChannelKeys: Map<String, Set<String>> = emptyMap()
    ): List<ChannelEntity> {
        val q = query.trim().lowercase()
        val allowedByBouquet = filters.bouquetKey?.let { bouquetChannelKeys[it] }

        val filtered = source.filter { ch ->
            if (allowedByBouquet != null && ch.channelKey !in allowedByBouquet && ch.bouquetKey != filters.bouquetKey) {
                return@filter false
            }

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
                "HD" -> ch.effectiveQuality in setOf("UHD / 4K", "FHD", "HD") ||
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
                (ch.officialName?.lowercase()?.contains(q) == true) ||
                (ch.effectiveCountry?.lowercase()?.contains(q) == true) ||
                (ch.effectiveLanguage?.lowercase()?.contains(q) == true) ||
                ch.effectiveGenres.any { it.lowercase().contains(q) } ||
                (ch.description?.lowercase()?.contains(q) == true)
        }

        return when (filters.sortOrder) {
            ChannelSortOrder.NAME_ASC -> filtered.sortedBy { it.name.lowercase() }
            ChannelSortOrder.NAME_DESC -> filtered.sortedByDescending { it.name.lowercase() }
            ChannelSortOrder.INDIA_FIRST -> filtered.sortedWith(
                compareByDescending<ChannelEntity> { it.isIndianChannel }
                    .thenByDescending { it.sourceCount }
                    .thenBy { it.name.lowercase() }
            )
            ChannelSortOrder.RECENTLY_WATCHED -> filtered.sortedByDescending { it.lastWatchedAtMs ?: 0L }
            ChannelSortOrder.QUALITY -> filtered.sortedBy {
                when (it.effectiveQuality) {
                    "UHD / 4K" -> 0
                    "FHD" -> 1
                    "HD" -> 2
                    "SD" -> 3
                    else -> 4
                }
            }
            ChannelSortOrder.MOST_SOURCES -> filtered.sortedWith(
                compareByDescending<ChannelEntity> { it.sourceCount }.thenBy { it.name.lowercase() }
            )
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

    fun hideChannel(channel: ChannelEntity) {
        viewModelScope.launch {
            channelRepository.setChannelHidden(channel.channelKey, true)
            if (_activePlayer.value?.channel?.channelKey == channel.channelKey) {
                closePlayer()
            }
            _lastHiddenChannel.value = channel
            if (_hiddenChannels.value.isNotEmpty()) {
                _hiddenChannels.value = channelRepository.loadAllHiddenChannelsPaged()
            }
        }
    }

    fun unhideChannel(channel: ChannelEntity) {
        viewModelScope.launch {
            channelRepository.setChannelHidden(channel.channelKey, false)
            _hiddenChannels.value = channelRepository.loadAllHiddenChannelsPaged()
            _statusMessage.value = "Restored ${channel.name}."
        }
    }

    fun unhideAllChannels() {
        viewModelScope.launch {
            channelRepository.unhideAllChannels()
            _hiddenChannels.value = emptyList()
            _statusMessage.value = "All hidden channels restored."
        }
    }

    fun loadHiddenChannels() {
        viewModelScope.launch {
            _hiddenChannels.value = channelRepository.loadAllHiddenChannelsPaged()
        }
    }

    fun deleteChannel(channel: ChannelEntity) {
        viewModelScope.launch {
            channelRepository.deleteChannel(channel.channelKey)
            if (_activePlayer.value?.channel?.channelKey == channel.channelKey) {
                closePlayer()
            }
            _hiddenChannels.value = channelRepository.loadAllHiddenChannelsPaged()
            _statusMessage.value = "Deleted ${channel.name} from your library."
        }
    }

    fun hideChannels(channels: List<ChannelEntity>) {
        if (channels.isEmpty()) return
        viewModelScope.launch {
            val keys = channels.map { it.channelKey }
            channelRepository.hideChannels(keys)
            if (_activePlayer.value?.channel?.channelKey in keys) {
                closePlayer()
            }
            _statusMessage.value = "Hidden ${channels.size} channel(s)."
        }
    }

    fun deleteChannels(channels: List<ChannelEntity>) {
        if (channels.isEmpty()) return
        viewModelScope.launch {
            val keys = channels.map { it.channelKey }
            channelRepository.deleteChannels(keys)
            if (_activePlayer.value?.channel?.channelKey in keys) {
                closePlayer()
            }
            _statusMessage.value = "Deleted ${channels.size} channel(s) from your library."
        }
    }

    fun deleteBouquet(bouquetKey: String, bouquetName: String) {
        viewModelScope.launch {
            val deletedCount = channelRepository.deleteBouquet(bouquetKey)
            if (_filterState.value.bouquetKey == bouquetKey) {
                clearFilters()
            }
            _statusMessage.value = if (deletedCount > 0) {
                "Deleted bouquet '$bouquetName' and $deletedCount exclusive channel(s)."
            } else {
                "Deleted bouquet '$bouquetName' (shared channels kept)."
            }
        }
    }

    fun deleteBouquets(bouquets: List<BouquetEntity>) {
        if (bouquets.isEmpty()) return
        viewModelScope.launch {
            val keys = bouquets.map { it.bouquetKey }
            val deletedChannels = channelRepository.deleteBouquets(keys)
            if (_filterState.value.bouquetKey in keys) {
                clearFilters()
            }
            _statusMessage.value = if (deletedChannels > 0) {
                "Deleted ${bouquets.size} bouquet(s) and $deletedChannels exclusive channel(s)."
            } else {
                "Deleted ${bouquets.size} bouquet(s) (shared channels kept)."
            }
        }
    }

    fun confirmClassification(
        channelKey: String,
        country: String?,
        language: String?,
        quality: String?,
        genres: List<String>? = null,
        name: String? = null
    ) {
        viewModelScope.launch {
            val cleanName = name?.trim()?.takeIf { it.isNotEmpty() }
            channelRepository.confirmClassification(channelKey, country, language, quality, genres, cleanName)
            _activePlayer.update { state ->
                if (state?.channel?.channelKey == channelKey) {
                    state.copy(
                        channel = state.channel.copy(
                            name = cleanName ?: state.channel.name,
                            userConfirmed = true,
                            userCountry = country,
                            userLanguage = language,
                            userQuality = quality,
                            userGenresCsv = genres?.joinToString("|")
                        )
                    )
                } else state
            }
            _statusMessage.value = "Channel saved and locked across refreshes."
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
        viewModelScope.launch { channelRepository.leaveUnclassified(channelKey) }
    }

    fun skipReview(channelKey: String) {
        viewModelScope.launch { channelRepository.skipReview(channelKey) }
    }

    fun mergeDuplicate(candidate: DuplicateCandidate) {
        viewModelScope.launch {
            channelRepository.mergeDuplicate(candidate.primary.channelKey, candidate.secondary.channelKey)
            _statusMessage.value = "Merged duplicate feed into ${candidate.primary.name}."
        }
    }

    fun dismissDuplicate(candidate: DuplicateCandidate) {
        viewModelScope.launch { channelRepository.dismissDuplicate(candidate.pairKey) }
    }

    // --- Built-in Player & Multi-Source On-Demand Stream Resolution ---

    fun openChannel(channel: ChannelEntity, playlist: List<ChannelEntity> = uiState.value.channels) {
        failoverJob?.cancel()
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
        failoverJob?.cancel()
        currentEpgJob?.cancel()
        _activePlayer.value = null
    }

    fun retryCurrentChannel() {
        failoverJob?.cancel()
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
        failoverJob?.cancel()
        _activePlayer.update { state ->
            if (state == null) return@update null
            val key = streamAttemptKey(stream)
            val updatedFailed = state.failedStreamKeys - key
            val updatedTried = updatedFailed + key
            val idx = state.playableStreams.indexOfFirst { streamAttemptKey(it) == key }.takeIf { it >= 0 } ?: 0
            state.copy(
                selectedStream = stream,
                resolutionError = null,
                allStreamsExhaustedError = null,
                isSwitchingStream = false,
                failedStreamKeys = updatedFailed,
                triedStreamKeys = updatedTried,
                tryingSourceMessage = formatStreamTryingLabel(
                    stream = stream,
                    position = idx + 1,
                    total = state.playableStreams.size.coerceAtLeast(1),
                    afterFailure = false
                )
            )
        }
    }

    fun onStreamStartedSuccessfully(channelKey: String, stream: StremioStream) {
        failoverJob?.cancel()
        _activePlayer.update { state ->
            if (state?.channel?.channelKey == channelKey) {
                state.copy(
                    isSwitchingStream = false,
                    tryingSourceMessage = null,
                    allStreamsExhaustedError = null
                )
            } else state
        }
        viewModelScope.launch { channelRepository.rememberWorkingStream(channelKey, stream) }
    }

    fun onResolutionDetected(channelKey: String, quality: String, resolution: String) {
        viewModelScope.launch { channelRepository.updateDetectedQuality(channelKey, quality, resolution) }
    }

    fun onStreamPlaybackFailed(channelKey: String, failedStream: StremioStream?, reason: String) {
        val current = _activePlayer.value ?: return
        if (current.channel.channelKey != channelKey) return

        val activeStream = current.selectedStream
        if (failedStream != null && activeStream != null &&
            streamAttemptKey(failedStream) != streamAttemptKey(activeStream)
        ) {
            // Stale error from a stream the user already switched away from
            return
        }

        val failedKey = (failedStream ?: activeStream)?.let { streamAttemptKey(it) }
        val updatedFailed = if (failedKey != null) current.failedStreamKeys + failedKey else current.failedStreamKeys
        val updatedTried = if (failedKey != null) current.triedStreamKeys + failedKey else current.triedStreamKeys
        val failedIdx = failedKey?.let { fk ->
            current.playableStreams.indexOfFirst { streamAttemptKey(it) == fk }.takeIf { it >= 0 }
        }
        val next = nextStreamAfterFailure(current.playableStreams, updatedTried, failedKey)

        if (next != null) {
            val nextIdx = current.playableStreams.indexOfFirst { streamAttemptKey(it) == streamAttemptKey(next) }
                .takeIf { it >= 0 } ?: 0
            val total = current.playableStreams.size
            val statusMsg = formatStreamTryingLabel(
                stream = next,
                position = nextIdx + 1,
                total = total,
                afterFailure = true,
                failedPosition = failedIdx?.plus(1)
            )
            _activePlayer.update { state ->
                if (state?.channel?.channelKey == channelKey) {
                    state.copy(
                        failedStreamKeys = updatedFailed,
                        triedStreamKeys = updatedTried,
                        isSwitchingStream = true,
                        tryingSourceMessage = statusMsg,
                        allStreamsExhaustedError = null
                    )
                } else state
            }
            failoverJob?.cancel()
            failoverJob = viewModelScope.launch {
                kotlinx.coroutines.delay(750)
                _activePlayer.update { state ->
                    if (state?.channel?.channelKey == channelKey) {
                        state.copy(
                            selectedStream = next,
                            triedStreamKeys = state.triedStreamKeys + streamAttemptKey(next),
                            isSwitchingStream = false,
                            tryingSourceMessage = formatStreamTryingLabel(
                                stream = next,
                                position = nextIdx + 1,
                                total = total,
                                afterFailure = false
                            ),
                            allStreamsExhaustedError = null
                        )
                    } else state
                }
            }
        } else {
            val total = current.playableStreams.size
            val exhaustedMsg = if (total > 1) {
                "Tried all $total stream sources for ${current.channel.name}, but none are working. Last error: $reason"
            } else {
                reason
            }
            _activePlayer.update { state ->
                if (state?.channel?.channelKey == channelKey) {
                    state.copy(
                        failedStreamKeys = updatedFailed,
                        triedStreamKeys = updatedTried,
                        isSwitchingStream = false,
                        tryingSourceMessage = null,
                        allStreamsExhaustedError = exhaustedMsg
                    )
                } else state
            }
            viewModelScope.launch { channelRepository.recordPlayFailure(channelKey, exhaustedMsg) }
        }
    }

    private fun resolveCurrentChannelStream(channel: ChannelEntity) {
        failoverJob?.cancel()
        viewModelScope.launch {
            _activePlayer.update { state ->
                if (state?.channel?.channelKey == channel.channelKey) {
                    state.copy(
                        isResolving = true,
                        resolutionError = null,
                        selectedStream = null,
                        triedStreamKeys = emptySet(),
                        failedStreamKeys = emptySet(),
                        isSwitchingStream = false,
                        tryingSourceMessage = null,
                        allStreamsExhaustedError = null
                    )
                } else state
            }

            when (val result = channelRepository.resolveStreams(channel)) {
                is StreamResolutionResult.Ready -> {
                    val preferred = result.preferredStream
                    val preferredKey = streamAttemptKey(preferred)
                    val preferredIdx = result.playableStreams.indexOfFirst { streamAttemptKey(it) == preferredKey }
                        .takeIf { it >= 0 } ?: 0
                    val tryingMsg = if (result.playableStreams.size > 1) {
                        formatStreamTryingLabel(
                            stream = preferred,
                            position = preferredIdx + 1,
                            total = result.playableStreams.size,
                            afterFailure = false
                        )
                    } else {
                        null
                    }
                    _activePlayer.update { state ->
                        if (state?.channel?.channelKey == channel.channelKey) {
                            state.copy(
                                isResolving = false,
                                playableStreams = result.playableStreams,
                                incompatibleStreams = result.incompatibleStreams,
                                selectedStream = preferred,
                                resolutionError = null,
                                triedStreamKeys = setOf(preferredKey),
                                failedStreamKeys = emptySet(),
                                isSwitchingStream = false,
                                tryingSourceMessage = tryingMsg,
                                allStreamsExhaustedError = null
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
                                resolutionError = result.message,
                                isSwitchingStream = false,
                                tryingSourceMessage = null,
                                allStreamsExhaustedError = null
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
                                resolutionError = result.message,
                                isSwitchingStream = false,
                                tryingSourceMessage = null,
                                allStreamsExhaustedError = null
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

    fun setOnlyTeluguHindiEnglish(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setOnlyTeluguHindiEnglish(enabled) }
    }

    fun resetAllAppData() {
        viewModelScope.launch {
            closePlayer()
            addonRepository.resetAllData()
            appPreferences.resetAll()
            _connectionState.value = ConnectionStepState.Idle
            _broadcastScanState.value = BroadcastScanState.Idle
            _filterState.value = ChannelFilterState()
            _searchQuery.value = ""
            _navigationState.value = NavigationState()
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
