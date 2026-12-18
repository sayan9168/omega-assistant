package com.omega.assistant.brain

import android.content.Context
import android.os.Build
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import dev.ffmpegkit.llama.Llama
import dev.ffmpegkit.llama.LlamaConfig
import dev.ffmpegkit.llama.LlamaModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** On-device inference for MediaPipe `.task` and llama.cpp `.gguf` models. */
class LocalLlm(
    context: Context,
    private val modelFile: File
) : LlmClient {

    private val appContext = context.applicationContext
    private val inferenceMutex = Mutex()
    @Volatile private var loadedTaskInference: LlmInference? = null
    @Volatile private var loadedGgufModel: LlamaModel? = null
    private var loadedTaskModified: Long = -1L
    private var loadedGgufModified: Long = -1L
    private var loadedGgufLength: Long = -1L

    override suspend fun complete(
        systemPrompt: String,
        history: List<ChatTurn>,
        userText: String
    ): OmegaResponse = withContext(Dispatchers.IO) {
        inferenceMutex.withLock {
            if (!modelFile.isFile || !modelFile.canRead()) {
                throw LlmException("Choose a supported .task or .gguf model in Settings first.")
            }

            when (modelFile.extension.lowercase()) {
                "task" -> completeTask(systemPrompt, history, userText)
                "gguf" -> completeGguf(systemPrompt, history, userText)
                else -> throw LlmException("Unsupported model file. Choose a MediaPipe .task or GGUF model.")
            }
        }
    }

    private suspend fun completeTask(
        systemPrompt: String,
        history: List<ChatTurn>,
        userText: String
    ): OmegaResponse {
        val prompt = buildLocalPrompt(systemPrompt, history, userText)
        val inference = try {
            getOrCreateTaskInference()
        } catch (_: OutOfMemoryError) {
            System.gc()
            throw LlmException("Not enough free memory to load the .task model. Close other apps or choose a smaller model.")
        } catch (_: Exception) {
            throw LlmException("Could not load the .task model. It may need more memory or use an unsupported format.")
        }

        try {
            val firstReply = inference.generateResponse(prompt)
            return parseWithRetry(firstReply) {
                inference.generateResponse(
                    "$prompt\n\nReturn one valid JSON object only. Do not include markdown fences or commentary."
                )
            }
        } catch (error: LlmException) {
            throw error
        } catch (_: OutOfMemoryError) {
            System.gc()
            throw LlmException("Not enough free memory to answer. Close other apps or choose a smaller model.")
        } catch (_: Exception) {
            throw LlmException("On-device inference failed. The model may be too large for this device.")
        }
    }

    private suspend fun completeGguf(
        systemPrompt: String,
        history: List<ChatTurn>,
        userText: String
    ): OmegaResponse {
        if (Build.SUPPORTED_ABIS.none { it.equals("arm64-v8a", ignoreCase = true) }) {
            throw LlmException("GGUF inference currently requires a 64-bit ARM device (arm64-v8a).")
        }
        val model = try {
            getOrCreateGgufModel()
        } catch (_: OutOfMemoryError) {
            System.gc()
            throw LlmException("Not enough free memory to load this GGUF. Close other apps or choose a smaller quantized model.")
        } catch (_: Exception) {
            throw LlmException("Could not load this GGUF model. Choose a chat/instruct GGUF and ensure the phone has enough free memory.")
        }
        val prompt = buildGgufUserPrompt(history, userText)
        try {
            val firstReply = Llama.complete(
                model = model,
                prompt = prompt,
                systemPrompt = systemPrompt,
                maxTokens = MAX_GGUF_OUTPUT_TOKENS
            ).text
            return parseWithRetry(firstReply) {
                Llama.complete(
                    model = model,
                    prompt = prompt,
                    systemPrompt = "$systemPrompt\n\nOutput exactly one valid JSON object. Do not add markdown or prose.",
                    maxTokens = MAX_GGUF_OUTPUT_TOKENS
                ).text
            }
        } catch (error: LlmException) {
            throw error
        } catch (_: OutOfMemoryError) {
            System.gc()
            throw LlmException("Not enough free memory for GGUF inference. Close other apps or use a smaller Q4 chat model.")
        } catch (_: Exception) {
            throw LlmException("GGUF inference failed. Try a smaller Q4-quantized chat model or free more memory.")
        }
    }

    private suspend fun parseWithRetry(
        firstReply: String,
        retryGeneration: suspend () -> String
    ): OmegaResponse {
        try {
            return OmegaResponseParser.parse(firstReply)
        } catch (_: OmegaParseException) {
            val retry = retryGeneration()
            try {
                return OmegaResponseParser.parse(retry)
            } catch (_: OmegaParseException) {
                throw LlmException("The on-device model did not return Omega's required JSON response. Choose an instruction/chat model.")
            }
        }
    }

    @Synchronized
    private fun getOrCreateTaskInference(): LlmInference {
        val modified = modelFile.lastModified()
        loadedTaskInference?.let { current ->
            if (modified == loadedTaskModified) return current
            runCatching { current.close() }
            loadedTaskInference = null
        }
        val options = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(modelFile.absolutePath)
            .setMaxTokens(MAX_MODEL_TOKENS)
            .build()
        return LlmInference.createFromOptions(appContext, options).also {
            loadedTaskInference = it
            loadedTaskModified = modified
        }
    }

    private suspend fun getOrCreateGgufModel(): LlamaModel {
        val modified = modelFile.lastModified()
        val length = modelFile.length()
        loadedGgufModel?.let { current ->
            if (modified == loadedGgufModified && length == loadedGgufLength) return current
            runCatching { Llama.releaseModel(current) }
            loadedGgufModel = null
        }
        return Llama.loadModel(
            modelPath = modelFile.absolutePath,
            config = LlamaConfig(
                contextSize = MAX_GGUF_CONTEXT_TOKENS,
                threads = Runtime.getRuntime().availableProcessors().coerceIn(1, MAX_GGUF_THREADS),
                gpuLayers = 0
            )
        ).also {
            loadedGgufModel = it
            loadedGgufModified = modified
            loadedGgufLength = length
        }
    }

    /** Release native model memory when mode changes or the conversation screen is destroyed. */
    @Synchronized
    fun close() {
        loadedTaskInference?.let { runCatching { it.close() } }
        loadedTaskInference = null
        loadedTaskModified = -1L
        loadedGgufModel?.let { runCatching { Llama.releaseModel(it) } }
        loadedGgufModel = null
        loadedGgufModified = -1L
        loadedGgufLength = -1L
    }

    companion object {
        const val MAX_MODEL_TOKENS = 4096
        const val MAX_GGUF_CONTEXT_TOKENS = 4096
        // Keep on-device latency and memory use bounded on mid-range phones.
        const val MAX_GGUF_OUTPUT_TOKENS = 192
        const val MAX_GGUF_THREADS = 4
    }
}
