package com.omega.assistant.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * Tiny two-screen navigation (no extra navigation dependency).
 * The Activity-scoped [VoiceViewModel] survives the switch, so the
 * conversation and the speech engine are not recreated.
 */
@Composable
fun OmegaApp() {
    val voiceViewModel: VoiceViewModel = viewModel()
    var screen by remember { mutableStateOf("voice") }

    when (screen) {
        "settings" -> SettingsScreen(
            settings = voiceViewModel.settings,
            onBack = { screen = "voice" },
            onWakeWordChanged = voiceViewModel::setWakeWordEnabled,
            wakeWordIsEnabled = voiceViewModel.wakeWordEnabled,
            wakeWordServiceError = voiceViewModel.wakeWordStatusError,
            onLocalModelModeChanged = voiceViewModel::onLocalModelModeChanged
        )
        "accessibility" -> AccessibilitySetupScreen(onBack = { screen = "voice" })
        "privacy" -> PrivacyCenterScreen(onBack = { screen = "voice" })
        else -> VoiceScreen(
            viewModel = voiceViewModel,
            onOpenSettings = { screen = "settings" },
            onOpenAccessibilitySetup = { screen = "accessibility" },
            onOpenPrivacyCenter = { screen = "privacy" }
        )
    }
}
