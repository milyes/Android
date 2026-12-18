package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSynced
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextSecondary
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

object WaveformScrubberUtils {

    fun parseWaveformCsv(waveformData: String): List<Int> {
        val parsed = waveformData.split(',')
            .mapNotNull { it.trim().toIntOrNull()?.coerceIn(4, 100) }
        return if (parsed.isNotEmpty()) parsed else listOf(20, 45, 70, 55, 85, 60, 40, 75, 50, 30)
    }

    fun resampleBars(samples: List<Int>, targetCount: Int): List<Int> {
        if (targetCount <= 0) return emptyList()
        if (samples.isEmpty()) return List(targetCount) { 18 }
        if (samples.size == targetCount) return samples.map { it.coerceIn(6, 100) }
        return List(targetCount) { i ->
            val startPos = i.toFloat() * samples.size / targetCount
            val endPos = ((i + 1).toFloat() * samples.size / targetCount).coerceAtLeast(startPos + 1f)
            val startIdx = startPos.toInt().coerceIn(0, samples.lastIndex)
            val endIdx = (endPos.toInt()).coerceIn(startIdx + 1, samples.size)
            var sum = 0
            for (idx in startIdx until endIdx) {
                sum += samples[idx].coerceIn(6, 100)
            }
            (sum / (endIdx - startIdx).coerceAtLeast(1)).coerceIn(6, 100)
        }
    }

    fun fractionFromOffset(offsetX: Float, widthPx: Float): Float {
        if (widthPx <= 0f) return 0f
        return (offsetX / widthPx).coerceIn(0f, 1f)
    }

    fun formatDurationMs(ms: Int): String {
        val totalSec = (ms.coerceAtLeast(0) / 1000)
        val hours = totalSec / 3600
        val mins = (totalSec % 3600) / 60
        val secs = totalSec % 60
        return if (hours > 0) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }

    fun extractWavPeaks(file: File, barCount: Int = 56): List<Int>? {
        if (!file.exists() || !file.isFile || file.length() <= 44L) return null
        if (!file.name.lowercase(Locale.ROOT).endsWith(".wav")) return null
        return runCatching {
            val totalAudioBytes = (file.length() - 44L).coerceAtLeast(0L)
            val totalSamples = (totalAudioBytes / 2L).toInt()
            if (totalSamples < barCount) return@runCatching null

            val samplesPerBar = (totalSamples / barCount).coerceAtLeast(1)
            val step = (samplesPerBar / 64).coerceAtLeast(1)
            val peaks = ArrayList<Int>(barCount)

            RandomAccessFile(file, "r").use { raf ->
                val chunkBytes = ByteArray(2)
                for (bar in 0 until barCount) {
                    val barStartSample = bar.toLong() * samplesPerBar
                    var sumSq = 0.0
                    var count = 0
                    var s = 0
                    while (s < samplesPerBar) {
                        val byteOffset = 44L + (barStartSample + s) * 2L
                        if (byteOffset + 1L >= file.length()) break
                        raf.seek(byteOffset)
                        if (raf.read(chunkBytes, 0, 2) == 2) {
                            val lo = chunkBytes[0].toInt() and 0xFF
                            val hi = chunkBytes[1].toInt()
                            val sample = ((hi shl 8) or lo).toShort().toDouble()
                            sumSq += sample * sample
                            count++
                        }
                        s += step
                    }
                    val rms = if (count > 0) sqrt(sumSq / count) else 0.0
                    val level = ((rms / 32767.0) * 100.0 * 3.0).roundToInt().coerceIn(8, 100)
                    peaks.add(level)
                }
            }
            if (peaks.all { it <= 8 }) null else peaks
        }.getOrNull()
    }
}

