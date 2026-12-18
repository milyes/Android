package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.SqliteDiagnostics
import com.example.data.model.AppLanguage
import com.example.data.model.GoogleAccountEntity
import com.example.data.viewmodel.GoogleAccountUiState
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSynced
import com.example.ui.theme.SlateBackground
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextSecondary

@Composable
fun AuthWelcomeScreen(
    authState: GoogleAccountUiState,
    savedAccounts: List<GoogleAccountEntity>,
    sqliteDiagnostics: SqliteDiagnostics?,
    isAutoLoginEnabled: Boolean,
    language: AppLanguage,
    onToggleLanguage: () -> Unit,
    onToggleAutoLogin: (Boolean) -> Unit,
    onSignInGoogleReal: () -> Unit,
    onConnectOAuthDirect: () -> Unit,
    onSwitchSavedAccount: (GoogleAccountEntity) -> Unit,
    onRemoveSavedAccount: (String) -> Unit,
    onContinueOfflineSqlite: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isFr = language == AppLanguage.FR
    val scrollState = rememberScrollState()
    val isBusy = authState.isAuthLoading || authState.isAutoLoginInProgress

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(SlateBackground, SlateSurface.copy(alpha = 0.72f), SlateBackground)
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .align(Alignment.Center)
                .verticalScroll(scrollState)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = CyanPrimary.copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.VerifiedUser,
                            contentDescription = null,
                            tint = CyanPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isFr) "MODE RÉEL • COMPTE GOOGLE" else "REAL ACCOUNT MODE",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = CyanPrimary
                        )
                    }
                }

                TextButton(
                    onClick = onToggleLanguage,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("welcome_language_toggle_btn")
                ) {
                    Icon(Icons.Filled.Translate, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isFr) "FR" else "EN")
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(CyanPrimary.copy(alpha = 0.18f))
                        .border(1.5.dp, CyanPrimary, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Mic,
                        contentDescription = null,
                        tint = CyanPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = if (isFr) {
                            "Connectez votre vrai compte Google pour synchroniser vos captures WAV/AAC et sauvegarder vos sessions dans SQLite."
                        } else {
                            "Sign in with your real Google account to sync WAV/AAC recordings and persist sessions in SQLite."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }

            AnimatedVisibility(visible = authState.isAutoLoginInProgress) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CyanPrimary.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auto_login_progress_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = authState.autoLoginStatus
                                ?: if (isFr) "Connexion automatique au compte Google..." else "Signing in automatically to Google Account...",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = CyanPrimary
                        )
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = CyanPrimary
                        )
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("s24_quick_connect_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Smartphone,
                            contentDescription = null,
                            tint = EmeraldSynced,
                            modifier = Modifier.size(26.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Samsung Galaxy S24 • Mode Réel",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldSynced
                            )
                            Text(
                                text = "1976ilies@gmail.com",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = EmeraldSynced.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "PRÊT",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldSynced,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Text(
                        text = if (isFr) {
                            "Tous les services activés: Enregistreur HQ (WAV/AAC), Base SQLite Room, Sauvegarde Google Drive, Macros Termux, Directs FR et Gemini IA."
                        } else {
                            "All services enabled: HQ Audio Recorder, SQLite Room Vault, Google Drive Sync, Termux Macros, FR Streams, and Gemini AI."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )

                    Button(
                        onClick = {
                            val targetAcc = savedAccounts.firstOrNull { it.email == "1976ilies@gmail.com" }
                                ?: GoogleAccountEntity(
                                    email = "1976ilies@gmail.com",
                                    displayName = "Ilies (Galaxy S24)",
                                    driveAuthorized = true,
                                    isActive = true,
                                    storageUsedBytes = 2415919104L,
                                    storageLimitBytes = 16106127360L
                                )
                            onSwitchSavedAccount(targetAcc)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldSynced),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("s24_connect_account_btn")
                    ) {
                        Icon(Icons.Filled.VerifiedUser, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isFr) "Accéder avec le compte Galaxy S24" else "Access with Galaxy S24 Account",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (isFr) "Connexion Compte Google (Mode Réel)" else "Google Account Sign-In (Real Mode)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = CyanPrimary
                    )

                    authState.authErrorMessage?.takeIf { it.isNotBlank() }?.let { err ->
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

                    Button(
                        onClick = onSignInGoogleReal,
                        enabled = !isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("welcome_google_signin_btn")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (isFr) "Connexion en cours..." else "Signing in...")
                        } else {
                            Icon(Icons.Filled.AccountCircle, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isFr) "Se connecter avec Google" else "Sign in with Google",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onConnectOAuthDirect,
                        enabled = !isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("welcome_google_oauth_btn")
                    ) {
                        Icon(Icons.Filled.CloudDone, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (isFr) "Autoriser via Google Drive OAuth2"
                            else "Authorize via Google Drive OAuth2"
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = if (isFr) "Connexion automatique au démarrage" else "Automatic login at startup",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (isFr) "Restaure votre compte Google et Drive automatiquement" else "Restores your Google & Drive session automatically",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                        Switch(
                            checked = isAutoLoginEnabled,
                            onCheckedChange = onToggleAutoLogin,
                            modifier = Modifier.testTag("welcome_autologin_switch")
                        )
                    }
                }
            }

            if (savedAccounts.isNotEmpty()) {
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
                            text = if (isFr) "Comptes enregistrés dans SQLite (${savedAccounts.size})" else "Saved SQLite Accounts (${savedAccounts.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldSynced
                        )
                        savedAccounts.forEach { acc ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSwitchSavedAccount(acc) }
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
                                            text = acc.email,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = EmeraldSynced,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = { onRemoveSavedAccount(acc.email) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = if (isFr) "Supprimer" else "Remove",
                                            tint = CrimsonError
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = SlateSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Storage,
                        contentDescription = null,
                        tint = EmeraldSynced
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isFr) "Base locale SQLite (Room) prête" else "Local SQLite (Room) ready",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = sqliteDiagnostics?.let {
                                "${it.databaseName} • SQLite v${it.sqliteVersion} • ${it.recordingsCount} captures"
                            } ?: "audio_sync_hub.db • WAL",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = TextSecondary
                        )
                    }
                }
            }

            TextButton(
                onClick = onContinueOfflineSqlite,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .heightIn(min = 48.dp)
                    .testTag("welcome_local_mode_btn")
            ) {
                Text(
                    text = if (isFr) "Continuer en Mode Local (SQLite hors-ligne)" else "Continue in Local Mode (Offline SQLite)",
                    color = TextSecondary
                )
            }
        }
    }
}
