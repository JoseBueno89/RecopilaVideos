package com.recopilavideos.app.work

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.recopilavideos.app.MainActivity
import com.recopilavideos.app.R

object Notifications {
    const val CHANNEL_UPLOADS = "uploads"
    const val CHANNEL_ALERTS = "alerts"
    const val EXTRA_OPEN = "open"
    const val OPEN_SETTINGS = "settings"
    const val OPEN_UPLOADS = "uploads"
    const val OPEN_VIDEO = "video"
    const val OPEN_UPDATE = "update"
    const val ID_UPDATE = 1002
    const val EXTRA_VIDEO_ID = "videoId"
    const val ID_AUTH = 1001

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_UPLOADS, "Subidas a YouTube", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Progreso de las subidas en curso"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERTS, "Avisos", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Subidas completadas, errores y avisos de autorización"
            }
        )
    }

    fun openIntent(context: Context, target: String, videoId: Long? = null, requestCode: Int = 0): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN, target)
            videoId?.let { putExtra(EXTRA_VIDEO_ID, it) }
        }
        return PendingIntent.getActivity(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun progress(context: Context, title: String, percent: Int, text: String): Notification =
        NotificationCompat.Builder(context, CHANNEL_UPLOADS)
            .setSmallIcon(R.drawable.ic_stat_upload)
            .setContentTitle("Subiendo: $title")
            .setContentText(text)
            .setProgress(100, percent.coerceIn(0, 100), percent < 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent(context, OPEN_UPLOADS))
            .build()

    fun alert(context: Context, id: Int, title: String, text: String, target: String, videoId: Long? = null) {
        if (!canNotify(context)) return
        val n = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_upload)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openIntent(context, target, videoId, id))
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, n)
        } catch (_: SecurityException) {
        }
    }

    fun authRequired(context: Context) = alert(
        context, ID_AUTH,
        "Se necesita autorización de Google",
        "RecopilaVideos ya no tiene permiso para subir a YouTube (permisos revocados o caducados). Toca para volver a autorizar.",
        OPEN_SETTINGS
    )

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
}
