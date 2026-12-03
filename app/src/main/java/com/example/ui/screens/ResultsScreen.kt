package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.audio.PlaybackState
import com.example.audio.SynthAudioEngine
import com.example.model.AiTaskState
import com.example.model.MusicTrack
import com.example.model.coverResForKey
import com.example.model.formatTimeSeconds
import com.example.ui.components.CenteredStudioContainer
import com.example.ui.components.GradientPillButton
import com.example.ui.components.WaveformBarsRow
import com.example.ui.theme.OnPrimary
import com.example.ui.theme.Primary
import com.example.ui.theme.PrimaryContainer
import com.example.ui.theme.Secondary
import com.example.ui.theme.SecondaryContainer
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.SurfaceContainerHigh
import com.example.ui.theme.SurfaceContainerLow
import com.example.ui.theme.SurfaceContainerLowest

@Composable
fun ResultsScreen(
    promptSummary: String,
    takes: List<MusicTrack>,
    playbackState: PlaybackState,
    aiTaskState: AiTaskState,
    onTogglePlayTrack: (MusicTrack) -> Unit,
    onToggleFavorite: (MusicTrack) -> Unit,
    onExportTrack: (MusicTrack) -> Unit,
    onOpenPlayer: (MusicTrack) -> Unit,
    onRegenerate: () -> Unit,
    onOpenInStudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isBusy = aiTaskState is AiTaskState.Loading

    CenteredStudioContainer(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Prompt Summary Pill & "2 Takes" Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = SurfaceContainerHigh,
                    shape = CircleShape,
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = Primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = promptSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Secondary.copy(alpha = 0.14f))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "${takes.size} Takes",
                        style = MaterialTheme.typography.labelSmall,
                        color = Secondary
                    )
                }
            }

            // Track Variation Cards
            takes.forEachIndexed { idx, track ->
                val isCurrentTrack = playbackState.activeTrack?.id == track.id && track.id.isNotBlank()
                val isTrackPlaying = isCurrentTrack && playbackState.isPlaying
                val progress = if (isCurrentTrack && playbackState.durationSeconds > 0) {
                    playbackState.positionSeconds.toFloat() / playbackState.durationSeconds.toFloat()
                } else {
                    if (isCurrentTrack) 0.45f else 0f
                }

                TrackVariationCard(
                    track = track,
                    isActive = isCurrentTrack,
                    isPlaying = isTrackPlaying,
                    progressFraction = progress,
                    onCardClick = { onOpenPlayer(track) },
                    onPlayPauseClick = { onTogglePlayTrack(track) },
                    onFavoriteClick = { onToggleFavorite(track) },
                    onDownloadClick = { onExportTrack(track) },
                    modifier = Modifier.testTag("result_card_${idx + 1}")
                )
            }

            // Footer Actions: Regenerate & Open in Studio
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onRegenerate,
                    enabled = !isBusy,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SurfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("results_regenerate_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Regenerate", style = MaterialTheme.typography.labelLarge)
                }

                GradientPillButton(
                    text = "Open in Studio",
                    onClick = onOpenInStudio,
                    height = 48.dp,
                    leadingIcon = {
                        Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(20.dp))
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("open_in_studio_button")
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun TrackVariationCard(
    track: MusicTrack,
    isActive: Boolean,
    isPlaying: Boolean,
    progressFraction: Float,
    onCardClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onDownloadClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bars = remember(track.synthSeed) {
        SynthAudioEngine.buildWaveformBars(track.synthSeed, count = 24)
    }

    Surface(
        color = SurfaceContainer,
        shape = RoundedCornerShape(16.dp),
        tonalElevation = if (isActive) 6.dp else 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onCardClick)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Row: Cover Art + Title & Metadata
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(RoundedCornerShape(14.dp))
                ) {
                    Image(
                        painter = painterResource(id = coverResForKey(track.coverKey)),
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .padding(6.dp)
                            .clip(CircleShape)
                            .background(SurfaceContainerLowest.copy(alpha = 0.85f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                            .align(Alignment.TopStart)
                    ) {
                        Text(
                            text = track.takeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isActive) Primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = formatTimeSeconds(track.durationSeconds),
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = if (isActive) Secondary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Text(
                        text = "${track.bpm} BPM • ${track.vocalStyle} Vocals",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TagChip(
                            label = track.genre,
                            bg = if (isActive) Primary.copy(alpha = 0.2f) else SurfaceContainerHigh,
                            fg = if (isActive) Primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TagChip(
                            label = track.mood,
                            bg = if (isActive) Secondary.copy(alpha = 0.2f) else SurfaceContainerHigh,
                            fg = if (isActive) Secondary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Middle Row: Play/Pause + Waveform Preview
            Surface(
                color = SurfaceContainerLow,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    IconButton(
                        onClick = onPlayPauseClick,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (isActive) {
                                    Brush.horizontalGradient(listOf(PrimaryContainer, SecondaryContainer))
                                } else {
                                    Brush.horizontalGradient(listOf(SurfaceContainerHigh, SurfaceContainerHigh))
                                }
                            )
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pause ${track.title}" else "Play ${track.title}",
                            tint = if (isActive) OnPrimary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    WaveformBarsRow(
                        bars = bars,
                        progressFraction = if (isActive) progressFraction.coerceAtLeast(0.42f) else 0f,
                        isPlaying = isPlaying,
                        interactive = false,
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .padding(horizontal = 4.dp)
                    )
                }
            }

            // Bottom Row: Status + Heart + Download
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isActive) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Secondary)
                        )
                    }
                    Text(
                        text = when {
                            isPlaying -> "Playing Preview"
                            isActive -> "Paused"
                            else -> "Tap play to preview"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isActive) Secondary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(
                        onClick = onFavoriteClick,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(SurfaceContainerHigh)
                    ) {
                        Icon(
                            imageVector = if (track.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = "Favorite ${track.title}",
                            tint = if (track.favorite) Primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    IconButton(
                        onClick = onDownloadClick,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(SurfaceContainerHigh)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = "Export ${track.title}",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TagChip(label: String, bg: Color, fg: Color) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = fg
        )
    }
}
