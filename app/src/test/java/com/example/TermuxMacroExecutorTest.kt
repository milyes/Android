package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AudioRecording
import com.example.data.model.CommandMacro
import com.example.data.shell.TermuxMacroExecutor
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TermuxMacroExecutorTest {

    private lateinit var context: Context
    private lateinit var executor: TermuxMacroExecutor
    private lateinit var sampleAudio: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        executor = TermuxMacroExecutor(context)
        val audioDir = File(context.filesDir, "test_audio").apply { mkdirs() }
        sampleAudio = File(audioDir, "vocal_take.wav")
        sampleAudio.writeBytes(ByteArray(128) { 0x42 })
    }

    @After
    fun tearDown() {
        File(context.filesDir, "test_audio").deleteRecursively()
        executor.processedOutputDir().deleteRecursively()
        executor.scriptsDir().deleteRecursively()
    }

    @Test
    fun `resolveScript substitutes audio path file name ext output dir and remote path`() {
        val recording = AudioRecording(
            id = 1L,
            title = "Vocal Take",
            fileName = "vocal_take.wav",
            durationSeconds = 10,
            fileSizeMb = 0.5f,
            localPath = sampleAudio.absolutePath,
            cloudPath = "gdrive:/Z-CORE/Captures/vocal_take.wav"
        )

        val resolved = executor.resolveScript(
            template = "cp \"{INPUT_FILE}\" \"{OUTPUT_DIR}/{FILE_NAME}_norm.{EXT}\" && echo \"{REMOTE_PATH}\"",
            recording = recording,
            remotePath = "gdrive:/Z-CORE/Captures/"
        )

        assertTrue(resolved.contains(sampleAudio.absolutePath))
        assertTrue(resolved.contains("${executor.processedOutputDir().absolutePath}/vocal_take_norm.wav"))
        assertTrue(resolved.contains("gdrive:/Z-CORE/Captures/"))
    }

    @Test
    fun `executeLocalShell saves sh script executes post processing and captures stdout`() = runBlocking {
        val recording = AudioRecording(
            id = 2L,
            title = "Vocal Take",
            fileName = "vocal_take.wav",
            durationSeconds = 5,
            fileSizeMb = 0.1f,
            localPath = sampleAudio.absolutePath,
            cloudPath = "gdrive:/Z-CORE/Captures/vocal_take.wav"
        )
        val macro = CommandMacro(
            name = "Backup Audio",
            category = "SHELL",
            commandText = "mkdir -p \"{OUTPUT_DIR}\" && cp \"{INPUT_FILE}\" \"{OUTPUT_DIR}/{FILE_NAME}_processed.{EXT}\" && wc -c < \"{OUTPUT_DIR}/{FILE_NAME}_processed.{EXT}\"",
            description = "Copy and measure processed file"
        )

        val result = executor.executeLocalShell(macro, recording, "gdrive:/Z-CORE/Captures/")

        assertTrue(result.isSuccess)
        assertEquals(0, result.exitCode)
        assertEquals("128", result.stdout.trim())
        assertTrue(File(executor.processedOutputDir(), "vocal_take_processed.wav").exists())
        assertTrue(result.scriptFilePath != null && File(result.scriptFilePath!!).exists())
    }

    @Test
    fun `executeLocalShell returns non zero exit code and stderr on failure`() = runBlocking {
        val macro = CommandMacro(
            name = "Missing File Check",
            category = "SHELL",
            commandText = "cat /non_existent_audio_file_12345.wav",
            description = "Expected failure test"
        )

        val result = executor.executeLocalShell(macro, null, "gdrive:/Z-CORE/")

        assertFalse(result.isSuccess)
        assertTrue(result.exitCode != 0)
        assertTrue(result.stderr.isNotBlank())
    }
}
