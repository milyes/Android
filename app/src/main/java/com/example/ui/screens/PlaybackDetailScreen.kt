package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AppLanguage
import com.example.data.model.AudioRecording
import com.example.data.viewmodel.PlayerState
import com.example.ui.components.SeekableWaveformScrubber
import com.example.ui.components.WaveformScrubberUtils
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSynced
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextSecondary
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PlaybackDetailScreen(
    recording: AudioRecording,
    playerState: PlayerState,
    waveformSamples: List<Int>,
    language: AppLanguage,
    onBack: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekToFraction: (Float) -> Unit,
    onSeekBySeconds: (Int) -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleLoop: () -> Unit,
    onSyncToDrive: () -> Unit,
    onAnalyzeWithAi: () -> Unit,
    onOpenInMacros: () -> Unit,
    onDeleteRecording: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val isFr = language == AppLanguage.FR
    val scrollState = rememberScrollState()

    val isThisRecording = playerState.playingRecordingId == recording.id
    val isPlaying = isThisRecording && playerState.isPlaying
    val durationMs = if (isThisRecording && playerState.durationMs > 0) {
        playerState.durationMs
    } else {
        recording.durationSeconds.coerceAtLeast(1) * 1000
    }
    val currentPosMs = if (isThisRecording) {
        playerState.currentPositionMs.coerceIn(0, durationMs)
    } else {
        0
    }
    val effectiveWaveform = remember(waveformSamples, recording.waveformData) {
        waveformSamples.ifEmpty { WaveformScrubberUtils.parseWaveformCsv(recording.waveformData) }
    }
    val fileExt = remember(recording.fileName) {
        recording.fileName.substringAfterLast('.', "AUDIO").uppercase(Locale.ROOT)
    }
    val hasLocalFile = remember(recording.localPath) {
        val f = File(recording.localPath)
        f.exists() && f.isFile && f.length() > 44L
    }
    val recordedDateText = remember(recording.timestamp) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(recording.timestamp))
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp)
            .testTag("playback_detail_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header bar with Back action & status badges
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalIconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("playback_back_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = if (isFr) "Retour aux fichiers" else "Back to files"
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = recording.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = recording.fileName,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Surface(
                shape = RoundedCornerShape(50),
                color = if (recording.isSynced) EmeraldSynced.copy(alpha = 0.16f) else CyanPrimary.copy(alpha = 0.14f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (recording.isSynced) Icons.Filled.CloudDone else Icons.Filled.Storage,
                        contentDescription = null,
                        tint = if (recording.isSynced) EmeraldSynced else CyanPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = fileExt,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (recording.isSynced) EmeraldSynced else CyanPrimary
                    )
                }
            }
        }

        // Interactive Seekable Waveform Scrubber
        SeekableWaveformScrubber(
            waveformSamples = effectiveWaveform,
            currentPositionMs = currentPosMs,
            durationMs = durationMs,
            isPlaying = isPlaying,
            onSeekToFraction = onSeekToFraction
        )

        playerState.playbackError?.takeIf { it.isNotBlank() && isThisRecording }?.let { err ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = CrimsonError.copy(alpha = 0.14f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = CrimsonError,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        // Transport Controls Card
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = SlateSurface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onToggleLoop,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("playback_loop_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Repeat,
                            contentDescription = if (isFr) "Lecture en boucle" else "Repeat loop",
                            tint = if (playerState.isLooping) CyanPrimary else TextSecondary
                        )
                    }

                    FilledTonalIconButton(
                        onClick = { onSeekBySeconds(-10) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("playback_rewind10_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Replay10,
                            contentDescription = if (isFr) "Reculer de 10 secondes" else "Rewind 10 seconds"
                        )
                    }

                    FilledIconButton(
                        onClick = onTogglePlayPause,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (isPlaying) EmeraldSynced else CyanPrimary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .testTag("playback_play_pause_btn")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    FilledTonalIconButton(
                        onClick = { onSeekBySeconds(10) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("playback_forward10_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Forward10,
                            contentDescription = if (isFr) "Avancer de 10 secondes" else "Forward 10 seconds"
                        )
                    }

                    OutlinedButton(
                        onClick = onCycleSpeed,
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("playback_speed_btn")
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.2gx", playerState.playbackSpeed),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (hasLocalFile) {
                            if (isFr) "Audio local prêt (MediaPlayer)" else "Local audio ready (MediaPlayer)"
                        } else {
                            if (isFr) "Chronologie SQLite (aperçu)" else "SQLite timeline preview"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasLocalFile) EmeraldSynced else TextSecondary
                    )
                    Text(
                        text = if (isFr) "Reste -${WaveformScrubberUtils.formatDurationMs((durationMs - currentPosMs).coerceAtLeast(0))}"
                        else "Remaining -${WaveformScrubberUtils.formatDurationMs((durationMs - currentPosMs).coerceAtLeast(0))}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = TextSecondary
                    )
                }
            }
        }

        // SQLite Metadata Card
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = SlateSurface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (isFr) "Métadonnées SQLite (ID #${recording.id})" else "SQLite Record Metadata (ID #${recording.id})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = CyanPrimary
                )
                MetadataRow(
                    label = if (isFr) "Source" else "Source",
                    value = recording.sourceStream
                )
                MetadataRow(
                    label = if (isFr) "Date" else "Recorded",
                    value = recordedDateText
                )
                MetadataRow(
                    label = if (isFr) "Taille / Durée" else "Size / Duration",
                    value = "${recording.fileSizeMb} MB • ${WaveformScrubberUtils.formatDurationMs(durationMs)}"
                )
                MetadataRow(
                    label = if (isFr) "Statut Cloud" else "Sync Status",
                    value = recording.syncStatus
                )
                MetadataRow(
                    label = if (isFr) "Chemin local" else "Local Path",
                    value = recording.localPath
                )
                MetadataRow(
                    label = if (isFr) "Chemin Drive" else "Cloud Path",
                    value = recording.cloudPath
                )
            }
        }

        // Transcription / AI Summary if available in SQLite
        if (recording.transcription.isNotBlank() || recording.aiSummary.isNotBlank()) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isFr) "Notes & Synthèse SQLite" else "SQLite Notes & Summary",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = EmeraldSynced
                    )
                    if (recording.transcription.isNotBlank()) {
                        Text(
                            text = recording.transcription,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (recording.aiSummary.isNotBlank()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Text(
                            text = recording.aiSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        // Actions Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onSyncToDrive,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("playback_sync_btn")
            ) {
                Icon(Icons.Filled.CloudUpload, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isFr) "Sync Drive" else "Drive Sync", maxLines = 1)
            }

            FilledTonalButton(
                onClick = onAnalyzeWithAi,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("playback_ai_btn")
            ) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isFr) "IA Studio" else "AI Summary", maxLines = 1)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onOpenInMacros,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("playback_macros_btn")
            ) {
                Icon(Icons.Filled.Terminal, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isFr) "Post-traitement Termux" else "Termux Macros", maxLines = 1)
            }

            OutlinedButton(
                onClick = onDeleteRecording,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonError),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("playback_delete_btn")
            ) {
                Icon(Icons.Filled.Delete, contentDescription = if (isFr) "Supprimer" else "Delete")
            }
        }
    }
}

@Composable
private fun MetadataRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            modifier = Modifier.width(108.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(1f)
        )
    }
}
