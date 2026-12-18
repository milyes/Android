package com.example.data.shell

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.example.data.model.AudioRecording
import com.example.data.model.CommandMacro
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class MacroExecutionMode {
    LOCAL_SHELL,
    TERMUX_INTENT
}

data class MacroExecutionResult(
    val macroName: String,
    val resolvedScript: String,
    val mode: MacroExecutionMode,
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val durationMs: Long,
    val scriptFilePath: String? = null,
    val dispatchedToTermux: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
) {
    val isSuccess: Boolean get() = exitCode == 0
}

data class AudioMacroPreset(
    val name: String,
    val category: String,
    val description: String,
    val commandText: String
)

object AudioPostProcessPresets {
    val presets = listOf(
        AudioMacroPreset(
            name = "Audit WAV & SHA256 (Shell)",
            category = "SHELL",
            description = "Vérifie taille, empreinte SHA-256 et en-tête audio local.",
            commandText = "ls -lh \"{INPUT_FILE}\" && sha256sum \"{INPUT_FILE}\""
        ),
        AudioMacroPreset(
            name = "Copie Backup Processed",
            category = "SHELL",
            description = "Copie l'audio sélectionné vers le dossier processed_audio.",
            commandText = "mkdir -p \"{OUTPUT_DIR}\" && cp \"{INPUT_FILE}\" \"{OUTPUT_DIR}/{FILE_NAME}_copy.{EXT}\" && ls -lh \"{OUTPUT_DIR}\""
        ),
        AudioMacroPreset(
            name = "FFmpeg Loudnorm MP3",
            category = "AUDIO_FX",
            description = "Normalisation EBU R128 (-16 LUFS) et encodage MP3 192k (Termux).",
            commandText = "mkdir -p \"{OUTPUT_DIR}\" && ffmpeg -y -i \"{INPUT_FILE}\" -af \"loudnorm=I=-16:TP=-1.5:LRA=11\" -b:a 192k \"{OUTPUT_DIR}/{FILE_NAME}_norm.mp3\""
        ),
        AudioMacroPreset(
            name = "FFmpeg Denoise & Trim",
            category = "AUDIO_FX",
            description = "Filtre passe-haut 80Hz, débruitage FFT et suppression des silences.",
            commandText = "mkdir -p \"{OUTPUT_DIR}\" && ffmpeg -y -i \"{INPUT_FILE}\" -af \"highpass=f=80,afftdn,silenceremove=start_periods=1:start_threshold=-45dB\" \"{OUTPUT_DIR}/{FILE_NAME}_clean.wav\""
        ),
        AudioMacroPreset(
            name = "Rclone Sync Drive",
            category = "RCLONE",
            description = "Copie le fichier audio ciblé vers le dossier Google Drive distant.",
            commandText = "rclone copy \"{INPUT_FILE}\" \"{REMOTE_PATH}\" -v"
        )
    )
}

class TermuxMacroExecutor(private val context: Context) {

    fun processedOutputDir(): File =
        File(context.filesDir, "processed_audio").apply { mkdirs() }

    fun scriptsDir(): File =
        File(context.filesDir, "scripts").apply { mkdirs() }

    fun resolveScript(
        template: String,
        recording: AudioRecording?,
        remotePath: String
    ): String {
        val inputFile = recording?.localPath?.takeIf { it.isNotBlank() }
            ?: File(context.filesDir, "storage/enregistrement_ghost_vocal.wav").absolutePath
        val inputFileObj = File(inputFile)
        val rawName = inputFileObj.nameWithoutExtension.ifBlank { "capture_audio" }
        val ext = inputFileObj.extension.ifBlank { "wav" }
        val outputDir = processedOutputDir().absolutePath

        return template
            .replace("{INPUT_FILE}", inputFile)
            .replace("{OUTPUT_DIR}", outputDir)
            .replace("{FILE_NAME}", rawName)
            .replace("{EXT}", ext)
            .replace("{REMOTE_PATH}", remotePath)
    }

