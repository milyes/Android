package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AppLanguage
import com.example.data.model.CommandMacro
import com.example.data.shell.AudioPostProcessPresets
import com.example.data.shell.MacroExecutionMode
import com.example.data.viewmodel.AudioSyncViewModel
import com.example.data.viewmodel.NavigationTab
import com.example.ui.theme.AmberPending
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSynced
import com.example.ui.theme.SlateBackground
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextSecondary

private val MACRO_CATEGORIES = listOf("AUDIO_FX", "SHELL", "TERMUX", "RCLONE", "SCRIPT")
private val TEMPLATE_VARS = listOf("{INPUT_FILE}", "{OUTPUT_DIR}", "{FILE_NAME}", "{EXT}", "{REMOTE_PATH}")

@Composable
fun TermuxMacroScreen(
    viewModel: AudioSyncViewModel,
    modifier: Modifier = Modifier
) {
    BackHandler { viewModel.setTab(NavigationTab.RECORDER_VAULT) }

    val macros by viewModel.macros.collectAsStateWithLifecycle()
    val recordings by viewModel.recordings.collectAsStateWithLifecycle()
    val selectedRecordingId by viewModel.selectedMacroRecordingId.collectAsStateWithLifecycle()
    val executionResult by viewModel.macroExecutionResult.collectAsStateWithLifecycle()
    val isExecuting by viewModel.isMacroExecuting.collectAsStateWithLifecycle()
    val rcloneParams by viewModel.rcloneParams.collectAsStateWithLifecycle()
    val lanceBin by viewModel.lanceBinState.collectAsStateWithLifecycle()
    val lang by viewModel.appLanguage.collectAsStateWithLifecycle()

    val isFr = lang == AppLanguage.FR
    val termuxInstalled = remember { viewModel.isTermuxAvailable() }

    val activeTargetRecording = remember(recordings, selectedRecordingId) {
        recordings.firstOrNull { it.id == selectedRecordingId } ?: recordings.firstOrNull()
    }

    var editingMacro by remember { mutableStateOf<CommandMacro?>(null) }
    var macroName by remember { mutableStateOf("") }
    var macroCategory by remember { mutableStateOf("AUDIO_FX") }
    var macroDescription by remember { mutableStateOf("") }
    var macroScript by remember { mutableStateOf("") }
    var categoryFilter by remember { mutableStateOf("ALL") }
    var showRcloneCard by remember { mutableStateOf(false) }
    var remotePath by remember(rcloneParams.remotePath) { mutableStateOf(rcloneParams.remotePath) }

    val filteredMacros = remember(macros, categoryFilter) {
        if (categoryFilter == "ALL") macros
        else macros.filter { it.category.equals(categoryFilter, ignoreCase = true) }
    }

    fun loadMacroIntoEditor(macro: CommandMacro) {
        editingMacro = macro
        macroName = macro.name
        macroCategory = macro.category
        macroDescription = macro.description
        macroScript = macro.commandText
    }

    fun resetEditor() {
        editingMacro = null
        macroName = ""
        macroCategory = "AUDIO_FX"
        macroDescription = ""
        macroScript = ""
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
            .testTag("termux_macro_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Target Audio File Binding Card
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("macro_target_audio_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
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
                            Icon(Icons.Filled.Terminal, contentDescription = null, tint = CyanPrimary)
                            Text(
                                text = if (isFr) "Gestionnaire Macros & Scripts Shell" else "Termux Macro & Shell Manager",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = CyanPrimary
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = (if (termuxInstalled) EmeraldSynced else AmberPending).copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = if (termuxInstalled) "Termux OK" else "Android Sh",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (termuxInstalled) EmeraldSynced else AmberPending,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Text(
                        text = if (isFr) {
                            "Fichier audio ciblé ({INPUT_FILE}) : ${activeTargetRecording?.fileName ?: "Aucun"}"
                        } else {
                            "Target audio file ({INPUT_FILE}): ${activeTargetRecording?.fileName ?: "None"}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (activeTargetRecording != null) EmeraldSynced else TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (recordings.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(recordings.take(8), key = { it.id }) { rec ->
                                FilterChip(
                                    selected = activeTargetRecording?.id == rec.id,
                                    onClick = { viewModel.selectMacroTargetRecording(rec.id) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.AudioFile,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = rec.fileName.take(24),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Shell Script Builder & Editor Card
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("macro_editor_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (editingMacro != null) {
                                if (isFr) "Modifier la macro" else "Edit Macro"
                            } else {
                                if (isFr) "Créer un script post-traitement" else "Create Post-Processing Script"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (editingMacro != null) {
                            TextButton(
                                onClick = { resetEditor() },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(if (isFr) "Annuler édition" else "Cancel edit")
                            }
                        }
                    }

                    // 1-tap Presets
                    Text(
                        text = if (isFr) "Modèles audio rapides :" else "Quick audio presets:",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(AudioPostProcessPresets.presets) { preset ->
                            AssistChip(
                                onClick = {
                                    editingMacro = null
                                    macroName = preset.name
                                    macroCategory = preset.category
                                    macroDescription = preset.description
                                    macroScript = preset.commandText
                                },
                                label = { Text(preset.name) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("preset_${preset.category.lowercase()}")
                            )
                        }
                    }

                    OutlinedTextField(
                        value = macroName,
                        onValueChange = { macroName = it },
                        label = { Text(if (isFr) "Nom de la macro" else "Macro name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("macro_name_input")
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(MACRO_CATEGORIES) { cat ->
                            FilterChip(
                                selected = macroCategory == cat,
                                onClick = { macroCategory = cat },
                                label = { Text(cat) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = macroDescription,
                        onValueChange = { macroDescription = it },
                        label = { Text(if (isFr) "Description (optionnel)" else "Description (optional)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("macro_desc_input")
                    )

                    OutlinedTextField(
                        value = macroScript,
                        onValueChange = { macroScript = it },
                        label = { Text(if (isFr) "Script shell (.sh)" else "Shell script (.sh)") },
                        minLines = 3,
                        maxLines = 8,
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("macro_script_input")
                    )

                    // Template Variable Insert Chips
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(TEMPLATE_VARS) { variable ->
                            SuggestionChip(
                                onClick = {
                                    macroScript = if (macroScript.isBlank()) variable else "$macroScript $variable"
                                },
                                label = {
                                    Text(
                                        text = variable,
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val currentEdit = editingMacro
                                if (currentEdit != null) {
                                    viewModel.updateMacro(
                                        currentEdit.copy(
                                            name = macroName,
                                            category = macroCategory,
                                            commandText = macroScript,
                                            description = macroDescription
                                        )
                                    )
                                } else {
                                    viewModel.addMacro(
                                        name = macroName,
                                        category = macroCategory,
                                        commandText = macroScript,
                                        description = macroDescription
                                    )
                                }
                                resetEditor()
                            },
                            enabled = macroName.isNotBlank() && macroScript.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("save_macro_btn")
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                if (editingMacro != null) {
                                    if (isFr) "Mettre à jour" else "Update"
                                } else {
                                    if (isFr) "Sauvegarder" else "Save Macro"
                                }
                            )
                        }

                        FilledTonalButton(
                            onClick = {
                                viewModel.runAdHocMacroScript(
                                    name = macroName.ifBlank { "Test Shell" },
                                    scriptText = macroScript,
                                    mode = MacroExecutionMode.LOCAL_SHELL
                                )
                            },
                            enabled = macroScript.isNotBlank() && !isExecuting,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("run_editor_shell_btn")
                        ) {
                            if (isExecuting) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isFr) "Tester Sh" else "Run Sh")
                        }
                    }
                }
            }
        }

        // 3. Live Shell Execution Console
        item {
            AnimatedVisibility(visible = executionResult != null) {
                executionResult?.let { res ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = SlateBackground),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("macro_console_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (res.isSuccess) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                                        contentDescription = null,
                                        tint = if (res.isSuccess) EmeraldSynced else CrimsonError,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "${res.macroName} • EXIT ${res.exitCode} (${res.durationMs}ms)",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (res.isSuccess) EmeraldSynced else CrimsonError
                                    )
                                }
                                IconButton(
                                    onClick = viewModel::clearMacroConsole,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Filled.Clear, contentDescription = "Effacer console")
                                }
                            }

                            Text(
                                text = "$ ${res.resolvedScript}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = CyanPrimary
                            )

                            res.scriptFilePath?.let { path ->
                                Text(
                                    text = "Script: $path",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = TextSecondary
                                )
                            }

                            if (res.stdout.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = SlateSurface,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = res.stdout,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = EmeraldSynced,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }

                            if (res.stderr.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = CrimsonError.copy(alpha = 0.14f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = res.stderr,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = CrimsonError,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Category Filter Chips + Saved Macros Header
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isFr) "Macros enregistrées (${filteredMacros.size})" else "Saved Macros (${filteredMacros.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("ALL") + MACRO_CATEGORIES) { cat ->
                        FilterChip(
                            selected = categoryFilter == cat,
                            onClick = { categoryFilter = cat },
                            label = { Text(cat) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }
        }

        // 5. Saved Macros List
        items(filteredMacros, key = { it.id }) { macro ->
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("macro_item_${macro.id}")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${macro.name} [${macro.category}]",
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = macro.description,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                        IconButton(
                            onClick = { viewModel.toggleFavoriteMacro(macro) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                Icons.Filled.Star,
                                contentDescription = "Favori",
                                tint = if (macro.isFavorite) AmberPending else TextSecondary
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = SlateBackground,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = macro.commandText,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = EmeraldSynced,
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalButton(
                            onClick = { viewModel.triggerMacro(macro, MacroExecutionMode.LOCAL_SHELL) },
                            enabled = !isExecuting,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("run_macro_sh_${macro.id}")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isFr) "Exécuter Sh" else "Run Sh")
                        }

                        OutlinedButton(
                            onClick = { viewModel.triggerMacro(macro, MacroExecutionMode.TERMUX_INTENT) },
                            enabled = !isExecuting,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("run_macro_termux_${macro.id}")
                        ) {
                            Icon(Icons.Filled.Terminal, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Termux")
                        }

                        IconButton(
                            onClick = { viewModel.copyMacroScriptToClipboard(macro) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copier commande", tint = CyanPrimary)
                        }

                        IconButton(
                            onClick = { loadMacroIntoEditor(macro) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = "Modifier macro", tint = CyanPrimary)
                        }

                        IconButton(
                            onClick = { viewModel.deleteMacro(macro) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = "Supprimer macro", tint = CrimsonError)
                        }
                    }
                }
            }
        }

        // 6. Collapsible Drive / Rclone Path & LANCE_BIN Card
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Config {REMOTE_PATH} & LANCE_BIN",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = CyanPrimary
                        )
                        IconButton(
                            onClick = { showRcloneCard = !showRcloneCard },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = if (showRcloneCard) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = "Afficher config Rclone"
                            )
                        }
                    }

                    AnimatedVisibility(visible = showRcloneCard) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = remotePath,
                                onValueChange = { remotePath = it },
                                label = { Text("Chemin distant Google Drive") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        viewModel.updateRcloneParams(rcloneParams.copy(remotePath = remotePath))
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Text("Appliquer")
                                }
                                FilledTonalButton(
                                    onClick = viewModel::uploadLanceBinFile,
                                    enabled = lanceBin.existsLocally,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Filled.CloudUpload, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("LANCE_BIN")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