@Composable
fun SeekableWaveformScrubber(
    waveformSamples: List<Int>,
    currentPositionMs: Int,
    durationMs: Int,
    isPlaying: Boolean,
    onSeekToFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
    barCount: Int = 56
) {
    val safeDuration = durationMs.coerceAtLeast(1000)
    val playbackFraction = (currentPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(playbackFraction) }
    var canvasWidthPx by remember { mutableFloatStateOf(0f) }

    val displayFraction = if (isScrubbing) scrubFraction else playbackFraction
    val displayPositionMs = (displayFraction * safeDuration).roundToInt()

    val bars = remember(waveformSamples, barCount) {
        WaveformScrubberUtils.resampleBars(waveformSamples, barCount)
    }

    val currentOnSeek by rememberUpdatedState(onSeekToFraction)
    val outlineColor = MaterialTheme.colorScheme.outlineVariant

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = SlateSurface,
        tonalElevation = 3.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, outlineColor.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
            .testTag("seekable_waveform_scrubber")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = when {
                        isScrubbing -> CyanPrimary.copy(alpha = 0.20f)
                        isPlaying -> EmeraldSynced.copy(alpha = 0.16f)
                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    }
                ) {
                    Text(
                        text = when {
                            isScrubbing -> "SCRUB ${(displayFraction * 100).roundToInt()}%"
                            isPlaying -> "PLAYING"
                            else -> "READY TO SEEK"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            isScrubbing -> CyanPrimary
                            isPlaying -> EmeraldSynced
                            else -> TextSecondary
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                Text(
                    text = "${WaveformScrubberUtils.formatDurationMs(displayPositionMs)} / ${WaveformScrubberUtils.formatDurationMs(safeDuration)}",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = if (isScrubbing) CyanPrimary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("waveform_scrubber_timecode")
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                CyanPrimary.copy(alpha = 0.04f),
                                Color.Transparent,
                                EmeraldSynced.copy(alpha = 0.04f)
                            )
                        ),
                        shape = RoundedCornerShape(12.dp)
                    )
                    .onSizeChanged { size ->
                        canvasWidthPx = size.width.toFloat()
                    }
                    .pointerInput(safeDuration) {
                        detectTapGestures { offset ->
                            val target = WaveformScrubberUtils.fractionFromOffset(offset.x, size.width.toFloat())
                            scrubFraction = target
                            currentOnSeek(target)
                        }
                    }
                    .pointerInput(safeDuration) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                isScrubbing = true
                                scrubFraction = WaveformScrubberUtils.fractionFromOffset(offset.x, size.width.toFloat())
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                val target = WaveformScrubberUtils.fractionFromOffset(change.position.x, size.width.toFloat())
                                if (abs(target - scrubFraction) >= 0.002f) {
                                    scrubFraction = target
                                    currentOnSeek(target)
                                }
                            },
                            onDragEnd = {
                                currentOnSeek(scrubFraction)
                                isScrubbing = false
                            },
                            onDragCancel = {
                                isScrubbing = false
                            }
                        )
                    }
                    .semantics {
                        progressBarRangeInfo = ProgressBarRangeInfo(
                            current = displayFraction,
                            range = 0f..1f
                        )
                    }
                    .testTag("waveform_scrubber_canvas")
            ) {
                Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 8.dp)) {
                    val centerY = size.height / 2f
                    val playheadX = (size.width * displayFraction).coerceIn(0f, size.width)

                    // Center timeline baseline
                    drawLine(
                        color = outlineColor.copy(alpha = 0.65f),
                        start = Offset(0f, centerY),
                        end = Offset(size.width, centerY),
                        strokeWidth = 1.5f
                    )

                    val slotWidth = size.width / bars.size.coerceAtLeast(1)
                    val barWidth = (slotWidth * 0.60f).coerceAtLeast(3f)
                    val xOffset = (slotWidth - barWidth) / 2f

                    bars.forEachIndexed { index, rawAmp ->
                        val normalized = rawAmp.coerceIn(8, 100) / 100f
                        val barHeight = (size.height * 0.86f) * normalized
                        val x = index * slotWidth + xOffset
                        val barCenterX = x + barWidth / 2f
                        val isPassed = barCenterX <= playheadX

                        val barColor = when {
                            isPassed && isScrubbing -> CyanPrimary
                            isPassed && isPlaying -> EmeraldSynced
                            isPassed -> CyanPrimary.copy(alpha = 0.90f)
                            else -> TextSecondary.copy(alpha = 0.30f)
                        }

                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(x, centerY - barHeight / 2f),
                            size = Size(barWidth, barHeight),
                            cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                        )
                    }

                    // Active playhead vertical needle
                    drawLine(
                        color = if (isScrubbing) Color.White else CyanPrimary,
                        start = Offset(playheadX, 0f),
                        end = Offset(playheadX, size.height),
                        strokeWidth = if (isScrubbing) 4f else 3f
                    )

                    // Playhead top & bottom handle caps
                    drawCircle(
                        color = if (isScrubbing) Color.White else CyanPrimary,
                        radius = if (isScrubbing) 7.dp.toPx() else 5.dp.toPx(),
                        center = Offset(playheadX, 4.dp.toPx())
                    )
                    drawCircle(
                        color = if (isScrubbing) Color.White else CyanPrimary,
                        radius = if (isScrubbing) 7.dp.toPx() else 5.dp.toPx(),
                        center = Offset(playheadX, size.height - 4.dp.toPx())
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "00:00",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = TextSecondary
                )
                Text(
                    text = "Glisser ou toucher l'onde pour naviguer",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
                Text(
                    text = WaveformScrubberUtils.formatDurationMs(safeDuration),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = TextSecondary
                )
            }
        }
    }
}
