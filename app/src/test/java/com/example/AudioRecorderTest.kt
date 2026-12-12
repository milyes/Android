package com.example

import com.example.data.audio.AudioRecorderHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class AudioRecorderTest {

    @Test
    fun `computeNormalizedLevelFromPcm scales silence low and loud tones high`() {
        val silence = ShortArray(256) { 0 }
        val loud = ShortArray(256) { 22000 }
        val silenceLevel = AudioRecorderHelper.computeNormalizedLevelFromPcm(silence, silence.size)
        val loudLevel = AudioRecorderHelper.computeNormalizedLevelFromPcm(loud, loud.size)
        assertTrue(silenceLevel <= 5)
        assertTrue(loudLevel >= 80)
    }

    @Test
    fun `writeWavHeader writes valid RIFF WAVE header`() {
        val tempFile = Files.createTempFile("wav_test", ".wav").toFile()
        try {
            tempFile.writeBytes(ByteArray(44 + 1000))
            AudioRecorderHelper.writeWavHeader(tempFile, sampleRate = 48000)
            val bytes = tempFile.readBytes()
            assertEquals("RIFF", bytes.copyOfRange(0, 4).toString(Charsets.US_ASCII))
            assertEquals("WAVE", bytes.copyOfRange(8, 12).toString(Charsets.US_ASCII))
            assertEquals("data", bytes.copyOfRange(36, 40).toString(Charsets.US_ASCII))
        } finally {
            tempFile.delete()
        }
    }
}
