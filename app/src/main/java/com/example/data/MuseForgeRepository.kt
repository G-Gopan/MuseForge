package com.example.data

import android.content.Context
import com.example.R
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.model.LyricProject
import com.example.model.MusicTrack
import com.example.model.StudioUser
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class MuseForgeRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeStudioUser(userId: String): Flow<StudioUser?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        StudioUser::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logStreamError(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    fun observeTracks(userId: String): Flow<List<MusicTrack>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/tracks"
        emitAll(
            db.collection("users").document(uid).collection("tracks")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        MusicTrack::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeLyricProjects(userId: String): Flow<List<LyricProject>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/lyricProjects"
        emitAll(
            db.collection("users").document(uid).collection("lyricProjects")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        LyricProject::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun ensureStudioSeeded(userId: String): Result<Unit> {
        var currentPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val userRef = db.collection("users").document(uid)
            val userSnap = userRef.get().await()
            if (!userSnap.exists()) {
                val rawName = auth.currentUser?.displayName?.trim().orEmpty()
                val safeName = if (rawName.isNotEmpty()) rawName.take(60) else "MuseForge Creator"
                val userPayload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "credits" to 240L,
                    "totalTracksCreated" to 4L,
                    "preferredQuality" to "320kbps",
                    "defaultBpm" to 110L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                userRef.set(userPayload).await()

                val starterTracks = defaultStarterTracks(uid)
                val batch = db.batch()
                starterTracks.forEach { (docId, map) ->
                    val trackRef = userRef.collection("tracks").document(docId)
                    currentPath = trackRef.path
                    batch.set(trackRef, map)
                }
                val lyricRef = userRef.collection("lyricProjects").document("starter_rain_lyrics")
                currentPath = lyricRef.path
                batch.set(lyricRef, defaultStarterLyricMap(uid))
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, currentPath)
            Result.failure(e)
        }
    }

    suspend fun saveGeneratedTracks(
        userId: String,
        tracks: List<MusicTrack>,
        newCredits: Long,
        newTotalTracks: Long
    ): Result<List<MusicTrack>> {
        var docPath = "users/$userId/tracks"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val userRef = db.collection("users").document(uid)
            val batch = db.batch()
            val savedTracks = mutableListOf<MusicTrack>()

            tracks.forEach { track ->
                val trackRef = userRef.collection("tracks").document()
                docPath = trackRef.path
                val payload = trackToCreateMap(uid, track)
                batch.set(trackRef, payload)
                savedTracks.add(track.copy(id = trackRef.id, userId = uid))
            }

            docPath = userRef.path
            batch.update(
                userRef,
                mapOf(
                    "credits" to newCredits.coerceIn(0L, 100000L),
                    "totalTracksCreated" to newTotalTracks.coerceIn(0L, 100000L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(savedTracks)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleFavorite(userId: String, trackId: String, favorite: Boolean): Result<Unit> {
        var docPath = "users/$userId/tracks/$trackId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(trackId.isNotBlank()) { "Track ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("tracks").document(trackId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "favorite" to favorite,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateTrackExport(
        userId: String,
        trackId: String,
        title: String,
        artistName: String,
        exportedFormat: String
    ): Result<Unit> {
        var docPath = "users/$userId/tracks/$trackId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(trackId.isNotBlank()) { "Track ID must not be blank." }
            val cleanTitle = title.trim().ifBlank { "Untitled Track" }.take(100)
            val cleanArtist = artistName.trim().ifBlank { "MuseForge AI" }.take(80)
            val cleanFormat = exportedFormat.trim().ifBlank { "MP3 • 320kbps" }.take(40)
            val docRef = db.collection("users").document(uid).collection("tracks").document(trackId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "title" to cleanTitle,
                    "artistName" to cleanArtist,
                    "exported" to true,
                    "exportedFormat" to cleanFormat,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteTrack(userId: String, trackId: String): Result<Unit> {
        var docPath = "users/$userId/tracks/$trackId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(trackId.isNotBlank()) { "Track ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("tracks").document(trackId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveLyricProject(userId: String, project: LyricProject): Result<String> {
        var docPath = "users/$userId/lyricProjects"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val colRef = db.collection("users").document(uid).collection("lyricProjects")
            val validTone = if (project.tone in ALLOWED_TONES) project.tone else "Melancholic"
            val validLang = if (project.language in ALLOWED_LANGUAGES) project.language else "English"
            val cleanTopic = project.topic.trim().ifBlank { "Untitled Song Idea" }.take(280)
            val cleanBpm = project.bpm.coerceIn(60L, 160L)

            if (project.id.isBlank()) {
                val docRef = colRef.document()
                docPath = docRef.path
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "topic" to cleanTopic,
                        "tone" to validTone,
                        "language" to validLang,
                        "bpm" to cleanBpm,
                        "verse1" to project.verse1.take(1000),
                        "chorus" to project.chorus.take(1000),
                        "verse2" to project.verse2.take(1000),
                        "bridge" to project.bridge.take(1000),
                        "outro" to project.outro.take(1000),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(docRef.id)
            } else {
                val docRef = colRef.document(project.id)
                docPath = docRef.path
                docRef.update(
                    mapOf(
                        "topic" to cleanTopic,
                        "tone" to validTone,
                        "language" to validLang,
                        "bpm" to cleanBpm,
                        "verse1" to project.verse1.take(1000),
                        "chorus" to project.chorus.take(1000),
                        "verse2" to project.verse2.take(1000),
                        "bridge" to project.bridge.take(1000),
                        "outro" to project.outro.take(1000),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(project.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateStudioPreferences(
        userId: String,
        displayName: String,
        preferredQuality: String,
        defaultBpm: Long
    ): Result<Unit> {
        var docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val safeName = displayName.trim().ifBlank { "MuseForge Creator" }.take(60)
            val safeQuality = if (preferredQuality in listOf("192kbps", "320kbps")) preferredQuality else "320kbps"
            val safeBpm = defaultBpm.coerceIn(60L, 160L)
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "displayName" to safeName,
                    "preferredQuality" to safeQuality,
                    "defaultBpm" to safeBpm,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    private fun logStreamError(
        error: Throwable,
        operationType: OperationType,
        path: String,
        expectedUid: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }

    private fun trackToCreateMap(uid: String, track: MusicTrack): Map<String, Any> {
        val validVocal = if (track.vocalStyle in ALLOWED_VOCAL_STYLES) track.vocalStyle else "Auto"
        val validCover = if (track.coverKey in ALLOWED_COVERS) track.coverKey else "neon_rain"
        return mapOf(
            "userId" to uid,
            "title" to track.title.trim().ifBlank { "Untitled Track" }.take(100),
            "artistName" to track.artistName.trim().ifBlank { "MuseForge AI" }.take(80),
            "prompt" to track.prompt.trim().ifBlank { "AI Synthwave Groove" }.take(400),
            "genre" to track.genre.trim().ifBlank { "Lo-Fi" }.take(40),
            "mood" to track.mood.trim().ifBlank { "Synthwave" }.take(40),
            "vocalStyle" to validVocal,
            "instrumentalOnly" to track.instrumentalOnly,
            "bpm" to track.bpm.coerceIn(60L, 160L),
            "durationSeconds" to track.durationSeconds.coerceIn(15L, 600L),
            "takeLabel" to track.takeLabel.trim().ifBlank { "Take 1" }.take(40),
            "coverKey" to validCover,
            "favorite" to track.favorite,
            "exported" to track.exported,
            "exportedFormat" to track.exportedFormat.trim().ifBlank { "MP3 • 320kbps" }.take(40),
            "synthSeed" to track.synthSeed.coerceIn(0L, 9999999L),
            "chordProgression" to track.chordProgression.trim().ifBlank { "Am - F - C - G" }.take(120),
            "lyricsLines" to track.lyricsLines.take(40).map { it.take(180) },
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }

    private fun defaultStarterTracks(uid: String): List<Pair<String, Map<String, Any>>> {
        val neonRainLyrics = listOf(
            "Streetlights flicker through the midnight haze",
            "Analog dreams in a digital maze",
            "Dancing in the neon rain, washing all the static away",
            "Synthesizers hum a quiet lullaby",
            "Violet reflections painted in the sky",
            "Hold this frequency until the morning light"
        )
        val midnightEchoesLyrics = listOf(
            "Coastal highway under violet skies",
            "Headlights fading where the skyline lies",
            "Midnight echoes bouncing off the bay",
            "Spinning analog until the break of day"
        )
        val circuitLyrics = listOf(
            "Pulse of copper and electric light",
            "Tracing signals through the velvet night",
            "Every waveform locks into the groove",
            "Zero gravity is how we move"
        )
        val velvetLyrics = listOf(
            "Warm modular currents rising slow",
            "Amber meters in the studio glow",
            "Patching frequencies of gold and blue",
            "Analog heartbeat carrying us through"
        )

        return listOf(
            "starter_neon_rain" to mapOf(
                "userId" to uid,
                "title" to "Neon Rain",
                "artistName" to "MuseForge AI",
                "prompt" to "Late night lo-fi synthwave drive, 95 BPM, Female vocals",
                "genre" to "Lo-Fi",
                "mood" to "Synthwave",
                "vocalStyle" to "Female",
                "instrumentalOnly" to false,
                "bpm" to 95L,
                "durationSeconds" to 165L,
                "takeLabel" to "Take 1",
                "coverKey" to "neon_rain",
                "favorite" to true,
                "exported" to true,
                "exportedFormat" to "MP3 • 320kbps",
                "synthSeed" to 10421L,
                "chordProgression" to "Am - F - C - G",
                "lyricsLines" to neonRainLyrics,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ),
            "starter_midnight_echoes" to mapOf(
                "userId" to uid,
                "title" to "Midnight Echoes",
                "artistName" to "MuseForge AI",
                "prompt" to "Late night lo-fi synthwave drive, 95 BPM, Female vocals",
                "genre" to "Lo-Fi",
                "mood" to "Synthwave",
                "vocalStyle" to "Female",
                "instrumentalOnly" to false,
                "bpm" to 95L,
                "durationSeconds" to 165L,
                "takeLabel" to "Take 2",
                "coverKey" to "midnight_echoes",
                "favorite" to false,
                "exported" to false,
                "exportedFormat" to "MP3 • 320kbps",
                "synthSeed" to 28517L,
                "chordProgression" to "Dm - Bb - F - C",
                "lyricsLines" to midnightEchoesLyrics,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ),
            "starter_midnight_circuit" to mapOf(
                "userId" to uid,
                "title" to "Midnight Circuit",
                "artistName" to "MuseForge AI",
                "prompt" to "Crisp modular electronic arpeggio with deep sub bass",
                "genre" to "Cinematic",
                "mood" to "Energetic",
                "vocalStyle" to "Instrumental",
                "instrumentalOnly" to true,
                "bpm" to 124L,
                "durationSeconds" to 178L,
                "takeLabel" to "Studio Master",
                "coverKey" to "midnight_circuit",
                "favorite" to true,
                "exported" to true,
                "exportedFormat" to "WAV • Lossless",
                "synthSeed" to 59203L,
                "chordProgression" to "Em - C - G - D",
                "lyricsLines" to circuitLyrics,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ),
            "starter_velvet_echoes" to mapOf(
                "userId" to uid,
                "title" to "Velvet Echoes",
                "artistName" to "MuseForge AI",
                "prompt" to "Warm Rhodes and analog synth pad downtempo groove",
                "genre" to "Chill",
                "mood" to "Dreamy",
                "vocalStyle" to "Auto",
                "instrumentalOnly" to false,
                "bpm" to 88L,
                "durationSeconds" to 252L,
                "takeLabel" to "Take 1",
                "coverKey" to "velvet_echoes",
                "favorite" to false,
                "exported" to true,
                "exportedFormat" to "MP3 • 320kbps",
                "synthSeed" to 74190L,
                "chordProgression" to "Fmaj7 - Em7 - Dm7 - Cmaj7",
                "lyricsLines" to velvetLyrics,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
    }

    private fun defaultStarterLyricMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "topic" to "Late night drive in the rain",
        "tone" to "Melancholic",
        "language" to "English",
        "bpm" to 124L,
        "verse1" to "Streetlights blur across the windshield glass,\nEvery mile a shadow of the past.\nWipers keeping time with heavy sighs,\nChasing neon ghosts beneath dark skies.",
        "chorus" to "Oh, we're drifting through the midnight rain,\nWashing out the static and the pain.\nHeadlights cutting through the silver mist,\nHolding onto moments we almost missed.",
        "verse2" to "Radio is humming low and sweet,\nEchoes of a half-remembered beat.\nDashboard glowing violet and blue,\nEvery empty highway leads to you.",
        "bridge" to "No destination on the map tonight,\nJust the hum of tires and the amber light.\nLet the thunder roll, let the engine purr,\nLeaving who we were in the rear-view blur.",
        "outro" to "Fading tail-lights in the pouring rain...\nTill the morning comes again.",
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    companion object {
        val ALLOWED_TONES = listOf("Melancholic", "Euphoric", "Dreamy", "Gritty", "Nostalgic")
        val ALLOWED_LANGUAGES = listOf("English", "Spanish", "Japanese", "French")
        val ALLOWED_VOCAL_STYLES = listOf("Male", "Female", "Duet", "Auto", "Instrumental")
        val ALLOWED_COVERS = listOf("neon_rain", "midnight_echoes", "midnight_circuit", "velvet_echoes")
    }
}
