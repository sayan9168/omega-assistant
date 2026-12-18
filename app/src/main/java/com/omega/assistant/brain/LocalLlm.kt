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
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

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
            runtime.lock.withLock {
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
        runtime.loadedTaskInference?.let { current ->
            if (modified == runtime.loadedTaskModified) {
                Log.d(TAG, "Reusing loaded MediaPipe model; no file copy or reload")
                return current
            }
            runCatching { current.close() }
            runtime.loadedTaskInference = null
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
                runtime.loadedTaskInference = it
                runtime.loadedTaskModified = modified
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
        runtime.loadedGgufModel?.let { current ->
            if (modified == runtime.loadedGgufModified && length == runtime.loadedGgufLength) {
                Log.d(TAG, "Reusing loaded GGUF model; no file copy or reload")
                return current
            }
            runCatching { Llama.releaseModel(current) }
            runtime.loadedGgufModel = null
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
                runtime.loadedGgufModel = it
                runtime.loadedGgufModified = modified
                runtime.loadedGgufLength = length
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

        const val MAX_MODEL_TOKENS = 4096
        // Moderate KV-cache use for small mobile models; the wrapper does not expose batch size.
        const val MAX_GGUF_CONTEXT_TOKENS = 2048
        // Keep on-device latency and memory use bounded on mid-range phones.
        const val MAX_GGUF_OUTPUT_TOKENS = 192
        const val MAX_GGUF_THREADS = LocalThreadPolicy.MAX_THREADS
    }
}
