package com.example.chatagent.app.navigation

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.chatagent.feature.chat.presentation.ChatScreen
import com.example.chatagent.feature.chat.presentation.ChatViewModel
import com.example.chatagent.feature.walking.presentation.ActiveWalkScreen
import com.example.chatagent.feature.walking.application.reconcileTodayColorPhotos
import androidx.activity.compose.BackHandler
import com.example.chatagent.feature.home.presentation.HomeScreen
import com.example.chatagent.feature.game.presentation.MergeGardenScreen
import com.example.chatagent.feature.game.presentation.MergeGardenViewModel
import com.example.chatagent.feature.game.data.HistoryWalkRewardSource
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.history.data.HistoryTrackLookup
import com.example.chatagent.feature.map.presentation.MapScreen
import com.example.chatagent.feature.history.presentation.HistoryScreen
import com.example.chatagent.feature.history.presentation.components.LocalHistoryTrackLookup
import com.example.chatagent.feature.settings.presentation.SettingsScreen
import com.example.chatagent.feature.settings.presentation.SettingsViewModel
import com.example.chatagent.feature.memory.presentation.MemoryManagementScreen
import com.example.chatagent.feature.walking.data.WalkTracker
import com.example.chatagent.feature.sharing.FriendSharingApi
import com.example.chatagent.feature.sharing.LiveWalkSharing
import com.example.chatagent.feature.walking.domain.DailyColorFind
import com.example.chatagent.feature.walking.presentation.rememberWalkingWeatherState
import com.example.chatagent.designsystem.components.rememberCurrentDateText
import com.example.chatagent.feature.walking.presentation.overlay.GlobalWalkOverlay
import kotlinx.coroutines.delay

