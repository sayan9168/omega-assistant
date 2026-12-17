package com.omega.assistant.service

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat

/** Process-local callbacks from the notification/service to the active ViewModel. */
object VoiceSessionController {
    @Volatile private var stopCallback: (() -> Unit)? = null
    @Volatile private var wakeCallback: (() -> Unit)? = null
    @Volatile private var serviceErrorCallback: ((String) -> Unit)? = null

    fun register(
        onStop: () -> Unit,
        onWakeWord: () -> Unit,
        onServiceError: (String) -> Unit = {}
    ) {
        stopCallback = onStop
        wakeCallback = onWakeWord
        serviceErrorCallback = onServiceError
    }

    fun unregister() {
        stopCallback = null
        wakeCallback = null
        serviceErrorCallback = null
    }

    internal fun notifyStop() { stopCallback?.invoke() }
    internal fun notifyServiceError(message: String) { serviceErrorCallback?.invoke(message) }
    internal fun hasWakeListener(): Boolean = wakeCallback != null
    internal fun notifyWakeWord() { wakeCallback?.invoke() }

    fun startListening(context: Context) = start(context, OmegaForegroundService.ACTION_START)
    fun startWakeWord(context: Context) = start(context, OmegaForegroundService.ACTION_WAKE_WORD)
    fun stop(context: Context) {
        runCatching {
            context.applicationContext.stopService(Intent(context, OmegaForegroundService::class.java))
        }
    }

    private fun start(context: Context, action: String) {
        val intent = Intent(context.applicationContext, OmegaForegroundService::class.java).setAction(action)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ContextCompat.startForegroundService(context.applicationContext, intent)
        } else {
            context.applicationContext.startService(intent)
        }
    }
}
