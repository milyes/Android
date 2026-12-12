package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ai.ForensicUiState
import com.example.ui.theme.AmberPending
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSynced
import com.example.ui.theme.SlateBackground
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.io.File

@Composable
fun Ai23nForensicSection(
    state: ForensicUiState,
    onIngestDocuments: (List<Uri>) -> Unit,
    onPurgeRam: () -> Unit,
    onExportMarkdown: () -> Unit,
    onExportManifestJson: () -> Unit,
    onSealVault: (password: String, useMasked: Boolean, asIso9660: Boolean) -> Unit,
    onUnlockVault: (uri: Uri, password: String) -> Unit,
    onUploadFileToDrive: (File) -> Unit,
    onOpenHtml5Module: () -> Unit,
    modifier: Modifier = Modifier
) {
    var sealPassword by remember { mutableStateOf("") }
    var useMaskedMode by remember { mutableStateOf(true) }
    var unlockPassword by remember { mutableStateOf("") }
    var selectedUnlockedKey by remember { mutableStateOf("MANIFESTE.json") }

    val multiDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onIngestDocuments(uris)
        }
    }

    val vaultPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onUnlockVault(uri, unlockPassword)
        }
    }

    LaunchedEffect(state.unlockedVault) {
        val firstKey = state.unlockedVault?.files?.keys?.firstOrNull()
        if (firstKey != null) {
            selectedUnlockedKey = firstKey
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // Header + RAM Purge + HTML5 Module
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                modifier = Modifier.fillMaxWidth()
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
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "AI23N — STUDIO FORENSIC (0-DEP)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = CyanPrimary
                            )
                            Text(
                                text = "AES-256-GCM • PBKDF2 300k • Merkle • ISO 9660",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = TextSecondary
                            )
                        }
                        FilledTonalButton(
                            onClick = onOpenHtml5Module,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("forensic_open_html5_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.OpenInBrowser,
                                contentDescription = "Ouvrir module HTML5 Forensic"
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("HTML5")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                multiDocLauncher.launch(
                                    arrayOf("text/html", "application/json", "text/plain", "*/*")
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("forensic_ingest_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FolderOpen,
                                contentDescription = "Importer fichiers HTML JSON TXT"
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Importer HTML/JSON", fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = onPurgeRam,
                            colors = ButtonDefaults.buttonColors(containerColor = CrimsonError),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("forensic_purge_ram_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteSweep,
                                contentDescription = "Purger la RAM forensic",
                                tint = Color.White
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Purger RAM", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // 2x2 Metrics Grid
        item {
            val snap = state.snapshot
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ForensicMetricTile(
                        label = "Fichiers",
                        value = snap.rawContents.size.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    ForensicMetricTile(
                        label = "Fiches",
                        value = snap.records.size.toString(),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ForensicMetricTile(
                        label = "PII Masquées",
                        value = snap.totalPiiMasked.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    ForensicMetricTile(
                        label = "Merkle Root",
                        value = snap.merkleRoot.takeIf { it.isNotBlank() }?.let { "${it.take(12)}..." } ?: "-",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 01 & 02. Analysis & Merkle + MD/JSON Export
        item {
            val snap = state.snapshot
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "01. Analyse PII, Merkle & Exports MD/JSON",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = CyanPrimary
                    )

                    Text(
                        text = state.statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary
                    )

                    if (snap.records.isNotEmpty() || snap.fileHashes.isNotEmpty()) {
                        Surface(
                            color = SlateBackground,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val summaryText = buildString {
                                if (snap.merkleRoot.isNotBlank()) {
                                    appendLine("merkle_root: ${snap.merkleRoot}")
                                }
                                snap.fileHashes.forEach { (name, hash) ->
                                    appendLine("sha256[$name]: ${hash.take(18)}...")
                                }
                                snap.records.forEach { rec ->
                                    appendLine("• [${rec.source}] ${rec.model} | ${rec.detailA} | ${rec.detailB}")
                                }
                            }.trim()
                            Text(
                                text = summaryText,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = EmeraldSynced,
                                modifier = Modifier
                                    .padding(10.dp)
                                    .horizontalScroll(rememberScrollState())
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onExportMarkdown,
                            enabled = snap.rawContents.isNotEmpty() && !state.isBusy,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("forensic_export_md_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Description,
                                contentDescription = "Exporter AI23N_REPORT.md"
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("REPORT.md")
                        }

                        Button(
                            onClick = onExportManifestJson,
                            enabled = snap.rawContents.isNotEmpty() && !state.isBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldSynced),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("forensic_export_json_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Description,
                                contentDescription = "Exporter AI23N_MANIFEST.json",
                                tint = Color(0xFF04120C)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("MANIFEST.json", color = Color(0xFF04120C), fontWeight = FontWeight.Bold)
                        }
                    }

                    state.lastExportedFile?.let { file ->
                        OutlinedButton(
                            onClick = { onUploadFileToDrive(file) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("forensic_drive_upload_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CloudUpload,
                                contentDescription = "Envoyer l'export forensic sur Google Drive"
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Envoyer ${file.name} sur Google Drive")
                        }
                    }
                }
            }
        }

        // 03. AES-256-GCM Seal (.BIN / .ISO)
        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "02. Sceller Coffre AES-256-GCM (.BIN / .ISO)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = CyanPrimary
                    )

                    OutlinedTextField(
                        value = sealPassword,
                        onValueChange = { sealPassword = it },
                        label = { Text("Mot de passe maître AES-256-GCM") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("forensic_seal_pwd_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = useMaskedMode,
                            onClick = { useMaskedMode = true },
                            label = { Text("Version anonymisée") },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                        FilterChip(
                            selected = !useMaskedMode,
                            onClick = { useMaskedMode = false },
                            label = { Text("Fichiers bruts") },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onSealVault(sealPassword, useMaskedMode, false) },
                            enabled = !state.isBusy,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("forensic_seal_bin_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = "Générer coffre BIN"
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sceller .BIN")
                        }

                        Button(
                            onClick = { onSealVault(sealPassword, useMaskedMode, true) },
                            enabled = !state.isBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = AmberPending),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("forensic_seal_iso_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Security,
                                contentDescription = "Générer coffre ISO 9660",
                                tint = Color.Black
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sceller .ISO", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }

                    state.sealStatusMessage?.let { msg ->
                        Surface(
                            color = if (state.sealIsError) Color(0xFF7F1D1D) else Color(0xFF064E3B),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = if (state.sealIsError) Color(0xFFFECACA) else Color(0xFFA7F3D0),
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }

        // 04. Unlock Vault (.BIN / .ISO)
        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "03. Vérifier GCM & Déchiffrer Coffre (.BIN/.ISO)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = EmeraldSynced
                    )

                    OutlinedTextField(
                        value = unlockPassword,
                        onValueChange = { unlockPassword = it },
                        label = { Text("Mot de passe de déchiffrement") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("forensic_unlock_pwd_input")
                    )

                    Button(
                        onClick = { vaultPickerLauncher.launch(arrayOf("*/*")) },
                        enabled = !state.isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldSynced),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("forensic_unlock_vault_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LockOpen,
                            contentDescription = "Sélectionner un coffre .BIN ou .ISO à déchiffrer",
                            tint = Color(0xFF04120C)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Sélectionner .BIN/.ISO & Déchiffrer",
                            color = Color(0xFF04120C),
                            fontWeight = FontWeight.Bold
                        )
                    }

                    state.unlockStatusMessage?.let { msg ->
                        Surface(
                            color = if (state.unlockIsError) Color(0xFF7F1D1D) else Color(0xFF064E3B),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = if (state.unlockIsError) Color(0xFFFECACA) else Color(0xFFA7F3D0),
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    state.unlockedVault?.let { unlocked ->
                        val keys = unlocked.files.keys.toList()
                        if (keys.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(keys) { key ->
                                    FilterChip(
                                        selected = selectedUnlockedKey == key,
                                        onClick = { selectedUnlockedKey = key },
                                        label = { Text(key) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                }
                            }
                            Surface(
                                color = SlateBackground,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 260.dp)
                            ) {
                                Text(
                                    text = unlocked.files[selectedUnlockedKey].orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = Color(0xFFA7F3D0),
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .horizontalScroll(rememberScrollState())
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ForensicMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = SlateBackground,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = CyanPrimary
            )
        }
    }
}
