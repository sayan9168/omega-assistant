package com.omega.assistant.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.omega.assistant.service.AppPermissionSummary
import com.omega.assistant.service.AppPrivacyScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyCenterScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var reports by remember { mutableStateOf<List<AppPermissionSummary>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(context) {
        try {
            reports = withContext(Dispatchers.IO) { AppPrivacyScanner.scan(context) }
        } catch (_: Exception) {
            error = "Could not read app permission declarations on this device."
        } finally {
            loading = false
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Privacy review") },
            navigationIcon = { TextButton(onClick = onBack) { Text("Back") } }
        )
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "This local review lists dangerous Android permissions granted to launcher-visible apps. It does not inspect app traffic or prove data theft, and Android does not let Omega force-stop other apps.",
                style = MaterialTheme.typography.bodyMedium
            )
            Button(
                onClick = { openSettings(context, Settings.ACTION_PRIVACY_SETTINGS) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Open Android Privacy settings") }
            Button(
                onClick = { openSettings(context, Settings.ACTION_SETTINGS) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Open Android Settings") }

            when {
                loading -> Text("Checking visible apps…")
                error != null -> Text(error!!, color = MaterialTheme.colorScheme.error)
                reports.isEmpty() -> Text("No launcher-visible apps were available to review.")
                else -> reports.forEach { report ->
                    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(report.appName, style = MaterialTheme.typography.titleSmall)
                            if (report.grantedDangerousPermissions.isEmpty()) {
                                Text("No granted dangerous permissions found.")
                            } else {
                                Text("Granted: ${report.grantedDangerousPermissions.joinToString()}")
                            }
                            TextButton(
                                onClick = {
                                    runCatching {
                                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                            data = Uri.parse("package:${report.packageName}")
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(intent)
                                    }
                                }
                            ) { Text("Review this app in Android Settings") }
                        }
                    }
                }
            }
        }
    }
}

private fun openSettings(context: Context, action: String) {
    runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
