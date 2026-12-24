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
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Translate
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
import com.example.data.model.AppLanguage
import com.example.data.model.AppStrings
import com.example.data.viewmodel.AudioSyncViewModel
import com.example.data.viewmodel.NavigationTab
import com.example.ui.components.DriveStorageQuotaCard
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
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val isFr = appLanguage == AppLanguage.FR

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
            DriveStorageQuotaCard(
                driveState = driveState,
                remoteFilesCount = remoteFiles.size,
                driveScope = rcloneParams.driveScope,
                isRefreshing = isLoadingFiles || isVerifyingLive,
                language = appLanguage,
                onRefreshQuota = viewModel::refreshRemoteFiles,
                onVerifyLive = viewModel::verifyLiveGoogleConnection,
                onAuthorizeDrive = { viewModel.authorizeGoogleDrive(context) },
                onSignInGoogle = { viewModel.signInWithGoogle(context, alsoAuthorizeDrive = true) }
            )
        }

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
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("s24_cloud_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Smartphone,
                                contentDescription = null,
                                tint = CyanPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                val bannerEmail = driveState.email ?: "1976ilies@gmail.com"
                                val bannerColor = if (driveState.hasValidToken) EmeraldSynced else CyanPrimary
                                Text(
                                    text = if (driveState.hasValidToken) {
                                        if (isFr) "Samsung Galaxy S24 • Mode Réel Actif" else "Samsung Galaxy S24 • Real Mode Active"
                                    } else {
                                        if (isFr) "Samsung Galaxy S24 • En attente OAuth2 Drive" else "Samsung Galaxy S24 • Drive OAuth2 Pending"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = bannerColor
                                )
                                Text(
                                    text = if (driveState.hasValidToken) {
                                        if (isFr) "$bannerEmail • Google Drive OAuth2 actif (Micro HQ, SQLite Vault, Drive Sync, Macros, Gemini IA)"
                                        else "$bannerEmail • Google Drive OAuth2 active (HQ Mic, SQLite Vault, Drive Sync, Macros, Gemini AI)"
                                    } else {
                                        if (isFr) "$bannerEmail • Autorisez Google Drive (drive.file) ci-dessous pour activer la synchronisation réelle."
                                        else "$bannerEmail • Authorize Google Drive (drive.file) below to enable live cloud sync."
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }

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
                                    text = if (isFr) {
                                        if (driveState.isSignedIn) "GOOGLE DRIVE • MODE RÉEL" else "MODE LOCAL • Connexion Google"
                                    } else {
                                        if (driveState.isSignedIn) "GOOGLE DRIVE • REAL MODE" else "LOCAL MODE • Google Sign-In"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (driveState.isSignedIn) EmeraldSynced else CyanPrimary
                                )
                            }
                            if (driveState.isSignedIn) {
                                Text(
                                    text = if (isFr) "Authentification Google & Stockage Drive (sans Firebase Cloud)"
                                    else "Google Authentication & Drive Storage (no Firebase Cloud)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                            Text(
                                text = when {
                                    driveState.hasValidToken ->
                                        if (isFr) "Connecté: ${driveState.email ?: driveState.displayName ?: "Compte Google"} • Drive OK"
                                        else "Connected: ${driveState.email ?: driveState.displayName ?: "Google Account"} • Drive OK"
                                    driveState.isSignedIn ->
                                        if (isFr) "Compte Google: ${driveState.email ?: driveState.displayName ?: "Connecté"} (Drive non autorisé)"
                                        else "Google Account: ${driveState.email ?: driveState.displayName ?: "Connected"} (Drive unauthorized)"
                                    else -> if (isFr) "Aucun compte Google connecté" else "No Google account connected"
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
                                    text = if (isFr) "Vérifié en direct à $formatted" else "Verified live at $formatted",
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
                                    contentDescription = if (isFr) "Déconnecter le compte Google" else "Sign out Google account",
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
                            text = if (isFr) "Connexion automatique au démarrage" else "Auto-login on app startup",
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
                                text = if (driveState.isSignedIn) {
                                    if (isFr) "Changer de compte Google" else "Switch Google account"
                                } else {
                                    if (isFr) "Connexion Compte Google (Mode Réel)" else "Sign In with Google (Real Mode)"
                                },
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
                            Text(if (isFr) "Connexion OAuth2 Google directe" else "Direct Google OAuth2 Connection")
                        }
                        TextButton(
                            onClick = viewModel::promptRealAccountConnection,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(if (isFr) "Ouvrir l'écran de connexion Mode Réel" else "Open Real Mode Welcome Screen")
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
                            Text(if (isFr) "Autoriser Google Drive (drive.file)" else "Authorize Google Drive (drive.file)")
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
                            Text(if (isFr) "Vérifier connexion Google en direct" else "Verify Google connection live")
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(if (isFr) "Sync automatique après capture" else "Auto-sync after recording")
                            Switch(checked = isAutoSync, onCheckedChange = viewModel::toggleAutoSync)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(if (isFr) "Synchroniser uniquement en Wi-Fi" else "Sync only on Wi-Fi")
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
                                label = { Text(if (isFr) "Dossier cible Google Drive" else "Target Google Drive Folder") },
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
                                Icon(
                                    imageVector = Icons.Filled.Save,
                                    contentDescription = if (isFr) "Enregistrer le dossier Drive" else "Save Drive folder"
                                )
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
                                Text(if (isFr) "Tout Synchroniser" else "Sync All")
                            }
                            FilledTonalIconButton(
                                onClick = viewModel::refreshRemoteFiles,
                                enabled = !isLoadingFiles,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = if (isFr) "Actualiser fichiers Drive" else "Refresh Drive files"
                                )
                            }
                        }
                    }

                    TextButton(
                        onClick = { showManualTokenSection = !showManualTokenSection },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(if (isFr) "Mode avancé : Jeton OAuth2 Bearer manuel" else "Advanced: Manual OAuth2 Bearer token")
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
                            label = { Text(if (isFr) "Jeton OAuth2 Bearer" else "OAuth2 Bearer token") },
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
                            Text(if (isFr) "Appliquer Jeton Bearer" else "Apply Bearer token")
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

        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("language_settings_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Translate, contentDescription = null, tint = CyanPrimary)
                        Text(
                            text = AppStrings.languagePreferenceTitle(appLanguage),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = CyanPrimary
                        )
                    }
                    Text(
                        text = if (isFr) {
                            "Sélectionnez la langue de l'application. La Version Française (FR) est configurée par défaut."
                        } else {
                            "Select interface language. French Version (FR) is enabled by default."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = isFr,
                            onClick = { viewModel.setLanguage(AppLanguage.FR) },
                            label = {
                                Text(
                                    text = AppStrings.frenchLanguageLabel(),
                                    fontWeight = if (isFr) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("select_fr_chip")
                        )
                        FilterChip(
                            selected = !isFr,
                            onClick = { viewModel.setLanguage(AppLanguage.EN) },
                            label = {
                                Text(
                                    text = AppStrings.englishLanguageLabel(),
                                    fontWeight = if (!isFr) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("select_en_chip")
                        )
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
                            text = if (isFr) "Comptes Google sauvegardés (SQLite: ${savedAccounts.size})"
                            else "Saved Google accounts (SQLite: ${savedAccounts.size})",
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
                                            text = "${acc.email} • ${if (acc.isActive) (if (isFr) "Actif" else "Active") else (if (isFr) "Enregistré" else "Saved")}",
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
                                            contentDescription = if (isFr) "Retirer le compte" else "Remove account",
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
                                text = if (isFr) "Stockage local SQLite (Room)" else "Local SQLite Storage (Room)",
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
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = if (isFr) "Actualiser diagnostics SQLite" else "Refresh SQLite diagnostics"
                            )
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
                            text = "${if (isFr) "Taille sur disque" else "Size on disk"}: ${formatBytes(diag.databaseSizeBytes)}",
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
                            text = if (isFr) "Initialisation de la base SQLite..." else "Initializing SQLite database...",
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
                            Text(
                                text = if (isFr) "Sauver -> Drive" else "Backup -> Drive",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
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
                            Text(
                                text = if (isFr) "Restaurer" else "Restore",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (!driveState.hasValidToken) {
                        Text(
                            text = if (isFr) "Connectez Google Drive pour activer la sauvegarde/restauration SQLite."
                            else "Connect Google Drive to enable SQLite backup/restore.",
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
                            Text(
                                text = if (isFr) "Purger les journaux SQLite (${syncLogs.size})"
                                else "Clear SQLite logs (${syncLogs.size})"
                            )
                        }
                    }
                }
            }
        }

        if (remoteFiles.isNotEmpty()) {
            item {
                Text(
                    text = if (isFr) "Fichiers sur Google Drive (${remoteFiles.size})"
                    else "Files on Google Drive (${remoteFiles.size})",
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
                                imageVector = Icons.Filled.CloudDownload,
                                contentDescription = if (isFr) "Télécharger vers SQLite local" else "Download to local SQLite",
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
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = if (isFr) "Ouvrir sur Drive" else "Open on Drive"
                                )
                            }
                        }
                        IconButton(
                            onClick = { viewModel.deleteRemoteDriveFile(file) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = if (isFr) "Supprimer de Drive" else "Delete from Drive",
                                tint = CrimsonError
                            )
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = if (isFr) "Journal de synchronisation (${syncLogs.size})"
                else "Sync operations log (${syncLogs.size})",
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
