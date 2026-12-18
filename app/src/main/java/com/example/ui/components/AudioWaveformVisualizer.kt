package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun AudioWaveformVisualizer(
    isRecording: Boolean,
    isPaused: Boolean,
    amplitudes: List<Int>,
    modifier: Modifier = Modifier,
    barCount: Int = 36
) {
    val colorScheme = MaterialTheme.colorScheme
    val latestAmp = amplitudes.lastOrNull()?.coerceIn(0, 100) ?: 0
    val animatedGlow by animateFloatAsState(
        targetValue = if (isRecording && !isPaused) 0.45f + (latestAmp / 100f) * 0.55f else 0.15f,
        animationSpec = tween(durationMillis = 120),
        label = "waveform_glow"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "waveform_pulse")
    val livePulse by infiniteTransition.animateFloat(
        initialValue = 0.7f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "live_pulse"
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surfaceVariant.copy(alpha = 0.35f),
        tonalElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("audio_waveform_visualizer")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when {
                        isRecording && isPaused -> "PAUSED"
                        isRecording -> "LIVE INPUT"
                        else -> "STANDBY"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        isRecording && isPaused -> colorScheme.tertiary
                        isRecording -> colorScheme.error
                        else -> colorScheme.onSurfaceVariant
                    }
                )
                Text(
                    text = "LEVEL ${latestAmp}%",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = colorScheme.primary
                )
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(128.dp)
                    .testTag("waveform_canvas")
            ) {
                val centerY = size.height / 2f
                val bars = if (amplitudes.isEmpty()) {
                    List(barCount) { 6 }
                } else {
                    val tail = amplitudes.takeLast(barCount)
                    List(barCount - tail.size) { 6 } + tail
                }

                // Baseline guide
                drawLine(
                    color = colorScheme.outlineVariant.copy(alpha = 0.45f),
                    start = Offset(0f, centerY),
                    end = Offset(size.width, centerY),
                    strokeWidth = 1.5f
                )

                if (isRecording && !isPaused) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                colorScheme.primary.copy(alpha = 0f),
                                colorScheme.primary.copy(alpha = 0.10f * livePulse * animatedGlow),
                                colorScheme.primary.copy(alpha = 0f)
                            )
                        ),
                        size = size
                    )
                }

                val slotWidth = size.width / bars.size.coerceAtLeast(1)
                val barWidth = (slotWidth * 0.62f).coerceAtLeast(3f)
                val xOffset = (slotWidth - barWidth) / 2f

                bars.forEachIndexed { index, rawAmp ->
                    val normalized = rawAmp.coerceIn(5, 100) / 100f
                    val barHeight = (size.height * 0.88f) * normalized
                    val x = index * slotWidth + xOffset
                    val isRecent = index >= bars.size - 4
                    val barColor = when {
                        !isRecording -> colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                        isPaused -> colorScheme.tertiary
                        normalized >= 0.78f -> colorScheme.error
                        isRecent -> colorScheme.primary
                        else -> colorScheme.primary.copy(alpha = 0.72f)
                    }

                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(x, centerY - barHeight / 2f),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                    )
                }
            }
        }
    }
}
