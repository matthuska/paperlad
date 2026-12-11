package io.github.matthuska.paperlad.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.ForegroundInfo
import io.github.matthuska.paperlad.MainActivity
import io.github.matthuska.paperlad.R
import io.github.matthuska.paperlad.data.uploads.Upload

/**
 * Upload notifications. Android groups notifications into channels the user
 * can tune in system settings: results (default importance) and the silent
 * "uploading" notice WorkManager needs on older Android versions.
 */
class UploadNotifications(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    /** Safe to call repeatedly; call once at app start. */
    fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val system = context.getSystemService(NotificationManager::class.java)
        system.createNotificationChannel(
            NotificationChannel(CHANNEL_RESULTS, "Upload results", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "When a scan reached Paperless, or couldn't be uploaded"
            },
        )
        system.createNotificationChannel(
            NotificationChannel(CHANNEL_PROGRESS, "Uploads in progress", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown briefly while a scan is being sent"
            },
        )
    }

    // Each upload has one notification; later stages replace earlier ones.

    fun uploaded(upload: Upload) = notify(
        upload,
        builder(CHANNEL_RESULTS)
            .setContentTitle("Uploaded to Paperless")
            .setContentText("${upload.displayName()} · processing…")
            .setOnlyAlertOnce(true),
    )

    fun consumed(upload: Upload, lowText: Boolean = false) = notify(
        upload,
        if (lowText) {
            val text = "Paperless found almost no text in ${upload.displayName()}. If it's a scan of a text document, " +
                "you may want to scan it again."
            builder(CHANNEL_RESULTS)
                .setContentTitle("Added to Paperless, with almost no text")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setOnlyAlertOnce(true)
        } else {
            builder(CHANNEL_RESULTS)
                .setContentTitle("Added to Paperless")
                .setContentText(upload.displayName())
                .setOnlyAlertOnce(true)
        },
    )

    fun rejected(upload: Upload, reason: String) = notify(
        upload,
        builder(CHANNEL_RESULTS)
            .setContentTitle("Paperless didn't add ${upload.displayName()}")
            .setContentText(reason)
            .setStyle(NotificationCompat.BigTextStyle().bigText(reason)),
    )

    fun failed(upload: Upload, reason: String) = notify(
        upload,
        builder(CHANNEL_RESULTS)
            .setContentTitle("Upload failed: ${upload.displayName()}")
            .setContentText(reason)
            .setStyle(NotificationCompat.BigTextStyle().bigText(reason)),
    )

    fun uploadingForegroundInfo(): ForegroundInfo {
        val notification = builder(CHANNEL_PROGRESS)
            .setContentTitle("Uploading scan to Paperless")
            .setProgress(0, 0, true)
            .setOngoing(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(FOREGROUND_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(FOREGROUND_ID, notification)
        }
    }

    private fun builder(channel: String) = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentIntent(openAppIntent())
        .setAutoCancel(true)

    private fun notify(upload: Upload, builder: NotificationCompat.Builder) {
        // Android 13+ asks the user first; without permission we just skip (the list still shows the status).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        // One notification per upload: a later result replaces an earlier one.
        manager.notify(TAG, upload.id.toInt(), builder.build())
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private companion object {
        const val CHANNEL_RESULTS = "upload_results"
        const val CHANNEL_PROGRESS = "upload_progress"
        const val TAG = "upload"
        const val FOREGROUND_ID = 1
    }
}

/** The name shown for an upload: its title, or the generated file name. */
fun Upload.displayName(): String = title ?: fileName.substringBeforeLast('.')
