package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.audio.AudioQualityProfile
import com.example.data.cloud.formatBytes
import com.example.data.model.AppLanguage
import com.example.data.viewmodel.AudioSyncViewModel
import com.example.ui.components.MicrophoneActivityVisualizer
import com.example.ui.theme.AmberPending
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSynced
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextSecondary
import java.util.Locale

@Composable
fun RecorderVaultScreen(
    viewModel: AudioSyncViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val recorderState by viewModel.recorderState.collectAsState()
    val selectedProfile by viewModel.selectedQualityProfile.collectAsState()
    val recordings by viewModel.recordings.collectAsState()
    val lang by viewModel.appLanguage.collectAsState()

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

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
            .testTag("recorder_vault_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (lang == AppLanguage.FR) "Studio Micro Local HQ" else "Local HQ Microphone Studio",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = CyanPrimary
                    )

                    MicrophoneActivityVisualizer(
                        isRecording = recorderState.isRecording,
                        isPaused = recorderState.isPaused,
                        amplitudes = recorderState.liveAmplitudes
                    )

                    val mins = recorderState.durationSeconds / 60
                    val secs = recorderState.durationSeconds % 60
                    Text(
                        text = String.format(Locale.US, "%02d:%02d", mins, secs),
                        style = MaterialTheme.typography.headlineMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        text = if (recorderState.isRecording) {
                            "${recorderState.currentFileName} • ${formatBytes(recorderState.fileSizeBytes)}"
                        } else {
                            selectedProfile.label
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    OutlinedTextField(
                        value = customFileName,
                        onValueChange = { customFileName = it },
                        enabled = !recorderState.isRecording,
                        label = { Text(if (lang == AppLanguage.FR) "Nom du fichier" else "File name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("recording_name_input")
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        Button(
                            onClick = {
                                if (recorderState.isRecording) {
                                    viewModel.stopAndSaveRecording()
                                } else {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        viewModel.startRecording(customFileName, selectedProfile)
                                    } else {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (recorderState.isRecording) CrimsonError else EmeraldSynced
                            ),
                            modifier = Modifier
                                .height(56.dp)
                                .testTag("toggle_record_btn")
                        ) {
                            Icon(
                                imageVector = if (recorderState.isRecording) Icons.Filled.Stop else Icons.Filled.Mic,
                                contentDescription = if (recorderState.isRecording) "Stop recording" else "Start recording",
                                tint = if (recorderState.isRecording) Color.White else Color.Black
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    recorderState.isRecording && lang == AppLanguage.FR -> "Arrêter & Sauver"
                                    recorderState.isRecording -> "Stop & Save"
                                    lang == AppLanguage.FR -> "Démarrer Micro"
                                    else -> "Start Recording"
                                },
                                color = if (recorderState.isRecording) Color.White else Color.Black,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (recorderState.isRecording) {
                            FilledTonalIconButton(
                                onClick = { viewModel.togglePauseRecording() },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("pause_record_btn")
                            ) {
                                Icon(
                                    imageVector = if (recorderState.isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                    contentDescription = "Pause or resume recording",
                                    tint = AmberPending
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
                                    contentDescription = "Cancel recording",
                                    tint = CrimsonError
                                )
                            }
                        }
                    }

                    if (micPermissionDenied) {
                        Text(
                            text = "Permission microphone refusée. Autorisez l'accès micro dans les réglages.",
                            color = CrimsonError,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    recorderState.errorMessage?.let { err ->
                        Text(text = err, color = CrimsonError, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        item {
            Text(
                text = if (lang == AppLanguage.FR) "Captures récentes (${recordings.size})" else "Recent captures (${recordings.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }

        items(recordings.take(4), key = { it.id }) { rec ->
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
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
                            color = TextSecondary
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
