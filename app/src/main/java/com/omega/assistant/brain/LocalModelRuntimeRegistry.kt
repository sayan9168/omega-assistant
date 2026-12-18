package com.omega.assistant.brain

import com.google.mediapipe.tasks.genai.llminference.LlmInference
import dev.ffmpegkit.llama.Llama
import dev.ffmpegkit.llama.LlamaModel
import java.io.File
import java.util.concurrent.locks.ReentrantLock

/** Process-wide native model cache so the foreground UI and opted-in voice service do not load duplicate weights. */
internal class SharedLocalModelRuntime(val key: String) {
    val lock = ReentrantLock()
    var references: Int = 0
    var releasePending: Boolean = false

    var taskInference: LlmInference? = null
    var taskModified: Long = -1L
    var ggufModel: LlamaModel? = null
    var ggufModified: Long = -1L
    var ggufLength: Long = -1L

    fun releaseNativeModels() {
        taskInference?.let { runCatching { it.close() } }
        taskInference = null
        taskModified = -1L
        ggufModel?.let { runCatching { Llama.releaseModel(it) } }
        ggufModel = null
        ggufModified = -1L
        ggufLength = -1L
    }
}

internal object LocalModelRuntimeRegistry {
    private val runtimes = mutableMapOf<String, SharedLocalModelRuntime>()

    @Synchronized
    fun acquire(modelFile: File): SharedLocalModelRuntime {
        val key = runCatching { modelFile.canonicalPath }.getOrElse { modelFile.absolutePath }
        val runtime = runtimes.getOrPut(key) { SharedLocalModelRuntime(key) }
        runtime.references++
        runtime.releasePending = false
        return runtime
    }

    @Synchronized
    fun release(runtime: SharedLocalModelRuntime) {
        if (runtime.references <= 0) return
        runtime.references--
        if (runtime.references == 0) {
            runtime.releasePending = true
            cleanupIfUnusedLocked(runtime)
        }
    }

    @Synchronized
    fun cleanupIfUnused(runtime: SharedLocalModelRuntime) {
        cleanupIfUnusedLocked(runtime)
    }

    private fun cleanupIfUnusedLocked(runtime: SharedLocalModelRuntime) {
        if (runtime.references != 0 || !runtime.releasePending) return
        if (!runtime.lock.tryLock()) return
        try {
            if (runtime.references == 0 && runtime.releasePending) {
                runtime.releaseNativeModels()
                if (runtimes[runtime.key] === runtime) runtimes.remove(runtime.key)
                runtime.releasePending = false
            }
        } finally {
            runtime.lock.unlock()
        }
    }
}
