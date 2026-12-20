package com.omega.assistant.service

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.omega.assistant.util.readableError
import com.omega.assistant.util.recognizerErrorMessage
import java.util.Locale

/**
 * Thin wrapper around the two Android platform services used for voice:
 * `SpeechRecognizer` (STT) and `TextToSpeech` (TTS).
 *
 * Rules honoured here:
 *  - only the **application** context is retained (no Activity leak),
 *  - every call to STT/TTS is posted to the **main thread** (both APIs require it),
 *  - TTS is stopped **before** listening so Omega does not hear itself speak,
 *  - [release] destroys both services (called from `VoiceViewModel.onCleared()`).
 *
 * Screen automation lives in `OmegaAccessibilityService`. This class wraps only
 * STT/TTS; `OmegaForegroundService` provides the visible active-mic notification.
 */
class VoiceEngine(
    context: Context,
    private val speechLanguageTag: () -> String = { Locale.getDefault().toLanguageTag() }
) {

    /** All callbacks are delivered on the main thread. */
    interface Listener {
        fun onListeningChanged(listening: Boolean)
        fun onPartialTranscript(text: String)
        fun onFinalTranscript(text: String)
        fun onSpeechCompleted()
        fun onError(message: String)
    }

    var listener: Listener? = null

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeech: String? = null

    @Volatile
    private var released = false

    init {
        // TextToSpeech must be constructed on the main thread.
        mainHandler.post { initTts() }
    }

    private fun initTts() {
        if (released) return
        try {
            tts = TextToSpeech(appContext, ttsInitListener)
        } catch (error: Exception) {
            // Never crash: report a readable message instead.
            listener?.onError(readableError(error, "Text-to-speech could not start"))
        }
    }

    private val ttsInitListener = TextToSpeech.OnInitListener { status ->
        if (!released) {
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                try {
                    // setLanguage() returns an int, so use the method (not a
                    // synthetic Kotlin property). A mismatch is not fatal.
                    tts?.setLanguage(Locale.getDefault())
                } catch (ignored: Exception) {
                    // Keep the engine's default language.
                }
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) {
                        mainHandler.post { if (!released) listener?.onSpeechCompleted() }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) = Unit
                })
                pendingSpeech?.let { speakNow(it) }
                pendingSpeech = null
            } else {
                ttsReady = false
                listener?.onError("Text-to-speech isn't available on this device.")
            }
        }
    }

    /** Start listening. Any ongoing speech is stopped first (feedback loop). */
    fun startListening() {
        mainHandler.post {
            if (released) return@post
            stopSpeakingInternal()
            if (!ensureRecognizer()) return@post

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            try {
                recognizer?.startListening(intent)
                listener?.onListeningChanged(true)
            } catch (error: Exception) {
                listener?.onListeningChanged(false)
                listener?.onError(readableError(error, "Omega could not start listening"))
            }
        }
    }

    /** Cancel an in-progress listen without producing a result. */
    fun stopListening() {
        mainHandler.post {
            if (released) return@post
            try {
                recognizer?.cancel()
            } catch (ignored: Exception) {
                // Cancelling a stopped recognizer is harmless.
            }
            listener?.onListeningChanged(false)
        }
    }

    /** Speak [text], flushing anything already queued. */
    fun speak(text: String) {
        mainHandler.post {
            if (released) return@post
            if (text.isBlank()) return@post
            if (!ttsReady) {
                // TTS initialises asynchronously; remember only the latest reply.
                pendingSpeech = text
                return@post
            }
            speakNow(text)
        }
    }

    /** Stop current/queued speech. Also called internally before listening. */
    fun stopSpeaking() {
        mainHandler.post { stopSpeakingInternal() }
    }

    private fun speakNow(text: String) {
        try {
            val targetLocale = when {
                BENGALI_SCRIPT.containsMatchIn(text) -> Locale.forLanguageTag("bn-IN")
                DEVANAGARI_SCRIPT.containsMatchIn(text) -> Locale.forLanguageTag("hi-IN")
                else -> Locale.forLanguageTag(speechLanguageTag())
            }
            val languageStatus = tts?.setLanguage(targetLocale) ?: TextToSpeech.LANG_NOT_SUPPORTED
            if (languageStatus < TextToSpeech.LANG_AVAILABLE) tts?.setLanguage(Locale.getDefault())
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "omega-utterance")
        } catch (error: Exception) {
            listener?.onError(readableError(error, "Omega could not speak the reply"))
        }
    }

    private fun stopSpeakingInternal() {
        pendingSpeech = null
        try {
            tts?.stop()
        } catch (ignored: Exception) {
            // Nothing is playing; ignore.
        }
    }

    /** Use Android's on-device recognizer when available; otherwise use the configured system service. */
    private fun isRecognitionAvailable(): Boolean =
        SpeechRecognizer.isRecognitionAvailable(appContext) ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext))

    private fun createRecognizer(): SpeechRecognizer =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
        ) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
        } else {
            SpeechRecognizer.createSpeechRecognizer(appContext)
        }

    /** Create the recognizer lazily, on the main thread. Returns false on failure. */
    private fun ensureRecognizer(): Boolean {
        if (recognizer != null) return true
        return try {
            if (!isRecognitionAvailable()) {
                listener?.onListeningChanged(false)
                listener?.onError("Speech recognition isn't available on this device.")
                false
            } else {
                recognizer = createRecognizer().also {
                    it.setRecognitionListener(recognitionListener)
                }
                true
            }
        } catch (error: Exception) {
            listener?.onListeningChanged(false)
            listener?.onError(readableError(error, "Speech recognition could not start"))
            false
        }
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            // Keep the foreground notification until onResults/onError releases
            // the recognizer; this callback only means the user paused speaking.
        }

        override fun onError(error: Int) {
            listener?.onListeningChanged(false)
            listener?.onError(recognizerErrorMessage(error))
        }

        override fun onResults(results: Bundle?) {
            listener?.onListeningChanged(false)
            val text = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (text.isNotEmpty()) listener?.onFinalTranscript(text)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (text.isNotEmpty()) listener?.onPartialTranscript(text)
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    /** Destroy both platform services. Called once from `onCleared()`. */
    fun release() {
        released = true
        mainHandler.post {
            listener = null
            try {
                recognizer?.cancel()
                recognizer?.destroy()
            } catch (ignored: Exception) {
                // Already destroyed.
            }
            recognizer = null
            try {
                tts?.stop()
                tts?.shutdown()
            } catch (ignored: Exception) {
                // Already shut down.
            }
            tts = null
            ttsReady = false
            pendingSpeech = null
        }
    }

    private companion object {
        val BENGALI_SCRIPT = Regex("[\\u0980-\\u09FF]")
        val DEVANAGARI_SCRIPT = Regex("[\\u0900-\\u097F]")
    }
}
