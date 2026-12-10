package com.recopilavideos.app.work

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.recopilavideos.app.RecopilaApp
import com.recopilavideos.app.ui.common.formatBytes
import com.recopilavideos.app.ui.common.formatSpeed
import com.recopilavideos.app.youtube.WorkOutcome
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/** Sube un vídeo a YouTube (privado) en segundo plano, con subida reanudable. */
class UploadWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val videoId = inputData.getLong(KEY_VIDEO_ID, -1)
        if (videoId < 0) return Result.failure()
        val container = (applicationContext as RecopilaApp).container
        val title = container.repository.getVideo(videoId)?.video?.title ?: "Vídeo"
        val notificationId = (5000 + videoId).toInt()

        try {
            setForeground(foregroundInfo(notificationId, title, -1, "Preparando la subida…"))
        } catch (_: Exception) {
            // Android puede impedir iniciar un servicio en primer plano desde segundo plano;
            // la subida continúa igualmente como trabajo normal.
        }

        val sent = AtomicLong(0)
        val total = AtomicLong(0)
        val outcome = coroutineScope {
            val reporter = launch {
                var lastBytes = sent.get()
                var lastTime = System.currentTimeMillis()
                while (isActive) {
                    delay(1000)
                    val now = System.currentTimeMillis()
                    val bytes = sent.get()
                    val tot = total.get()
                    val speed = if (now > lastTime) ((bytes - lastBytes).coerceAtLeast(0) * 1000 / (now - lastTime)) else 0
                    lastBytes = bytes
                    lastTime = now
                    if (tot > 0) {
                        container.database.videoDao().updateProgress(videoId, bytes, speed, now)
                        setProgress(workDataOf(KEY_SENT to bytes, KEY_TOTAL to tot, KEY_SPEED to speed))
                        val percent = (bytes * 100 / tot).toInt()
                        runCatching {
                            setForeground(
                                foregroundInfo(
                                    notificationId, title, percent,
                                    "$percent % · ${formatBytes(bytes)} de ${formatBytes(tot)} · ${formatSpeed(speed)}"
                                )
                            )
                        }
                    }
                }
            }
            try {
                container.youTubeSync.upload(
                    videoId = videoId,
                    isFinalAttempt = runAttemptCount >= MAX_ATTEMPTS,
                ) { s, t ->
                    sent.set(s)
                    total.set(t)
                }
            } finally {
                reporter.cancel()
            }
        }
        if (total.get() > 0) {
            container.database.videoDao().updateProgress(videoId, sent.get(), 0, System.currentTimeMillis())
        }
        return when (outcome) {
            WorkOutcome.SUCCESS -> Result.success()
            WorkOutcome.RETRY -> Result.retry()
            WorkOutcome.FAILURE -> Result.failure()
        }
    }

    private fun foregroundInfo(id: Int, title: String, percent: Int, text: String): ForegroundInfo {
        val notification = Notifications.progress(applicationContext, title, percent, text)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(id, notification)
        }
    }

    companion object {
        const val KEY_VIDEO_ID = "videoId"
        const val KEY_SENT = "sent"
        const val KEY_TOTAL = "total"
        const val KEY_SPEED = "speed"
        const val MAX_ATTEMPTS = 8
    }
}
