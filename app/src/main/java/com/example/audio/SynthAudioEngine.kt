package com.example.audio

import android.content.ContentValues
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.example.model.MusicTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

private const val TAG = "SynthAudioEngine"
private const val SAMPLE_RATE = 22050

data class PlaybackState(
    val activeTrack: MusicTrack? = null,
    val isPlaying: Boolean = false,
    val positionSeconds: Long = 0L,
    val durationSeconds: Long = 165L,
    val isLooping: Boolean = true,
    val isShuffling: Boolean = false
)

class SynthAudioEngine {
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private var playbackJob: Job? = null
    private var audioTrack: AudioTrack? = null
    private var playlist: List<MusicTrack> = emptyList()

    fun updatePlaylist(tracks: List<MusicTrack>) {
        playlist = tracks
        val current = _playbackState.value.activeTrack
        if (current == null && tracks.isNotEmpty()) {
            val first = tracks.first()
            _playbackState.update {
                it.copy(
                    activeTrack = first,
                    durationSeconds = first.durationSeconds,
                    positionSeconds = 0L
                )
            }
        } else if (current != null) {
            val updated = tracks.firstOrNull { it.id == current.id }
            if (updated != null) {
                _playbackState.update { it.copy(activeTrack = updated) }
            }
        }
    }

    fun playTrack(track: MusicTrack, startAtSeconds: Long = 0L) {
        stopInternal()
        val clampedPos = startAtSeconds.coerceIn(0L, track.durationSeconds.coerceAtLeast(1L))
        _playbackState.update {
            it.copy(
                activeTrack = track,
                isPlaying = true,
                positionSeconds = clampedPos,
                durationSeconds = track.durationSeconds
            )
        }
        startSynthLoop(track, clampedPos)
    }

    fun togglePlayPause() {
        val state = _playbackState.value
        val track = state.activeTrack ?: playlist.firstOrNull() ?: return
        if (state.isPlaying) {
            stopInternal()
            _playbackState.update { it.copy(isPlaying = false) }
        } else {
            val startPos = if (state.positionSeconds >= track.durationSeconds) 0L else state.positionSeconds
            playTrack(track, startPos)
        }
    }

    fun seekTo(seconds: Long) {
        val state = _playbackState.value
        val track = state.activeTrack ?: return
        val clamped = seconds.coerceIn(0L, track.durationSeconds)
        if (state.isPlaying) {
            playTrack(track, clamped)
        } else {
            _playbackState.update { it.copy(positionSeconds = clamped) }
        }
    }

    fun skipNext() {
        if (playlist.isEmpty()) return
        val state = _playbackState.value
        val currentIndex = playlist.indexOfFirst { it.id == state.activeTrack?.id }
        val nextTrack = if (state.isShuffling && playlist.size > 1) {
            playlist.filter { it.id != state.activeTrack?.id }.random()
        } else {
            val nextIdx = if (currentIndex == -1) 0 else (currentIndex + 1) % playlist.size
            playlist[nextIdx]
        }
        playTrack(nextTrack, 0L)
    }

    fun skipPrevious() {
        if (playlist.isEmpty()) return
        val state = _playbackState.value
        if (state.positionSeconds > 4L) {
            seekTo(0L)
            return
        }
        val currentIndex = playlist.indexOfFirst { it.id == state.activeTrack?.id }
        val prevIdx = if (currentIndex <= 0) playlist.lastIndex else currentIndex - 1
        playTrack(playlist[prevIdx], 0L)
    }

    fun toggleLoop() {
        _playbackState.update { it.copy(isLooping = !it.isLooping) }
    }

    fun toggleShuffle() {
        _playbackState.update { it.copy(isShuffling = !it.isShuffling) }
    }

    private fun stopInternal() {
        playbackJob?.cancel()
        playbackJob = null
        try {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.release()
        } catch (e: Exception) {
            Log.w(TAG, "AudioTrack cleanup notice: ${e.message}")
        } finally {
            audioTrack = null
        }
    }

