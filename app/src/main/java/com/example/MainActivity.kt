package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.ai.configureAppCheck
import com.example.data.model.AppLanguage
import com.example.data.model.AppStrings
import com.example.data.viewmodel.AudioSyncViewModel
import com.example.data.viewmodel.NavigationTab
import com.example.ui.components.GoogleAccountModalDialog
import com.example.ui.screens.AiStudioScreen
import com.example.ui.screens.AuthWelcomeScreen
import com.example.ui.screens.CloudSyncScreen
import com.example.ui.screens.RecorderVaultScreen
import com.example.ui.screens.RecordingsListScreen
import com.example.ui.screens.StreamFrScreen
import com.example.ui.screens.TermuxMacroScreen
import com.example.ui.theme.AudioSyncHubTheme
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSynced

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            AudioSyncHubTheme {
                AudioSyncHubRoot()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioSyncHubRoot(
    viewModel: AudioSyncViewModel = viewModel()
) {
    val context = LocalContext.current
    val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
    val pendingResolution by viewModel.pendingAuthResolution.collectAsStateWithLifecycle()
    val pendingGoogleSignInIntent by viewModel.pendingGoogleSignInIntent.collectAsStateWithLifecycle()
    val lang by viewModel.appLanguage.collectAsStateWithLifecycle()
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val isVerifyingLive by viewModel.isVerifyingLive.collectAsStateWithLifecycle()
    val isLocalOfflineMode by viewModel.isLocalOfflineMode.collectAsStateWithLifecycle()
    val savedAccounts by viewModel.savedGoogleAccounts.collectAsStateWithLifecycle()
    val sqliteDiagnostics by viewModel.sqliteDiagnostics.collectAsStateWithLifecycle()
    val isAutoLoginEnabled by viewModel.isAutoLoginEnabled.collectAsStateWithLifecycle()

    var showAccountDialog by remember { mutableStateOf(false) }

    val driveResolutionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.handleDriveAuthorizationIntentResult(result.data)
    }

    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        viewModel.handleGoogleSignInIntentResult(result.data)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        viewModel.attemptAutoGoogleSignIn(context)
    }

    LaunchedEffect(pendingResolution) {
        val intent = pendingResolution ?: return@LaunchedEffect
        viewModel.consumePendingAuthResolution()
        driveResolutionLauncher.launch(IntentSenderRequest.Builder(intent).build())
    }

    LaunchedEffect(pendingGoogleSignInIntent) {
        val intent = pendingGoogleSignInIntent ?: return@LaunchedEffect
        viewModel.consumePendingGoogleSignInIntent()
        googleSignInLauncher.launch(intent)
    }

    if (!authState.isSignedIn && !isLocalOfflineMode) {
        AuthWelcomeScreen(
            authState = authState,
            savedAccounts = savedAccounts,
            sqliteDiagnostics = sqliteDiagnostics,
            isAutoLoginEnabled = isAutoLoginEnabled,
            language = lang,
            onToggleLanguage = viewModel::toggleLanguage,
            onToggleAutoLogin = viewModel::toggleAutoLogin,
            onSignInGoogleReal = { viewModel.signInWithGoogle(context, alsoAuthorizeDrive = true) },
            onConnectOAuthDirect = { viewModel.connectWithGoogleOAuthDirect(context) },
            onSwitchSavedAccount = { account -> viewModel.switchGoogleAccount(account, context) },
            onRemoveSavedAccount = { email -> viewModel.removeSavedGoogleAccount(email) },
            onContinueOfflineSqlite = viewModel::enterLocalOfflineMode
        )
        return
    }

    if (showAccountDialog) {
        GoogleAccountModalDialog(
            authState = authState,
            savedAccounts = savedAccounts,
            sqliteDiagnostics = sqliteDiagnostics,
            isVerifyingLive = isVerifyingLive,
            isAutoLoginEnabled = isAutoLoginEnabled,
            language = lang,
            onToggleAutoLogin = viewModel::toggleAutoLogin,
            onSignInGoogle = { viewModel.signInWithGoogle(context, alsoAuthorizeDrive = true) },
            onConnectOAuthDirect = { viewModel.connectWithGoogleOAuthDirect(context) },
            onAuthorizeDrive = { viewModel.authorizeGoogleDrive(context) },
            onVerifyLive = viewModel::verifyLiveGoogleConnection,
            onSwitchAccount = { account -> viewModel.switchGoogleAccount(account, context) },
            onRemoveSavedAccount = { email -> viewModel.removeSavedGoogleAccount(email) },
            onSignOut = viewModel::signOutGoogleDrive,
            onOpenSyncTab = { viewModel.setTab(NavigationTab.CLOUD_SYNC) },
            onDismiss = { showAccountDialog = false }
        )
    }

    val navItems = listOf(
        Triple(NavigationTab.RECORDER_VAULT, AppStrings.navRecorder(lang), Icons.Filled.Mic),
        Triple(NavigationTab.RECORDINGS_LIST, AppStrings.navFiles(lang), Icons.Filled.Folder),
        Triple(NavigationTab.STREAM_TV_FR, AppStrings.navStream(lang), Icons.Filled.LiveTv),
        Triple(NavigationTab.CLOUD_SYNC, AppStrings.navSync(lang), Icons.Filled.CloudSync),
        Triple(NavigationTab.TERMUX_MACROS, AppStrings.navMacros(lang), Icons.Filled.Terminal),
        Triple(NavigationTab.AI_STUDIO, AppStrings.navAi(lang), Icons.Filled.AutoAwesome)
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = stringResource(R.string.app_name),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val shortEmail = authState.email?.substringBefore("@")?.take(14) ?: "1976ilies"
                            val statusColor = when {
                                authState.isDriveAuthorized -> EmeraldSynced
                                authState.isSignedIn -> CyanPrimary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            val statusLabel = when {
                                authState.isDriveAuthorized -> if (lang == AppLanguage.FR) "Galaxy S24 • Mode Réel actif ($shortEmail)" else "Galaxy S24 • Real Mode active ($shortEmail)"
                                authState.isSignedIn -> if (lang == AppLanguage.FR) "Galaxy S24 • Drive à autoriser ($shortEmail)" else "Galaxy S24 • Authorize Drive ($shortEmail)"
                                else -> if (lang == AppLanguage.FR) "Galaxy S24 • Mode Local" else "Galaxy S24 • Local Mode"
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(statusColor)
                                )
                                Text(
                                    text = statusLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = statusColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    actions = {
                        TextButton(
                            onClick = { showAccountDialog = true },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("google_account_topbar_btn")
                        ) {
                            if (authState.isSignedIn) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(EmeraldSynced)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = authState.email?.substringBefore("@")?.take(14)
                                        ?: "1976ilies",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = EmeraldSynced,
                                    fontWeight = FontWeight.SemiBold
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.AccountCircle,
                                    contentDescription = if (lang == AppLanguage.FR) "Connexion compte Google" else "Google Sign-In",
                                    tint = CyanPrimary
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (lang == AppLanguage.FR) "Connexion" else "Sign in",
                                    maxLines = 1,
                                    color = CyanPrimary
                                )
                            }
                        }

                        TextButton(
                            onClick = viewModel::toggleLanguage,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("language_toggle_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Translate,
                                contentDescription = if (lang == AppLanguage.FR) "Version Française active (basculer en anglais)" else "English version active (switch to French)"
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (lang == AppLanguage.FR) "🇫🇷 FR" else "🇬🇧 EN",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        navItems.forEach { (tab, label, icon) ->
                            NavigationBarItem(
                                selected = currentTab == tab,
                                onClick = { viewModel.setTab(tab) },
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail {
                        navItems.forEach { (tab, label, icon) ->
                            NavigationRailItem(
                                selected = currentTab == tab,
                                onClick = { viewModel.setTab(tab) },
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    when (currentTab) {
                        NavigationTab.RECORDER_VAULT -> RecorderVaultScreen(viewModel)
                        NavigationTab.RECORDINGS_LIST -> RecordingsListScreen(viewModel)
                        NavigationTab.STREAM_TV_FR -> StreamFrScreen(viewModel)
                        NavigationTab.CLOUD_SYNC -> CloudSyncScreen(viewModel)
                        NavigationTab.RCLONE_CONFIG,
                        NavigationTab.TERMUX_MACROS -> TermuxMacroScreen(viewModel)
                        NavigationTab.AI_STUDIO -> AiStudioScreen(viewModel)
                    }
                }
            }
        }
    }
}
