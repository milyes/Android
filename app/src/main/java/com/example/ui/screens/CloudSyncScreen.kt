package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.cloud.formatBytes
import com.example.data.viewmodel.AudioSyncViewModel
import com.example.data.viewmodel.NavigationTab
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSynced
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextSecondary
import java.text.DateFormat
import java.util.Date

@Composable
fun CloudSyncScreen(
    viewModel: AudioSyncViewModel,
    modifier: Modifier = Modifier
) {
    BackHandler { viewModel.setTab(NavigationTab.RECORDER_VAULT) }

    val context = LocalContext.current
    val driveState by viewModel.driveAccountState.collectAsStateWithLifecycle()
    val savedAccounts by viewModel.savedGoogleAccounts.collectAsStateWithLifecycle()
    val sqliteDiag by viewModel.sqliteDiagnostics.collectAsStateWithLifecycle()
    val remoteFiles by viewModel.remoteDriveFiles.collectAsStateWithLifecycle()
    val isLoadingFiles by viewModel.isLoadingRemoteFiles.collectAsStateWithLifecycle()
    val isVerifyingLive by viewModel.isVerifyingLive.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncingActive.collectAsStateWithLifecycle()
    val syncPercent by viewModel.syncProgressPercent.collectAsStateWithLifecycle()
    val uploadProgress by viewModel.uploadProgress.collectAsStateWithLifecycle()
    val syncLogs by viewModel.syncLogs.collectAsStateWithLifecycle()
    val isAutoSync by viewModel.isAutoSyncEnabled.collectAsStateWithLifecycle()
    val isAutoLogin by viewModel.isAutoLoginEnabled.collectAsStateWithLifecycle()
    val rcloneParams by viewModel.rcloneParams.collectAsStateWithLifecycle()

    var manualTokenInput by remember { mutableStateOf("") }
    var showManualTokenSection by remember { mutableStateOf(false) }
    var driveFolderInput by remember(rcloneParams.remotePath) { mutableStateOf(rcloneParams.remotePath) }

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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.VerifiedUser,
                                    contentDescription = null,
                                    tint = if (driveState.isSignedIn) EmeraldSynced else CyanPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (driveState.isSignedIn) {
                                        "GOOGLE DRIVE • MODE RÉEL"
                                    } else {
                                        "MODE LOCAL • Connexion Google"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (driveState.isSignedIn) EmeraldSynced else CyanPrimary
                                )
                            }
                            if (driveState.isSignedIn) {
                                Text(
                                    text = "Authentification Google & Stockage Drive (sans Firebase Cloud)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                            Text(
                                text = when {
                                    driveState.hasValidToken ->
                                        "Connecté: ${driveState.email ?: driveState.displayName ?: "Compte Google"} • Drive OK"
                                    driveState.isSignedIn ->
                                        "Compte Google: ${driveState.email ?: driveState.displayName ?: "Connecté"} (Drive non autorisé)"
                                    else -> "Aucun compte Google connecté"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = when {
                                    driveState.hasValidToken -> EmeraldSynced
                                    driveState.isSignedIn -> CyanPrimary
                                    else -> TextSecondary
                                }
                            )
                            driveState.displayName?.takeIf { it.isNotBlank() && it != driveState.email }?.let { name ->
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                            driveState.lastVerifiedAt?.let { ts ->
                                val formatted = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ts))
                                Text(
                                    text = "Vérifié en direct à $formatted",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldSynced
                                )
                            }
                        }
                        if (driveState.isSignedIn) {
                            IconButton(
                                onClick = viewModel::signOutGoogleDrive,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("drive_signout_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Logout,
                                    contentDescription = "Déconnecter le compte Google",
                                    tint = CrimsonError
                                )
                            }
                        }
                    }

                    driveState.authErrorMessage?.takeIf { it.isNotBlank() }?.let { err ->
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

                    if (driveState.storageLimitBytes > 0L) {
                        Text(
                            text = "Quota Drive: ${formatBytes(driveState.storageUsedBytes)} / ${formatBytes(driveState.storageLimitBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }

                    if (driveState.isAutoLoginInProgress) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("cloud_autologin_progress"),
                            color = CyanPrimary
                        )
                        Text(
                            text = driveState.autoLoginStatus ?: "Connexion automatique au compte Google...",
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanPrimary
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Connexion automatique au démarrage",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Switch(
                            checked = isAutoLogin,
                            onCheckedChange = viewModel::toggleAutoLogin,
                            modifier = Modifier.testTag("cloud_autologin_switch")
                        )
                    }

                    Button(
                        onClick = { viewModel.signInWithGoogle(context, alsoAuthorizeDrive = true) },
                        enabled = !driveState.isAuthLoading && !driveState.isAutoLoginInProgress,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("drive_signin_btn")
                    ) {
                        if (driveState.isAuthLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(
                                imageVector = if (driveState.isSignedIn) Icons.Filled.AccountCircle else Icons.Filled.CloudDone,
                                contentDescription = null
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (driveState.isSignedIn) "Changer de compte Google" else "Connexion Compte Google (Mode Réel)",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (!driveState.isSignedIn) {
                        OutlinedButton(
                            onClick = { viewModel.connectWithGoogleOAuthDirect(context) },
                            enabled = !driveState.isAuthLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("drive_oauth_direct_btn")
                        ) {
                            Icon(Icons.Filled.CloudDone, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Connexion OAuth2 Google directe")
                        }
                        TextButton(
                            onClick = viewModel::promptRealAccountConnection,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Ouvrir l'écran de connexion Mode Réel")
                        }
                    }

                    if (driveState.isSignedIn && !driveState.hasValidToken) {
                        OutlinedButton(
                            onClick = { viewModel.authorizeGoogleDrive(context) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("drive_authorize_btn")
                        ) {
                            Icon(Icons.Filled.CloudDone, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Autoriser Google Drive (drive.file)")
                        }
                    }

                    if (driveState.hasValidToken) {
                        OutlinedButton(
                            onClick = viewModel::verifyLiveGoogleConnection,
                            enabled = !isVerifyingLive,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("drive_verify_live_btn")
                        ) {
                            if (isVerifyingLive) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.VerifiedUser, contentDescription = null)
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Vérifier connexion Google en direct")
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Sync automatique après capture")
                            Switch(checked = isAutoSync, onCheckedChange = viewModel::toggleAutoSync)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Synchroniser uniquement en Wi-Fi")
                            Switch(
                                checked = rcloneParams.wifiOnlyConstraint,
                                onCheckedChange = viewModel::toggleWifiOnlySync,
                                modifier = Modifier.testTag("drive_wifi_only_switch")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = driveFolderInput,
                                onValueChange = { driveFolderInput = it },
                                label = { Text("Dossier cible Google Drive") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("drive_folder_input")
                            )
                            FilledTonalIconButton(
                                onClick = { viewModel.updateDriveRemoteFolder(driveFolderInput) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("drive_save_folder_btn")
                            ) {
                                Icon(Icons.Filled.Save, contentDescription = "Enregistrer le dossier Drive")
                            }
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

                    TextButton(
                        onClick = { showManualTokenSection = !showManualTokenSection },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Mode avancé : Jeton OAuth2 Bearer manuel")
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = if (showManualTokenSection) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null
                        )
                    }

                    if (showManualTokenSection) {
                        OutlinedTextField(
                            value = manualTokenInput,
                            onValueChange = { manualTokenInput = it },
                            label = { Text("Jeton OAuth2 Bearer") },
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

        if (savedAccounts.isNotEmpty()) {
            item {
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
                            text = "Comptes Google sauvegardés (SQLite: ${savedAccounts.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = CyanPrimary
                        )
                        savedAccounts.forEach { acc ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.switchGoogleAccount(acc, context) }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = acc.displayName ?: acc.email,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${acc.email} • ${if (acc.isActive) "Actif" else "Enregistré"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (acc.isActive) EmeraldSynced else TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.removeSavedGoogleAccount(acc.email) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = "Retirer le compte",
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

        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sqlite_status_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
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
                            Icon(Icons.Filled.Storage, contentDescription = null, tint = CyanPrimary)
                            Text(
                                text = "Stockage local SQLite (Room)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = CyanPrimary
                            )
                        }
                        FilledTonalIconButton(
                            onClick = viewModel::refreshSqliteDiagnostics,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("sqlite_refresh_btn")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Actualiser diagnostics SQLite")
                        }
                    }

                    val diag = sqliteDiag
                    if (diag != null) {
                        Text(
                            text = "${diag.databaseName} • SQLite v${diag.sqliteVersion} • ${diag.journalMode} • Schema v${diag.schemaVersion}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = EmeraldSynced
                        )
                        Text(
                            text = "Taille sur disque: ${formatBytes(diag.databaseSizeBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "Tables: audio_recordings=${diag.recordingsCount} | google_accounts=${diag.googleAccountsCount} | sync_logs=${diag.syncLogsCount} | command_macros=${diag.macrosCount}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = TextSecondary
                        )
                    } else {
                        Text(
                            text = "Initialisation de la base SQLite...",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = viewModel::backupSqliteVaultToGoogleDrive,
                            enabled = driveState.hasValidToken && !isSyncing,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("drive_backup_sqlite_btn")
                        ) {
                            Icon(Icons.Filled.CloudUpload, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sauver -> Drive", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = viewModel::restoreSqliteVaultFromGoogleDrive,
                            enabled = driveState.hasValidToken && !isSyncing,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("drive_restore_sqlite_btn")
                        ) {
                            Icon(Icons.Filled.Restore, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Restaurer", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    if (!driveState.hasValidToken) {
                        Text(
                            text = "Connectez Google Drive pour activer la sauvegarde/restauration SQLite.",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }

                    if (syncLogs.isNotEmpty()) {
                        OutlinedButton(
                            onClick = viewModel::clearSyncLogs,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("sqlite_clear_logs_btn")
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = CrimsonError)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Purger les journaux SQLite (${syncLogs.size})")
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
                        IconButton(
                            onClick = { viewModel.downloadRemoteDriveFileToLocal(file) },
                            enabled = !isSyncing,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("download_drive_file_btn_${file.id}")
                        ) {
                            Icon(
                                Icons.Filled.CloudDownload,
                                contentDescription = "Télécharger vers SQLite local",
                                tint = CyanPrimary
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
