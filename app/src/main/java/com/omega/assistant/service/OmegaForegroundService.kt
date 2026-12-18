package com.omega.assistant.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import com.omega.assistant.MainActivity
import com.omega.assistant.R
import java.util.Locale

internal fun foregroundServiceFailureMessage(error: Exception): String = when (error) {
    is SecurityException ->
        "Android denied Omega's microphone foreground service. Check microphone and notification permissions, then start it again from the open Omega app."
    else ->
        "Android could not start Omega's microphone foreground service. Keep Omega open, check its microphone/notification permissions, and try again."
}

/**
 * Foreground-service indicator for an active user-started mic session.
 * Notification always includes a Stop action. Optional wake-word mode is
 * disabled by default and uses the platform SpeechRecognizer while enabled.
 */
class OmegaForegroundService : Service() {
    private var wakeRecognizer: SpeechRecognizer? = null
    private var replySpeaker: TextToSpeech? = null
    private var speakerReady = false
    private var wakeMode = false
    private var commandMode = false
    private var destroyed = false
    private val wakeBackoff = RecognitionBackoff()
    private val mainHandler by lazy { android.os.Handler(mainLooper) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        replySpeaker = TextToSpeech(applicationContext) { status ->
            speakerReady = status == TextToSpeech.SUCCESS
            if (speakerReady) {
                runCatching { replySpeaker?.setLanguage(Locale.getDefault()) }
                replySpeaker?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) {
                        mainHandler.post { resumeWakeAfterReply() }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post { resumeWakeAfterReply() }
                    }
                })
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                VoiceSessionController.notifyStop()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_WAKE_WORD -> {
                wakeMode = true
                commandMode = false
                if (!enterForeground(getString(R.string.voice_notification_title), "Wake word is on. Say Hey Omega or tap Stop.")) {
                    wakeMode = false
                    return START_NOT_STICKY
                }
                startWakeWordRecognition()
            }
            ACTION_START -> {
                commandMode = true
                if (!enterForeground(getString(R.string.voice_notification_title), getString(R.string.voice_notification_text))) {
                    commandMode = false
                    return START_NOT_STICKY
                }
                stopWakeRecognizer()
            }
            ACTION_WAKE_DETECTED -> {
                commandMode = true
                if (!enterForeground("Omega heard Hey Omega", "Speak your command, or tap Stop.")) {
                    commandMode = false
                    return START_NOT_STICKY
                }
                stopWakeRecognizer()
            }
        }
        return START_NOT_STICKY
    }

    private fun enterForeground(title: String, text: String): Boolean {
        val notification = buildNotification(title, text)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (error: Exception) {
            // Do not leave the microphone running without its required visible service.
            VoiceSessionController.notifyServiceError(foregroundServiceFailureMessage(error))
            stopSelf()
            false
        }
    }

    private fun buildNotification(title: String, text: String): Notification {
        val stopIntent = Intent(this, OmegaForegroundService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(
            this,
            0,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, "Stop", stopPending)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.voice_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Shows when Omega is using the microphone." }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    private fun startWakeWordRecognition() {
        if (destroyed || !wakeMode || commandMode) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            val message = "Speech recognition isn't available on this device, so Hey Omega was turned off."
            wakeMode = false
            updateNotification("Wake word unavailable", message)
            VoiceSessionController.notifyServiceError(message)
            return
        }
        try {
            if (wakeRecognizer == null) {
                wakeRecognizer = SpeechRecognizer.createSpeechRecognizer(applicationContext)
            }
            wakeRecognizer?.setRecognitionListener(wakeListener)
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            wakeRecognizer?.startListening(intent)
        } catch (_: Exception) {
            updateNotification("Wake word restarting", "Speech recognition paused; Omega will retry.")
            scheduleWakeRestart()
        }
    }

    private val wakeListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) { wakeBackoff.reset() }
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onError(error: Int) {
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                val message = "Microphone permission was removed, so Hey Omega was turned off. Re-enable it in Android App info."
                wakeMode = false
                updateNotification("Wake word stopped", message)
                VoiceSessionController.notifyServiceError(message)
            } else {
                updateNotification("Wake word restarting", "Speech recognition paused; Omega will retry.")
                scheduleWakeRestart()
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (containsWakePhrase(partialResults)) activateWakeWord()
        }

        override fun onResults(results: Bundle?) {
            if (containsWakePhrase(results)) activateWakeWord() else scheduleWakeRestart()
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private val commandListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onError(error: Int) {
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                val message = "Microphone permission was removed, so Hey Omega was turned off. Re-enable it in Android App info."
                wakeMode = false
                commandMode = false
                updateNotification("Wake word stopped", message)
                VoiceSessionController.notifyServiceError(message)
            } else {
                updateNotification("Didn't catch that", "Say Hey Omega again when you're ready.")
                commandMode = false
                scheduleWakeRestart()
            }
        }

        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull().orEmpty()
            handleBackgroundCommand(text)
        }

        override fun onPartialResults(partialResults: Bundle?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun containsWakePhrase(bundle: Bundle?): Boolean =
        WakeWordMatcher.matches(bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))

    private fun activateWakeWord() {
        if (!wakeMode || commandMode) return
        commandMode = true
        stopWakeRecognizer()
        if (!enterForeground("Omega heard Hey Omega", "Speak your command, or tap Stop.")) {
            wakeMode = false
            commandMode = false
            return
        }
        if (VoiceSessionController.hasWakeListener()) {
            // With the app process alive, hand off to its full voice/model flow.
            VoiceSessionController.notifyWakeWord()
        } else {
            // Do not force-open the Activity from the background. Handle a greeting
            // directly in this opted-in foreground service; other requests stay private.
            updateNotification("Omega heard Hey Omega", "Say hello or hi. Tap to open Omega for full replies.")
            mainHandler.postDelayed({ startBackgroundCommandCapture() }, COMMAND_CAPTURE_DELAY_MS)
        }
    }

    private fun startBackgroundCommandCapture() {
        if (destroyed || !wakeMode || !commandMode) return
        try {
            if (wakeRecognizer == null) {
                wakeRecognizer = SpeechRecognizer.createSpeechRecognizer(applicationContext)
            }
            wakeRecognizer?.setRecognitionListener(commandListener)
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            wakeRecognizer?.startListening(intent)
        } catch (_: Exception) {
            commandMode = false
            updateNotification("Didn't catch that", "Say Hey Omega again when you're ready.")
            scheduleWakeRestart()
        }
    }

    private fun handleBackgroundCommand(text: String) {
        if (destroyed || !wakeMode || !commandMode) return
        val reply = BackgroundGreeting.replyTo(text)
        if (reply == null) {
            commandMode = false
            updateNotification("Open Omega for a full reply", "Your request was not sent to a model.")
            scheduleWakeRestart()
            return
        }
        updateNotification("Omega", reply)
        if (!speakerReady || replySpeaker == null) {
            commandMode = false
            updateNotification("Omega", reply + " (speech unavailable; see notification)")
            scheduleWakeRestart()
            return
        }
        try {
            replySpeaker?.speak(reply, TextToSpeech.QUEUE_FLUSH, null, BACKGROUND_REPLY_ID)
        } catch (_: Exception) {
            commandMode = false
            scheduleWakeRestart()
        }
    }

    private fun resumeWakeAfterReply() {
        if (destroyed || !wakeMode) return
        commandMode = false
        startWakeWordRecognition()
    }

    private fun scheduleWakeRestart() {
        if (wakeMode && !commandMode && !destroyed) {
            val delayMs = wakeBackoff.nextDelayMs()
            mainHandler.postDelayed({ startWakeWordRecognition() }, delayMs)
        }
    }

    private fun stopWakeRecognizer() {
        try { wakeRecognizer?.cancel() } catch (_: Exception) { }
    }

    private fun updateNotification(title: String, text: String) {
        (getSystemService(NOTIFICATION_SERVICE) as? NotificationManager)
            ?.notify(NOTIFICATION_ID, buildNotification(title, text))
    }

    @Suppress("DEPRECATION")
    override fun onDestroy() {
        destroyed = true
        stopWakeRecognizer()
        try { wakeRecognizer?.destroy() } catch (_: Exception) { }
        wakeRecognizer = null
        try {
            replySpeaker?.stop()
            replySpeaker?.shutdown()
        } catch (_: Exception) { }
        replySpeaker = null
        speakerReady = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_REMOVE)
        else stopForeground(true)
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.omega.assistant.action.START_MIC"
        const val ACTION_WAKE_WORD = "com.omega.assistant.action.WAKE_WORD"
        const val ACTION_WAKE_DETECTED = "com.omega.assistant.action.WAKE_DETECTED"
        const val ACTION_STOP = "com.omega.assistant.action.STOP_MIC"
        const val EXTRA_WAKE_WORD = "com.omega.assistant.extra.WAKE_WORD"
        private const val CHANNEL_ID = "omega_voice"
        private const val COMMAND_CAPTURE_DELAY_MS = 450L
        private const val BACKGROUND_REPLY_ID = "omega-background-greeting"
        private const val NOTIFICATION_ID = 4107
    }
}
