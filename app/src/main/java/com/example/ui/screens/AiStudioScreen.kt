package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.DeleteSweep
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.data.ai.Ai23nStudioViewModel
import com.example.data.ai.GeminiAiUiState
import com.example.data.ai.GeminiChatMessage
import com.example.data.model.AppLanguage
import com.example.data.model.AudioRecording
import com.example.data.viewmodel.AudioSyncViewModel
import com.example.data.viewmodel.NavigationTab
import com.example.ui.components.Ai23nForensicSection
import com.example.ui.components.Ai23nWebViewDialog
import com.example.ui.components.Ia22VisionSection
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSynced
import com.example.ui.theme.SlateSurface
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

    val recordings by viewModel.recordings.collectAsStateWithLifecycle()
    val isAnalyzing by viewModel.isAiAnalyzing.collectAsStateWithLifecycle()
    val aiResult by viewModel.aiAnalysisResult.collectAsStateWithLifecycle()
    val geminiUiState by viewModel.geminiUiState.collectAsStateWithLifecycle()
    val geminiChatState by viewModel.geminiChatState.collectAsStateWithLifecycle()
    val geminiChatMessages by viewModel.geminiChatMessages.collectAsStateWithLifecycle()

    val visionState by ai23nViewModel.visionState.collectAsStateWithLifecycle()
    val forensicState by ai23nViewModel.forensicState.collectAsStateWithLifecycle()
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val isFr = appLanguage == AppLanguage.FR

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
                    geminiUiState = geminiUiState,
                    geminiChatState = geminiChatState,
                    chatMessages = geminiChatMessages,
                    isFr = isFr,
                    onAnalyze = { recording, prompt ->
                        viewModel.analyzeRecordingWithAi(recording, prompt)
                    },
                    onSendChat = { msg, rec ->
                        viewModel.sendGeminiChatMessage(msg, rec)
                    },
                    onClearChat = viewModel::clearGeminiChat,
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
    geminiUiState: GeminiAiUiState,
    geminiChatState: GeminiAiUiState,
    chatMessages: List<GeminiChatMessage>,
    isFr: Boolean,
    onAnalyze: (AudioRecording, String) -> Unit,
    onSendChat: (String, AudioRecording?) -> Unit,
    onClearChat: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedRecordingId by remember { mutableStateOf<Long?>(null) }
    var promptInput by remember(isFr) {
        mutableStateOf(
            if (isFr) "Analyse la structure et les points clés de cette capture vocale Z-CORE."
            else "Analyze structure and key points of this Z-CORE voice recording."
        )
    }
    var chatInput by remember { mutableStateOf("") }
    var showChatPane by remember { mutableStateOf(false) }

    val selectedRecording = recordings.find { it.id == selectedRecordingId } ?: recordings.firstOrNull()

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = SlateSurface)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = CyanPrimary,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Gemini AI Audio Studio",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isFr) "Gemini AI • Compte Google Mode Réel" else "Gemini AI • Real Google Account Mode",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldSynced
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = !showChatPane,
                            onClick = { showChatPane = false },
                            label = { Text(if (isFr) "Analyse" else "Analysis", fontSize = 12.sp) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                        FilterChip(
                            selected = showChatPane,
                            onClick = { showChatPane = true },
                            label = { Text("Chat", fontSize = 12.sp) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("gemini_chat_mode_chip")
                        )
                    }
                }

                if (recordings.isNotEmpty()) {
                    var dropdownExpanded by remember { mutableStateOf(false) }

                    ExposedDropdownMenuBox(
                        expanded = dropdownExpanded,
                        onExpandedChange = { dropdownExpanded = !dropdownExpanded }
                    ) {
                        OutlinedTextField(
                            value = selectedRecording?.let { "${it.title} (${it.fileName})" } ?: (if (isFr) "Aucun fichier" else "No file selected"),
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(if (isFr) "Audio cible SQLite" else "Target SQLite Audio") },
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
            }
        }

        if (!showChatPane) {
            OutlinedTextField(
                value = promptInput,
                onValueChange = { promptInput = it },
                label = { Text(if (isFr) "Instruction Gemini AI" else "Gemini AI Instruction") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_prompt_input"),
                minLines = 2,
                maxLines = 3
            )

            Button(
                onClick = {
                    selectedRecording?.let { onAnalyze(it, promptInput) }
                },
                enabled = !isAnalyzing && selectedRecording != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("generate_ai_btn")
            ) {
                if (isAnalyzing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isFr) "Analyse Gemini en cours..." else "Gemini analysis in progress...")
                } else {
                    Icon(imageVector = Icons.Outlined.Psychology, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isFr) "Analyser avec Gemini AI" else "Analyze with Gemini AI", fontWeight = FontWeight.Bold)
                }
            }

            if (geminiUiState is GeminiAiUiState.Error) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CrimsonError.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gemini_error_banner")
                ) {
                    Text(
                        text = geminiUiState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = CrimsonError,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            val activeModelBadge = when (geminiUiState) {
                is GeminiAiUiState.Streaming -> "${if (isFr) "Streaming" else "Streaming"} • ${geminiUiState.modelUsed}"
                is GeminiAiUiState.Success -> "${if (isFr) "Modèle" else "Model"} • ${geminiUiState.modelUsed}"
                else -> null
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isFr) "Synthèse Gemini AI" else "Gemini AI Summary",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                activeModelBadge?.let { badge ->
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = CyanPrimary
                    )
                }
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface)
            ) {
                val displayText = when (geminiUiState) {
                    is GeminiAiUiState.Streaming -> geminiUiState.text
                    is GeminiAiUiState.Success -> geminiUiState.text
                    is GeminiAiUiState.Loading -> if (isFr) "Connexion à Gemini AI en cours..." else "Connecting to Gemini AI..."
                    else -> aiResult ?: selectedRecording?.aiSummary
                        ?: (if (isFr) "Appuyez sur 'Analyser avec Gemini AI' pour analyser ce fichier audio."
                        else "Tap 'Analyze with Gemini AI' to inspect this audio recording.")
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp)
                ) {
                    item {
                        Text(
                            text = displayText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 22.sp
                        )
                    }
                }
            }
        } else {
            // Multi-turn Gemini Audio Assistant Chat
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${if (isFr) "Assistant Audio Gemini" else "Gemini Audio Assistant"} (${chatMessages.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = CyanPrimary
                )
                if (chatMessages.isNotEmpty()) {
                    IconButton(
                        onClick = onClearChat,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteSweep,
                            contentDescription = if (isFr) "Effacer la conversation" else "Clear conversation"
                        )
                    }
                }
            }

            if (geminiChatState is GeminiAiUiState.Error) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CrimsonError.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = geminiChatState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = CrimsonError,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface)
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (chatMessages.isEmpty() && geminiChatState !is GeminiAiUiState.Streaming) {
                        item {
                            Text(
                                text = if (isFr) {
                                    "Posez une question à Gemini sur votre enregistrement, demandez une commande FFmpeg Termux ou un résumé."
                                } else {
                                    "Ask Gemini a question about your recording, request a Termux FFmpeg command, or get a summary."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                    items(chatMessages, key = { it.id }) { msg ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (msg.isUser) {
                                CyanPrimary.copy(alpha = 0.18f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = if (msg.isUser) (if (isFr) "Vous" else "You") else "Gemini AI",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (msg.isUser) CyanPrimary else EmeraldSynced
                                )
                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodySmall,
                                    lineHeight = 19.sp
                                )
                            }
                        }
                    }
                    if (geminiChatState is GeminiAiUiState.Streaming) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = "Gemini AI (${geminiChatState.modelUsed})...",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = CyanPrimary
                                    )
                                    Text(
                                        text = geminiChatState.text,
                                        style = MaterialTheme.typography.bodySmall,
                                        lineHeight = 19.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = chatInput,
                    onValueChange = { chatInput = it },
                    label = { Text(if (isFr) "Message Gemini..." else "Gemini message...") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("gemini_chat_input")
                )
                val isChatBusy = geminiChatState is GeminiAiUiState.Loading || geminiChatState is GeminiAiUiState.Streaming
                FilledIconButton(
                    onClick = {
                        val msg = chatInput
                        chatInput = ""
                        onSendChat(msg, selectedRecording)
                    },
                    enabled = chatInput.isNotBlank() && !isChatBusy,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("gemini_chat_send_btn")
                ) {
                    if (isChatBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = if (isFr) "Envoyer à Gemini" else "Send to Gemini"
                        )
                    }
                }
            }
        }
    }
}

