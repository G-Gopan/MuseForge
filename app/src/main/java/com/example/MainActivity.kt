package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.MuseForgeAiService
import com.example.audio.SynthAudioEngine
import com.example.auth.AuthScreen
import com.example.auth.authStateFlow
import com.example.auth.signOutUser
import com.example.data.MuseForgeRepository
import com.example.firebase.configureAppCheck
import com.example.model.UiState
import com.example.ui.StudioNavEvent
import com.example.ui.StudioViewModel
import com.example.ui.components.AiTaskBanner
import com.example.ui.components.MuseForgeBottomChrome
import com.example.ui.components.MuseForgeRoutes
import com.example.ui.components.MuseForgeTopBar
import com.example.ui.screens.CreateScreen
import com.example.ui.screens.ExportMp3BottomSheet
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.LyricsScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.ResultsScreen
import com.example.ui.theme.MuseForgeTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureAppCheck(this, intent)
        setContent {
            MuseForgeTheme {
                MuseForgeApp()
            }
        }
    }
}

@Composable
fun MuseForgeApp() {
    val authUser by Firebase.auth.authStateFlow().collectAsStateWithLifecycle(
        initialValue = Firebase.auth.currentUser
    )

    val user = authUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {})
        return
    }

    key(user.uid) {
        val context = LocalContext.current
        val appContext = context.applicationContext
        val scope = rememberCoroutineScope()
        val credentialManager = remember(context) { CredentialManager.create(context) }

        val viewModel: StudioViewModel = viewModel(
            key = user.uid,
            factory = viewModelFactory {
                initializer {
                    val dbId = appContext.getString(R.string.firestore_database_id)
                    val db = FirebaseFirestore.getInstance(dbId)
                    val repo = MuseForgeRepository(db, Firebase.auth)
                    val aiService = MuseForgeAiService()
                    val audioEngine = SynthAudioEngine()
                    StudioViewModel(
                        repository = repo,
                        aiService = aiService,
                        audioEngine = audioEngine,
                        currentUserId = user.uid
                    )
                }
            }
        )

        val navController = rememberNavController()
        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = navBackStackEntry?.destination?.route ?: MuseForgeRoutes.CREATE

        val studioUserState by viewModel.studioUserState.collectAsStateWithLifecycle()
        val tracksState by viewModel.tracksState.collectAsStateWithLifecycle()
        val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
        val createForm by viewModel.createForm.collectAsStateWithLifecycle()
        val lyricState by viewModel.lyricState.collectAsStateWithLifecycle()
        val aiTaskState by viewModel.aiTaskState.collectAsStateWithLifecycle()
        val latestTakes by viewModel.latestGeneratedTakes.collectAsStateWithLifecycle()
        val lastPrompt by viewModel.lastGenerationPrompt.collectAsStateWithLifecycle()
        val searchQuery by viewModel.librarySearch.collectAsStateWithLifecycle()
        val activeFilter by viewModel.libraryFilter.collectAsStateWithLifecycle()
        val filteredTracks by viewModel.filteredLibraryTracks.collectAsStateWithLifecycle()
        val exportTargetTrack by viewModel.exportTargetTrack.collectAsStateWithLifecycle()
        val isExporting by viewModel.isExporting.collectAsStateWithLifecycle()
        val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

        val snackbarHostState = remember { SnackbarHostState() }

        LaunchedEffect(statusBanner) {
            val message = statusBanner
            if (!message.isNullOrBlank()) {
                snackbarHostState.showSnackbar(message)
                viewModel.clearBanner()
            }
        }

        LaunchedEffect(viewModel) {
            viewModel.navEvents.collect { event ->
                when (event) {
                    StudioNavEvent.OpenResults -> {
                        navController.navigate(MuseForgeRoutes.RESULTS) {
                            launchSingleTop = true
                        }
                    }
                    StudioNavEvent.OpenCreateWithLyrics -> {
                        navController.navigate(MuseForgeRoutes.CREATE) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                    is StudioNavEvent.OpenPlayer -> {
                        navController.navigate(MuseForgeRoutes.PLAYER) {
                            launchSingleTop = true
                        }
                    }
                }
            }
        }

        val navigateTab: (String) -> Unit = { route ->
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }

        val topBarTitle = when (currentRoute) {
            MuseForgeRoutes.CREATE -> "Create"
            MuseForgeRoutes.LYRICS -> "Lyrics"
            MuseForgeRoutes.LIBRARY -> "Library & Mp3 Export"
            MuseForgeRoutes.PROFILE -> "Studio Profile"
            MuseForgeRoutes.RESULTS -> "Generation Results & Track Variations"
            MuseForgeRoutes.PLAYER -> "Full Screen Audio Player & Synced Lyrics"
            else -> "MuseForge"
        }

        val showBackInTopBar = currentRoute == MuseForgeRoutes.RESULTS || currentRoute == MuseForgeRoutes.PLAYER
        val showBottomChrome = currentRoute != MuseForgeRoutes.PLAYER

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                MuseForgeTopBar(
                    title = topBarTitle,
                    showBack = showBackInTopBar,
                    onBackClick = { navController.popBackStack() },
                    onProfileClick = { navigateTab(MuseForgeRoutes.PROFILE) }
                )
            },
            bottomBar = {
                if (showBottomChrome) {
                    MuseForgeBottomChrome(
                        playbackState = playbackState,
                        currentRoute = currentRoute,
                        onNavigateTab = navigateTab,
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onOpenPlayer = {
                            navController.navigate(MuseForgeRoutes.PLAYER) {
                                launchSingleTop = true
                            }
                        }
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    AiTaskBanner(
                        aiTaskState = aiTaskState,
                        onDismissError = viewModel::clearAiError
                    )

                    NavHost(
                        navController = navController,
                        startDestination = MuseForgeRoutes.CREATE,
                        modifier = Modifier.weight(1f)
                    ) {
                        composable(MuseForgeRoutes.CREATE) {
                            val credits = (studioUserState as? UiState.Success)?.data?.credits ?: 240L
                            CreateScreen(
                                formState = createForm,
                                credits = credits,
                                aiTaskState = aiTaskState,
                                onToggleMode = viewModel::setCustomMode,
                                onPromptChange = viewModel::updatePrompt,
                                onCustomLyricsChange = viewModel::updateCustomLyrics,
                                onInspireClick = viewModel::inspireMe,
                                onInstrumentalToggle = viewModel::setInstrumentalOnly,
                                onSelectGenre = viewModel::selectGenre,
                                onSelectVocalStyle = viewModel::selectVocalStyle,
                                onTempoChange = viewModel::setTempoBpm,
                                onGenerateClick = viewModel::generateMusic
                            )
                        }

                        composable(MuseForgeRoutes.LYRICS) {
                            LyricsScreen(
                                lyricState = lyricState,
                                aiTaskState = aiTaskState,
                                onTopicChange = viewModel::updateLyricTopic,
                                onCycleTone = viewModel::cycleTone,
                                onCycleLanguage = viewModel::cycleLanguage,
                                onGenerateAllLyrics = viewModel::generateFullLyrics,
                                onSectionChange = viewModel::updateLyricSection,
                                onRegenerateSection = viewModel::regenerateLyricSection,
                                onUseInSong = viewModel::useLyricsInSong
                            )
                        }

                        composable(MuseForgeRoutes.RESULTS) {
                            val allTracks = (tracksState as? UiState.Success)?.data ?: emptyList()
                            val displayTakes = latestTakes.ifEmpty { allTracks.take(2) }
                            ResultsScreen(
                                promptSummary = lastPrompt,
                                takes = displayTakes,
                                playbackState = playbackState,
                                aiTaskState = aiTaskState,
                                onTogglePlayTrack = { track ->
                                    if (playbackState.activeTrack?.id == track.id) {
                                        viewModel.togglePlayPause()
                                    } else {
                                        viewModel.playTrack(track)
                                    }
                                },
                                onToggleFavorite = viewModel::toggleFavorite,
                                onExportTrack = viewModel::openExportSheet,
                                onOpenPlayer = { track ->
                                    if (playbackState.activeTrack?.id != track.id) {
                                        viewModel.playTrack(track)
                                    }
                                    navController.navigate(MuseForgeRoutes.PLAYER) {
                                        launchSingleTop = true
                                    }
                                },
                                onRegenerate = viewModel::regenerateResults,
                                onOpenInStudio = {
                                    val target = displayTakes.firstOrNull()
                                    if (target != null && playbackState.activeTrack?.id != target.id) {
                                        viewModel.playTrack(target)
                                    }
                                    navController.navigate(MuseForgeRoutes.PLAYER) {
                                        launchSingleTop = true
                                    }
                                }
                            )
                        }

                        composable(MuseForgeRoutes.LIBRARY) {
                            LibraryScreen(
                                tracksState = tracksState,
                                filteredTracks = filteredTracks,
                                searchQuery = searchQuery,
                                activeFilter = activeFilter,
                                activeTrackId = playbackState.activeTrack?.id,
                                onSearchChange = viewModel::updateSearchQuery,
                                onSelectFilter = viewModel::selectLibraryFilter,
                                onPlayTrack = { track ->
                                    viewModel.playTrack(track)
                                    navController.navigate(MuseForgeRoutes.PLAYER) {
                                        launchSingleTop = true
                                    }
                                },
                                onOpenExportSheet = viewModel::openExportSheet,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onDeleteTrack = viewModel::deleteTrack
                            )
                        }

                        composable(MuseForgeRoutes.PLAYER) {
                            PlayerScreen(
                                playbackState = playbackState,
                                onCollapse = { navController.popBackStack() },
                                onTogglePlayPause = viewModel::togglePlayPause,
                                onSeekSeconds = viewModel::seekTo,
                                onSkipPrevious = viewModel::skipPrevious,
                                onSkipNext = viewModel::skipNext,
                                onToggleLoop = viewModel::toggleLoop,
                                onToggleShuffle = viewModel::toggleShuffle,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onOpenExportSheet = viewModel::openExportSheet
                            )
                        }

                        composable(MuseForgeRoutes.PROFILE) {
                            val totalTracks = (tracksState as? UiState.Success)?.data?.size ?: 0
                            ProfileScreen(
                                userState = studioUserState,
                                googleEmail = user.email,
                                totalLibraryTracks = totalTracks,
                                onSavePreferences = viewModel::updatePreferences,
                                onSignOut = {
                                    signOutUser(
                                        credentialManager = credentialManager,
                                        scope = scope
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        val pendingExport = exportTargetTrack
        if (pendingExport != null) {
            val defaultQuality = (studioUserState as? UiState.Success)?.data?.preferredQuality ?: "320kbps"
            ExportMp3BottomSheet(
                track = pendingExport,
                defaultQuality = defaultQuality,
                isExporting = isExporting,
                onDismiss = viewModel::dismissExportSheet,
                onSaveExport = { title, artist, qualityKbps ->
                    viewModel.exportTrackToDevice(
                        context = appContext,
                        track = pendingExport,
                        customTitle = title,
                        customArtist = artist,
                        qualityKbps = qualityKbps
                    )
                }
            )
        }
    }
}
