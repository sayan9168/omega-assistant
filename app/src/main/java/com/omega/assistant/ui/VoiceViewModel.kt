package com.omega.assistant.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.omega.assistant.R
import com.omega.assistant.brain.ChatTurn
import com.omega.assistant.brain.CloudLlm
import com.omega.assistant.brain.LlmClient
import com.omega.assistant.brain.LlmException
import com.omega.assistant.brain.LlmSettings
import com.omega.assistant.brain.OmegaResponse
import com.omega.assistant.brain.SystemPrompt
import com.omega.assistant.service.VoiceEngine
import com.omega.assistant.util.echoReply
import com.omega.assistant.util.readableError
import kotlinx.coroutines.launch

/** One line in the conversation log. [debugLine] is the small Phase 2 debug row. */
data class ChatMessage(
    val id: Long,
    val text: String,
    val fromOmega: Boolean,
    val debugLine: String? = null
)

/**
 * Owns the [VoiceEngine] and the Phase 2 conversation with the model.
 *
 * `AndroidViewModel` supplies the application context only (no Activity leak).
 * STT/TTS are released in [onCleared]. The last 10 turns are kept as history.
 */
class VoiceViewModel(private val app: Application) :
    AndroidViewModel(app), VoiceEngine.Listener {

    /** Shared with the Settings screen; persisted in encrypted preferences. */
    val settings = LlmSettings(app)

    private val engine = VoiceEngine(app.applicationContext)
    private val systemPrompt = SystemPrompt.load(app)
    private val history = mutableListOf<ChatTurn>()

    private val _messages = mutableStateListOf<ChatMessage>()
    val messages: List<ChatMessage> get() = _messages

    /** Live partial transcript shown as a bubble while the user is speaking. */
    var partialTranscript by mutableStateOf<String?>(null)
        private set

    var isListening by mutableStateOf(false)
        private set

    /** True while an LLM request is in flight. */
    var isThinking by mutableStateOf(false)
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

    /** Clear the conversation, the model history and anything being spoken. */
    fun clear() {
        engine.stopSpeaking()
        _messages.clear()
        history.clear()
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
        rememberHistory("user", text)
        generateReply(text)
    }

    override fun onError(message: String) {
        isListening = false
        partialTranscript = null
        errorMessage = message
    }

    // ---- Phase 2 brain ------------------------------------------------------

    private fun generateReply(text: String) {
        // With no key configured the voice loop still works: echo locally and
        // point the user to Settings. Never attempt a request without a key.
        if (!settings.isConfigured()) {
            errorMessage = "Add your API key, Base URL and Model in Settings first."
            val fallback = echoReply(text)
            addMessage(fallback, fromOmega = true, debugLine = "local echo (no model configured)")
            engine.speak(fallback)
            return
        }

        isThinking = true
        viewModelScope.launch {
            try {
                // Built per request so a Settings change takes effect immediately.
                val client: LlmClient = CloudLlm(settings.baseUrl, settings.model, settings.apiKey)
                val response = client.complete(systemPrompt, history.toList(), text)

                rememberHistory("assistant", response.say.orEmpty())
                val spoken = response.say?.takeIf { it.isNotBlank() }
                addMessage(
                    text = spoken ?: "(Omega had nothing to say)",
                    fromOmega = true,
                    debugLine = debugLineFor(response)
                )
                // Phase 2 speaks only the "say" field. Tools are NOT executed.
                spoken?.let { engine.speak(it) }
            } catch (error: LlmException) {
                errorMessage = error.message ?: "The model could not reply."
            } catch (error: Exception) {
                errorMessage = readableError(error, "The model could not reply")
            } finally {
                isThinking = false
            }
        }
    }

    /** Small debug line: action_type and tool_name, displayed only (no execution). */
    private fun debugLineFor(response: OmegaResponse): String {
        val tool = response.toolName ?: "none"
        val suffix = if (response.toolName != null) " (display only, not executed)" else ""
        return "action: ${response.actionType} | tool: $tool$suffix"
    }

    private fun rememberHistory(role: String, content: String) {
        if (content.isBlank()) return
        history.add(ChatTurn(role, content))
        while (history.size > MAX_HISTORY) history.removeAt(0)
    }

    private fun addMessage(text: String, fromOmega: Boolean, debugLine: String? = null) {
        _messages.add(
            ChatMessage(
                id = nextId++,
                text = text,
                fromOmega = fromOmega,
                debugLine = debugLine
            )
        )
    }

    override fun onCleared() {
        engine.release()
        super.onCleared()
    }

    companion object {
        const val MAX_HISTORY = 10
    }
}
