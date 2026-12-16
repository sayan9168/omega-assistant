package com.omega.assistant

import android.os.Bundle
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.omega.assistant.ui.theme.OmegaTheme
import com.omega.assistant.util.readableError

/**
 * Phase 0 entry point.
 *
 * A single Compose screen that confirms the app is alive ("Omega online").
 * Voice, brain, tools, accessibility and the background service are added in
 * later phases. Kept intentionally tiny so CI can compile and test the skeleton.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Global rule: never crash. If Compose ever fails to inflate, fall back
        // to a plain, readable error view instead of an uncaught exception.
        try {
            setContent {
                OmegaTheme {
                    OmegaOnlineScreen()
                }
            }
        } catch (error: Exception) {
            showReadableError(error)
        }
    }

    /** Minimal fallback view; uses only standard Android views. */
    private fun showReadableError(error: Exception) {
        val reason = readableError(error)
        setContentView(
            TextView(this).apply {
                text = "Omega could not start its screen: $reason"
                textSize = 16f
                setPadding(48, 48, 48, 48)
            }
        )
    }
}

/** The one and only Phase 0 screen. */
@Composable
fun OmegaOnlineScreen() {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(id = R.string.omega_online),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun OmegaOnlineScreenPreview() {
    OmegaTheme {
        OmegaOnlineScreen()
    }
}
