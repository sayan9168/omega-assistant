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
    var showSettings by remember { mutableStateOf(false) }

    if (showSettings) {
        SettingsScreen(
            settings = voiceViewModel.settings,
            onBack = { showSettings = false }
        )
    } else {
        VoiceScreen(
            viewModel = voiceViewModel,
            onOpenSettings = { showSettings = true }
        )
    }
}
