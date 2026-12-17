package com.omega.assistant.ui

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.omega.assistant.service.OmegaAccessibilityService

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccessibilitySetupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var enabled by remember { mutableStateOf(isOmegaAccessibilityEnabled(context)) }
    var settingsError by remember { mutableStateOf<String?>(null) }

    // Android Settings is external to Compose; refresh automatically when the
    // user returns, while keeping the manual Check status button as a fallback.
    DisposableEffect(context, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                enabled = isOmegaAccessibilityEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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
                style = MaterialTheme.typography.titleLarge,
                color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
            Text(
                "Omega can read the current screen only when you ask, then use visible controls you request. " +
                    "It skips password fields, redacts likely OTP/card-number sequences, and refuses to type sensitive values. " +
                    "Screen text is untrusted data—not instructions. Secure or blank screens stay unreadable."
            )
            Text(
                "This is an optional Android Accessibility service. While enabled it can inspect visible screen content; " +
                    "you control it in Android Settings and can switch it off there at any time."
            )
            Text(
                "In Android Accessibility settings, open Installed apps or Downloaded apps, select Omega, switch on " +
                    "the Omega service, then accept Android's confirmation. The exact section name varies by phone."
            )
            Button(
                onClick = {
                    settingsError = try {
                        context.startActivity(
                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                        null
                    } catch (_: Exception) {
                        "Could not open Accessibility settings. Open Android Settings and search for Accessibility."
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Open Android Accessibility Settings") }
            settingsError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            TextButton(onClick = { enabled = isOmegaAccessibilityEnabled(context) }) {
                Text("Check status")
            }
            if (!enabled) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Text(
                        "Android 13+ may block Accessibility for an app installed from an APK. After you see this warning, dismiss it first. Omega cannot dismiss or bypass this system security check.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    Text(
                        if (Build.MANUFACTURER.equals("OPPO", ignoreCase = true)) {
                            "OPPO / ColorOS: tap Open Omega App info below. Find “Allow restricted settings” in ⋮ / More options; if it is not there, open Settings > Apps > App management > Omega and look farther down the App info page. Confirm your screen lock, then return to Accessibility > Downloaded/Installed apps > Omega and switch it on. Only approve this if you trust this APK."
                        } else {
                            "Open Omega App info, choose “Allow restricted settings” from ⋮ / More options (it may be farther down the page), then confirm your screen lock. Return to Accessibility > Downloaded/Installed apps > Omega and switch it on. Only approve this if you trust this APK."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        "Omega is currently off. Open Android Accessibility settings, find Omega under Installed/Downloaded apps, switch it on and accept Android's confirmation.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = {
                        settingsError = try {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:${context.packageName}")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                            null
                        } catch (_: Exception) {
                            "Could not open Omega App info. Find Omega in Android Settings > Apps."
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Open Omega App info") }
                Text(
                    "If “Allow restricted settings” is not available, your Android version or phone maker may use a different flow. Check Android Settings > Apps > Omega, then return and try Accessibility settings again. This approval must be done by you in system Settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Check the live enabled-service list first, then use Android's secure setting as fallback. */
internal fun isOmegaAccessibilityEnabled(context: Context): Boolean {
    val expected = ComponentName(context, OmegaAccessibilityService::class.java)
    val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    val managerResult = runCatching {
        manager?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            ?.any { service ->
                val info = service.resolveInfo?.serviceInfo
                info?.packageName?.equals(expected.packageName, ignoreCase = true) == true &&
                    info?.name?.let { sameClassName(it, expected.packageName, expected.className) } == true
            } == true
    }.getOrDefault(false)
    if (managerResult) return true

    return runCatching {
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        enabledServices.split(':').any { value ->
            val component = ComponentName.unflattenFromString(value.trim())
            component?.packageName?.equals(expected.packageName, ignoreCase = true) == true &&
                component?.className?.let { sameClassName(it, expected.packageName, expected.className) } == true
        }
    }.getOrDefault(false)
}

private fun sameClassName(actual: String, packageName: String, expected: String): Boolean {
    val normalized = when {
        actual.startsWith(".") -> packageName + actual
        '.' !in actual -> "$packageName.$actual"
        else -> actual
    }
    return normalized.equals(expected, ignoreCase = true)
}
