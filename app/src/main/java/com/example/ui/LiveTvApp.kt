package com.example.ui

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.BlurredGlassBackground
import com.example.ui.theme.GlassChromeSurface
import com.example.data.db.ChannelEntity
import com.example.player.CastManager
import com.example.ui.components.CastDialog
import com.example.ui.components.ChannelActionsDialog
import com.example.ui.components.DeleteChannelConfirmDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.GlassPanel
import com.example.ui.components.HiddenChannelsDialog
import com.example.ui.components.LocalIsTv
import com.example.ui.components.MobileBottomNavBar
import com.example.ui.components.MobileDrawerContent
import com.example.ui.components.TvNavigationRail
import com.example.ui.screens.AddonConnectionForm
import com.example.ui.screens.AddonsScreen
import com.example.ui.screens.BouquetsScreen
import com.example.ui.screens.ChannelClassificationDialog
import com.example.ui.screens.DimensionKind
import com.example.ui.screens.DimensionsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LiveTvScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.ReviewCenterScreen
import com.example.ui.screens.SettingsScreen
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveTvApp(
    viewModel: LiveTvViewModel,
    okHttpClient: OkHttpClient
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val filters by viewModel.filterState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val activePlayer by viewModel.activePlayer.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val refreshingAddonId by viewModel.refreshingAddonId.collectAsStateWithLifecycle()
    val showAddAddonDialog by viewModel.showAddAddonDialog.collectAsStateWithLifecycle()
    val broadcastScanState by viewModel.broadcastScanState.collectAsStateWithLifecycle()
    val hiddenChannels by viewModel.hiddenChannels.collectAsStateWithLifecycle()
    val lastHiddenChannel by viewModel.lastHiddenChannel.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val navState by viewModel.navigationState.collectAsStateWithLifecycle()
    val currentDestination = navState.currentDestination
    var editingChannel by remember { mutableStateOf<ChannelEntity?>(null) }
    var actionTargetChannel by remember { mutableStateOf<ChannelEntity?>(null) }
    var deleteConfirmChannel by remember { mutableStateOf<ChannelEntity?>(null) }
    var showHiddenChannelsDialog by remember { mutableStateOf(false) }
    var showCastDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val isTvDevice = remember(context) {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    }
    val castManager = remember(context, isTvDevice) {
        if (isTvDevice) null else CastManager(context)
    }
    DisposableEffect(castManager) {
        onDispose { castManager?.release() }
    }
    val castState = castManager?.state?.collectAsStateWithLifecycle()?.value
        ?: com.example.player.CastUiState()

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    LaunchedEffect(lastHiddenChannel) {
        val hidden = lastHiddenChannel ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = "Hidden ${hidden.name}",
            actionLabel = "Undo",
            duration = SnackbarDuration.Short
        )
        if (result == SnackbarResult.ActionPerformed) {
            viewModel.unhideChannel(hidden)
        }
        viewModel.clearLastHiddenChannel()
    }

    // Loading gate before Room/DataStore emit first state
    if (!state.isInitialLoaded) {
        BlurredGlassBackground(isTv = isTvDevice) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.Center)
            )
        }
        return
    }

    // Graceful recovery UI if local DB or DataStore encountered an unexpected error on startup
    val loadError = state.loadError
    if (loadError != null) {
        BlurredGlassBackground(isTv = isTvDevice) {
            EmptyStateView(
                title = "Unable to load library",
                message = loadError,
                icon = Icons.Rounded.ErrorOutline,
                actionLabel = "Reset Local Data",
                onAction = { viewModel.resetAllAppData() }
            )
        }
        return
    }

    // Full-screen built-in Media3 ExoPlayer overlays everything when a channel is active
    val playerSnapshot = activePlayer
    if (playerSnapshot != null) {
        CompositionLocalProvider(LocalIsTv provides isTvDevice) {
            PlayerScreen(
                playerState = playerSnapshot,
                okHttpClient = okHttpClient,
                aspectRatioMode = state.preferences.aspectRatioMode,
                onAspectRatioChange = { viewModel.setAspectRatio(it) },
                onToggleFavourite = { viewModel.toggleFavourite(it) },
                onSwitchChannel = { viewModel.switchChannel(it) },
                onSelectChannel = { viewModel.openChannel(it, playerSnapshot.playlist) },
                onSelectStream = { viewModel.selectStream(it) },
                onRetry = { viewModel.retryCurrentChannel() },
                onResolutionDetected = { key, q, res -> viewModel.onResolutionDetected(key, q, res) },
                onStreamStartedSuccessfully = { key, stream -> viewModel.onStreamStartedSuccessfully(key, stream) },
                onStreamFailed = { key, stream, reason -> viewModel.onStreamPlaybackFailed(key, stream, reason) },
                onEditClassification = { editingChannel = it },
                onChannelOptions = { actionTargetChannel = it },
                castManager = castManager,
                castState = castState,
                onOpenCastDialog = { showCastDialog = true },
                onClose = { viewModel.closePlayer() }
            )
            if (showCastDialog && castManager != null) {
                CastDialog(
                    castManager = castManager,
                    castState = castState,
                    currentChannel = playerSnapshot.channel,
                    currentStream = playerSnapshot.selectedStream,
                    onDismiss = { showCastDialog = false }
                )
            }
        }
        editingChannel?.let { ch ->
            ChannelClassificationDialog(
                channel = ch,
                onDismiss = { editingChannel = null },
                onSave = { name, c, l, q, g ->
                    viewModel.confirmClassification(ch.channelKey, c, l, q, g, name)
                    editingChannel = null
                }
            )
        }
        actionTargetChannel?.let { ch ->
            ChannelActionsDialog(
                channel = ch,
                showPlayAction = false,
                onDismiss = { actionTargetChannel = null },
                onToggleFavourite = { viewModel.toggleFavourite(ch) },
                onEdit = { editingChannel = ch },
                onHide = { viewModel.hideChannel(ch) },
                onDelete = { deleteConfirmChannel = ch }
            )
        }
        deleteConfirmChannel?.let { ch ->
            DeleteChannelConfirmDialog(
                channel = ch,
                onDismiss = { deleteConfirmChannel = null },
                onHideInstead = {
                    deleteConfirmChannel = null
                    viewModel.hideChannel(ch)
                },
                onConfirmDelete = {
                    deleteConfirmChannel = null
                    viewModel.deleteChannel(ch)
                }
            )
        }
        return
    }

    // First-launch onboarding when no add-ons are connected yet
    if (state.addons.isEmpty()) {
        BlurredGlassBackground(isTv = isTvDevice) {
            OnboardingScreen(
                connectionState = connectionState,
                onConnect = { viewModel.validateAddonUrl(it) },
                onImport = { report, name -> viewModel.importValidatedAddon(report, name) },
                onResetConnection = { viewModel.resetConnectionState() }
            )
        }
        return
    }

    // Back pops the actual previous screen (and its filters/search) from the backstack
    BackHandler(enabled = navState.canGoBack) {
        viewModel.navigateBack()
    }

    CompositionLocalProvider(LocalIsTv provides isTvDevice) {
    BlurredGlassBackground(isTv = isTvDevice) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize()
    ) {
        val useSideRail = isTvDevice || maxWidth >= 780.dp
        val drawerState = rememberDrawerState(DrawerValue.Closed)

        val renderDestination: @Composable (AppDestination) -> Unit = { dest ->
                when (dest) {
                    AppDestination.HOME -> HomeScreen(
                        state = state,
                        onPlayChannel = { ch, list -> viewModel.openChannel(ch, list) },
                        onToggleFavourite = { viewModel.toggleFavourite(it) },
                        onChannelLongClick = { actionTargetChannel = it },
                        onNavigate = { viewModel.navigateTo(it) },
                        onFilterCountry = { country ->
                            viewModel.navigateTo(
                                AppDestination.LIVE_TV,
                                nextFilters = ChannelFilterState(
                                    country = country,
                                    includeUnknown = state.preferences.includeUnknownInFilters
                                )
                            )
                        },
                        onFilterLanguage = { lang ->
                            viewModel.navigateTo(
                                AppDestination.LIVE_TV,
                                nextFilters = ChannelFilterState(
                                    language = lang,
                                    includeUnknown = state.preferences.includeUnknownInFilters
                                )
                            )
                        },
                        onFilterGenre = { genre ->
                            viewModel.navigateTo(
                                AppDestination.LIVE_TV,
                                nextFilters = ChannelFilterState(
                                    genre = genre,
                                    includeUnknown = state.preferences.includeUnknownInFilters
                                )
                            )
                        },
                        onFilterQuality = { q ->
                            viewModel.navigateTo(
                                AppDestination.LIVE_TV,
                                nextFilters = ChannelFilterState(
                                    quality = q,
                                    includeUnknown = state.preferences.includeUnknownInFilters
                                )
                            )
                        },
                        onClearRecent = { viewModel.clearRecentlyWatched() },
                        onOpenBouquet = { key, label ->
                            viewModel.navigateTo(
                                AppDestination.LIVE_TV,
                                nextFilters = ChannelFilterState(
                                    bouquetKey = key,
                                    bouquetLabel = label,
                                    includeUnknown = state.preferences.includeUnknownInFilters
                                )
                            )
                        },
                        onAddAddon = { viewModel.navigateTo(AppDestination.ADDONS) }
                    )

                    AppDestination.BOUQUETS -> BouquetsScreen(
                        bouquets = state.bouquets,
                        selectedBouquetKey = filters.bouquetKey,
                        onSelectBouquet = { bouquet ->
                            viewModel.navigateTo(
                                AppDestination.LIVE_TV,
                                nextFilters = ChannelFilterState(
                                    bouquetKey = bouquet.bouquetKey,
                                    bouquetLabel = bouquet.displayName,
                                    includeUnknown = state.preferences.includeUnknownInFilters
                                )
                            )
                        },
                        onDeleteBouquet = { bouquet ->
                            viewModel.deleteBouquet(bouquet.bouquetKey, bouquet.displayName)
                        },
                        onDeleteBouquets = { selected ->
                            viewModel.deleteBouquets(selected)
                        }
                    )

                    AppDestination.LIVE_TV -> {
                        val filtered = remember(state.channels, filters, searchQuery, state.bouquetChannelKeys) {
                            viewModel.filterChannels(state.channels, filters, searchQuery, state.bouquetChannelKeys)
                        }
                        LiveTvScreen(
                            title = filters.bouquetLabel ?: "All Channels",
                            state = state,
                            channels = filtered,
                            filters = filters,
                            searchQuery = searchQuery,
                            onSearchChange = { viewModel.setSearchQuery(it) },
                            onUpdateFilters = { viewModel.updateFilters(it) },
                            onClearFilters = { viewModel.clearFilters() },
                            onPlayChannel = { ch, list -> viewModel.openChannel(ch, list) },
                            onToggleFavourite = { viewModel.toggleFavourite(it) },
                            onChannelLongClick = { actionTargetChannel = it },
                            onHideChannels = { viewModel.hideChannels(it) },
                            onDeleteChannels = { viewModel.deleteChannels(it) },
                            onDeleteCurrentBouquet = { bKey, bLabel ->
                                viewModel.deleteBouquet(bKey, bLabel)
                                viewModel.replaceDestination(AppDestination.BOUQUETS, clearFilters = true)
                            }
                        )
                    }

                    AppDestination.COUNTRIES -> DimensionsScreen(
                        kind = DimensionKind.COUNTRY,
                        entries = state.countryCounts,
                        onSelectEntry = { country ->
                            viewModel.navigateTo(
                                AppDestination.LIVE_TV,
                                nextFilters = ChannelFilterState(
                                    country = country,
                                    includeUnknown = state.preferences.includeUnknownInFilters
                                )
                            )
                        }
                    )

                    AppDestination.LANGUAGES -> DimensionsScreen(
                        kind = DimensionKind.LANGUAGE,
                        entries = state.languageCounts,
                        onSelectEntry = { lang ->
                            viewModel.navigateTo(
                                AppDestination.LIVE_TV,
                                nextFilters = ChannelFilterState(
                                    language = lang,
                                    includeUnknown = state.preferences.includeUnknownInFilters
                                )
                            )
                        }
                    )

                    AppDestination.CATEGORIES -> DimensionsScreen(
                        kind = DimensionKind.CATEGORY,
                        entries = state.genreCounts,
                        onSelectEntry = { genre ->
                            viewModel.navigateTo(
                                AppDestination.LIVE_TV,
                                nextFilters = ChannelFilterState(
                                    genre = genre,
                                    includeUnknown = state.preferences.includeUnknownInFilters
                                )
                            )
                        }
                    )

                    AppDestination.FAVOURITES -> {
                        val filtered = remember(state.favourites, filters, searchQuery, state.bouquetChannelKeys) {
                            viewModel.filterChannels(state.favourites, filters, searchQuery, state.bouquetChannelKeys)
                        }
                        LiveTvScreen(
                            title = "Favourites",
                            state = state,
                            channels = filtered,
                            filters = filters,
                            searchQuery = searchQuery,
                            onSearchChange = { viewModel.setSearchQuery(it) },
                            onUpdateFilters = { viewModel.updateFilters(it) },
                            onClearFilters = { viewModel.clearFilters() },
                            onPlayChannel = { ch, list -> viewModel.openChannel(ch, list) },
                            onToggleFavourite = { viewModel.toggleFavourite(it) },
                            onChannelLongClick = { actionTargetChannel = it },
                            onHideChannels = { viewModel.hideChannels(it) },
                            onDeleteChannels = { viewModel.deleteChannels(it) },
                            showSearchAndFilters = state.favourites.isNotEmpty(),
                            emptyTitle = "No favourite channels yet",
                            emptyMessage = "Tap the heart icon on any channel card or inside the player to pin it here."
                        )
                    }

                    AppDestination.SEARCH -> {
                        val filtered = remember(state.channels, filters, searchQuery, state.bouquetChannelKeys) {
                            viewModel.filterChannels(state.channels, filters, searchQuery, state.bouquetChannelKeys)
                        }
                        LiveTvScreen(
                            title = "Search Results",
                            state = state,
                            channels = filtered,
                            filters = filters,
                            searchQuery = searchQuery,
                            onSearchChange = { viewModel.setSearchQuery(it) },
                            onUpdateFilters = { viewModel.updateFilters(it) },
                            onClearFilters = { viewModel.clearFilters() },
                            onPlayChannel = { ch, list -> viewModel.openChannel(ch, list) },
                            onToggleFavourite = { viewModel.toggleFavourite(it) },
                            onChannelLongClick = { actionTargetChannel = it },
                            onHideChannels = { viewModel.hideChannels(it) },
                            onDeleteChannels = { viewModel.deleteChannels(it) }
                        )
                    }

                    AppDestination.REVIEW -> ReviewCenterScreen(
                        reviewChannels = state.reviewRequiredChannels,
                        duplicateCandidates = state.duplicateCandidates,
                        scanState = broadcastScanState,
                        onRunBroadcastScan = { viewModel.runBroadcastMappingScan() },
                        onConsolidateDuplicates = { viewModel.consolidateChannelsNow() },
                        onConfirm = { key, c, l, q, g, name -> viewModel.confirmClassification(key, c, l, q, g, name) },
                        onBulkConfirm = { viewModel.bulkConfirmChannels(it) },
                        onLeaveUnclassified = { viewModel.leaveUnclassified(it) },
                        onSkip = { viewModel.skipReview(it) },
                        onMergeDuplicate = { viewModel.mergeDuplicate(it) },
                        onDismissDuplicate = { viewModel.dismissDuplicate(it) },
                        onPlayChannel = { viewModel.openChannel(it, state.reviewRequiredChannels) }
                    )

                    AppDestination.ADDONS -> AddonsScreen(
                        addons = state.addons,
                        removedCandidates = state.removedCandidates,
                        refreshingAddonId = refreshingAddonId,
                        onAddAddon = { viewModel.openAddAddonDialog() },
                        onRefreshAddon = { viewModel.refreshAddon(it) },
                        onRemoveAddon = { viewModel.removeAddon(it) },
                        onKeepRemoved = { viewModel.keepRemovedChannels(it) },
                        onDeleteRemoved = { viewModel.deleteAllRemovedChannels() }
                    )

                    AppDestination.SETTINGS -> SettingsScreen(
                        preferences = state.preferences,
                        addonCount = state.addons.size,
                        bouquetCount = state.bouquets.size,
                        channelCount = state.channels.size,
                        reviewCount = state.reviewRequiredChannels.size,
                        hiddenCount = state.hiddenCount,
                        scanState = broadcastScanState,
                        onManageAddons = { viewModel.navigateTo(AppDestination.ADDONS) },
                        onOpenBouquets = { viewModel.navigateTo(AppDestination.BOUQUETS) },
                        onRefreshAll = { viewModel.refreshAllAddons() },
                        onRunBroadcastScan = { viewModel.runBroadcastMappingScan() },
                        onConsolidateDuplicates = { viewModel.consolidateChannelsNow() },
                        onOpenReviewCenter = { viewModel.navigateTo(AppDestination.REVIEW) },
                        onOpenHiddenChannels = {
                            viewModel.loadHiddenChannels()
                            showHiddenChannelsDialog = true
                        },
                        onDefaultQualityChange = { viewModel.setDefaultQuality(it) },
                        onAspectRatioChange = { viewModel.setAspectRatio(it) },
                        onAutoPlayNextChange = { viewModel.setAutoPlayNext(it) },
                        onRememberLastChange = { viewModel.setRememberLastChannel(it) },
                        onIncludeUnknownChange = { viewModel.setIncludeUnknownInFilters(it) },
                        onAutoEnrichChange = { viewModel.setAutoEnrichMetadata(it) },
                        onConfirmMediumChange = { viewModel.setConfirmMediumConfidence(it) },
                        onOnlyAllowedLanguagesChange = { viewModel.setOnlyTeluguHindiEnglish(it) },
                        onClearRecent = { viewModel.clearRecentlyWatched() },
                        onCacheCleared = {
                            scope.launch { snackbarHostState.showSnackbar("Image cache cleared.") }
                        },
                        onResetAllData = { viewModel.resetAllAppData() }
                    )
                }
        }

        val mainContent: @Composable () -> Unit = {
            if (isTvDevice) {
                // Skip cross-fade animation on TV so switching tabs doesn't render two grids at once
                Box(modifier = Modifier.fillMaxSize()) {
                    renderDestination(currentDestination)
                }
            } else {
                AnimatedContent(
                    targetState = currentDestination,
                    label = "destinationTransition",
                    modifier = Modifier.fillMaxSize()
                ) { dest ->
                    renderDestination(dest)
                }
            }
        }

        if (useSideRail) {
            Row(modifier = Modifier.fillMaxSize()) {
                TvNavigationRail(
                    current = currentDestination,
                    reviewCount = state.reviewRequiredChannels.size,
                    onSelect = { viewModel.navigateTo(it) }
                )
                Scaffold(
                    modifier = Modifier.weight(1f),
                    containerColor = Color.Transparent,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 24.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (navState.canGoBack) {
                                IconButton(
                                    onClick = { viewModel.navigateBack() },
                                    modifier = Modifier
                                        .padding(end = 4.dp)
                                        .testTag("topbar_back_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Go back",
                                        tint = MaterialTheme.colorScheme.onBackground
                                    )
                                }
                            }
                            Text(
                                text = currentDestination.label,
                                style = MaterialTheme.typography.headlineLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { viewModel.refreshAllAddons() },
                                enabled = refreshingAddonId == null
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Refresh add-ons",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                ) { padding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .navigationBarsPadding()
                    ) {
                        mainContent()
                    }
                }
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    MobileDrawerContent(
                        current = currentDestination,
                        reviewCount = state.reviewRequiredChannels.size,
                        onSelect = { dest ->
                            viewModel.navigateTo(dest)
                            scope.launch { drawerState.close() }
                        }
                    )
                }
            ) {
                Scaffold(
                    containerColor = Color.Transparent,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
                        TopAppBar(
                            title = {
                                Text(
                                    text = if (currentDestination == AppDestination.HOME) "Live TV" else currentDestination.label,
                                    style = MaterialTheme.typography.titleLarge
                                )
                            },
                            navigationIcon = {
                                val showBackInsteadOfMenu = navState.canGoBack && (
                                    filters.activeFilterCount > 0 && currentDestination == AppDestination.LIVE_TV ||
                                        currentDestination !in setOf(
                                            AppDestination.HOME,
                                            AppDestination.LIVE_TV,
                                            AppDestination.BOUQUETS,
                                            AppDestination.FAVOURITES
                                        )
                                    )
                                if (showBackInsteadOfMenu) {
                                    IconButton(
                                        onClick = { viewModel.navigateBack() },
                                        modifier = Modifier.testTag("topbar_back_button")
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Go back")
                                    }
                                } else {
                                    IconButton(
                                        onClick = { scope.launch { drawerState.open() } },
                                        modifier = Modifier.testTag("menu_drawer_button")
                                    ) {
                                        Icon(Icons.Rounded.Menu, contentDescription = "Open navigation menu")
                                    }
                                }
                            },
                            actions = {
                                if (!isTvDevice && castManager != null) {
                                    IconButton(
                                        onClick = { showCastDialog = true },
                                        modifier = Modifier.testTag("topbar_cast_button")
                                    ) {
                                        Icon(
                                            imageVector = if (castState.isConnected) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                                            contentDescription = if (castState.isConnected) "Cast connected to TV" else "Cast to TV",
                                            tint = if (castState.isConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (state.reviewRequiredChannels.isNotEmpty() && currentDestination != AppDestination.REVIEW) {
                                    IconButton(
                                        onClick = { viewModel.navigateTo(AppDestination.REVIEW) },
                                        modifier = Modifier.testTag("topbar_review_button")
                                    ) {
                                        Icon(
                                            Icons.Rounded.RateReview,
                                            contentDescription = "Review required",
                                            tint = MaterialTheme.colorScheme.tertiary
                                        )
                                    }
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = GlassChromeSurface,
                                titleContentColor = MaterialTheme.colorScheme.onBackground
                            )
                        )
                    },
                    bottomBar = {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(GlassChromeSurface)
                                .navigationBarsPadding()
                        ) {
                            MobileBottomNavBar(
                                current = currentDestination,
                                onSelect = { viewModel.navigateTo(it) }
                            )
                        }
                    }
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        mainContent()
                    }
                }
            }
        }
    }

    // Add additional Stremio add-on modal
    if (showAddAddonDialog) {
        Dialog(
            onDismissRequest = { viewModel.closeAddAddonDialog() },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            GlassPanel(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .padding(16.dp),
                shape = RoundedCornerShape(22.dp)
            ) {
                AddonConnectionForm(
                    connectionState = connectionState,
                    onConnect = { viewModel.validateAddonUrl(it) },
                    onImport = { report, name -> viewModel.importValidatedAddon(report, name) },
                    onResetConnection = { viewModel.resetConnectionState() },
                    onDismiss = { viewModel.closeAddAddonDialog() },
                    modifier = Modifier.padding(20.dp)
                )
            }
        }
    }

    actionTargetChannel?.let { ch ->
        ChannelActionsDialog(
            channel = ch,
            showPlayAction = true,
            onDismiss = { actionTargetChannel = null },
            onPlay = { viewModel.openChannel(ch, state.channels) },
            onToggleFavourite = { viewModel.toggleFavourite(ch) },
            onEdit = { editingChannel = ch },
            onHide = { viewModel.hideChannel(ch) },
            onDelete = { deleteConfirmChannel = ch }
        )
    }

    editingChannel?.let { ch ->
        ChannelClassificationDialog(
            channel = ch,
            onDismiss = { editingChannel = null },
            onSave = { name, c, l, q, g ->
                viewModel.confirmClassification(ch.channelKey, c, l, q, g, name)
                editingChannel = null
            }
        )
    }

    deleteConfirmChannel?.let { ch ->
        DeleteChannelConfirmDialog(
            channel = ch,
            onDismiss = { deleteConfirmChannel = null },
            onHideInstead = {
                deleteConfirmChannel = null
                viewModel.hideChannel(ch)
            },
            onConfirmDelete = {
                deleteConfirmChannel = null
                viewModel.deleteChannel(ch)
            }
        )
    }

    if (showHiddenChannelsDialog) {
        HiddenChannelsDialog(
            channels = hiddenChannels,
            onDismiss = { showHiddenChannelsDialog = false },
            onUnhide = { viewModel.unhideChannel(it) },
            onDelete = { viewModel.deleteChannel(it) },
            onUnhideAll = {
                viewModel.unhideAllChannels()
                showHiddenChannelsDialog = false
            }
        )
    }

    if (showCastDialog && castManager != null) {
        CastDialog(
            castManager = castManager,
            castState = castState,
            currentChannel = null,
            currentStream = null,
            onDismiss = { showCastDialog = false }
        )
    }
    }
    }
}
