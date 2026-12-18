package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AppLanguage
import com.example.data.viewmodel.AudioSyncViewModel
import com.example.data.viewmodel.NavigationTab
import com.example.ui.components.WaveformScrubberUtils
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSynced
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextSecondary

@Composable
fun RecordingsListScreen(
    viewModel: AudioSyncViewModel,
    modifier: Modifier = Modifier
) {
    val recordings by viewModel.recordings.collectAsStateWithLifecycle()
    val query by viewModel.searchQuery.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val selectedRecording by viewModel.selectedPlaybackRecording.collectAsStateWithLifecycle()
    val detailWaveformSamples by viewModel.detailWaveformSamples.collectAsStateWithLifecycle()
    val language by viewModel.appLanguage.collectAsStateWithLifecycle()
    val isFr = language == AppLanguage.FR

    val detailRec = selectedRecording
    if (detailRec != null) {
        PlaybackDetailScreen(
            recording = detailRec,
            playerState = playerState,
            waveformSamples = detailWaveformSamples,
            language = language,
            onBack = viewModel::closePlaybackDetail,
            onTogglePlayPause = { viewModel.togglePlayPause(detailRec) },
            onSeekToFraction = { fraction -> viewModel.seekToFraction(detailRec, fraction) },
            onSeekBySeconds = { delta -> viewModel.seekBySeconds(detailRec, delta) },
            onCycleSpeed = viewModel::cyclePlaybackSpeed,
            onToggleLoop = viewModel::togglePlaybackLoop,
            onSyncToDrive = { viewModel.runRcloneSync(detailRec) },
            onAnalyzeWithAi = {
                viewModel.analyzeRecordingWithAi(detailRec)
                viewModel.closePlaybackDetail()
                viewModel.setTab(NavigationTab.AI_STUDIO)
            },
            onOpenInMacros = {
                viewModel.selectMacroTargetRecording(detailRec.id)
                viewModel.closePlaybackDetail()
                viewModel.setTab(NavigationTab.TERMUX_MACROS)
            },
            onDeleteRecording = { viewModel.deleteRecording(detailRec) },
            modifier = modifier
        )
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
            .testTag("recordings_list_screen")
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = viewModel::updateSearchQuery,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = if (isFr) "Rechercher" else "Search") },
            label = { Text(if (isFr) "Rechercher une capture vocale" else "Search recordings") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("recordings_search_input")
        )

        Spacer(modifier = Modifier.height(12.dp))

        if (recordings.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.GraphicEq,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = if (isFr) "Aucun enregistrement trouvé dans SQLite" else "No recordings found in SQLite",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(recordings, key = { it.id }) { rec ->
                    val isCurrentTrack = playerState.playingRecordingId == rec.id
                    val isPlayingThis = isCurrentTrack && playerState.isPlaying
                    val trackDurationMs = if (isCurrentTrack && playerState.durationMs > 0) {
                        playerState.durationMs
                    } else {
                        rec.durationSeconds.coerceAtLeast(1) * 1000
                    }

                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = SlateSurface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.openPlaybackDetail(rec) }
                            .testTag("recording_card_${rec.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(rec.title, fontWeight = FontWeight.Bold)
                                    Text(
                                        "${rec.fileName} • ${rec.durationSeconds}s • ${rec.fileSizeMb} MB",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                                if (rec.isSynced) {
                                    Icon(
                                        imageVector = Icons.Filled.CloudDone,
                                        contentDescription = "Synchronisé sur Google Drive",
                                        tint = EmeraldSynced
                                    )
                                }
                            }

                            if (isCurrentTrack) {
                                val progress = (playerState.currentPositionMs.toFloat() / trackDurationMs.toFloat())
                                    .coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { progress },
                                    color = if (isPlayingThis) EmeraldSynced else CyanPrimary,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    text = "${WaveformScrubberUtils.formatDurationMs(playerState.currentPositionMs)} / ${WaveformScrubberUtils.formatDurationMs(trackDurationMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = CyanPrimary
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilledTonalIconButton(
                                    onClick = { viewModel.togglePlayPause(rec) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isPlayingThis) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                        contentDescription = if (isPlayingThis) (if (isFr) "Mettre en pause" else "Pause") else (if (isFr) "Lire" else "Play"),
                                        tint = CyanPrimary
                                    )
                                }

                                FilledTonalIconButton(
                                    onClick = { viewModel.openPlaybackDetail(rec) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("open_playback_detail_btn_${rec.id}")
                                 ) {
                                    Icon(
                                        imageVector = Icons.Filled.GraphicEq,
                                        contentDescription = if (isFr) "Ouvrir lecteur waveform détaillé" else "Open detailed waveform player",
                                        tint = CyanPrimary
                                    )
                                }

                                FilledTonalIconButton(
                                    onClick = { viewModel.runRcloneSync(rec) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CloudUpload,
                                        contentDescription = if (isFr) "Téléverser sur Google Drive" else "Upload to Google Drive",
                                        tint = EmeraldSynced
                                    )
                                }

                                FilledTonalIconButton(
                                    onClick = {
                                        viewModel.analyzeRecordingWithAi(rec)
                                        viewModel.setTab(NavigationTab.AI_STUDIO)
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AutoAwesome,
                                        contentDescription = if (isFr) "Analyser avec Gemini IA" else "Analyze with Gemini AI",
                                        tint = MaterialTheme.colorScheme.secondary
                                    )
                                }

                                Spacer(modifier = Modifier.weight(1f))

                                IconButton(
                                    onClick = { viewModel.deleteRecording(rec) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = if (isFr) "Supprimer l'enregistrement" else "Delete recording",
                                        tint = CrimsonError
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
