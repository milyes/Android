package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.viewmodel.AudioSyncViewModel
import com.example.data.viewmodel.NavigationTab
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
    val recordings by viewModel.recordings.collectAsState()
    val query by viewModel.searchQuery.collectAsState()
    val playerState by viewModel.playerState.collectAsState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
            .testTag("recordings_list_screen")
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = viewModel::updateSearchQuery,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Rechercher") },
            label = { Text("Rechercher une capture") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("recordings_search_input")
        )

        Spacer(modifier = Modifier.height(12.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(recordings, key = { it.id }) { rec ->
                val isPlayingThis = playerState.playingRecordingId == rec.id && playerState.isPlaying
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = SlateSurface),
                    modifier = Modifier.fillMaxWidth()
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
                                    contentDescription = "Play or pause",
                                    tint = CyanPrimary
                                )
                            }

                            FilledTonalIconButton(
                                onClick = { viewModel.runRcloneSync(rec) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CloudUpload,
                                    contentDescription = "Téléverser sur Google Drive",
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
                                    contentDescription = "Analyser avec IA",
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
                                    contentDescription = "Supprimer l'enregistrement",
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
