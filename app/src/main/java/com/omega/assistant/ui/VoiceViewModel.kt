package com.omega.assistant.ui

import android.app.Application
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.omega.assistant.R
import com.omega.assistant.brain.ActionType
import com.omega.assistant.brain.ChatTurn
import com.omega.assistant.brain.CloudLlm
import com.omega.assistant.brain.LlmClient
import com.omega.assistant.brain.LlmException
import com.omega.assistant.brain.LlmSettings
import com.omega.assistant.brain.OmegaResponse
import com.omega.assistant.brain.SystemPrompt
import com.omega.assistant.safety.ActionWhitelist
import com.omega.assistant.safety.ConfirmationManager
import com.omega.assistant.safety.ConfirmationResult
import com.omega.assistant.safety.PendingConfirmation
import com.omega.assistant.service.VoiceEngine
import com.omega.assistant.tools.ToolRegistry
import com.omega.assistant.util.echoReply
import com.omega.assistant.util.readableError
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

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
    private val toolRegistry = ToolRegistry.default(app.applicationContext)
    private val systemPrompt = SystemPrompt.load(app, toolRegistry.toolDescriptions())
    private val confirmationManager = ConfirmationManager()
    private val confirmationHandler = Handler(Looper.getMainLooper())
    private var confirmationTimeout: Runnable? = null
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

    /** Pending sensitive tool action; Compose shows an explicit Yes/No dialog. */
    var pendingConfirmation by mutableStateOf<PendingConfirmation?>(null)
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
        confirmationManager.cancel()
        confirmationTimeout?.let(confirmationHandler::removeCallbacks)
        confirmationTimeout = null
        pendingConfirmation = null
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

        // A pending confirmation consumes the next user utterance. Only the
        // exact word "yes" approves; everything else is a denial.
        if (pendingConfirmation != null) {
            answerConfirmation(text)
            return
        }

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

                when (response.actionType) {
                    ActionType.LOCAL_TOOL -> handleToolRequest(response, forceConfirmation = false)
                    ActionType.CONFIRM_USER -> handleToolRequest(response, forceConfirmation = true)
                    ActionType.RESPOND_TEXT -> spoken?.let { engine.speak(it) }
                    ActionType.CLOUD_API -> {
                        val message = "Cloud routing isn't available in this phase."
                        addMessage(message, fromOmega = true)
                        engine.speak(message)
                    }
                }
            } catch (error: LlmException) {
                errorMessage = error.message ?: "The model could not reply."
            } catch (error: Exception) {
                errorMessage = readableError(error, "The model could not reply")
            } finally {
                isThinking = false
            }
        }
    }

    /** Every requested tool passes this code-side check before staging/execution. */
    private fun handleToolRequest(response: OmegaResponse, forceConfirmation: Boolean) {
        val toolName = response.toolName
        val parameters = response.parameters
        val decision = ActionWhitelist.check(ActionType.LOCAL_TOOL, toolName, parameters)
        if (!decision.allowed) {
            refuseTool(decision.reason)
            return
        }

        // Sensitive tool names are confirmed in code, even if the model labels
        // the response local_tool instead of confirm_user.
        if (forceConfirmation || ActionWhitelist.requiresConfirmation(toolName, parameters)) {
            requestConfirmation(toolName!!, parameters)
        } else {
            runToolAfterSafetyCheck(toolName!!, parameters)
        }
    }

    /** Speak and display a deterministic description, never model-authored instructions. */
    private fun requestConfirmation(toolName: String, parameters: JsonObject) {
        val question = if (toolName == "launch_intent" &&
            parameters["action"]?.toString()?.trim('"') == "dial") {
            "Open the phone dial screen? Omega will not place a call. Continue?"
        } else {
            "Allow Omega to run the $toolName action? Continue?"
        }
        confirmationManager.request(toolName, parameters, question)
        pendingConfirmation = confirmationManager.pending
        confirmationTimeout?.let(confirmationHandler::removeCallbacks)
        confirmationTimeout = Runnable {
            if (pendingConfirmation != null) answerConfirmation(null)
        }.also { confirmationHandler.postDelayed(it, CONFIRMATION_TIMEOUT_MS) }
        addMessage(question, fromOmega = true, debugLine = "waiting for explicit confirmation")
        engine.speak(question)
    }

    /** Called by the dialog or by the next spoken utterance. Only exact "yes" approves. */
    fun answerConfirmation(answer: String?) {
        val request = confirmationManager.pending ?: return
        confirmationTimeout?.let(confirmationHandler::removeCallbacks)
        confirmationTimeout = null
        val result = confirmationManager.answer(answer)
        pendingConfirmation = null
        if (result == ConfirmationResult.APPROVED) {
            runToolAfterSafetyCheck(request.toolName, request.parameters)
        } else {
            val message = "Canceled. I did not run that action."
            addMessage(message, fromOmega = true)
            engine.speak(message)
        }
    }

    /** Re-check the whitelist immediately before every actual tool invocation. */
    private fun runToolAfterSafetyCheck(toolName: String, parameters: JsonObject) {
        val decision = ActionWhitelist.check(ActionType.LOCAL_TOOL, toolName, parameters)
        if (!decision.allowed) {
            refuseTool(decision.reason)
            return
        }
        isThinking = true
        viewModelScope.launch {
            try {
                val result = toolRegistry.execute(toolName, parameters)
                addMessage(result.message, fromOmega = true, debugLine = "tool: $toolName | ${if (result.success) "success" else "blocked/failed"}")
                engine.speak(result.message)
            } catch (error: Exception) {
                refuseTool(readableError(error, "The action could not be completed"))
            } finally {
                isThinking = false
            }
        }
    }

    private fun refuseTool(message: String) {
        errorMessage = message
        addMessage(message, fromOmega = true, debugLine = "tool blocked by safety policy")
        engine.speak(message)
    }

    /** Small debug line: action_type + tool_name. */
    private fun debugLineFor(response: OmegaResponse): String =
        "action: ${response.actionType} | tool: ${response.toolName ?: "none"}"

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
        confirmationTimeout?.let(confirmationHandler::removeCallbacks)
        confirmationManager.cancel()
        engine.release()
        super.onCleared()
    }

    companion object {
        const val MAX_HISTORY = 10
        const val CONFIRMATION_TIMEOUT_MS = 30_000L
    }
}
