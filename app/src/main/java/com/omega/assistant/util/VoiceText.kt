package com.omega.assistant.util

/**
 * Pure text helpers for Phase 1 voice.
 *
 * Nothing here touches Android framework classes, so these functions can be
 * exercised by plain JVM unit tests (`testDebugUnitTest` runs without a device).
 */

/** Phase 1 test reply. Phase 2 replaces it with a real LLM reply. */
fun echoReply(transcript: String): String = "Omega heard: ${transcript.trim()}"

/**
 * Numeric values of the documented `android.speech.SpeechRecognizer` error
 * constants. Kept local on purpose: referencing the framework constants here
 * would drag Android classes into JVM unit tests.
 */
object RecognizerErrors {
    const val NETWORK_TIMEOUT = 1
    const val NETWORK = 2
    const val AUDIO = 3
    const val SERVER = 4
    const val CLIENT = 5
    const val SPEECH_TIMEOUT = 6
    const val NO_MATCH = 7
    const val RECOGNIZER_BUSY = 8
    const val INSUFFICIENT_PERMISSIONS = 9
}

/** Turn a recognizer error code into a short, readable, non-crashing message. */
fun recognizerErrorMessage(code: Int): String = when (code) {
    RecognizerErrors.NO_MATCH ->
        "Omega didn't catch that. Please try again."
    RecognizerErrors.SPEECH_TIMEOUT ->
        "No speech detected. Tap the mic and speak."
    RecognizerErrors.RECOGNIZER_BUSY ->
        "The recognizer is busy. Please try again in a moment."
    RecognizerErrors.NETWORK, RecognizerErrors.NETWORK_TIMEOUT ->
        "Speech recognition needs a network connection. Check your connection and try again."
    RecognizerErrors.INSUFFICIENT_PERMISSIONS ->
        "Microphone permission is needed. Enable it in App Settings."
    RecognizerErrors.AUDIO ->
        "Audio recording failed. Please try again."
    RecognizerErrors.CLIENT ->
        "The microphone couldn't start. Please try again."
    RecognizerErrors.SERVER ->
        "The speech service had an error. Please try again."
    else ->
        "Speech recognition failed (error $code). Please try again."
}
