package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.audio.AudioQualityProfile
import com.example.data.cloud.formatBytes
import com.example.data.model.AppLanguage
import com.example.data.viewmodel.AudioSyncViewModel
import com.example.ui.components.AudioWaveformVisualizer
import java.util.Locale

@Composable
fun AudioRecorderScreen(
    viewModel: AudioSyncViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val recorderState by viewModel.recorderState.collectAsStateWithLifecycle()
    val selectedProfile by viewModel.selectedQualityProfile.collectAsStateWithLifecycle()
    val recordings by viewModel.recordings.collectAsStateWithLifecycle()
    val lang by viewModel.appLanguage.collectAsStateWithLifecycle()

    var customFileName by remember { mutableStateOf("capture_zcore") }
    var micPermissionDenied by remember { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            micPermissionDenied = false
            viewModel.startRecording(customFileName, selectedProfile)
        } else {
            micPermissionDenied = true
        }
    }

    val isFr = lang == AppLanguage.FR
    val toggleRecording: () -> Unit = {
        if (recorderState.isRecording) {
            viewModel.stopAndSaveRecording()
        } else {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                micPermissionDenied = false
                viewModel.startRecording(customFileName, selectedProfile)
            } else {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
            .testTag("audio_recorder_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ElevatedCard(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                elevation = CardDefaults.elevatedCardElevation(defaultElevation = 4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.GraphicEq,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = if (isFr) "Enregistreur Audio M3" else "M3 Audio Recorder",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        AssistChip(
                            onClick = {},
                            enabled = false,
                            label = {
                                Text(
                                    text = when {
                                        recorderState.isRecording && recorderState.isPaused -> if (isFr) "En pause" else "Paused"
                                        recorderState.isRecording -> if (isFr) "Enregistrement" else "Recording"
                                        else -> if (isFr) "Prêt" else "Ready"
                                    }
                                )
                            }
                        )
                    }

                    AudioWaveformVisualizer(
                        isRecording = recorderState.isRecording,
                        isPaused = recorderState.isPaused,
                        amplitudes = recorderState.liveAmplitudes
                    )

                    val mins = recorderState.durationSeconds / 60
                    val secs = recorderState.durationSeconds % 60
                    Text(
                        text = String.format(Locale.US, "%02d:%02d", mins, secs),
                        style = MaterialTheme.typography.displaySmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = if (recorderState.isRecording) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.testTag("recording_timer_text")
                    )

                    Text(
                        text = if (recorderState.isRecording) {
                            "${recorderState.currentFileName} • ${formatBytes(recorderState.fileSizeBytes)}"
                        } else {
                            selectedProfile.label
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = customFileName,
                        onValueChange = { customFileName = it },
                        enabled = !recorderState.isRecording,
                        label = { Text(if (isFr) "Nom de l'enregistrement" else "Recording file name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("recording_name_input")
                    )

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(AudioQualityProfile.entries) { profile ->
                            FilterChip(
                                selected = selectedProfile == profile,
                                enabled = !recorderState.isRecording,
                                onClick = { viewModel.setQualityProfile(profile) },
                                label = { Text(profile.label) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Material 3 primary record toggle button (Start / Stop)
                        FilledIconToggleButton(
                            checked = recorderState.isRecording,
                            onCheckedChange = { toggleRecording() },
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledIconToggleButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                checkedContainerColor = MaterialTheme.colorScheme.errorContainer,
                                checkedContentColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
                            modifier = Modifier
                                .size(64.dp)
                                .testTag("toggle_record_icon_btn")
                        ) {
                            Icon(
                                imageVector = if (recorderState.isRecording) Icons.Filled.Stop else Icons.Filled.Mic,
                                contentDescription = if (recorderState.isRecording) {
                                    if (isFr) "Arrêter l'enregistrement" else "Stop recording"
                                } else {
                                    if (isFr) "Démarrer l'enregistrement" else "Start recording"
                                },
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        Button(
                            onClick = toggleRecording,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (recorderState.isRecording) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            ),
                            modifier = Modifier
                                .height(56.dp)
                                .semantics { role = Role.Switch }
                                .testTag("toggle_record_btn")
                        ) {
                            Icon(
                                imageVector = if (recorderState.isRecording) Icons.Filled.Stop else Icons.Filled.Mic,
                                contentDescription = null
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    recorderState.isRecording && isFr -> "Arrêter"
                                    recorderState.isRecording -> "Stop Recording"
                                    isFr -> "Enregistrer"
                                    else -> "Start Recording"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }

                        AnimatedVisibility(visible = recorderState.isRecording) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalIconButton(
                                    onClick = { viewModel.togglePauseRecording() },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("pause_record_btn")
                                ) {
                                    Icon(
                                        imageVector = if (recorderState.isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                        contentDescription = if (isFr) "Pause ou reprendre" else "Pause or resume"
                                    )
                                }
                                FilledTonalIconButton(
                                    onClick = { viewModel.cancelRecording() },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("cancel_record_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = if (isFr) "Annuler l'enregistrement" else "Cancel recording",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }

                    if (micPermissionDenied) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (isFr) {
                                    "Permission microphone refusée. Autorisez l'accès micro pour enregistrer."
                                } else {
                                    "Microphone permission denied. Grant mic access to record audio."
                                },
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    recorderState.errorMessage?.let { err ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = err,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = if (isFr) "Captures récentes (${recordings.size})" else "Recent recordings (${recordings.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }

        items(recordings.take(4), key = { it.id }) { rec ->
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(rec.title, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${rec.fileName} • ${rec.durationSeconds}s • ${rec.syncStatus}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = { viewModel.analyzeRecordingWithAi(rec) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("IA")
                    }
                }
            }
        }
    }
}
