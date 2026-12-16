package com.omega.assistant

import android.os.Bundle
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.omega.assistant.ui.OmegaApp
import com.omega.assistant.ui.theme.OmegaTheme
import com.omega.assistant.util.readableError

/**
 * Single-activity entry point.
 *
 * Phase 2 hosts the voice screen plus the model Settings screen (switching is
 * handled inside [OmegaApp]). Later phases add accessibility onboarding here.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Global rule: never crash. If Compose ever fails to inflate, fall back
        // to a plain, readable error view instead of an uncaught exception.
        try {
            setContent {
                OmegaTheme {
                    OmegaApp()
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
                text = "Omega could not start: $reason"
                textSize = 16f
                setPadding(48, 48, 48, 48)
            }
        )
    }
}
