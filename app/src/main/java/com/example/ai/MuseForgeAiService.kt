package com.example.ai

import android.util.Log
import com.example.model.LyricProject
import com.example.model.MusicTrack
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import kotlin.math.abs

private const val TAG = "MuseForgeAiService"
private const val MODEL_NAME = "gemini-3.8-flash"
private const val AI_TIMEOUT_MS = 60_000L

data class GeneratedTrackDrafts(
    val take1: MusicTrack,
    val take2: MusicTrack
)

data class GeneratedLyricsBundle(
    val verse1: String,
    val chorus: String,
    val verse2: String,
    val bridge: String,
    val outro: String
)

class MuseForgeAiService {

    private val inspireSchema = Schema.obj(
        properties = mapOf(
            "concept" to Schema.string(description = "A vivid, atmospheric 1-2 sentence music production prompt under 220 characters.")
        )
    )

    private val fullLyricsSchema = Schema.obj(
        properties = mapOf(
            "verse1" to Schema.string(description = "4-line Verse 1 lyrics"),
            "chorus" to Schema.string(description = "4-line Chorus lyrics"),
            "verse2" to Schema.string(description = "4-line Verse 2 lyrics"),
            "bridge" to Schema.string(description = "4-line Bridge lyrics"),
            "outro" to Schema.string(description = "2-line Outro lyrics")
        )
    )

    private val singleSectionSchema = Schema.obj(
        properties = mapOf(
            "lyrics" to Schema.string(description = "Regenerated lyrics for the requested song section.")
        )
    )

    private val trackVariationsSchema = Schema.obj(
        properties = mapOf(
            "take1Title" to Schema.string(description = "Evocative 2-3 word track title for Take 1"),
            "take1Mood" to Schema.string(description = "Single-word mood tag e.g. Synthwave, Dreamy, Atmospheric"),
            "take1Chords" to Schema.string(description = "4-chord progression e.g. Am - F - C - G"),
            "take1DurationSeconds" to Schema.integer(description = "Duration in seconds between 135 and 240"),
            "take1Lyrics" to Schema.array(
                items = Schema.string(),
                description = "6 to 8 short singable lyric lines for Take 1"
            ),
            "take2Title" to Schema.string(description = "Distinct evocative 2-3 word track title for Take 2"),
            "take2Mood" to Schema.string(description = "Single-word mood tag for Take 2"),
            "take2Chords" to Schema.string(description = "4-chord progression e.g. Dm - Bb - F - C"),
            "take2DurationSeconds" to Schema.integer(description = "Duration in seconds between 135 and 240"),
            "take2Lyrics" to Schema.array(
                items = Schema.string(),
                description = "6 to 8 short singable lyric lines for Take 2"
            )
        )
    )

