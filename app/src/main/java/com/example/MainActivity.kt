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
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.AppLanguage
import com.example.data.model.AppStrings
import com.example.data.viewmodel.AudioSyncViewModel
import com.example.data.viewmodel.NavigationTab
import com.example.ui.screens.AiStudioScreen
import com.example.ui.screens.CloudSyncScreen
import com.example.ui.screens.RecorderVaultScreen
import com.example.ui.screens.RecordingsListScreen
import com.example.ui.screens.StreamFrScreen
import com.example.ui.screens.TermuxMacroScreen
import com.example.ui.theme.AudioSyncHubTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
    val currentTab by viewModel.currentTab.collectAsState()
    val pendingResolution by viewModel.pendingAuthResolution.collectAsState()
    val lang by viewModel.appLanguage.collectAsState()

    val driveResolutionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.handleDriveAuthorizationIntentResult(result.data)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(pendingResolution) {
        val intent = pendingResolution ?: return@LaunchedEffect
        viewModel.consumePendingAuthResolution()
        driveResolutionLauncher.launch(IntentSenderRequest.Builder(intent).build())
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
                        Text(
                            text = stringResource(R.string.app_name),
                            fontWeight = FontWeight.Bold
                        )
                    },
                    actions = {
                        TextButton(
                            onClick = viewModel::toggleLanguage,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("language_toggle_btn")
                        ) {
                            Icon(Icons.Filled.Translate, contentDescription = "Changer de langue")
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (lang == AppLanguage.FR) "FR" else "EN")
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
