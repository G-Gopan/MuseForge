package com.example.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.MuseForgeAiService
import com.example.audio.PlaybackState
import com.example.audio.SynthAudioEngine
import com.example.data.MuseForgeRepository
import com.example.model.AiTaskState
import com.example.model.LibraryFilter
import com.example.model.LyricProject
import com.example.model.MusicTrack
import com.example.model.StudioUser
import com.example.model.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CreateFormState(
    val isCustomMode: Boolean = false,
    val prompt: String = "",
    val customLyrics: String = "",
    val instrumentalOnly: Boolean = false,
    val selectedGenre: String = "Lo-Fi",
    val selectedVocalStyle: String = "Auto",
    val tempoBpm: Int = 110
)

data class LyricStudioUiState(
    val projectId: String = "",
    val topic: String = "Late night drive in the rain",
    val tone: String = "Melancholic",
    val language: String = "English",
    val bpm: Long = 124L,
    val verse1: String = "Streetlights blur across the windshield glass,\nEvery mile a shadow of the past.\nWipers keeping time with heavy sighs,\nChasing neon ghosts beneath dark skies.",
    val chorus: String = "Oh, we're drifting through the midnight rain,\nWashing out the static and the pain.\nHeadlights cutting through the silver mist,\nHolding onto moments we almost missed.",
    val verse2: String = "Radio is humming low and sweet,\nEchoes of a half-remembered beat.\nDashboard glowing violet and blue,\nEvery empty highway leads to you.",
    val bridge: String = "No destination on the map tonight,\nJust the hum of tires and the amber light.\nLet the thunder roll, let the engine purr,\nLeaving who we were in the rear-view blur.",
    val outro: String = "Fading tail-lights in the pouring rain...\nTill the morning comes again.",
    val hasHydratedFromCloud: Boolean = false
)

sealed interface StudioNavEvent {
    data object OpenResults : StudioNavEvent
    data object OpenCreateWithLyrics : StudioNavEvent
    data class OpenPlayer(val trackId: String) : StudioNavEvent
}

