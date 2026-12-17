package com.omega.assistant.brain

import android.content.Context
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** On-device inference for user-imported MediaPipe LLM Inference `.task` models. */
class LocalLlm(
    context: Context,
    private val modelFile: File
) : LlmClient {

    private val appContext = context.applicationContext
    private val inferenceMutex = Mutex()
    @Volatile private var loadedInference: LlmInference? = null
    private var loadedModelModified: Long = -1L

    override suspend fun complete(
        systemPrompt: String,
        history: List<ChatTurn>,
        userText: String
    ): OmegaResponse = withContext(Dispatchers.IO) {
        inferenceMutex.withLock {
            if (!modelFile.isFile || !modelFile.canRead()) {
                throw LlmException("Choose a supported on-device .task model in Settings first.")
            }

            val prompt = buildLocalPrompt(systemPrompt, history, userText)
            val inference = try {
                getOrCreateInference()
            } catch (_: Exception) {
                throw LlmException("Could not load the on-device model. It may need more memory or use an unsupported format.")
            }

            try {
                val firstReply = inference.generateResponse(prompt)
                try {
                    OmegaResponseParser.parse(firstReply)
                } catch (_: OmegaParseException) {
                    val retry = inference.generateResponse(
                        "$prompt\n\nReturn one valid JSON object only. Do not include markdown fences or commentary."
                    )
                    try {
                        OmegaResponseParser.parse(retry)
                    } catch (_: OmegaParseException) {
                        throw LlmException("The on-device model did not return Omega's required JSON response. Try a chat/instruct model.")
                    }
                }
            } catch (error: LlmException) {
                throw error
            } catch (_: Exception) {
                throw LlmException("On-device inference failed. The model may be too large for this device.")
            }
        }
    }

    @Synchronized
    private fun getOrCreateInference(): LlmInference {
        val modified = modelFile.lastModified()
        loadedInference?.let { current ->
            if (modified == loadedModelModified) return current
            runCatching { current.close() }
            loadedInference = null
        }
        val options = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(modelFile.absolutePath)
            .setMaxTokens(MAX_MODEL_TOKENS)
            .build()
        return LlmInference.createFromOptions(appContext, options).also {
            loadedInference = it
            loadedModelModified = modified
        }
    }

    /** Release the native model when the conversation screen is destroyed. */
    @Synchronized
    fun close() {
        loadedInference?.let { runCatching { it.close() } }
        loadedInference = null
        loadedModelModified = -1L
    }

    companion object {
        const val MAX_MODEL_TOKENS = 4096
    }
}