    private fun startSynthLoop(track: MusicTrack, initialPositionSeconds: Long) {
        playbackJob = engineScope.launch {
            val minBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val player = try {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            } catch (e: Exception) {
                Log.w(TAG, "AudioTrack unavailable on device, running visual clock fallback: ${e.message}")
                null
            }
            audioTrack = player
            try {
                player?.play()
            } catch (_: Exception) {
            }

            var currentSample = initialPositionSeconds * SAMPLE_RATE
            val chunkSamples = SAMPLE_RATE / 4 // 250ms per chunk
            val buffer = ShortArray(chunkSamples)
            val totalSamples = track.durationSeconds * SAMPLE_RATE

            try {
                while (isActive) {
                    synthesizeChunk(track, currentSample, buffer)
                    if (player != null) {
                        try {
                            player.write(buffer, 0, buffer.size)
                        } catch (_: Exception) {
                            delay(250L)
                        }
                    } else {
                        delay(250L)
                    }

                    currentSample += chunkSamples
                    val newPosSec = (currentSample / SAMPLE_RATE).coerceAtMost(track.durationSeconds)
                    _playbackState.update { it.copy(positionSeconds = newPosSec) }

                    if (currentSample >= totalSamples) {
                        if (_playbackState.value.isLooping) {
                            currentSample = 0L
                            _playbackState.update { it.copy(positionSeconds = 0L) }
                        } else {
                            _playbackState.update { it.copy(isPlaying = false, positionSeconds = 0L) }
                            break
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                try {
                    player?.stop()
                    player?.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    fun release() {
        stopInternal()
    }

    suspend fun exportTrackToDevice(
        context: Context,
        track: MusicTrack,
        exportTitle: String,
        exportArtist: String,
        qualityKbps: Int
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val safeName = exportTitle
                .trim()
                .replace(Regex("[^a-zA-Z0-9_\\- ]"), "")
                .replace(" ", "_")
                .ifBlank { "MuseForge_Track" }
            val fileName = "${safeName}_${qualityKbps}kbps.wav"
            val renderSeconds = 12 // Crisp 12-second studio preview master for fast device export
            val wavBytes = renderTrackToWavBytes(track, renderSeconds)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Audio.Media.TITLE, exportTitle.trim())
                    put(MediaStore.Audio.Media.ARTIST, exportArtist.trim())
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
                    put(
                        MediaStore.Audio.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_MUSIC}/MuseForge"
                    )
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Could not create MediaStore entry.")
                resolver.openOutputStream(uri)?.use { stream ->
                    stream.write(wavBytes)
                } ?: throw IllegalStateException("Could not open output stream.")
                values.clear()
                values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } else {
                val dir = File(
                    context.getExternalFilesDir(Environment.DIRECTORY_MUSIC),
                    "MuseForge"
                )
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, fileName)
                FileOutputStream(file).use { it.write(wavBytes) }
            }
            Result.success("Music/MuseForge/$fileName")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Export failed", e)
            Result.failure(e)
        }
    }

    private fun renderTrackToWavBytes(track: MusicTrack, seconds: Int): ByteArray {
        val totalSamples = SAMPLE_RATE * seconds
        val pcmSamples = ShortArray(totalSamples)
        synthesizeChunk(track, 0L, pcmSamples)

        val dataByteSize = pcmSamples.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataByteSize)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1) // PCM
            putShort(1) // Mono
            putInt(SAMPLE_RATE)
            putInt(SAMPLE_RATE * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray())
            putInt(dataByteSize)
        }.array()

