package com.omega.assistant.brain

/** Conservative CPU-thread starting point for mobile inference; tune per device benchmark. */
internal object LocalThreadPolicy {
    const val MAX_THREADS = 6

    fun inferenceThreads(availableCores: Int): Int = availableCores.coerceIn(1, MAX_THREADS)
}
