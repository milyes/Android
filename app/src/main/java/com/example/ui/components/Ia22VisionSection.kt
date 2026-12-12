package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.WifiFind
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ai.Ia22VisionUiState
import com.example.ui.theme.AmberPending
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSynced
import com.example.ui.theme.SlateBackground
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceVariant
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.io.File
import kotlin.math.roundToInt

@Composable
fun Ia22VisionSection(
    state: Ia22VisionUiState,
    onCaptureBitmap: (android.graphics.Bitmap) -> Unit,
    onImportImageUri: (android.net.Uri) -> Unit,
    onScanNetwork: () -> Unit,
    onIpChange: (String) -> Unit,
    onConnectIp: (String) -> Unit,
    onRegisterFace: () -> Unit,
    onRecognizeFace: () -> Unit,
    onClearFace: () -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onContrastChange: (Float) -> Unit,
    onExportBin: () -> Unit,
    onUploadFileToDrive: (File) -> Unit,
    onOpenHtml5Module: () -> Unit,
    modifier: Modifier = Modifier
) {
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onImportImageUri(uri)
    }

    val cameraPreviewLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) onCaptureBitmap(bitmap)
    }

    val colorFilter = remember(state.brightness, state.contrast) {
        val c = state.contrast
        val bOffset = (state.brightness - 1f) * 255f + (1f - c) * 128f
        val matrix = ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, bOffset,
                0f, c, 0f, 0f, bOffset,
                0f, 0f, c, 0f, bOffset,
                0f, 0f, 0f, 1f, 0f
            )
        )
        ColorFilter.colorMatrix(matrix)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // Header + WebView launcher
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "AI23N // IA22 VISION",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldSynced
                            )
                            Text(
                                text = "100% LOCAL • ZERO CLOUD • AUTO 192.168.2.x",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = TextSecondary
                            )
                        }
                        FilledTonalButton(
                            onClick = onOpenHtml5Module,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("ia22_open_html5_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.OpenInBrowser,
                                contentDescription = "Ouvrir module HTML5 IA22 Vision"
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("HTML5")
                        }
                    }
                }
            }
        }

        // 4:3 Live Viewport Frame
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black)
                    .border(2.dp, EmeraldSynced, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (state.bitmap != null) {
                    Image(
                        bitmap = state.bitmap.asImageBitmap(),
                        contentDescription = state.sourceLabel,
                        contentScale = ContentScale.Fit,
                        colorFilter = colorFilter,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CameraAlt,
                            contentDescription = "Aperçu IA22 Vision",
                            tint = SlateSurfaceVariant,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Capturez une photo, importez une image ou connectez une caméra 192.168.2.x",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }

                val isOfflineBadge = state.sourceBadge.contains("OFFLINE", ignoreCase = true) ||
                    state.sourceBadge.contains("ERREUR", ignoreCase = true) ||
                    state.sourceBadge.contains("HORS LIGNE", ignoreCase = true)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isOfflineBadge) CrimsonError else EmeraldSynced,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                ) {
                    Text(
                        text = state.sourceBadge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isOfflineBadge) Color.White else Color(0xFF04120C),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        // Status pill
        item {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = SlateSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = state.statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        }

        // 01. Acquisition & Network 192.168.2.x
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
                        text = "01. Acquisition & Réseau 192.168.2.x",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = EmeraldSynced
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { cameraPreviewLauncher.launch(null) },
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldSynced),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("ia22_camera_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CameraAlt,
                                contentDescription = "Prendre une photo caméra",
                                tint = Color(0xFF04120C)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Photo Caméra", color = Color(0xFF04120C), fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("ia22_upload_image_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Image,
                                contentDescription = "Importer une image locale"
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Importer Image", fontWeight = FontWeight.Bold)
                        }
                    }

                    OutlinedButton(
                        onClick = onScanNetwork,
                        enabled = !state.isScanningNetwork,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("ia22_scan_network_btn")
                    ) {
                        if (state.isScanningNetwork) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.WifiFind,
                                contentDescription = "Scanner le réseau 192.168.2.x"
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (state.isScanningNetwork) "Scan 192.168.2.x en cours..."
                            else "Scanner 192.168.2.x"
                        )
                    }

                    if (state.discoveredIps.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.discoveredIps) { foundIp ->
                                AssistChip(
                                    onClick = {
                                        onIpChange(foundIp)
                                        onConnectIp(foundIp)
                                    },
                                    label = { Text(foundIp) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.Lan,
                                            contentDescription = null
                                        )
                                    }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = state.ipAddress,
                            onValueChange = onIpChange,
                            label = { Text("IP Caméra (port)") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ia22_ip_input")
                        )
                        Button(
                            onClick = { onConnectIp(state.ipAddress) },
                            modifier = Modifier
                                .heightIn(min = 52.dp)
                                .testTag("ia22_connect_ip_btn")
                        ) {
                            Text("Connecter IP")
                        }
                    }

                    Surface(
                        color = SlateBackground,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.networkScanLog,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = TextSecondary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }

        // 02. IA22 Vision Face Signature (16 pts)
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
                        text = "02. IA22 Vision • Signature Faciale 16 pts",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = CyanPrimary
                    )

                    Text(
                        text = state.faceStatusMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            state.matchResult?.isMatch == true -> EmeraldSynced
                            state.matchResult != null -> CrimsonError
                            else -> AmberPending
                        }
                    )

                    state.matchResult?.let { match ->
                        LinearProgressIndicator(
                            progress = { (match.scorePercent / 100f).coerceIn(0f, 1f) },
                            color = if (match.isMatch) EmeraldSynced else CrimsonError,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onRegisterFace,
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldSynced),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("ia22_register_face_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Face,
                                contentDescription = "Enregistrer la signature faciale",
                                tint = Color(0xFF04120C)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Enregistrer", color = Color(0xFF04120C), fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = onRecognizeFace,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("ia22_recognize_face_btn")
                        ) {
                            Text("Reconnaître", fontWeight = FontWeight.Bold)
                        }
                    }

                    OutlinedButton(
                        onClick = onClearFace,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonError),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("ia22_clear_face_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Effacer la référence faciale"
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Effacer Référence")
                    }
                }
            }
        }

        // 03. Optical Controls & .BIN Export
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
                    Text(
                        text = "03. Réglages Optiques & Export .BIN",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = EmeraldSynced
                    )

                    Text(
                        text = "Luminosité (${(state.brightness * 100f).roundToInt()}%)",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Slider(
                        value = state.brightness,
                        onValueChange = onBrightnessChange,
                        valueRange = 0.5f..1.5f,
                        modifier = Modifier.testTag("ia22_brightness_slider")
                    )

                    Text(
                        text = "Contraste (${(state.contrast * 100f).roundToInt()}%)",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Slider(
                        value = state.contrast,
                        onValueChange = onContrastChange,
                        valueRange = 0.5f..1.8f,
                        modifier = Modifier.testTag("ia22_contrast_slider")
                    )

                    Button(
                        onClick = onExportBin,
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldSynced),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("ia22_export_bin_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SaveAlt,
                            contentDescription = "Exporter binaire AI23N",
                            tint = Color(0xFF04120C)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Exporter Binaire .BIN (AI23N)",
                            color = Color(0xFF04120C),
                            fontWeight = FontWeight.Bold
                        )
                    }

                    state.lastExportedBinFile?.let { file ->
                        OutlinedButton(
                            onClick = { onUploadFileToDrive(file) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("ia22_drive_upload_bin_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CloudUpload,
                                contentDescription = "Envoyer le .BIN sur Google Drive"
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Envoyer ${file.name} sur Google Drive")
                        }
                    }
                }
            }
        }
    }
}