    private val inspireModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = inspireSchema
            }
        )
    }

    private val fullLyricsModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = fullLyricsSchema
            }
        )
    }

    private val sectionLyricsModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = singleSectionSchema
            }
        )
    }

    private val tracksModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = trackVariationsSchema
            }
        )
    }

    suspend fun inspireConcept(genre: String): Result<String> {
        return try {
            val response = withTimeout(AI_TIMEOUT_MS) {
                inspireModel.generateContent(
                    "Create an original, evocative music production concept for a $genre track. Describe instrumentation, atmosphere, and emotion in under 200 characters."
                )
            }
            val jsonText = response.text ?: throw IllegalStateException("Gemini returned an empty response.")
            val concept = JSONObject(jsonText).getString("concept").trim().take(280)
            if (concept.isBlank()) throw IllegalStateException("Generated concept was blank.")
            Result.success(concept)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Inspire timed out", e)
            Result.failure(Exception("AI prompt inspiration timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Inspire failed", e)
            Result.failure(e)
        }
    }

    suspend fun generateFullLyrics(
        topic: String,
        tone: String,
        language: String,
        bpm: Long
    ): Result<GeneratedLyricsBundle> {
        return try {
            val prompt = """
                Write original song lyrics in $language with a $tone emotional tone at $bpm BPM.
                Theme/Topic: "$topic".
                Keep lines rhythmic, poetic, and concise (4 lines each for verse1, chorus, verse2, bridge; 2 lines for outro).
            """.trimIndent()
            val response = withTimeout(AI_TIMEOUT_MS) {
                fullLyricsModel.generateContent(prompt)
            }
            val jsonText = response.text ?: throw IllegalStateException("Gemini returned an empty response.")
            val json = JSONObject(jsonText)
            Result.success(
                GeneratedLyricsBundle(
                    verse1 = json.getString("verse1").trim().take(1000),
                    chorus = json.getString("chorus").trim().take(1000),
                    verse2 = json.getString("verse2").trim().take(1000),
                    bridge = json.getString("bridge").trim().take(1000),
                    outro = json.getString("outro").trim().take(1000)
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Lyric generation timed out", e)
            Result.failure(Exception("Lyric generation timed out after 60 seconds. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Lyric generation failed", e)
            Result.failure(e)
        }
    }

    suspend fun regenerateSection(
        sectionLabel: String,
        project: LyricProject
    ): Result<String> {
        return try {
            val prompt = """
                Rewrite only the $sectionLabel section of a song in ${project.language} with a ${project.tone} mood at ${project.bpm} BPM.
                Theme: "${project.topic}".
                Existing chorus context: "${project.chorus.take(240)}".
                Return 2-4 fresh, rhythmic lines without section headers like [Verse].
            """.trimIndent()
            val response = withTimeout(AI_TIMEOUT_MS) {
                sectionLyricsModel.generateContent(prompt)
            }
            val jsonText = response.text ?: throw IllegalStateException("Gemini returned an empty response.")
            val lyrics = JSONObject(jsonText).getString("lyrics").trim().take(1000)
            if (lyrics.isBlank()) throw IllegalStateException("Empty lyrics returned.")
            Result.success(lyrics)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Section regen timed out", e)
            Result.failure(Exception("Section regeneration timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Section regen failed", e)
            Result.failure(e)
        }
    }

    suspend fun generateTrackVariations(
        userId: String,
        promptText: String,
        genre: String,
        vocalStyle: String,
        instrumentalOnly: Boolean,
        bpm: Long,
        customLyrics: String?
    ): Result<GeneratedTrackDrafts> {
        return try {
            val effectiveVocal = if (instrumentalOnly) "Instrumental" else vocalStyle
            val lyricsDirective = if (!customLyrics.isNullOrBlank()) {
                "Incorporate these user-written lyrics into the synced lyric lines: ${customLyrics.take(600)}"
            } else {
                "Write 6 evocative synced lyric lines matching the concept."
            }
            val aiPrompt = """
                Design two distinct AI studio song variations (Take 1 and Take 2) for a music creator.
                Concept: "$promptText"
                Genre: $genre
                Vocal style: $effectiveVocal
                Tempo: $bpm BPM
                $lyricsDirective
            """.trimIndent()

            val response = withTimeout(AI_TIMEOUT_MS) {
                tracksModel.generateContent(aiPrompt)
            }
            val jsonText = response.text ?: throw IllegalStateException("Gemini returned an empty response.")
            val json = JSONObject(jsonText)

            val take1LyricsArr = json.getJSONArray("take1Lyrics")
            val take1Lyrics = (0 until take1LyricsArr.length()).map { take1LyricsArr.getString(it).trim() }.filter { it.isNotBlank() }.take(24)

            val take2LyricsArr = json.getJSONArray("take2Lyrics")
            val take2Lyrics = (0 until take2LyricsArr.length()).map { take2LyricsArr.getString(it).trim() }.filter { it.isNotBlank() }.take(24)

            val baseSeed = abs((promptText + genre + System.currentTimeMillis()).hashCode().toLong()) % 900000L + 10000L
            val covers = listOf("neon_rain", "midnight_echoes", "midnight_circuit", "velvet_echoes")
            val cover1 = covers[(baseSeed % covers.size).toInt()]
            val cover2 = covers[((baseSeed + 1) % covers.size).toInt()]

            val take1 = MusicTrack(
                userId = userId,
                title = json.getString("take1Title").trim().ifBlank { "Neon Horizon" }.take(100),
                artistName = "MuseForge AI",
                prompt = promptText.take(400),
                genre = genre.take(40),
                mood = json.getString("take1Mood").trim().ifBlank { "Synthwave" }.take(40),
                vocalStyle = effectiveVocal,
                instrumentalOnly = instrumentalOnly,
                bpm = bpm.coerceIn(60L, 160L),
                durationSeconds = json.optLong("take1DurationSeconds", 165L).coerceIn(45L, 420L),
                takeLabel = "Take 1",
                coverKey = cover1,
                favorite = false,
                exported = false,
                exportedFormat = "MP3 • 320kbps",
                synthSeed = baseSeed,
                chordProgression = json.getString("take1Chords").trim().ifBlank { "Am - F - C - G" }.take(120),
                lyricsLines = take1Lyrics
            )

            val take2 = MusicTrack(
                userId = userId,
                title = json.getString("take2Title").trim().ifBlank { "Midnight Pulse" }.take(100),
                artistName = "MuseForge AI",
                prompt = promptText.take(400),
                genre = genre.take(40),
                mood = json.getString("take2Mood").trim().ifBlank { "Atmospheric" }.take(40),
                vocalStyle = effectiveVocal,
                instrumentalOnly = instrumentalOnly,
                bpm = bpm.coerceIn(60L, 160L),
                durationSeconds = json.optLong("take2DurationSeconds", 172L).coerceIn(45L, 420L),
                takeLabel = "Take 2",
                coverKey = cover2,
                favorite = false,
                exported = false,
                exportedFormat = "MP3 • 320kbps",
                synthSeed = (baseSeed + 7919L) % 999999L,
                chordProgression = json.getString("take2Chords").trim().ifBlank { "Dm - Bb - F - C" }.take(120),
                lyricsLines = take2Lyrics
            )

            Result.success(GeneratedTrackDrafts(take1 = take1, take2 = take2))
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Track generation timed out", e)
            Result.failure(Exception("Music generation timed out after 60 seconds. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Track generation failed", e)
            Result.failure(e)
        }
    }
}
