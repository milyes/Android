package com.example.data.ai

import android.util.Log
import com.example.data.model.AppLanguage
import com.example.data.model.AudioRecording
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.Locale

sealed interface GeminiAiUiState {
    data object Idle : GeminiAiUiState
    data object Loading : GeminiAiUiState
    data class Streaming(val text: String, val modelUsed: String) : GeminiAiUiState
    data class Success(val text: String, val modelUsed: String) : GeminiAiUiState
    data class Error(val message: String) : GeminiAiUiState
}

data class GeminiChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis()
)

class GeminiAudioAiService {

    companion object {
        private const val TAG = "GeminiAudioAiService"
        private const val PRIMARY_MODEL = "gemini-4-hydrogen"
        private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
        private const val MAX_INLINE_AUDIO_BYTES = 18L * 1024L * 1024L // Strictly under 20 MB limit

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )
    }

    private val sharedSystemInstruction = content {
        text(
            "You are Audio Sync Hub Z-CORE AI, a concise expert audio engineer and transcription assistant. " +
                "Respond in the user's language (French by default unless asked in English). " +
                "Provide actionable, accurate summaries, transcripts, and FFmpeg/Termux post-processing insights."
        )
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = sharedSystemInstruction
        )

    private val primaryModel: GenerativeModel by lazy {
        // gemini-4-hydrogen defaults to HIGH and rejects MINIMAL with HTTP 400; LOW minimizes latency safely.
        createModel(modelName = PRIMARY_MODEL, level = ThinkingLevel.LOW)
    }

    private val fallbackModel: GenerativeModel by lazy {
        createModel(modelName = FALLBACK_MODEL, level = ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase(Locale.ROOT)
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (model: GenerativeModel, modelName: String) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel, PRIMARY_MODEL) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back to $FALLBACK_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back to $FALLBACK_MODEL", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel, FALLBACK_MODEL) }
    }

    fun analyzeRecordingStream(
        recording: AudioRecording,
        customPrompt: String?,
        language: AppLanguage
    ): Flow<GeminiAiUiState> = flow {
        emit(GeminiAiUiState.Loading)
        try {
            val inputContent = buildRecordingContent(recording, customPrompt, language)
            var activeModelName = PRIMARY_MODEL
            val fullText = runWithFallback { model, modelName ->
                activeModelName = modelName
                val buffer = StringBuilder()
                model.generateContentStream(inputContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        emit(GeminiAiUiState.Streaming(buffer.toString(), modelName))
                    }
                }
                buffer.toString()
            }

            if (fullText.isNotBlank()) {
                emit(GeminiAiUiState.Success(fullText, activeModelName))
            } else {
                emit(GeminiAiUiState.Error("Gemini returned an empty response."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini audio analysis timed out after fallback", e)
            emit(GeminiAiUiState.Error("Délai dépassé lors de l'analyse Gemini. Veuillez réessayer."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini audio analysis failed", e)
            emit(GeminiAiUiState.Error(e.localizedMessage ?: "Échec de l'analyse Gemini."))
        }
    }

    fun sendChatMessageStream(
        historyMessages: List<GeminiChatMessage>,
        userMessage: String,
        contextRecording: AudioRecording?
    ): Flow<GeminiAiUiState> = flow {
        emit(GeminiAiUiState.Loading)
        try {
            val chatHistory: List<Content> = buildList {
                contextRecording?.let { rec ->
                    add(
                        content("user") {
                            text(
                                "Contexte audio actif dans SQLite: titre='${rec.title}', fichier='${rec.fileName}', " +
                                    "durée=${rec.durationSeconds}s, taille=${rec.fileSizeMb}MB, source='${rec.sourceStream}', " +
                                    "statut='${rec.syncStatus}', chemin='${rec.localPath}'."
                            )
                        }
                    )
                    add(
                        content("model") {
                            text("Bien reçu, j'ai le contexte de '${rec.fileName}'. Que souhaitez-vous analyser ou automatiser ?")
                        }
                    )
                }
                historyMessages.takeLast(12).forEach { msg ->
                    add(
                        content(if (msg.isUser) "user" else "model") {
                            text(msg.text)
                        }
                    )
                }
            }

            var activeModelName = PRIMARY_MODEL
            val replyText = runWithFallback { model, modelName ->
                activeModelName = modelName
                val chat = model.startChat(history = chatHistory)
                val buffer = StringBuilder()
                chat.sendMessageStream(userMessage).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        emit(GeminiAiUiState.Streaming(buffer.toString(), modelName))
                    }
                }
                buffer.toString()
            }

            if (replyText.isNotBlank()) {
                emit(GeminiAiUiState.Success(replyText, activeModelName))
            } else {
                emit(GeminiAiUiState.Error("Gemini returned an empty reply."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini chat timed out after fallback", e)
            emit(GeminiAiUiState.Error("Délai dépassé pour la réponse Gemini. Veuillez réessayer."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini chat failed", e)
            emit(GeminiAiUiState.Error(e.localizedMessage ?: "Échec de la requête Gemini."))
        }
    }

    private suspend fun buildRecordingContent(
        recording: AudioRecording,
        customPrompt: String?,
        language: AppLanguage
    ): Content {
        val trimmedPrompt = customPrompt?.trim().orEmpty()
        val langInstruction = if (language == AppLanguage.FR) "Réponds en français." else "Reply in English."

        val localFile = File(recording.localPath)
        val audioBytesAndMime: Pair<ByteArray, String>? = withContext(Dispatchers.IO) {
            if (localFile.exists() && localFile.isFile && localFile.length() in 45L..MAX_INLINE_AUDIO_BYTES) {
                val mime = detectAudioMime(localFile.name)
                if (mime != null) {
                    runCatching { localFile.readBytes() to mime }.getOrNull()
                } else {
                    null
                }
            } else {
                null
            }
        }

        val promptText = buildString {
            appendLine(langInstruction)
            appendLine("Enregistrement SQLite Z-CORE :")
            appendLine("- Titre : ${recording.title}")
            appendLine("- Fichier : ${recording.fileName}")
            appendLine("- Durée : ${recording.durationSeconds} secondes (${recording.fileSizeMb} MB)")
            appendLine("- Source : ${recording.sourceStream}")
            appendLine("- Statut Drive : ${recording.syncStatus} (${recording.cloudPath})")
            if (recording.transcription.isNotBlank()) {
                appendLine("- Notes existantes : ${recording.transcription}")
            }
            if (audioBytesAndMime != null) {
                appendLine("- Audio réel joint en pièce multimodale (${audioBytesAndMime.second}).")
            } else {
                appendLine("- Analyse basée sur les métadonnées SQLite et l'enveloppe audio (${recording.waveformData}).")
            }
            appendLine()
            if (trimmedPrompt.isNotBlank()) {
                appendLine("Consigne utilisateur : $trimmedPrompt")
            } else {
                appendLine(
                    "Fournis : 1) Résumé clair du contenu/capture, 2) Points clés ou transcription si audio présent, " +
                        "3) Recommandation de post-traitement Termux/FFmpeg."
                )
            }
        }

        return content {
            if (audioBytesAndMime != null) {
                inlineData(audioBytesAndMime.first, audioBytesAndMime.second)
            }
            text(promptText)
        }
    }

    private fun detectAudioMime(fileName: String): String? {
        return when (fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
            "wav" -> "audio/wav"
            "m4a", "mp4", "aac" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            "ogg" -> "audio/ogg"
            "flac" -> "audio/flac"
            else -> null
        }
    }
}