        val out = ByteArrayOutputStream(44 + dataByteSize)
        out.write(header)
        val byteBuf = ByteBuffer.allocate(dataByteSize).order(ByteOrder.LITTLE_ENDIAN)
        pcmSamples.forEach { byteBuf.putShort(it) }
        out.write(byteBuf.array())
        return out.toByteArray()
    }

    private fun synthesizeChunk(track: MusicTrack, startSample: Long, outBuffer: ShortArray) {
        val bpm = track.bpm.coerceIn(60L, 160L).toDouble()
        val beatDurationSec = 60.0 / bpm
        val chords = parseChordRoots(track.chordProgression)
        val seed = track.synthSeed
        val scaleIntervals = listOf(0, 3, 5, 7, 10, 12, 15)

        for (i in outBuffer.indices) {
            val t = (startSample + i).toDouble() / SAMPLE_RATE
            val beatPos = t / beatDurationSec
            val beatIndex = beatPos.toInt()
            val beatFrac = beatPos - beatIndex
            val barIndex = beatIndex / 4
            val chordFreq = chords[barIndex % chords.size]

            // Warm analog pad chord (root + minor third/fifth)
            val pad = (
                sin(2.0 * PI * chordFreq * t) * 0.30 +
                    sin(2.0 * PI * (chordFreq * 1.1892) * t) * 0.20 +
                    sin(2.0 * PI * (chordFreq * 1.4983) * t) * 0.22
                ) * (0.65 + 0.35 * sin(2.0 * PI * 0.25 * t))

            // Sub bass pulse
            val bassEnv = exp(-3.5 * beatFrac)
            val bass = sin(2.0 * PI * (chordFreq * 0.5) * t) * 0.35 * bassEnv

            // Deterministic synthwave arpeggio melody
            val stepIndex = (beatPos * 2.0).toInt()
            val stepFrac = (beatPos * 2.0) - stepIndex
            val noteOffset = scaleIntervals[((stepIndex * 3 + seed.toInt()) and 0x7FFFFFFF) % scaleIntervals.size]
            val melodyFreq = chordFreq * 2.0 * Math.pow(2.0, noteOffset / 12.0)
            val melodyEnv = exp(-6.0 * stepFrac)
            val melody = sin(2.0 * PI * melodyFreq * t) * 0.22 * melodyEnv

            // Soft kick on beats 0 and 2
            val kickEnv = if (beatIndex % 2 == 0) exp(-18.0 * beatFrac) else 0.0
            val kick = sin(2.0 * PI * (55.0 + 90.0 * exp(-25.0 * beatFrac)) * beatFrac) * 0.32 * kickEnv

            val mixed = (pad + bass + melody + kick).coerceIn(-0.95, 0.95)
            outBuffer[i] = (mixed * Short.MAX_VALUE * 0.55).toInt().toShort()
        }
    }

    private fun parseChordRoots(progression: String): List<Double> {
        val tokens = progression.split("-", " ", ",", "|").map { it.trim() }.filter { it.isNotEmpty() }
        val freqs = tokens.mapNotNull { token ->
            val root = token.take(2).let {
                if (it.length == 2 && (it[1] == '#' || it[1] == 'b')) it else token.take(1)
            }
            when (root.uppercase()) {
                "C" -> 130.81
                "C#", "DB" -> 138.59
                "D" -> 146.83
                "D#", "EB" -> 155.56
                "E" -> 164.81
                "F" -> 174.61
                "F#", "GB" -> 185.00
                "G" -> 196.00
                "G#", "AB" -> 207.65
                "A" -> 220.00
                "A#", "BB" -> 233.08
                "B" -> 246.94
                else -> null
            }
        }
        return if (freqs.isNotEmpty()) freqs else listOf(220.00, 174.61, 130.81, 196.00)
    }

    companion object {
        fun buildWaveformBars(seed: Long, count: Int = 42): List<Float> {
            return List(count) { idx ->
                val v = abs(sin((idx + 1) * 0.63 + (seed % 97) * 0.19))
                (0.22f + 0.76f * v.toFloat()).coerceIn(0.20f, 0.98f)
            }
        }
    }
}
