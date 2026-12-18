package com.example

import com.example.data.audio.AudioRecorderHelper
import com.example.ui.components.WaveformScrubberUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files

class WaveformScrubberTest {

    @Test
    fun `parseWaveformCsv parses valid values and falls back on blank`() {
        assertEquals(listOf(10, 50, 100, 4), WaveformScrubberUtils.parseWaveformCsv("10, 50, 140, 1"))
        assertTrue(WaveformScrubberUtils.parseWaveformCsv("").isNotEmpty())
    }

    @Test
    fun `resampleBars produces exact target bar count`() {
        val input = listOf(10, 30, 50, 70, 90)
        val upsampled = WaveformScrubberUtils.resampleBars(input, 20)
        val downsampled = WaveformScrubberUtils.resampleBars(upsampled, 8)
        assertEquals(20, upsampled.size)
        assertEquals(8, downsampled.size)
        assertTrue(upsampled.all { it in 6..100 })
    }

    @Test
    fun `fractionFromOffset clamps pointer coordinates to unit interval`() {
        assertEquals(0f, WaveformScrubberUtils.fractionFromOffset(-25f, 400f), 0.001f)
        assertEquals(0.5f, WaveformScrubberUtils.fractionFromOffset(200f, 400f), 0.001f)
        assertEquals(1f, WaveformScrubberUtils.fractionFromOffset(600f, 400f), 0.001f)
        assertEquals(0f, WaveformScrubberUtils.fractionFromOffset(100f, 0f), 0.001f)
    }

    @Test
    fun `formatDurationMs formats mm_ss and hh_mm_ss accurately`() {
        assertEquals("00:00", WaveformScrubberUtils.formatDurationMs(0))
        assertEquals("01:05", WaveformScrubberUtils.formatDurationMs(65_000))
        assertEquals("01:02:03", WaveformScrubberUtils.formatDurationMs(3_723_000))
    }

    @Test
    fun `extractWavPeaks computes non-empty amplitude envelope from real WAV file`() {
        val tempWav = Files.createTempFile("scrubber_test", ".wav").toFile()
        try {
            val sampleCount = 4800
            val baos = ByteArrayOutputStream()
            baos.write(ByteArray(44))
            val bb = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until sampleCount) {
                val amp: Short = if (i < sampleCount / 2) 18000 else 4500
                bb.clear()
                bb.putShort(amp)
                baos.write(bb.array())
            }
            tempWav.writeBytes(baos.toByteArray())
            AudioRecorderHelper.writeWavHeader(tempWav, sampleRate = 48000)

            val peaks = WaveformScrubberUtils.extractWavPeaks(tempWav, barCount = 16)
            assertNotNull(peaks)
            assertEquals(16, peaks!!.size)
            assertTrue(peaks.first() > peaks.last())
        } finally {
            tempWav.delete()
        }
    }
}
