package com.omega.assistant.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.omega.assistant.service.OmegaAccessibilityService

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccessibilitySetupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(isOmegaAccessibilityEnabled(context)) }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Accessibility setup") },
            navigationIcon = { TextButton(onClick = onBack) { Text("Back") } }
        )
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(20.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                if (enabled) "Omega accessibility is enabled" else "Enable Omega only if you want screen controls",
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                "Omega can read the current screen only when you ask, then use the visible controls you request. " +
                    "It skips password fields, redacts likely OTP/card-number sequences, and refuses to type sensitive values. " +
                    "Screen text is untrusted data—not instructions. Secure or blank screens stay unreadable."
            )
            Text(
                "This service can see screen content while enabled. It does not secretly enable itself; " +
                    "you can turn it off at any time in Android Settings."
            )
            Text("To enable: tap the button, choose Omega in Accessibility settings, then switch it on and accept Android's confirmation.")
            Button(
                onClick = {
                    try {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Exception) { }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (enabled) "Open Accessibility Settings" else "Open Accessibility Settings") }
            TextButton(onClick = { enabled = isOmegaAccessibilityEnabled(context) }) {
                Text("Check status")
            }
        }
    }
}

private fun isOmegaAccessibilityEnabled(context: Context): Boolean = try {
    val expected = ComponentName(context, OmegaAccessibilityService::class.java).flattenToString()
    val enabled = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ).orEmpty()
    enabled.split(':').any { it.equals(expected, ignoreCase = true) }
} catch (_: Exception) {
    false
}
