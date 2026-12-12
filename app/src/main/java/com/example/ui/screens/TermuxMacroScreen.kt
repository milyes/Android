package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.viewmodel.AudioSyncViewModel
import com.example.data.viewmodel.NavigationTab
import com.example.ui.theme.AmberPending
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSynced
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextSecondary

@Composable
fun TermuxMacroScreen(
    viewModel: AudioSyncViewModel,
    modifier: Modifier = Modifier
) {
    BackHandler { viewModel.setTab(NavigationTab.RECORDER_VAULT) }

    val macros by viewModel.macros.collectAsState()
    val rcloneParams by viewModel.rcloneParams.collectAsState()
    val lanceBin by viewModel.lanceBinState.collectAsState()

    var remotePath by remember(rcloneParams.remotePath) { mutableStateOf(rcloneParams.remotePath) }
    var newName by remember { mutableStateOf("") }
    var newCmd by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
            .testTag("termux_macro_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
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
                    Text(
                        text = "Configuration Drive / Rclone & LANCE_BIN",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = CyanPrimary
                    )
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

        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Ajouter une macro Termux / Rclone", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Nom") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newCmd,
                        onValueChange = { newCmd = it },
                        label = { Text("Commande") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            viewModel.addMacro(newName, "TERMUX", newCmd, "Macro utilisateur")
                            newName = ""
                            newCmd = ""
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.Terminal, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Enregistrer Macro")
                    }
                }
            }
        }

        items(macros, key = { it.id }) { macro ->
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${macro.name} [${macro.category}]", fontWeight = FontWeight.Bold)
                            Text(
                                macro.commandText,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = EmeraldSynced
                            )
                            Text(
                                macro.description,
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
                        IconButton(
                            onClick = { viewModel.triggerMacro(macro) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Exécuter macro", tint = CyanPrimary)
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
    }
}