class StudioViewModel(
    private val repository: MuseForgeRepository,
    private val aiService: MuseForgeAiService,
    private val audioEngine: SynthAudioEngine,
    private val currentUserId: String
) : ViewModel() {

    val studioUserState: StateFlow<UiState<StudioUser?>> = repository.observeStudioUser(currentUserId)
        .map<StudioUser?, UiState<StudioUser?>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing studio user", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load profile"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val tracksState: StateFlow<UiState<List<MusicTrack>>> = repository.observeTracks(currentUserId)
        .map<List<MusicTrack>, UiState<List<MusicTrack>>> { tracks ->
            audioEngine.updatePlaylist(tracks)
            UiState.Success(tracks)
        }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing tracks", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load tracks"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val playbackState: StateFlow<PlaybackState> = audioEngine.playbackState

    private val _createForm = MutableStateFlow(CreateFormState())
    val createForm: StateFlow<CreateFormState> = _createForm.asStateFlow()

    private val _lyricState = MutableStateFlow(LyricStudioUiState())
    val lyricState: StateFlow<LyricStudioUiState> = _lyricState.asStateFlow()

    private val _aiTaskState = MutableStateFlow<AiTaskState>(AiTaskState.Idle)
    val aiTaskState: StateFlow<AiTaskState> = _aiTaskState.asStateFlow()

    private val _latestGeneratedTakes = MutableStateFlow<List<MusicTrack>>(emptyList())
    val latestGeneratedTakes: StateFlow<List<MusicTrack>> = _latestGeneratedTakes.asStateFlow()

    private val _lastGenerationPrompt = MutableStateFlow("Late night lo-fi synthwave drive, 95 BPM, Female vocals")
    val lastGenerationPrompt: StateFlow<String> = _lastGenerationPrompt.asStateFlow()

    private val _librarySearch = MutableStateFlow("")
    val librarySearch: StateFlow<String> = _librarySearch.asStateFlow()

    private val _libraryFilter = MutableStateFlow(LibraryFilter.ALL)
    val libraryFilter: StateFlow<LibraryFilter> = _libraryFilter.asStateFlow()

    val filteredLibraryTracks: StateFlow<List<MusicTrack>> = combine(
        tracksState,
        _librarySearch,
        _libraryFilter
    ) { state, query, filter ->
        val all = (state as? UiState.Success)?.data ?: emptyList()
        val byFilter = when (filter) {
            LibraryFilter.ALL -> all
            LibraryFilter.DOWNLOADED -> all.filter { it.exported }
            LibraryFilter.FAVORITES -> all.filter { it.favorite }
        }
        val cleanQuery = query.trim().lowercase()
        if (cleanQuery.isEmpty()) {
            byFilter
        } else {
            byFilter.filter {
                it.title.lowercase().contains(cleanQuery) ||
                    it.genre.lowercase().contains(cleanQuery) ||
                    it.mood.lowercase().contains(cleanQuery) ||
                    it.artistName.lowercase().contains(cleanQuery)
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList()
    )

    private val _exportTargetTrack = MutableStateFlow<MusicTrack?>(null)
    val exportTargetTrack: StateFlow<MusicTrack?> = _exportTargetTrack.asStateFlow()

    private val _isExporting = MutableStateFlow(false)
    val isExporting: StateFlow<Boolean> = _isExporting.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _navEvents = MutableSharedFlow<StudioNavEvent>(extraBufferCapacity = 8)
    val navEvents = _navEvents.asSharedFlow()

    init {
        viewModelScope.launch {
            repository.ensureStudioSeeded(currentUserId)
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Failed to initialize studio data."
                }
        }
        viewModelScope.launch {
            repository.observeLyricProjects(currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w(TAG, "Error observing lyric projects", firestoreError ?: error)
                }
                .collect { projects ->
                    val first = projects.firstOrNull()
                    if (first != null && !_lyricState.value.hasHydratedFromCloud) {
                        _lyricState.value = LyricStudioUiState(
                            projectId = first.id,
                            topic = first.topic,
                            tone = first.tone,
                            language = first.language,
                            bpm = first.bpm,
                            verse1 = first.verse1,
                            chorus = first.chorus,
                            verse2 = first.verse2,
                            bridge = first.bridge,
                            outro = first.outro,
                            hasHydratedFromCloud = true
                        )
                    }
                }
        }
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun clearAiError() {
        if (_aiTaskState.value is AiTaskState.Error) {
            _aiTaskState.value = AiTaskState.Idle
        }
    }

    // Create Form Actions
    fun setCustomMode(isCustom: Boolean) {
        _createForm.update { it.copy(isCustomMode = isCustom) }
    }

    fun updatePrompt(value: String) {
        _createForm.update { it.copy(prompt = value.take(280)) }
    }

    fun updateCustomLyrics(value: String) {
        _createForm.update { it.copy(customLyrics = value.take(1200)) }
    }

    fun setInstrumentalOnly(instrumental: Boolean) {
        _createForm.update { it.copy(instrumentalOnly = instrumental) }
    }

    fun selectGenre(genre: String) {
        _createForm.update { it.copy(selectedGenre = genre) }
    }

    fun selectVocalStyle(style: String) {
        _createForm.update { it.copy(selectedVocalStyle = style) }
    }

    fun setTempoBpm(bpm: Int) {
        _createForm.update { it.copy(tempoBpm = bpm.coerceIn(60, 160)) }
    }

    fun inspireMe() {
        if (_aiTaskState.value is AiTaskState.Loading) return
        val genre = _createForm.value.selectedGenre
        viewModelScope.launch {
            _aiTaskState.value = AiTaskState.Loading("Inspiring concept...")
            aiService.inspireConcept(genre)
                .onSuccess { concept ->
                    _createForm.update { it.copy(prompt = concept) }
                    _aiTaskState.value = AiTaskState.Idle
                }
                .onFailure { err ->
                    _aiTaskState.value = AiTaskState.Error(err.localizedMessage ?: "Failed to inspire prompt.")
                }
        }
    }

    fun generateMusic() {
        if (_aiTaskState.value is AiTaskState.Loading) return
        val form = _createForm.value
        val promptText = form.prompt.trim().ifBlank {
            "Late night ${form.selectedGenre.lowercase()} synthwave drive, ${form.tempoBpm} BPM"
        }
        val user = (studioUserState.value as? UiState.Success)?.data
        val currentCredits = user?.credits ?: 240L
        if (currentCredits < 10L) {
            _statusBanner.value = "Not enough credits (10 credits needed per 2-take generation)."
            return
        }

        viewModelScope.launch {
            _aiTaskState.value = AiTaskState.Loading("Forging 2 studio takes with Gemini AI...")
            val result = aiService.generateTrackVariations(
                userId = currentUserId,
                promptText = promptText,
                genre = form.selectedGenre,
                vocalStyle = form.selectedVocalStyle,
                instrumentalOnly = form.instrumentalOnly,
                bpm = form.tempoBpm.toLong(),
                customLyrics = if (form.isCustomMode) form.customLyrics.takeIf { it.isNotBlank() } else null
            )
            result.onSuccess { drafts ->
                val newTotal = (user?.totalTracksCreated ?: 0L) + 2L
                val saveRes = repository.saveGeneratedTracks(
                    userId = currentUserId,
                    tracks = listOf(drafts.take1, drafts.take2),
                    newCredits = (currentCredits - 10L).coerceAtLeast(0L),
                    newTotalTracks = newTotal
                )
                saveRes.onSuccess { savedTracks ->
                    _latestGeneratedTakes.value = savedTracks
                    val vocalSummary = if (form.instrumentalOnly) "Instrumental" else "${form.selectedVocalStyle} vocals"
                    _lastGenerationPrompt.value = "$promptText, ${form.tempoBpm} BPM, $vocalSummary"
                    _aiTaskState.value = AiTaskState.Idle
                    savedTracks.firstOrNull()?.let { audioEngine.playTrack(it) }
                    _navEvents.tryEmit(StudioNavEvent.OpenResults)
                }.onFailure { err ->
                    _aiTaskState.value = AiTaskState.Error(err.localizedMessage ?: "Failed to save tracks to Firestore.")
                }
            }.onFailure { err ->
                _aiTaskState.value = AiTaskState.Error(err.localizedMessage ?: "AI track generation failed.")
            }
        }
    }

    fun regenerateResults() {
        generateMusic()
    }

    // Lyric Studio Actions
    fun updateLyricTopic(topic: String) {
        _lyricState.update { it.copy(topic = topic.take(280)) }
    }

    fun cycleTone() {
        val tones = MuseForgeRepository.ALLOWED_TONES
        _lyricState.update { state ->
            val next = tones[(tones.indexOf(state.tone) + 1) % tones.size]
            state.copy(tone = next)
        }
    }

    fun cycleLanguage() {
        val langs = MuseForgeRepository.ALLOWED_LANGUAGES
        _lyricState.update { state ->
            val next = langs[(langs.indexOf(state.language) + 1) % langs.size]
            state.copy(language = next)
        }
    }

    fun updateLyricSection(sectionKey: String, text: String) {
        val clipped = text.take(1000)
        _lyricState.update { state ->
            when (sectionKey) {
                "verse1" -> state.copy(verse1 = clipped)
                "chorus" -> state.copy(chorus = clipped)
                "verse2" -> state.copy(verse2 = clipped)
                "bridge" -> state.copy(bridge = clipped)
                "outro" -> state.copy(outro = clipped)
                else -> state
            }
        }
    }

    fun persistLyricDraft() {
        val st = _lyricState.value
        viewModelScope.launch {
            val project = LyricProject(
                id = st.projectId,
                userId = currentUserId,
                topic = st.topic,
                tone = st.tone,
                language = st.language,
                bpm = st.bpm,
                verse1 = st.verse1,
                chorus = st.chorus,
                verse2 = st.verse2,
                bridge = st.bridge,
                outro = st.outro
            )
            repository.saveLyricProject(currentUserId, project)
                .onSuccess { docId ->
                    if (st.projectId.isBlank()) {
                        _lyricState.update { it.copy(projectId = docId) }
                    }
                }
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Failed to save lyric draft."
                }
        }
    }

    fun generateFullLyrics() {
        if (_aiTaskState.value is AiTaskState.Loading) return
        val st = _lyricState.value
        val topic = st.topic.trim().ifBlank { "Late night drive in the rain" }
        viewModelScope.launch {
            _aiTaskState.value = AiTaskState.Loading("Composing full song lyrics...")
            aiService.generateFullLyrics(topic, st.tone, st.language, st.bpm)
                .onSuccess { bundle ->
                    _lyricState.update {
                        it.copy(
                            topic = topic,
                            verse1 = bundle.verse1,
                            chorus = bundle.chorus,
                            verse2 = bundle.verse2,
                            bridge = bundle.bridge,
                            outro = bundle.outro
                        )
                    }
                    _aiTaskState.value = AiTaskState.Idle
                    persistLyricDraft()
                }
                .onFailure { err ->
                    _aiTaskState.value = AiTaskState.Error(err.localizedMessage ?: "Lyric generation failed.")
                }
        }
    }

    fun regenerateLyricSection(sectionKey: String) {
        if (_aiTaskState.value is AiTaskState.Loading) return
        val st = _lyricState.value
        val label = when (sectionKey) {
            "verse1" -> "Verse 1"
            "chorus" -> "Chorus"
            "verse2" -> "Verse 2"
            "bridge" -> "Bridge"
            "outro" -> "Outro"
            else -> "Verse"
        }
        viewModelScope.launch {
            _aiTaskState.value = AiTaskState.Loading("Regenerating $label...")
            val project = LyricProject(
                id = st.projectId,
                userId = currentUserId,
                topic = st.topic,
                tone = st.tone,
                language = st.language,
                bpm = st.bpm,
                verse1 = st.verse1,
                chorus = st.chorus,
                verse2 = st.verse2,
                bridge = st.bridge,
                outro = st.outro
            )
            aiService.regenerateSection(label, project)
                .onSuccess { updated ->
                    updateLyricSection(sectionKey, updated)
                    _aiTaskState.value = AiTaskState.Idle
                    persistLyricDraft()
                }
                .onFailure { err ->
                    _aiTaskState.value = AiTaskState.Error(err.localizedMessage ?: "Failed to regenerate $label.")
                }
        }
    }

    fun useLyricsInSong() {
        val st = _lyricState.value
        val combined = buildString {
            appendLine("[Verse 1]\n${st.verse1}")
            appendLine("\n[Chorus]\n${st.chorus}")
            appendLine("\n[Verse 2]\n${st.verse2}")
            appendLine("\n[Bridge]\n${st.bridge}")
            appendLine("\n[Outro]\n${st.outro}")
        }.trim()
        _createForm.update {
            it.copy(
                isCustomMode = true,
                prompt = st.topic,
                customLyrics = combined.take(1200),
                instrumentalOnly = false,
                tempoBpm = st.bpm.toInt().coerceIn(60, 160)
            )
        }
        persistLyricDraft()
        _statusBanner.value = "Lyrics sent to MuseForge Studio!"
        _navEvents.tryEmit(StudioNavEvent.OpenCreateWithLyrics)
    }

    // Playback & Library Actions
    fun playTrack(track: MusicTrack, startSeconds: Long = 0L) {
        audioEngine.playTrack(track, startSeconds)
    }

    fun togglePlayPause() {
        audioEngine.togglePlayPause()
    }

    fun seekTo(seconds: Long) {
        audioEngine.seekTo(seconds)
    }

    fun skipNext() {
        audioEngine.skipNext()
    }

    fun skipPrevious() {
        audioEngine.skipPrevious()
    }

    fun toggleLoop() {
        audioEngine.toggleLoop()
    }

    fun toggleShuffle() {
        audioEngine.toggleShuffle()
    }

    fun toggleFavorite(track: MusicTrack) {
        if (track.id.isBlank()) return
        val newFav = !track.favorite
        _latestGeneratedTakes.update { list ->
            list.map { if (it.id == track.id) it.copy(favorite = newFav) else it }
        }
        viewModelScope.launch {
            repository.toggleFavorite(currentUserId, track.id, newFav)
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Failed to update favorite."
                }
        }
    }

    fun updateSearchQuery(query: String) {
        _librarySearch.value = query
    }

    fun selectLibraryFilter(filter: LibraryFilter) {
        _libraryFilter.value = filter
    }

    fun openExportSheet(track: MusicTrack) {
        _exportTargetTrack.value = track
    }

    fun dismissExportSheet() {
        _exportTargetTrack.value = null
    }

    fun exportTrackToDevice(
        context: Context,
        track: MusicTrack,
        customTitle: String,
        customArtist: String,
        qualityKbps: Int
    ) {
        if (_isExporting.value) return
        viewModelScope.launch {
            _isExporting.value = true
            val exportRes = audioEngine.exportTrackToDevice(
                context = context,
                track = track,
                exportTitle = customTitle,
                exportArtist = customArtist,
                qualityKbps = qualityKbps
            )
            exportRes.onSuccess { savedPath ->
                val formatLabel = "MP3 • ${qualityKbps}kbps"
                if (track.id.isNotBlank()) {
                    repository.updateTrackExport(
                        userId = currentUserId,
                        trackId = track.id,
                        title = customTitle,
                        artistName = customArtist,
                        exportedFormat = formatLabel
                    )
                }
                _exportTargetTrack.value = null
                _statusBanner.value = "Saved master audio to $savedPath"
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Audio export failed."
            }
            _isExporting.value = false
        }
    }

    fun deleteTrack(track: MusicTrack) {
        if (track.id.isBlank()) return
        viewModelScope.launch {
            repository.deleteTrack(currentUserId, track.id)
                .onSuccess {
                    _statusBanner.value = "Removed \"${track.title}\" from library."
                }
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Failed to delete track."
                }
        }
    }

    fun updatePreferences(displayName: String, quality: String, defaultBpm: Long) {
        viewModelScope.launch {
            repository.updateStudioPreferences(currentUserId, displayName, quality, defaultBpm)
                .onSuccess {
                    _statusBanner.value = "Studio preferences updated."
                }
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Failed to update preferences."
                }
        }
    }

    override fun onCleared() {
        super.onCleared()
        audioEngine.release()
    }

    companion object {
        private const val TAG = "StudioViewModel"
        private const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
