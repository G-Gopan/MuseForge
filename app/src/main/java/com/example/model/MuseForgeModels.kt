package com.example.model

import androidx.annotation.DrawableRes
import androidx.annotation.Keep
import com.example.R
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class StudioUser(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "MuseForge Creator",
    val credits: Long = 240L,
    val totalTracksCreated: Long = 4L,
    val preferredQuality: String = "320kbps",
    val defaultBpm: Long = 110L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MusicTrack(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val artistName: String = "MuseForge AI",
    val prompt: String = "",
    val genre: String = "Lo-Fi",
    val mood: String = "Synthwave",
    val vocalStyle: String = "Female",
    val instrumentalOnly: Boolean = false,
    val bpm: Long = 95L,
    val durationSeconds: Long = 165L,
    val takeLabel: String = "Take 1",
    val coverKey: String = "neon_rain",
    val favorite: Boolean = false,
    val exported: Boolean = false,
    val exportedFormat: String = "MP3 • 320kbps",
    val synthSeed: Long = 48291L,
    val chordProgression: String = "Am - F - C - G",
    val lyricsLines: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LyricProject(
    @DocumentId val id: String = "",
    val userId: String = "",
    val topic: String = "Late night drive in the rain",
    val tone: String = "Melancholic",
    val language: String = "English",
    val bpm: Long = 124L,
    val verse1: String = "",
    val chorus: String = "",
    val verse2: String = "",
    val bridge: String = "",
    val outro: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface AiTaskState {
    data object Idle : AiTaskState
    data class Loading(val label: String) : AiTaskState
    data class Error(val message: String) : AiTaskState
}

enum class LibraryFilter(val label: String) {
    ALL("All Tracks"),
    DOWNLOADED("Downloaded MP3s"),
    FAVORITES("Favorites")
}

@DrawableRes
fun coverResForKey(key: String): Int = when (key) {
    "neon_rain" -> R.drawable.img_cover_neon_rain
    "midnight_echoes" -> R.drawable.img_cover_midnight_echoes
    "midnight_circuit" -> R.drawable.img_cover_midnight_circuit
    "velvet_echoes" -> R.drawable.img_cover_velvet_echoes
    else -> R.drawable.img_cover_neon_rain
}

fun formatTimeSeconds(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val mins = safe / 60L
    val secs = safe % 60L
    return "%02d:%02d".format(mins, secs)
}
