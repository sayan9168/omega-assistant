package com.omega.assistant.brain

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import dev.ffmpegkit.llama.Llama
import dev.ffmpegkit.llama.LlamaConfig
import dev.ffmpegkit.llama.LlamaModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlinx.coroutines.sync.withLock

/** On-device inference for MediaPipe `.task` and llama.cpp `.gguf` models. */
class LocalLlm(
    context: Context,
    private val modelFile: File,
    private val onModelLoadStatus: (String?) -> Unit = {}
) : LlmClient {

    private val appContext = context.applicationContext
    private val runtime = LocalModelRuntimeRegistry.acquire(modelFile)
    @Volatile private var closed = false

    override suspend fun complete(
        systemPrompt: String,
        history: List<ChatTurn>,
        userText: String
    ): OmegaResponse = withContext(Dispatchers.IO) {
        try {
            runtime.mutex.withLock {
                if (closed) throw LlmException("This local model session has been closed. Reopen Omega and try again.")
                if (!modelFile.isFile || !modelFile.canRead()) {
                    throw LlmException("Choose a supported .task or .gguf model in Settings first.")
                }

                when (modelFile.extension.lowercase()) {
                    "task" -> completeTask(systemPrompt, history, userText)
                    "gguf" -> completeGguf(systemPrompt, history, userText)
                    else -> throw LlmException("Unsupported model file. Choose a MediaPipe .task or GGUF model.")
                }
            }
        } finally {
            LocalModelRuntimeRegistry.cleanupIfUnused(runtime)
        }
    }

    /** Fast path for ordinary chat: no tool JSON schema, parse pass, or retry generation. */
    suspend fun completePlainText(
        systemPrompt: String,
        history: List<ChatTurn>,
        userText: String
    ): String = withContext(Dispatchers.IO) {
        try {
            runtime.mutex.withLock {
                if (closed) throw LlmException("This local model session has been closed. Reopen Omega and try again.")
                if (!modelFile.isFile || !modelFile.canRead()) {
                    throw LlmException("Choose a supported .task or .gguf model file in Settings first.")
                }
                when (modelFile.extension.lowercase()) {
                    "task" -> completePlainTask(systemPrompt, history, userText)
                    "gguf" -> completePlainGguf(systemPrompt, history, userText)
                    else -> throw LlmException("Unsupported model file. Choose a MediaPipe .task or GGUF model.")
                }
            }
        } finally {
            LocalModelRuntimeRegistry.cleanupIfUnused(runtime)
        }
    }

    private suspend fun completePlainTask(
        systemPrompt: String,
        history: List<ChatTurn>,
        userText: String
    ): String {
        val inference = try {
            getOrCreateTaskInference()
        } catch (_: OutOfMemoryError) {
            System.gc()
            throw LlmException("Not enough free memory to load the .task model. Close other apps or choose a smaller model.")
        } catch (_: Exception) {
            throw LlmException("Could not load the .task model. Check the model file and available memory.")
        }
        return try {
            val startedAt = SystemClock.elapsedRealtime()
            val answer = inference.generateResponse(buildLocalPlainTextPrompt(systemPrompt, history, userText)).trim()
            Log.i(TAG, "MediaPipe plain chat generation finished in ${SystemClock.elapsedRealtime() - startedAt} ms")
            answer.takeIf(String::isNotEmpty)
                ?: throw LlmException("The local model returned an empty answer. Try a different instruction model.")
        } catch (error: LlmException) {
            throw error
        } catch (_: OutOfMemoryError) {
            System.gc()
            throw LlmException("Not enough free memory to answer. Close other apps or choose a smaller model.")
        } catch (_: Exception) {
            throw LlmException("On-device inference failed. The model may be too large for this device.")
        }
    }

    private suspend fun completePlainGguf(
        systemPrompt: String,
        history: List<ChatTurn>,
        userText: String
    ): String {
        if (Build.SUPPORTED_ABIS.none { it.equals("arm64-v8a", ignoreCase = true) }) {
            throw LlmException("GGUF inference currently requires a 64-bit ARM device (arm64-v8a).")
        }
        val model = try {
            getOrCreateGgufModel()
        } catch (_: OutOfMemoryError) {
            System.gc()
            throw LlmException("Not enough free memory to load this GGUF. Choose a smaller quantized model.")
        } catch (_: Exception) {
            throw LlmException("Could not load this GGUF model. Check the model file and available memory.")
        }
        return try {
            val result = Llama.complete(
                model = model,
                prompt = buildGgufUserPrompt(history, userText),
                systemPrompt = systemPrompt,
                maxTokens = MAX_PLAIN_CHAT_OUTPUT_TOKENS
            )
            Log.i(
                TAG,
                "GGUF plain chat: ${result.tokensGenerated} tokens at ${result.tokensPerSecond} tok/s; " +
                    "prefill=${result.promptEvalTimeMs} ms, decode=${result.generateTimeMs} ms"
            )
            result.text.trim().takeIf(String::isNotEmpty)
                ?: throw LlmException("The local model returned an empty answer. Try a different instruction model.")
        } catch (error: LlmException) {
            throw error
        } catch (_: OutOfMemoryError) {
            System.gc()
            throw LlmException("Not enough free memory to answer. Close other apps or use a smaller Q4 model.")
        } catch (_: Exception) {
            throw LlmException("GGUF inference failed. Try a smaller Q4 chat model or free more memory.")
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
            val startedAt = SystemClock.elapsedRealtime()
            val firstReply = inference.generateResponse(prompt)
            Log.i(TAG, "MediaPipe structured response generated in ${SystemClock.elapsedRealtime() - startedAt} ms")
            return parseWithRetry(firstReply) {
                Log.w(TAG, "Retrying MediaPipe response after parser rejected first output")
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
            val firstResult = Llama.complete(
                model = model,
                prompt = prompt,
                systemPrompt = systemPrompt,
                maxTokens = MAX_GGUF_OUTPUT_TOKENS
            )
            Log.i(
                TAG,
                "GGUF structured response: ${firstResult.tokensGenerated} tokens at ${firstResult.tokensPerSecond} tok/s; " +
                    "prefill=${firstResult.promptEvalTimeMs} ms, decode=${firstResult.generateTimeMs} ms"
            )
            return parseWithRetry(firstResult.text) {
                Llama.complete(
                    model = model,
                    prompt = prompt,
                    systemPrompt = "$systemPrompt\n\nOutput exactly one valid JSON object. Do not add markdown or prose.",
                    maxTokens = MAX_GGUF_OUTPUT_TOKENS
                ).text.also {
                    Log.i(TAG, "Retried GGUF JSON response after parser rejected first output")
                }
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
        runtime.taskInference?.let { current ->
            if (modified == runtime.taskModified) {
                Log.d(TAG, "Reusing loaded MediaPipe model; no file copy or reload")
                return current
            }
            runCatching { current.close() }
            runtime.taskInference = null
        }
        val options = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(modelFile.absolutePath)
            .setMaxTokens(MAX_MODEL_TOKENS)
            .build()
        val startedAt = SystemClock.elapsedRealtime()
        onModelLoadStatus("Loading local model from app storage…")
        Log.i(TAG, "Loading MediaPipe model (${modelFile.length() / MEBIBYTE} MiB) from app-private storage")
        return try {
            LlmInference.createFromOptions(appContext, options).also {
                runtime.taskInference = it
                runtime.taskModified = modified
                Log.i(TAG, "MediaPipe model ready in ${SystemClock.elapsedRealtime() - startedAt} ms")
                onModelLoadStatus(null)
            }
        } catch (error: Throwable) {
            onModelLoadStatus(null)
            Log.e(TAG, "MediaPipe model load failed after ${SystemClock.elapsedRealtime() - startedAt} ms", error)
            throw error
        }
    }

    private suspend fun getOrCreateGgufModel(): LlamaModel {
        val modified = modelFile.lastModified()
        val length = modelFile.length()
        runtime.ggufModel?.let { current ->
            if (modified == runtime.ggufModified && length == runtime.ggufLength) {
                Log.d(TAG, "Reusing loaded GGUF model; no file copy or reload")
                return current
            }
            runCatching { Llama.releaseModel(current) }
            runtime.ggufModel = null
        }
        val threads = LocalThreadPolicy.inferenceThreads(Runtime.getRuntime().availableProcessors())
        val startedAt = SystemClock.elapsedRealtime()
        onModelLoadStatus("Loading GGUF model from app storage…")
        Log.i(
            TAG,
            "Loading GGUF (${length / MEBIBYTE} MiB); mmap is enabled by llama.cpp defaults; " +
                "context=$MAX_GGUF_CONTEXT_TOKENS, inferenceThreads=$threads, backend=CPU-only"
        )
        return try {
            Llama.loadModel(
                modelPath = modelFile.absolutePath,
                config = LlamaConfig(
                    contextSize = MAX_GGUF_CONTEXT_TOKENS,
                    threads = threads,
                    gpuLayers = 0
                )
            ).also {
                runtime.ggufModel = it
                runtime.ggufModified = modified
                runtime.ggufLength = length
                Log.i(TAG, "GGUF model and context ready in ${SystemClock.elapsedRealtime() - startedAt} ms")
                onModelLoadStatus(null)
            }
        } catch (error: Throwable) {
            onModelLoadStatus(null)
            Log.e(TAG, "GGUF load failed after ${SystemClock.elapsedRealtime() - startedAt} ms", error)
            throw error
        }
    }

    /** Release this client's reference; shared native weights stay alive while another client uses them. */
    @Synchronized
    fun close() {
        if (closed) return
        closed = true
        LocalModelRuntimeRegistry.release(runtime)
    }

    companion object {
        private const val TAG = "OmegaLocalLlm"
        private const val MEBIBYTE = 1024L * 1024L

        // Bound MediaPipe generation: the previous 4096-token ceiling caused needless slow tails.
        const val MAX_MODEL_TOKENS = 512
        const val MAX_PLAIN_CHAT_OUTPUT_TOKENS = 128
        // Moderate KV-cache use for small mobile models; the wrapper does not expose batch size.
        const val MAX_GGUF_CONTEXT_TOKENS = 2048
        // Keep on-device latency and memory use bounded on mid-range phones.
        const val MAX_GGUF_OUTPUT_TOKENS = 192
        const val MAX_GGUF_THREADS = LocalThreadPolicy.MAX_THREADS
    }
}
