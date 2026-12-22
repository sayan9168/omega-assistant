package com.omega.assistant.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.omega.assistant.brain.AgentDirectory
import com.omega.assistant.brain.CloudLlm
import com.omega.assistant.brain.LlmException
import com.omega.assistant.brain.LlmSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/** Provider, specialist-agent, action-confirmation, creator-video and voice settings. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: LlmSettings,
    onBack: () -> Unit,
    onWakeWordChanged: (Boolean) -> String? = { null },
    wakeWordIsEnabled: Boolean? = null,
    wakeWordServiceError: String? = null,
    onLocalModelModeChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var baseUrl by remember { mutableStateOf(settings.baseUrl) }
    var model by remember { mutableStateOf(settings.model) }
    var apiKey by remember { mutableStateOf(settings.apiKey) }
    var keyVisible by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var testingCloud by remember { mutableStateOf(false) }
    var cloudTestStatus by remember { mutableStateOf<String?>(null) }
    var useLocalModel by remember { mutableStateOf(settings.useLocalModel) }
    var agentMode by remember { mutableStateOf(settings.agentMode) }
    var autoSafeActions by remember { mutableStateOf(settings.autoSafeActions) }
    var creatorMediaName by remember { mutableStateOf(settings.creatorMediaName) }
    var creatorMediaMessage by remember { mutableStateOf<String?>(null) }
    var localModelName by remember { mutableStateOf(File(settings.localModelPath).name) }
    var localModelMessage by remember { mutableStateOf<String?>(null) }
    var importingModel by remember { mutableStateOf(false) }
    var wakeWordEnabled by remember { mutableStateOf(settings.wakeWordEnabled) }
    var speechLanguage by remember { mutableStateOf(settings.speechLanguage) }
    var wakeWordError by remember { mutableStateOf<String?>(null) }

    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            importingModel = true
            localModelMessage = null
            scope.launch {
                try {
                    val imported = withContext(Dispatchers.IO) {
                        val displayName = context.contentResolver.query(
                            uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
                        )?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        }.orEmpty()
                        val extension = displayName.substringAfterLast('.', "").lowercase()
                        if (extension !in setOf("task", "gguf")) {
                            error("Choose a MediaPipe .task or llama.cpp .gguf model file.")
                        }
                        val modelDir = File(context.filesDir, "models").apply { mkdirs() }
                        val temp = File(modelDir, "omega-model.$extension.tmp")
                        val backup = File(modelDir, "omega-model.$extension.bak")
                        val destination = File(modelDir, "omega-model.$extension")
                        if (settings.localModelSourceUri == uri.toString() && destination.isFile && destination.length() > 0L) {
                            return@withContext destination
                        }
                        try {
                            if (temp.exists() && !temp.delete()) error("Could not prepare temporary model storage.")
                            val input = context.contentResolver.openInputStream(uri)
                                ?: error("Omega could not open that model file.")
                            input.use { source ->
                                FileOutputStream(temp).use { output -> source.copyTo(output) }
                            }
                            if (temp.length() == 0L) error("The selected model file is empty.")
                            val previousModified = destination.takeIf(File::exists)?.lastModified() ?: 0L
                            temp.setLastModified(maxOf(System.currentTimeMillis(), previousModified + 1L))
                            if (backup.exists() && !backup.delete()) error("Could not clear the previous import backup.")
                            val hadPrevious = destination.exists()
                            if (hadPrevious && !destination.renameTo(backup)) {
                                error("Could not safely replace the previous model.")
                            }
                            if (!temp.renameTo(destination)) {
                                if (hadPrevious) backup.renameTo(destination)
                                error("Could not save the model in Omega's private storage.")
                            }
                            if (hadPrevious) backup.delete()
                            destination
                        } catch (error: Exception) {
                            temp.delete()
                            if (!destination.exists() && backup.exists()) backup.renameTo(destination)
                            throw error
                        }
                    }
                    settings.localModelPath = imported.absolutePath
                    settings.localModelSourceUri = uri.toString()
                    localModelName = imported.name
                    localModelMessage = "Model is ready in Omega's private app storage."
                } catch (error: Exception) {
                    localModelMessage = if (error is IllegalStateException) {
                        error.message ?: "Could not import that model."
                    } else {
                        "Could not import the model. Check that the file is readable and there is enough free storage."
                    }
                } finally {
                    importingModel = false
                }
            }
        }
    }

    val creatorVideoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                try {
                    val mime = context.contentResolver.getType(uri).orEmpty()
                    if (!mime.startsWith("video/")) error("Choose a video file.")
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    val name = withContext(Dispatchers.IO) {
                        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                            .orEmpty()
                    }
                    settings.creatorMediaUri = uri.toString()
                    settings.creatorMediaMime = mime
                    settings.creatorMediaName = name.ifBlank { "selected video" }
                    creatorMediaName = settings.creatorMediaName
                    creatorMediaMessage = "Video saved for user-approved share handoff."
                } catch (error: Exception) {
                    creatorMediaMessage = if (error is IllegalStateException) {
                        error.message ?: "Could not select that video."
                    } else {
                        "Could not access that video. Choose it again and allow file access."
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Model connection", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Use on-device model")
                    Text(
                        "Runs model inference on this phone; model prompts and replies are not sent to a model server. Android speech recognition may separately use network. Large models need substantial free storage and memory.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = useLocalModel,
                    onCheckedChange = {
                        useLocalModel = it
                        settings.useLocalModel = it
                        onLocalModelModeChanged(it)
                    }
                )
            }

            Text("Specialist agents", style = MaterialTheme.typography.titleMedium)
            Text(
                "Choose a task-focused agent. All profiles use the selected local model by default; cloud mode is manual and never an automatic fallback.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AgentDirectory.profiles.forEach { profile ->
                FilterChip(
                    selected = agentMode == profile.id,
                    onClick = {
                        agentMode = profile.id
                        settings.agentMode = profile.id
                    },
                    label = { Text(profile.title) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (agentMode == AgentDirectory.CREATOR) {
                Text("Optional video for a share handoff", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (creatorMediaName.isBlank()) "No video selected. You can still draft/share text. The destination app always handles final review and publishing."
                    else "Selected: $creatorMediaName",
                    style = MaterialTheme.typography.bodySmall
                )
                Button(
                    onClick = { creatorVideoPicker.launch(arrayOf("video/*")) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Choose a video") }
                if (creatorMediaName.isNotBlank()) {
                    TextButton(onClick = {
                        runCatching {
                            context.contentResolver.releasePersistableUriPermission(
                                Uri.parse(settings.creatorMediaUri), Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                        }
                        settings.creatorMediaUri = ""
                        settings.creatorMediaMime = ""
                        settings.creatorMediaName = ""
                        creatorMediaName = ""
                        creatorMediaMessage = "Video removed. Previously scheduled reminders may no longer attach it."
                    }) { Text("Remove selected video") }
                }
                creatorMediaMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            }

            Text("Action behavior",  style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Automatic for safe actions")
                    Text(
                        "When off, Omega asks before every tool action. When on, only allowlisted low-impact actions run automatically; screen taps, typing, calls and other high-impact actions still require confirmation.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = autoSafeActions,
                    onCheckedChange = {
                        autoSafeActions = it
                        settings.autoSafeActions = it
                    }
                )
            }

            if (useLocalModel) {
                Text("On-device model", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (localModelName.isBlank()) "No model imported. Choose a supported MediaPipe .task model or an arm64 GGUF chat/instruct model. For this phone, use a small Q4-quantized model and keep enough free memory."
                    else "Imported model: $localModelName",
                    style = MaterialTheme.typography.bodyMedium
                )
                Button(
                    onClick = { modelPicker.launch(arrayOf("*/*")) },
                    enabled = !importingModel,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (importingModel) "Importing model…" else "Choose .task / .gguf model") }
                Text(
                    "Very small models (around 0.6B parameters) have limited reasoning ability; Omega cannot add model capacity. For stronger answers, choose a larger instruction-tuned model that fits your phone, or turn local mode off and configure an external API in Settings. No automatic cloud fallback is used.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "GGUF runs CPU/NEON-only in this build. Vulkan, OpenCL and NPU offload are not included in the selected llama.cpp runtime.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                localModelMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            } else {
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it; saved = false; cloudTestStatus = null },
                    label = { Text("Base URL") },
                    supportingText = { Text("OpenAI-compatible root ending in /v1. Use https://.") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it; saved = false; cloudTestStatus = null },
                    label = { Text("Model") },
                    supportingText = { Text("For example: gpt-4o-mini") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it; saved = false; cloudTestStatus = null },
                    label = { Text("API key") },
                    supportingText = { Text("Stored encrypted on this device only.") },
                    visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        TextButton(onClick = { keyVisible = !keyVisible }) {
                            Text(if (keyVisible) "Hide" else "Show")
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        settings.baseUrl = baseUrl
                        settings.model = model
                        settings.apiKey = apiKey
                        saved = true
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Save") }
                Button(
                    onClick = {
                        val testBaseUrl = baseUrl
                        val testModel = model
                        val testApiKey = apiKey
                        testingCloud = true
                        cloudTestStatus = "Testing the current form values…"
                        scope.launch {
                            try {
                                CloudLlm(testBaseUrl, testModel, testApiKey).testConnection()
                                cloudTestStatus = "Connection succeeded. Tap Save to keep these settings."
                            } catch (error: LlmException) {
                                cloudTestStatus = error.message ?: "API connection failed."
                            } catch (_: Exception) {
                                cloudTestStatus = "API connection failed. Check the HTTPS URL, model and network."
                            } finally {
                                testingCloud = false
                            }
                        }
                    },
                    enabled = !testingCloud,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (testingCloud) "Testing API…" else "Test connection") }
                cloudTestStatus?.let { status ->
                    Text(
                        status,
                        color = if (status.startsWith("Connection succeeded")) MaterialTheme.colorScheme.primary
                        else if (status.startsWith("Testing")) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.error
                    )
                }
                if (saved) Text("Saved on this device.", color = MaterialTheme.colorScheme.primary)
                Text(
                    "All specialist agents use this same OpenAI-compatible model and key. The API key is masked here, stored in EncryptedSharedPreferences, never logged or committed, and sent only to the HTTPS Base URL you set. Testing sends one short request and may incur provider charges.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            val currentWakeWordEnabled = wakeWordIsEnabled ?: wakeWordEnabled
            Text("Background voice", style = MaterialTheme.typography.titleMedium)
            Text(
                "Speech recognition language",
                style = MaterialTheme.typography.titleSmall
            )
            listOf(
                LlmSettings.SPEECH_LANGUAGE_SYSTEM to "System default",
                LlmSettings.SPEECH_LANGUAGE_BENGALI to "বাংলা (India)",
                LlmSettings.SPEECH_LANGUAGE_HINDI to "हिन्दी (India)",
                LlmSettings.SPEECH_LANGUAGE_ENGLISH to "English (India)"
            ).forEach { (code, label) ->
                FilterChip(
                    selected = speechLanguage == code,
                    onClick = {
                        speechLanguage = code
                        settings.speechLanguage = code
                    },
                    label = { Text(label) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Text(
                "The system's on-device recognizer is preferred when available. Language availability depends on the installed speech service and downloaded language packs.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Hey Omega wake word")
                    Text(
                        "Off by default. While active, the microphone stays in use and consumes battery. Omega prefers Android on-device speech recognition when available; otherwise the system recognizer may use network. If the app process is unavailable, Hey Omega can answer greetings and use an imported local model for plain questions without opening the app. Background requests never use cloud or run app-control actions; open Omega for those. Stop is always in the notification; Android/ColorOS may still stop background work, and wake word must be enabled again after an app-process restart.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = currentWakeWordEnabled,
                    onCheckedChange = { enabled ->
                        val error = onWakeWordChanged(enabled)
                        wakeWordError = error
                        if (error == null) wakeWordEnabled = enabled
                    }
                )
            }
            wakeWordError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            wakeWordServiceError?.takeIf { it != wakeWordError }?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            if (currentWakeWordEnabled && Build.MANUFACTURER.equals("OPPO", ignoreCase = true)) {
                Text(
                    "OPPO/ColorOS tip: if Hey Omega stops after the screen is off, check Settings > Apps > App management > Omega > Battery usage and allow background activity if that option is available. Keep Omega's ongoing microphone notification visible. ColorOS may still stop background work; uninterrupted operation cannot be guaranteed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
