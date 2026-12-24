package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.SqliteDiagnostics
import com.example.data.model.AppLanguage
import com.example.data.model.GoogleAccountEntity
import com.example.data.viewmodel.GoogleAccountUiState
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSynced
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextSecondary
import java.text.DateFormat
import java.util.Date

@Composable
fun GoogleAccountModalDialog(
    authState: GoogleAccountUiState,
    savedAccounts: List<GoogleAccountEntity>,
    sqliteDiagnostics: SqliteDiagnostics?,
    isVerifyingLive: Boolean,
    isAutoLoginEnabled: Boolean,
    language: AppLanguage,
    onToggleAutoLogin: (Boolean) -> Unit,
    onSignInGoogle: () -> Unit,
    onConnectOAuthDirect: () -> Unit,
    onAuthorizeDrive: () -> Unit,
    onVerifyLive: () -> Unit,
    onSwitchAccount: (GoogleAccountEntity) -> Unit,
    onRemoveSavedAccount: (String) -> Unit,
    onSignOut: () -> Unit,
    onOpenSyncTab: () -> Unit,
    onDismiss: () -> Unit
) {
    val isFr = language == AppLanguage.FR

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SlateSurface,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (authState.isSignedIn) EmeraldSynced.copy(alpha = 0.2f)
                            else CyanPrimary.copy(alpha = 0.16f)
                        )
                        .border(
                            1.dp,
                            if (authState.isSignedIn) EmeraldSynced else CyanPrimary,
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (authState.isSignedIn) {
                        val initials = (authState.displayName ?: authState.email ?: "G")
                            .trim()
                            .take(2)
                            .uppercase()
                        Text(
                            text = initials,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldSynced
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.AccountCircle,
                            contentDescription = null,
                            tint = CyanPrimary
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (authState.isSignedIn) {
                            if (isFr) "Compte Google • Mode Réel" else "Google Account • Real Mode"
                        } else {
                            if (isFr) "Mode Local (Hors-ligne)" else "Local Mode (Offline)"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (authState.isSignedIn) {
                            authState.email ?: (if (isFr) "Session Google active" else "Active Google session")
                        } else {
                            if (isFr) "Non connecté à Google" else "Not signed in to Google"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (authState.isSignedIn) EmeraldSynced else TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (authState.isSignedIn) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dialog_device_s24_badge")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Smartphone,
                                    contentDescription = null,
                                    tint = CyanPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (isFr) "Samsung Galaxy S24 • UI Connectée" else "Samsung Galaxy S24 • UI Connected",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = CyanPrimary
                                )
                            }
                            Text(
                                text = authState.displayName?.takeIf { it.isNotBlank() } ?: "Ilies (Galaxy S24)",
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = authState.email ?: "1976ilies@gmail.com",
                                style = MaterialTheme.typography.bodySmall,
                                color = EmeraldSynced,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (authState.isDriveAuthorized) {
                                    if (isFr) "Mode Réel actif • Tous les services actifs (Enregistreur, SQLite, Drive, Macros, Direct FR, Gemini IA)"
                                    else "Real Mode active • All services active (Recorder, SQLite, Drive, Macros, Live FR, Gemini AI)"
                                } else {
                                    if (isFr) "Mode Réel prêt • Enregistreur, SQLite, Macros, Direct FR, Gemini IA actifs (autorisez Drive OAuth2)"
                                    else "Real Mode ready • Recorder, SQLite, Macros, Live FR, Gemini AI active (authorize Drive OAuth2)"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.VerifiedUser,
                                    contentDescription = null,
                                    tint = if (authState.isDriveAuthorized) EmeraldSynced else TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (authState.isDriveAuthorized) {
                                        if (isFr) "Google Drive OAuth2 autorisé (Mode Réel)" else "Google Drive OAuth2 authorized (Real Mode)"
                                    } else {
                                        if (isFr) "Compte Google connecté • Drive en attente" else "Google Account signed in • Drive pending"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (authState.isDriveAuthorized) EmeraldSynced else TextSecondary
                                )
                            }
                            authState.lastVerifiedAt?.let { ts ->
                                val timeText = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ts))
                                Text(
                                    text = if (isFr) "Vérifié en direct à $timeText" else "Live verified at $timeText",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldSynced
                                )
                            }
                        }
                    }
                }

                authState.authErrorMessage?.takeIf { it.isNotBlank() }?.let { msg ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = CrimsonError.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = CrimsonError,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (savedAccounts.isNotEmpty()) {
                    Text(
                        text = if (isFr) "Comptes enregistrés (SQLite)" else "Saved Accounts (SQLite)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSecondary
                    )
                    savedAccounts.take(3).forEach { saved ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSwitchAccount(saved) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = saved.displayName ?: saved.email,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = saved.email,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (saved.isActive) EmeraldSynced else TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { onRemoveSavedAccount(saved.email) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = if (isFr) "Supprimer le compte" else "Remove account",
                                        tint = CrimsonError
                                    )
                                }
                            }
                        }
                    }
                }

                sqliteDiagnostics?.let { diag ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Storage,
                            contentDescription = null,
                            tint = CyanPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "SQLite ${diag.sqliteVersion} • ${diag.recordingsCount} rec • ${diag.googleAccountsCount} acc",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }

                if (authState.isAutoLoginInProgress) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dialog_autologin_progress"),
                        color = CyanPrimary
                    )
                    Text(
                        text = authState.autoLoginStatus
                            ?: if (isFr) "Connexion automatique en cours..." else "Automatic sign-in in progress...",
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
                        text = if (isFr) "Connexion automatique" else "Auto-login at startup",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    Switch(
                        checked = isAutoLoginEnabled,
                        onCheckedChange = onToggleAutoLogin,
                        modifier = Modifier.testTag("dialog_autologin_switch")
                    )
                }

                Button(
                    onClick = onSignInGoogle,
                    enabled = !authState.isAuthLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("dialog_google_signin_btn")
                ) {
                    if (authState.isAuthLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(Icons.Filled.AccountCircle, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (authState.isSignedIn) {
                                if (isFr) "Changer de compte Google" else "Switch Google Account"
                            } else {
                                if (isFr) "Se connecter avec Google" else "Sign in with Google"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (!authState.isSignedIn) {
                    OutlinedButton(
                        onClick = onConnectOAuthDirect,
                        enabled = !authState.isAuthLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("dialog_google_oauth_btn")
                    ) {
                        Icon(Icons.Filled.CloudDone, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isFr) "Connexion OAuth2 Google" else "Google OAuth2 Connect")
                    }
                } else if (!authState.isDriveAuthorized) {
                    OutlinedButton(
                        onClick = onAuthorizeDrive,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("dialog_authorize_drive_btn")
                    ) {
                        Icon(Icons.Filled.CloudDone, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isFr) "Autoriser Google Drive" else "Authorize Google Drive")
                    }
                } else {
                    OutlinedButton(
                        onClick = onVerifyLive,
                        enabled = !isVerifyingLive,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("dialog_verify_live_btn")
                    ) {
                        if (isVerifyingLive) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isFr) "Vérifier connexion en direct" else "Verify Live Connection")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = {
                            onDismiss()
                            onOpenSyncTab()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(if (isFr) "Sync & SQLite" else "Sync & SQLite")
                    }
                    if (authState.isSignedIn) {
                        TextButton(
                            onClick = onSignOut,
                            colors = ButtonDefaults.textButtonColors(contentColor = CrimsonError),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("dialog_google_signout_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isFr) "Déconnexion" else "Sign out")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(if (isFr) "Fermer" else "Close")
            }
        }
    )
}
