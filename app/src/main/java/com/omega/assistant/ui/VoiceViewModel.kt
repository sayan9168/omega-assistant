package com.omega.assistant.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.omega.assistant.R
import com.omega.assistant.service.VoiceEngine
import com.omega.assistant.util.echoReply

/** One line in the conversation log. */
data class ChatMessage(val id: Long, val text: String, val fromOmega: Boolean)

/**
 * Holds the Phase 1 conversation state and owns the [VoiceEngine].
 *
 * `AndroidViewModel` supplies the **application** context only, so no Activity
 * can be leaked. The STT/TTS engine is released in [onCleared].
 */
class VoiceViewModel(private val app: Application) :
    AndroidViewModel(app), VoiceEngine.Listener {

    private val engine = VoiceEngine(app.applicationContext)

    private val _messages = mutableStateListOf<ChatMessage>()
    val messages: List<ChatMessage> get() = _messages

    /** Live partial transcript shown as a bubble while the user is speaking. */
    var partialTranscript by mutableStateOf<String?>(null)
        private set

    var isListening by mutableStateOf(false)
        private set

    /** Non-fatal, human-readable error shown inline in the UI. */
    var errorMessage by mutableStateOf<String?>(null)
        private set

    private var nextId = 0L

    init {
        engine.listener = this
        addMessage(app.getString(R.string.omega_online), fromOmega = true)
    }

    /** Mic tap: toggle listening. VoiceEngine stops TTS before it starts. */
    fun onMicTapped() {
        errorMessage = null
        if (isListening) {
            engine.stopListening()
            isListening = false
            partialTranscript = null
        } else {
            engine.startListening()
        }
    }

    /** Clear the conversation and stop anything being spoken. */
    fun clear() {
        engine.stopSpeaking()
        _messages.clear()
        partialTranscript = null
        errorMessage = null
    }

    fun showError(message: String) {
        errorMessage = message
    }

    fun dismissError() {
        errorMessage = null
    }

    // ---- VoiceEngine.Listener (main thread) --------------------------------

    override fun onListeningChanged(listening: Boolean) {
        isListening = listening
        if (!listening) partialTranscript = null
    }

    override fun onPartialTranscript(text: String) {
        partialTranscript = text
    }

    override fun onFinalTranscript(text: String) {
        partialTranscript = null
        addMessage(text, fromOmega = false)
        // Phase 1 test reply; Phase 2 swaps this for the LLM "say" field.
        val reply = echoReply(text)
        addMessage(reply, fromOmega = true)
        engine.speak(reply)
    }

    override fun onError(message: String) {
        isListening = false
        partialTranscript = null
        errorMessage = message
    }

    private fun addMessage(text: String, fromOmega: Boolean) {
        _messages.add(ChatMessage(id = nextId++, text = text, fromOmega = fromOmega))
    }

    override fun onCleared() {
        engine.release()
        super.onCleared()
    }
}
