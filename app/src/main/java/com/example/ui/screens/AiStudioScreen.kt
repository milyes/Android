package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.RemoveRedEye
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.data.ai.Ai23nStudioViewModel
import com.example.data.model.AudioRecording
import com.example.data.viewmodel.AudioSyncViewModel
import com.example.data.viewmodel.NavigationTab
import com.example.ui.components.Ai23nForensicSection
import com.example.ui.components.Ai23nWebViewDialog
import com.example.ui.components.Ia22VisionSection
import com.example.ui.theme.TextSecondary

enum class AiStudioSubMode {
    AUDIO_GEMINI,
    IA22_VISION,
    FORENSIC_ZERO_DEP
}

private data class ActiveHtml5Module(
    val title: String,
    val assetUrl: String
)

@Composable
fun AiStudioScreen(
    viewModel: AudioSyncViewModel,
    modifier: Modifier = Modifier,
    ai23nViewModel: Ai23nStudioViewModel = viewModel()
) {
    BackHandler {
        viewModel.setTab(NavigationTab.RECORDER_VAULT)
    }

    var activeMode by remember { mutableStateOf(AiStudioSubMode.AUDIO_GEMINI) }
    var activeHtml5Module by remember { mutableStateOf<ActiveHtml5Module?>(null) }

    val recordings by viewModel.recordings.collectAsState()
    val isAnalyzing by viewModel.isAiAnalyzing.collectAsState()
    val aiResult by viewModel.aiAnalysisResult.collectAsState()

    val visionState by ai23nViewModel.visionState.collectAsState()
    val forensicState by ai23nViewModel.forensicState.collectAsState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("ai_studio_screen")
    ) {
        // 3-Mode Top Switcher (Audio IA / IA22 Vision / Forensic 0-Dep)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AiModePill(
                selected = activeMode == AiStudioSubMode.AUDIO_GEMINI,
                onClick = { activeMode = AiStudioSubMode.AUDIO_GEMINI },
                icon = Icons.Filled.GraphicEq,
                label = stringResource(R.string.ai_mode_audio_label),
                testTag = "ai_mode_audio",
                modifier = Modifier.weight(1f)
            )
            AiModePill(
                selected = activeMode == AiStudioSubMode.IA22_VISION,
                onClick = { activeMode = AiStudioSubMode.IA22_VISION },
                icon = Icons.Filled.RemoveRedEye,
                label = stringResource(R.string.ai_mode_vision_label),
                testTag = "ai_mode_vision",
                modifier = Modifier.weight(1f)
            )
            AiModePill(
                selected = activeMode == AiStudioSubMode.FORENSIC_ZERO_DEP,
                onClick = { activeMode = AiStudioSubMode.FORENSIC_ZERO_DEP },
                icon = Icons.Filled.Security,
                label = stringResource(R.string.ai_mode_forensic_label),
                testTag = "ai_mode_forensic",
                modifier = Modifier.weight(1f)
            )
        }

        when (activeMode) {
            AiStudioSubMode.AUDIO_GEMINI -> {
                AudioGeminiStudioPane(
                    recordings = recordings,
                    isAnalyzing = isAnalyzing,
                    aiResult = aiResult,
                    onAnalyze = { recording, prompt ->
                        viewModel.analyzeRecordingWithAi(recording, prompt)
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            AiStudioSubMode.IA22_VISION -> {
                Ia22VisionSection(
                    state = visionState,
                    onCaptureBitmap = ai23nViewModel::setVisionCapturedBitmap,
                    onImportImageUri = ai23nViewModel::loadVisionImageFromUri,
                    onScanNetwork = ai23nViewModel::scanLocalNetwork192,
                    onIpChange = ai23nViewModel::updateIpAddress,
                    onConnectIp = ai23nViewModel::fetchIpCameraFrame,
                    onRegisterFace = ai23nViewModel::registerVisionFaceSignature,
                    onRecognizeFace = ai23nViewModel::recognizeVisionFaceSignature,
                    onClearFace = ai23nViewModel::clearVisionFaceSignature,
                    onBrightnessChange = ai23nViewModel::updateBrightness,
                    onContrastChange = ai23nViewModel::updateContrast,
                    onExportBin = ai23nViewModel::exportIa22BinPackage,
                    onUploadFileToDrive = viewModel::uploadAuxiliaryFileToDrive,
                    onOpenHtml5Module = {
                        activeHtml5Module = ActiveHtml5Module(
                            title = "AI23N // IA22 VISION — Standalone HTML5",
                            assetUrl = "file:///android_asset/aistudio/ai23n-ia22-vision__1__1be965c9.html"
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            AiStudioSubMode.FORENSIC_ZERO_DEP -> {
                Ai23nForensicSection(
                    state = forensicState,
                    onIngestDocuments = ai23nViewModel::ingestForensicDocuments,
                    onPurgeRam = ai23nViewModel::purgeForensicRam,
                    onExportMarkdown = ai23nViewModel::exportForensicReportMd,
                    onExportManifestJson = ai23nViewModel::exportForensicManifestJson,
                    onSealVault = ai23nViewModel::sealForensicVault,
                    onUnlockVault = ai23nViewModel::unlockForensicVault,
                    onUploadFileToDrive = viewModel::uploadAuxiliaryFileToDrive,
                    onOpenHtml5Module = {
                        activeHtml5Module = ActiveHtml5Module(
                            title = "AI23N — Studio Forensic (0-Dep) HTML5",
                            assetUrl = "file:///android_asset/aistudio/AI23N_PURE_NATIVE_30f375f8.html"
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    activeHtml5Module?.let { module ->
        Ai23nWebViewDialog(
            title = module.title,
            assetUrl = module.assetUrl,
            onDismiss = { activeHtml5Module = null }
        )
    }
}

@Composable
private fun AiModePill(
    selected: Boolean,
    onClick: () -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    testTag: String,
    modifier: Modifier = Modifier
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(16.dp)
            )
        },
        label = {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 12.sp
            )
        },
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag(testTag)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudioGeminiStudioPane(
    recordings: List<AudioRecording>,
    isAnalyzing: Boolean,
    aiResult: String?,
    onAnalyze: (AudioRecording, String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedRecordingId by remember { mutableStateOf<Long?>(null) }
    var promptInput by remember {
        mutableStateOf("Analyse la structure et les points clés de cette capture vocale Z-CORE.")
    }

    val selectedRecording = recordings.find { it.id == selectedRecordingId } ?: recordings.firstOrNull()

    Column(modifier = modifier.fillMaxSize()) {
        // Header Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Gemini AI Audio Studio",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Analyse, transcription & génération de scripts vocaux",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Target File Selection
        if (recordings.isNotEmpty()) {
            Text(
                text = "Sélectionner un fichier audio Z-CORE:",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))

            var dropdownExpanded by remember { mutableStateOf(false) }

            ExposedDropdownMenuBox(
                expanded = dropdownExpanded,
                onExpandedChange = { dropdownExpanded = !dropdownExpanded }
            ) {
                OutlinedTextField(
                    value = selectedRecording?.let { "${it.title} (${it.fileName})" } ?: "Aucun fichier",
                    onValueChange = {},
                    readOnly = true,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = dropdownExpanded) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        .testTag("ai_file_select_dropdown")
                )

                ExposedDropdownMenu(
                    expanded = dropdownExpanded,
                    onDismissRequest = { dropdownExpanded = false }
                ) {
                    recordings.forEach { rec ->
                        DropdownMenuItem(
                            text = { Text("${rec.title} - ${rec.fileName}") },
                            onClick = {
                                selectedRecordingId = rec.id
                                dropdownExpanded = false
                            }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Prompt Input Field
        OutlinedTextField(
            value = promptInput,
            onValueChange = { promptInput = it },
            label = { Text("Instruction Gemini AI") },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("ai_prompt_input"),
            minLines = 2,
            maxLines = 4
        )

        Spacer(modifier = Modifier.height(12.dp))

        Button(
            onClick = {
                selectedRecording?.let { onAnalyze(it, promptInput) }
            },
            enabled = !isAnalyzing && selectedRecording != null,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("generate_ai_btn"),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.secondary
            )
        ) {
            if (isAnalyzing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.onSecondary,
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Analyse Gemini en cours...")
            } else {
                Icon(imageVector = Icons.Outlined.Psychology, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Générer la Synthèse IA", fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Result Card
        Text(
            text = "Résultat de la Synthèse IA:",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(8.dp))

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                val currentText = aiResult ?: selectedRecording?.aiSummary
                    ?: "Cliquez sur 'Générer la Synthèse IA' pour lancer l'analyse intelligente de votre fichier audio."

                LazyColumn {
                    item {
                        Text(
                            text = currentText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 22.sp
                        )
                    }
                }
            }
        }
    }
}