    suspend fun saveScriptFile(macroName: String, resolvedScript: String): File = withContext(Dispatchers.IO) {
        val slug = macroName
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "macro_script" }
        val scriptFile = File(scriptsDir(), "$slug.sh")
        val content = buildString {
            appendLine("#!/system/bin/sh")
            appendLine(resolvedScript.trim())
        }
        scriptFile.writeText(content)
        scriptFile.setExecutable(true)
        scriptFile
    }

    suspend fun executeLocalShell(
        macro: CommandMacro,
        recording: AudioRecording?,
        remotePath: String,
        timeoutSeconds: Long = 15L
    ): MacroExecutionResult = withContext(Dispatchers.IO) {
        val resolved = resolveScript(macro.commandText, recording, remotePath)
        val scriptFile = saveScriptFile(macro.name, resolved)
        val startMs = System.currentTimeMillis()

        try {
            val shellBinary = if (File("/system/bin/sh").exists()) "/system/bin/sh" else "/bin/sh"
            val pb = ProcessBuilder(shellBinary, scriptFile.absolutePath)
                .directory(context.filesDir)
            pb.environment()["HOME"] = context.filesDir.absolutePath
            pb.environment()["TMPDIR"] = context.cacheDir.absolutePath
            pb.environment()["INPUT_FILE"] = recording?.localPath ?: ""
            pb.environment()["OUTPUT_DIR"] = processedOutputDir().absolutePath

            val process = pb.start()
            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return@withContext MacroExecutionResult(
                    macroName = macro.name,
                    resolvedScript = resolved,
                    mode = MacroExecutionMode.LOCAL_SHELL,
                    exitCode = 124,
                    stdout = "",
                    stderr = "Délai d'exécution dépassé (${timeoutSeconds}s).",
                    durationMs = System.currentTimeMillis() - startMs,
                    scriptFilePath = scriptFile.absolutePath
                )
            }

            val stdout = process.inputStream.bufferedReader().use { it.readText() }.trim()
            val stderr = process.errorStream.bufferedReader().use { it.readText() }.trim()
            MacroExecutionResult(
                macroName = macro.name,
                resolvedScript = resolved,
                mode = MacroExecutionMode.LOCAL_SHELL,
                exitCode = process.exitValue(),
                stdout = stdout,
                stderr = stderr,
                durationMs = System.currentTimeMillis() - startMs,
                scriptFilePath = scriptFile.absolutePath
            )
        } catch (e: Exception) {
            MacroExecutionResult(
                macroName = macro.name,
                resolvedScript = resolved,
                mode = MacroExecutionMode.LOCAL_SHELL,
                exitCode = 1,
                stdout = "",
                stderr = e.localizedMessage ?: "Erreur d'exécution shell",
                durationMs = System.currentTimeMillis() - startMs,
                scriptFilePath = scriptFile.absolutePath
            )
        }
    }

    fun isTermuxInstalled(): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo("com.termux", PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo("com.termux", 0)
            }
            true
        }.getOrDefault(false)
    }

    suspend fun dispatchToTermuxOrClipboard(
        macro: CommandMacro,
        recording: AudioRecording?,
        remotePath: String
    ): MacroExecutionResult = withContext(Dispatchers.Main) {
        val resolved = resolveScript(macro.commandText, recording, remotePath)
        val scriptFile = saveScriptFile(macro.name, resolved)
        copyToClipboard(macro.name, resolved)

        if (isTermuxInstalled()) {
            val sent = runCatching {
                val intent = Intent("com.termux.RUN_COMMAND").apply {
                    setClassName("com.termux", "com.termux.app.RunCommandService")
                    putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
                    putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-c", resolved))
                    putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home")
                    putExtra("com.termux.RUN_COMMAND_BACKGROUND", false)
                    putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0")
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            }.getOrDefault(false)

            if (sent) {
                return@withContext MacroExecutionResult(
                    macroName = macro.name,
                    resolvedScript = resolved,
                    mode = MacroExecutionMode.TERMUX_INTENT,
                    exitCode = 0,
                    stdout = "Commande envoyée au service Termux (com.termux.RUN_COMMAND) et copiée dans le presse-papiers.",
                    stderr = "",
                    durationMs = 0L,
                    scriptFilePath = scriptFile.absolutePath,
                    dispatchedToTermux = true
                )
            }
        }

        // Open Termux app if installed without RUN_COMMAND permission, else clipboard-ready summary
        val openedApp = if (isTermuxInstalled()) {
            runCatching {
                val launch = context.packageManager.getLaunchIntentForPackage("com.termux")?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (launch != null) {
                    context.startActivity(launch)
                    true
                } else false
            }.getOrDefault(false)
        } else false

        val note = if (openedApp) {
            "Termux ouvert. Le script a été copié dans le presse-papiers et sauvegardé dans ${scriptFile.name}."
        } else {
            "Termux non détecté sur cet appareil. Script sauvegardé (${scriptFile.absolutePath}) et copié dans le presse-papiers. Utilisez 'Exécuter Sh' pour le shell Android local."
        }

        MacroExecutionResult(
            macroName = macro.name,
            resolvedScript = resolved,
            mode = MacroExecutionMode.TERMUX_INTENT,
            exitCode = 0,
            stdout = note,
            stderr = "",
            durationMs = 0L,
            scriptFilePath = scriptFile.absolutePath,
            dispatchedToTermux = openedApp
        )
    }

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}
