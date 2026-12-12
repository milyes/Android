package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.cloud.formatBytes
import com.example.data.viewmodel.AudioSyncViewModel
import com.example.data.viewmodel.NavigationTab
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSynced
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextSecondary

@Composable
fun CloudSyncScreen(
    viewModel: AudioSyncViewModel,
    modifier: Modifier = Modifier
) {
    BackHandler { viewModel.setTab(NavigationTab.RECORDER_VAULT) }

    val context = LocalContext.current
    val driveState by viewModel.driveAccountState.collectAsState()
    val remoteFiles by viewModel.remoteDriveFiles.collectAsState()
    val isLoadingFiles by viewModel.isLoadingRemoteFiles.collectAsState()
    val isSyncing by viewModel.isSyncingActive.collectAsState()
    val syncPercent by viewModel.syncProgressPercent.collectAsState()
    val uploadProgress by viewModel.uploadProgress.collectAsState()
    val syncLogs by viewModel.syncLogs.collectAsState()
    val isAutoSync by viewModel.isAutoSyncEnabled.collectAsState()

    var manualTokenInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
            .testTag("cloud_sync_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Google Drive Sync Manager",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = CyanPrimary
                            )
                            Text(
                                text = if (driveState.hasValidToken) {
                                    "Connecté: ${driveState.email ?: driveState.displayName ?: "Compte Google"}"
                                } else {
                                    "Non connecté à Google Drive"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (driveState.hasValidToken) EmeraldSynced else TextSecondary
                            )
                        }
                        if (driveState.hasValidToken) {
                            IconButton(
                                onClick = viewModel::signOutGoogleDrive,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Logout,
                                    contentDescription = "Déconnecter Google Drive",
                                    tint = CrimsonError
                                )
                            }
                        }
                    }

                    if (driveState.storageLimitBytes > 0L) {
                        Text(
                            text = "Quota Drive: ${formatBytes(driveState.storageUsedBytes)} / ${formatBytes(driveState.storageLimitBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }

                    if (!driveState.hasValidToken) {
                        Button(
                            onClick = { viewModel.signInWithGoogle(context) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("drive_signin_btn")
                        ) {
                            Icon(Icons.Filled.CloudDone, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Connecter Google Drive (OAuth2)", fontWeight = FontWeight.Bold)
                        }
                        OutlinedTextField(
                            value = manualTokenInput,
                            onValueChange = { manualTokenInput = it },
                            label = { Text("Ou jeton OAuth2 Bearer manuel") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedButton(
                            onClick = {
                                viewModel.applyManualOAuthToken(manualTokenInput)
                                manualTokenInput = ""
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Appliquer Jeton Bearer")
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Sync automatique après capture")
                            Switch(checked = isAutoSync, onCheckedChange = viewModel::toggleAutoSync)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = viewModel::batchSyncAllPending,
                                enabled = !isSyncing,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("drive_batch_sync_btn")
                            ) {
                                Icon(Icons.Filled.CloudSync, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Tout Synchroniser")
                            }
                            FilledTonalIconButton(
                                onClick = viewModel::refreshRemoteFiles,
                                enabled = !isLoadingFiles,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = "Actualiser fichiers Drive")
                            }
                        }
                    }

                    if (isSyncing) {
                        LinearProgressIndicator(
                            progress = { syncPercent / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                        uploadProgress?.let { p ->
                            Text(
                                text = "${p.fileName}: ${p.percent}% (${p.formattedSpeed}, ETA ${p.formattedEta})",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        }

        if (remoteFiles.isNotEmpty()) {
            item {
                Text(
                    text = "Fichiers sur Google Drive (${remoteFiles.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            items(remoteFiles, key = { it.id }) { file ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = SlateSurface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(file.name, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${formatBytes(file.sizeBytes)} • ${file.mimeType}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        file.webViewLink?.let { url ->
                            IconButton(
                                onClick = {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Ouvrir sur Drive")
                            }
                        }
                        IconButton(
                            onClick = { viewModel.deleteRemoteDriveFile(file) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Supprimer de Drive", tint = CrimsonError)
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Journal de synchronisation (${syncLogs.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }

        items(syncLogs.take(10), key = { it.id }) { log ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = SlateSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text(
                        text = "[${log.status}] ${log.commandExecuted}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = log.errorMessage ?: log.bytesTransferred,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (log.errorMessage != null) CrimsonError else EmeraldSynced
                    )
                }
            }
        }
    }
}
