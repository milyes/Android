package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.cloud.DriveAccountState
import com.example.data.cloud.formatBytes
import com.example.data.model.AppLanguage
import com.example.ui.theme.AmberPending
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSynced
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceVariant
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private enum class DriveConnectionBadge {
    CONNECTED,
    PENDING_OAUTH,
    ERROR,
    DISCONNECTED
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DriveStorageQuotaCard(
    driveState: DriveAccountState,
    remoteFilesCount: Int,
    driveScope: String,
    isRefreshing: Boolean,
    language: AppLanguage,
    onRefreshQuota: () -> Unit,
    onVerifyLive: () -> Unit,
    onAuthorizeDrive: () -> Unit,
    onSignInGoogle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isFr = language == AppLanguage.FR

    val badge = when {
        !driveState.authErrorMessage.isNullOrBlank() && !driveState.hasValidToken -> DriveConnectionBadge.ERROR
        driveState.hasValidToken -> DriveConnectionBadge.CONNECTED
        driveState.isSignedIn -> DriveConnectionBadge.PENDING_OAUTH
        else -> DriveConnectionBadge.DISCONNECTED
    }

    val statusColor = when (badge) {
        DriveConnectionBadge.CONNECTED -> EmeraldSynced
        DriveConnectionBadge.PENDING_OAUTH -> AmberPending
        DriveConnectionBadge.ERROR -> CrimsonError
        DriveConnectionBadge.DISCONNECTED -> TextSecondary
    }

    val statusIcon: ImageVector = when (badge) {
        DriveConnectionBadge.CONNECTED -> Icons.Filled.CloudDone
        DriveConnectionBadge.PENDING_OAUTH -> Icons.Filled.CloudQueue
        DriveConnectionBadge.ERROR -> Icons.Filled.ErrorOutline
        DriveConnectionBadge.DISCONNECTED -> Icons.Filled.CloudOff
    }

    val statusLabel = when (badge) {
        DriveConnectionBadge.CONNECTED ->
            if (isFr) "Connecté • Drive Actif" else "Connected • Drive Live"
        DriveConnectionBadge.PENDING_OAUTH ->
            if (isFr) "OAuth2 Drive requis" else "Drive OAuth2 Required"
        DriveConnectionBadge.ERROR ->
            if (isFr) "Erreur de connexion" else "Connection Error"
        DriveConnectionBadge.DISCONNECTED ->
            if (isFr) "Hors ligne" else "Offline"
    }

    val hasQuota = driveState.storageLimitBytes > 0L
    val usedBytes = driveState.storageUsedBytes.coerceAtLeast(0L)
    val limitBytes = driveState.storageLimitBytes.coerceAtLeast(0L)
    val freeBytes = (limitBytes - usedBytes).coerceAtLeast(0L)
    val rawFraction = if (hasQuota) (usedBytes.toFloat() / limitBytes.toFloat()).coerceIn(0f, 1f) else 0f
    val animatedFraction by animateFloatAsState(
        targetValue = rawFraction,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "drive_quota_ring"
    )
    val usagePercent = if (hasQuota) (rawFraction * 100f) else 0f

    val quotaColor = when {
        !hasQuota -> CyanPrimary.copy(alpha = 0.55f)
        usagePercent >= 90f -> CrimsonError
        usagePercent >= 75f -> AmberPending
        else -> EmeraldSynced
    }

    val cardShape = RoundedCornerShape(20.dp)

    Card(
        shape = cardShape,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        SlateSurface,
                        SlateSurfaceVariant.copy(alpha = 0.65f),
                        SlateSurface
                    )
                )
            )
            .border(
                width = 1.dp,
                color = statusColor.copy(alpha = 0.45f),
                shape = cardShape
            )
            .testTag("drive_storage_quota_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header: Icon + Title + Refresh button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(statusColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Storage,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isFr) "Stockage Google Drive" else "Google Drive Storage",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = driveState.email
                            ?: if (isFr) "Aucun compte Google associé" else "No Google account linked",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onRefreshQuota,
                    enabled = driveState.hasValidToken && !isRefreshing,
                    modifier = Modifier.testTag("quota_card_refresh_btn")
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = CyanPrimary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = if (isFr) "Actualiser le quota Drive" else "Refresh Drive quota",
                            tint = if (driveState.hasValidToken) CyanPrimary else TextSecondary.copy(alpha = 0.5f)
                        )
                    }
                }
            }

            // Live connection status chip + verification timestamp
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = statusColor.copy(alpha = 0.16f),
                    modifier = Modifier.testTag("quota_card_status_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Icon(
                            imageVector = statusIcon,
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = statusColor
                        )
                    }
                }

                driveState.lastVerifiedAt?.let { ts ->
                    val timeText = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ts))
                    Text(
                        text = if (isFr) "Maj $timeText" else "Updated $timeText",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = TextSecondary
                    )
                }
            }

            // Quota ring + detailed byte metrics
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.background.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Circular gauge ring
                        Box(
                            modifier = Modifier
                                .size(88.dp)
                                .testTag("quota_card_progress_ring"),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.size(88.dp)) {
                                val strokeWidth = 9.dp.toPx()
                                val inset = strokeWidth / 2f
                                val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                                val topLeft = Offset(inset, inset)

                                drawArc(
                                    color = SlateSurfaceVariant.copy(alpha = 0.7f),
                                    startAngle = 0f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                                )

                                if (hasQuota) {
                                    val sweep = (animatedFraction * 360f).coerceAtLeast(if (usedBytes > 0L) 6f else 0f)
                                    drawArc(
                                        color = quotaColor,
                                        startAngle = -90f,
                                        sweepAngle = sweep,
                                        useCenter = false,
                                        topLeft = topLeft,
                                        size = arcSize,
                                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = if (hasQuota) {
                                        if (usagePercent < 1f && usedBytes > 0L) "<1%"
                                        else String.format(Locale.US, "%.0f%%", usagePercent)
                                    } else {
                                        "—"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (hasQuota) TextPrimary else TextSecondary
                                )
                                Text(
                                    text = if (hasQuota) {
                                        if (isFr) "utilisé" else "used"
                                    } else {
                                        if (isFr) "en attente" else "pending"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                        }

                        // Breakdown rows
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            QuotaMetricRow(
                                label = if (isFr) "Utilisé" else "Used",
                                value = if (hasQuota) formatBytes(usedBytes) else "—",
                                valueColor = if (hasQuota) quotaColor else TextSecondary,
                                dotColor = quotaColor,
                                valueTag = "quota_card_used_text"
                            )
                            QuotaMetricRow(
                                label = if (isFr) "Disponible" else "Available",
                                value = if (hasQuota) formatBytes(freeBytes) else "—",
                                valueColor = if (hasQuota) TextPrimary else TextSecondary,
                                dotColor = SlateSurfaceVariant,
                                valueTag = "quota_card_free_text"
                            )
                            QuotaMetricRow(
                                label = if (isFr) "Capacité totale" else "Total capacity",
                                value = if (hasQuota) formatBytes(limitBytes) else "—",
                                valueColor = if (hasQuota) CyanPrimary else TextSecondary,
                                dotColor = CyanPrimary,
                                valueTag = "quota_card_total_text"
                            )
                        }
                    }

                    // Horizontal progress bar
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(
                            progress = { animatedFraction },
                            color = quotaColor,
                            trackColor = SlateSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50))
                                .testTag("drive_quota_progress_bar")
                        )
                        Text(
                            text = if (hasQuota) {
                                if (isFr) {
                                    "${formatBytes(freeBytes)} libres sur ${formatBytes(limitBytes)}"
                                } else {
                                    "${formatBytes(freeBytes)} free of ${formatBytes(limitBytes)}"
                                }
                            } else {
                                if (isFr) {
                                    "Connectez Google Drive OAuth2 pour lire votre quota réel via drive.about."
                                } else {
                                    "Connect Google Drive OAuth2 to fetch your live quota via drive.about."
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            // High usage warning
            AnimatedVisibility(visible = hasQuota && usagePercent >= 85f) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = (if (usagePercent >= 90f) CrimsonError else AmberPending).copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WarningAmber,
                            contentDescription = null,
                            tint = if (usagePercent >= 90f) CrimsonError else AmberPending,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (isFr) {
                                "Espace Drive presque saturé (${String.format(Locale.US, "%.0f%%", usagePercent)}). Libérez de l'espace avant les prochaines captures WAV."
                            } else {
                                "Drive storage is nearly full (${String.format(Locale.US, "%.0f%%", usagePercent)}). Free up space before upcoming WAV captures."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (usagePercent >= 90f) CrimsonError else AmberPending
                        )
                    }
                }
            }

            // Connection metadata pills
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetadataPill(
                    icon = Icons.Filled.FolderOpen,
                    text = driveState.targetFolderPath.removePrefix("gdrive:").ifBlank { "/" }
                )
                MetadataPill(
                    icon = Icons.Filled.CloudDone,
                    text = if (isFr) "$remoteFilesCount fichier(s)" else "$remoteFilesCount file(s)"
                )
                MetadataPill(
                    icon = Icons.Filled.Key,
                    text = if (driveState.isManualToken) "Bearer" else driveScope
                )
            }

            // Primary action button tailored to current real connection state
            when (badge) {
                DriveConnectionBadge.CONNECTED -> {
                    FilledTonalButton(
                        onClick = onVerifyLive,
                        enabled = !isRefreshing,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("quota_card_verify_btn")
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isFr) "Vérifier statut & actualiser quota" else "Verify status & refresh quota",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                DriveConnectionBadge.PENDING_OAUTH,
                DriveConnectionBadge.ERROR -> {
                    Button(
                        onClick = onAuthorizeDrive,
                        enabled = !driveState.isAuthLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("quota_card_authorize_btn")
                    ) {
                        Icon(Icons.Filled.CloudDone, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isFr) "Autoriser Google Drive (Mode Réel)" else "Authorize Google Drive (Real Mode)",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                DriveConnectionBadge.DISCONNECTED -> {
                    Button(
                        onClick = onSignInGoogle,
                        enabled = !driveState.isAuthLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("quota_card_signin_btn")
                    ) {
                        Icon(Icons.Filled.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isFr) "Connexion Compte Google" else "Sign In with Google",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuotaMetricRow(
    label: String,
    value: String,
    valueColor: Color,
    dotColor: Color,
    valueTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            modifier = Modifier.testTag(valueTag)
        )
    }
}

@Composable
private fun MetadataPill(
    icon: ImageVector,
    text: String
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = SlateSurfaceVariant.copy(alpha = 0.55f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = CyanPrimary,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
