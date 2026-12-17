package com.omega.assistant.tools

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.omega.assistant.R

/** Posts a reminder; only the user's tap opens the system share chooser. */
class ScheduledShareReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val text = intent.getStringExtra(EXTRA_TEXT)?.takeIf { it.isNotBlank() } ?: return
        val requestCode = intent.getIntExtra(EXTRA_REQUEST_CODE, 1).coerceAtLeast(1)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Scheduled shares", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }

        val mediaUri = intent.getStringExtra(EXTRA_MEDIA_URI)?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
        val mediaMime = intent.getStringExtra(EXTRA_MEDIA_MIME)?.takeIf { it.startsWith("video/") }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mediaMime ?: "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            if (mediaUri != null && mediaMime != null) {
                putExtra(Intent.EXTRA_STREAM, mediaUri)
                clipData = ClipData.newUri(context.contentResolver, "Scheduled video", mediaUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        val chooser = Intent.createChooser(shareIntent, "Review and choose where to share")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val contentIntent = PendingIntent.getActivity(
            context,
            requestCode,
            chooser,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Omega share reminder")
            .setContentText("Tap to review the text and choose an app. Nothing is posted automatically.")
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(requestCode, notification) }
    }

    companion object {
        const val EXTRA_TEXT = "com.omega.assistant.extra.SCHEDULED_SHARE_TEXT"
        const val EXTRA_REQUEST_CODE = "com.omega.assistant.extra.SCHEDULED_SHARE_ID"
        const val EXTRA_MEDIA_URI = "com.omega.assistant.extra.SCHEDULED_SHARE_MEDIA_URI"
        const val EXTRA_MEDIA_MIME = "com.omega.assistant.extra.SCHEDULED_SHARE_MEDIA_MIME"
        private const val CHANNEL_ID = "omega_scheduled_shares"
    }
}
