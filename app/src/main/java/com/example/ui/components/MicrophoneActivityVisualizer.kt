package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.SlateSurfaceVariant

@Composable
fun MicrophoneActivityVisualizer(
    isRecording: Boolean,
    isPaused: Boolean,
    amplitudes: List<Int>,
    modifier: Modifier = Modifier
) {
    val latestAmp = amplitudes.lastOrNull() ?: if (isRecording && !isPaused) 24 else 4
    val pulseScale by animateFloatAsState(
        targetValue = if (isRecording && !isPaused) 0.55f + (latestAmp / 100f) * 0.45f else 0.35f,
        animationSpec = tween(durationMillis = 120),
        label = "mic_pulse"
    )
    val infiniteTransition = rememberInfiniteTransition(label = "mic_ring")
    val ringAlpha by infiniteTransition.animateFloat(
        initialValue = 0.65f,
        targetValue = 0.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ring_alpha"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(120.dp)
            .testTag("mic_activity_visualizer")
    ) {
        val bars = if (amplitudes.isEmpty()) List(28) { 8 } else {
            val tail = amplitudes.takeLast(28)
            List(28 - tail.size) { 8 } + tail
        }
        val barWidth = size.width / (bars.size * 1.6f)
        val gap = barWidth * 0.6f
        val startX = (size.width - (bars.size * (barWidth + gap) - gap)) / 2f
        val centerY = size.height / 2f

        if (isRecording && !isPaused) {
            drawCircle(
                color = CrimsonError.copy(alpha = ringAlpha * 0.35f),
                radius = (size.minDimension * 0.46f) * pulseScale,
                center = Offset(size.width / 2f, centerY)
            )
        }

        bars.forEachIndexed { idx, amp ->
            val norm = (amp.coerceIn(4, 100) / 100f)
            val barHeight = (size.height * 0.82f) * norm
            val x = startX + idx * (barWidth + gap)
            val barColor: Color = when {
                !isRecording -> SlateSurfaceVariant
                isPaused -> Color(0xFFF59E0B)
                norm > 0.72f -> CrimsonError
                else -> CyanPrimary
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