/** Owns top-level navigation and wires feature entry points together. */
@Composable
internal fun AppNavHost(
    chatViewModel: ChatViewModel,
    settingsViewModel: SettingsViewModel,
    historyRepository: HistoryRepository,
    historyTrackLookup: HistoryTrackLookup,
    walkTracker: WalkTracker,
    friendSharing: FriendSharingApi,
    liveSharing: LiveWalkSharing,
    characterRepository: com.example.chatagent.capability.character.application.CharacterRepository,
    onStartAudioCapture: () -> Unit,
    onStopAudioCapture: () -> Unit
) {
    // One activity-scoped state owner survives tab changes and restores the existing game save.
    val gardenViewModel: MergeGardenViewModel = viewModel()
    LaunchedEffect(historyRepository, gardenViewModel) {
        gardenViewModel.collectWalkRewards(HistoryWalkRewardSource(historyRepository.records).walks)
    }
    val todayColor by DailyColorFind.color.collectAsState()
    val historyRecords by historyRepository.records.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val memoryViewModel: com.example.chatagent.feature.memory.presentation.MemoryManagementViewModel = viewModel(
        factory = com.example.chatagent.feature.memory.presentation.MemoryManagementViewModel.factory(chatViewModel.memoryRuntime))
    LaunchedEffect(context) {
        while (true) {
            DailyColorFind.refresh(context)
            delay(60_000L)
        }
    }
    LaunchedEffect(todayColor, historyRecords) {
        val color = todayColor ?: return@LaunchedEffect
        try {
            reconcileTodayColorPhotos(color, historyRepository)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            android.util.Log.w("TodayColorFind", "Could not reconcile today's photo", error)
        }
    }
    val walkState by walkTracker.state.collectAsState()
    val chatState by chatViewModel.uiState.collectAsState()
    val selectedCharacterId by characterRepository.selectedId.collectAsState()
    val selectedActorConfig = remember(selectedCharacterId) {
        com.example.chatagent.platform.rendering3d.scene.Actor3DConfig.forCharacter(selectedCharacterId)
    }
    var currentScreen by rememberSaveable { mutableStateOf(AppScreen.HOME) }
    val chatKeyboardVisible = (currentScreen == AppScreen.CHAT || currentScreen == AppScreen.HOME) &&
        WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var walkStartRequest by rememberSaveable { mutableLongStateOf(0L) }
    val dateString = rememberCurrentDateText()
    // Keep one weather owner while moving between Home and Game.
    val weather = if (currentScreen == AppScreen.HOME || currentScreen == AppScreen.CHAT || currentScreen == AppScreen.GAME) {
        rememberWalkingWeatherState(requestLocationPermission = true, requestPermissionOnEntry = false)
    } else null
    // Older entry points may still request WALKING; walking now stays on the garden home.
    LaunchedEffect(currentScreen) {
        if (currentScreen == AppScreen.WALKING) currentScreen = AppScreen.HOME
        if (currentScreen == AppScreen.GAME && !gardenViewModel.isPlaying) gardenViewModel.openGame()
        if (currentScreen == AppScreen.HOME && gardenViewModel.isPlaying) gardenViewModel.closeGame()
    }
    fun navigateTo(screen: AppScreen) {
        val destination = if (screen == AppScreen.WALKING) AppScreen.HOME else screen
        if (currentScreen == AppScreen.CHAT && destination != AppScreen.CHAT) {
            chatViewModel.queueConversationSummaryOnExit()
        }
        if (destination == AppScreen.GAME) gardenViewModel.openGame()
        else if (destination == AppScreen.HOME || destination == AppScreen.CHAT) gardenViewModel.closeGame()
        currentScreen = destination
    }

    BackHandler(currentScreen == AppScreen.STATUS) { navigateTo(AppScreen.SETTING) }

    CompositionLocalProvider(
        LocalHistoryTrackLookup provides historyTrackLookup,
        com.example.chatagent.platform.rendering3d.scene.LocalActor3DConfig provides selectedActorConfig
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                bottomBar = {
                    if (currentScreen != AppScreen.WALKING && !chatKeyboardVisible) {
                        AppBottomNavigationBar(currentScreen = currentScreen, onTabSelected = ::navigateTo)
                    }
                }
            ) { padding ->
                val bottomNavigationPadding = if (currentScreen == AppScreen.WALKING || chatKeyboardVisible) {
                    0.dp
                } else {
                    padding.calculateBottomPadding()
                }
                val screenPadding = PaddingValues(top = padding.calculateTopPadding())

                GardenTabHost(
                    viewModel = gardenViewModel,
                    selectedCharacterId = selectedCharacterId,
                    homeVisible = (currentScreen == AppScreen.HOME || currentScreen == AppScreen.WALKING) && !walkState.isTrackingActive,
                    chatVisible = currentScreen == AppScreen.CHAT,
                    responsePreparing = chatState.isGenerating,
                    bottomNavigationPadding = bottomNavigationPadding,
                    onStartWalk = { walkStartRequest++ },
                    onPlayGame = { navigateTo(AppScreen.GAME) },
                    modifier = Modifier.fillMaxSize().padding(screenPadding),
                ) { gardenBinding ->
                    Crossfade(
                        targetState = currentScreen,
                        label = "ScreenTransition",
                        modifier = Modifier.fillMaxSize()
                    ) { screen ->
                        when (screen) {
                            AppScreen.STATUS -> MemoryManagementScreen(
                                extractionModelFile = chatState.extractionModelFile,
                                conversationModelFile = chatState.activeModelFile,
                                engineBusy = chatState.isGenerating,
                                embeddingBusy = chatState.memoryInspector.embeddingBusy,
                                contextLabel = chatState.memoryInspector.context.activeEntities.joinToString { "${it.type.name} · ${it.label}" },
                                lastInjectedProfile = chatState.memoryInspector.lastInjectedProfile,
                                lastMemorySearchDebug = chatState.memoryInspector.lastMemorySearchDebug,
                                lastInjectedProfileSource = chatState.memoryInspector.lastInjectedProfileSource,
                                memoryViewModel = memoryViewModel,
                                bottomNavigationPadding = bottomNavigationPadding
                            )
                            AppScreen.HOME, AppScreen.WALKING -> androidx.compose.runtime.key(selectedCharacterId) {
                                if (walkState.isTrackingActive) {
                                    ActiveWalkScreen(
                                        historyRepository = historyRepository,
                                        walkTracker = walkTracker,
                                        friendSharing = friendSharing,
                                        liveSharing = liveSharing,
                                        dateString = dateString,
                                        weather = weather?.weather,
                                        isWeatherLoading = weather?.isLoading ?: false,
                                        weatherStatusMessage = weather?.statusMessage.orEmpty(),
                                    )
                                } else HomeScreen(
                                    gardenBinding = gardenBinding,
                                    historyRepository = historyRepository,
                                    bottomNavigationPadding = bottomNavigationPadding,
                                    viewModel = gardenViewModel,
                                    onStartWalk = { walkStartRequest++ },
                                    onPlayGame = { navigateTo(AppScreen.GAME) },
                                    selectedCharacterId = selectedCharacterId,
                                    onChooseCharacter = characterRepository::choose,
                                    dateString = dateString,
                                    weatherText = weather?.displayText.orEmpty(),
                                    onRefreshWeather = { weather?.refresh() }
                                )
                            }
                            AppScreen.CHAT -> {
                                ChatScreen(
                                    characterHeadPosition = gardenBinding.characterHead,
                                    viewModel = chatViewModel,
                                    bottomNavigationPadding = bottomNavigationPadding,
                                )
                            }
                            AppScreen.HISTORY -> HistoryScreen(
                                historyRepository = historyRepository,
                                friendSharing = friendSharing,
                                onChatWithHistory = { historyId ->
                                    if (chatViewModel.selectHistory(historyId)) navigateTo(AppScreen.CHAT)
                                },
                                bottomNavigationPadding = bottomNavigationPadding
                            )
                            AppScreen.MAP -> MapScreen(
                                historyRepository = historyRepository,
                                walkTracker = walkTracker,
                                bottomNavigationPadding = bottomNavigationPadding
                            )
                            AppScreen.GAME -> androidx.compose.runtime.key(selectedCharacterId) { MergeGardenScreen(
                                onReturnHome = { navigateTo(AppScreen.HOME) },
                                bottomNavigationPadding = bottomNavigationPadding,
                                viewModel = gardenViewModel,
                                selectedCharacterId = selectedCharacterId,
                                onChooseCharacter = characterRepository::choose,
                            ) }
                            AppScreen.SETTING -> SettingsScreen(
                                viewModel = settingsViewModel,
                                chatViewModel = chatViewModel,
                                onOpenStatus = { navigateTo(AppScreen.STATUS) },
                                bottomNavigationPadding = bottomNavigationPadding
                            )
                        }
                    }
                }
            }

            GlobalWalkOverlay(
                historyRepository = historyRepository,
                walkTracker = walkTracker,
                currentScreen = currentScreen,
                onNavigateToTab = ::navigateTo,
                onPrepareForWalk = chatViewModel::prepareForWalk,
                onStartAudioCapture = onStartAudioCapture,
                onStopAudioCapture = onStopAudioCapture,
                startWalkRequest = walkStartRequest
            )
        }
    }
}
