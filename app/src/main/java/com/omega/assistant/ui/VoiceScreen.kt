package com.omega.assistant.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.os.Build
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.omega.assistant.util.readableError

/**
 * Phase 1 voice screen:
 *  - conversation log (LazyColumn) with user / Omega bubbles,
 *  - a live partial-transcript bubble while the user speaks,
 *  - a mic button and a Clear action,
 *  - RECORD_AUDIO runtime permission, with an App Settings banner when the
 *    permission has been permanently denied.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceScreen(
    viewModel: VoiceViewModel = viewModel(),
    onOpenSettings: () -> Unit = {},
    onOpenAccessibilitySetup: () -> Unit = {},
    onOpenPrivacyCenter: () -> Unit = {}
) {
    val context = LocalContext.current
    val activity = context.findActivity()
    val listState = rememberLazyListState()
    var moreMenuExpanded by rememberSaveable { mutableStateOf(false) }

    var permissionGranted by rememberSaveable { mutableStateOf(isMicGranted(context)) }
    var permissionRequested by rememberSaveable { mutableStateOf(false) }
    var notificationPermissionGranted by rememberSaveable {
        mutableStateOf(isNotificationPermissionGranted(context))
    }

    // Foreground microphone notifications must stay visible, including Stop.
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationPermissionGranted = granted
        if (granted) viewModel.onMicTapped()
        else viewModel.showError("Allow notifications so Omega can show the microphone Stop control.")
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionRequested = true
        permissionGranted = granted
        if (granted) {
            if (Build.VERSION.SDK_INT >= 33 && !notificationPermissionGranted) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else viewModel.onMicTapped()
        }
    }

    // Returning from App Settings does not fire the permission callback,
    // so re-check the permission in this result callback instead.
    val settingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        permissionGranted = isMicGranted(context)
        notificationPermissionGranted = isNotificationPermissionGranted(context)
        if (permissionGranted) viewModel.dismissError()
    }

    // "Don't ask again" => not granted, we already asked once, and Android no
    // longer wants us to show the rationale.
    val permanentlyDenied = !permissionGranted && permissionRequested &&
        activity?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) == false

    fun openAppSettings() {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
            settingsLauncher.launch(intent)
        } catch (error: Exception) {
            viewModel.showError("Could not open App Settings: ${readableError(error)}")
        }
    }

    val messages = viewModel.messages
    val partial = viewModel.partialTranscript

    // Keep the newest bubble (or the live partial one) in view.
    LaunchedEffect(messages.size, partial) {
        val target = if (partial != null) messages.size else messages.lastIndex
        if (target >= 0) listState.animateScrollToItem(target)
    }

    // Confirmation requires an in-app Yes/No dialog and the spoken question.
    // Dismissal is an explicit NO; it can never trigger the pending action.
    viewModel.pendingConfirmation?.let { pending ->
        AlertDialog(
            onDismissRequest = { viewModel.answerConfirmation("no") },
            title = { Text("Confirm action") },
            text = { Text(pending.question) },
            confirmButton = {
                TextButton(onClick = { viewModel.answerConfirmation("yes") }) { Text("Yes") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.answerConfirmation("no") }) { Text("No") }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Omega") },
                actions = {
                    TextButton(onClick = onOpenSettings) { Text("Settings") }
                    TextButton(onClick = { viewModel.clear() }) { Text("Clear") }
                    TextButton(onClick = { moreMenuExpanded = true }) { Text("More") }
                    DropdownMenu(
                        expanded = moreMenuExpanded,
                        onDismissRequest = { moreMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Accessibility setup") },
                            onClick = { moreMenuExpanded = false; onOpenAccessibilitySetup() }
                        )
                        DropdownMenuItem(
                            text = { Text("Privacy review") },
                            onClick = { moreMenuExpanded = false; onOpenPrivacyCenter() }
                        )
                    }
                }
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Readable, non-fatal error messages (no stack traces, no crashes).
                viewModel.errorMessage?.let { message ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = message,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(12.dp)
                            )
                            if (message.contains("notification", ignoreCase = true)) {
                                TextButton(onClick = { openAppSettings() }) { Text("Settings") }
                            }
                            TextButton(onClick = { viewModel.dismissError() }) {
                                Text("Dismiss")
                            }
                        }
                    }
                }

                // Phase 2: the model request runs off the main thread.
                if (viewModel.isThinking) {
                    Text(
                        text = viewModel.modelLoadStatus ?: if (viewModel.settings.useLocalModel) {
                            "Thinking on-device… The first reply may take longer."
                        } else {
                            "Waiting for the selected model…"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Button(
                    onClick = {
                        when {
                            viewModel.isListening -> viewModel.onMicTapped()
                            permissionGranted && Build.VERSION.SDK_INT >= 33 && !notificationPermissionGranted ->
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            permissionGranted -> viewModel.onMicTapped()
                            permanentlyDenied -> openAppSettings()
                            else -> permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    enabled = !viewModel.isThinking,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        when {
                            viewModel.isThinking -> "Waiting for reply…"
                            viewModel.isListening -> "Listening… tap to stop"
                            else -> "Tap to speak"
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (permanentlyDenied) {
                PermissionBanner(onOpenSettings = { openAppSettings() })
            }

            if (messages.isEmpty() && partial == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Conversation cleared. Tap the mic to speak.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(items = messages, key = { it.id }) { message ->
                        MessageBubble(message)
                    }
                    // Live partial-transcript bubble, always the last item.
                    if (partial != null) {
                        item(key = "partial-transcript") { PartialBubble(partial) }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (message.fromOmega) Alignment.CenterStart else Alignment.CenterEnd
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (message.fromOmega) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            },
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(
                    text = message.text,
                    color = if (message.fromOmega) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    }
                )
                // Debug row: action_type + tool_name / tool result.
                message.debugLine?.let { debug ->
                    Text(
                        text = debug,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (message.fromOmega) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        }.copy(alpha = 0.7f)
                    )
                }
            }
        }
    }
}

@Composable
private fun PartialBubble(text: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer,
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            Text(
                text = "… $text",
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun PermissionBanner(onOpenSettings: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = "Microphone access is blocked. Omega can't listen until you allow it in App Settings.",
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = onOpenSettings) { Text("Open App Settings") }
        }
    }
}

private fun isMicGranted(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

private fun isNotificationPermissionGranted(context: Context): Boolean =
    Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS
    ) == PackageManager.PERMISSION_GRANTED

/** Unwrap ContextThemeWrapper etc. to reach the hosting Activity. */
private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
