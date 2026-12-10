package com.recopilavideos.app.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.recopilavideos.app.RecopilaApp
import com.recopilavideos.app.youtube.YouTubeSyncService.VerifyResult

/**
 * Comprueba en YouTube un vídeo subido: canal, privacidad y estado de procesamiento.
 * Mientras YouTube lo esté procesando, se vuelve a programar con esperas crecientes.
 */
class VerifyWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val videoId = inputData.getLong(KEY_VIDEO_ID, -1)
        val attempt = inputData.getInt(KEY_ATTEMPT, 0)
        if (videoId < 0) return Result.failure()
        val container = (applicationContext as RecopilaApp).container
        return when (val r = container.youTubeSync.verify(videoId)) {
            VerifyResult.Done -> Result.success()
            VerifyResult.Pending, is VerifyResult.RetryLater -> {
                if (attempt < MAX_ATTEMPTS) {
                    container.scheduler.enqueueVerify(videoId, attempt + 1, delayFor(attempt + 1))
                } else {
                    container.repository.updateVideo(videoId) {
                        it.copy(lastError = "YouTube sigue procesando el vídeo. Pulsa «Comprobar en YouTube» más tarde.")
                    }
                }
                if (r is VerifyResult.RetryLater) {
                    container.repository.updateVideo(videoId) { it.copy(lastError = r.message) }
                }
                Result.success()
            }
            is VerifyResult.Failed -> {
                container.repository.updateVideo(videoId) { it.copy(lastError = r.message) }
                Result.failure()
            }
        }
    }

    companion object {
        const val KEY_VIDEO_ID = "videoId"
        const val KEY_ATTEMPT = "attempt"
        const val MAX_ATTEMPTS = 40

        fun delayFor(attempt: Int): Long = when {
            attempt <= 2 -> 1
            attempt <= 4 -> 3
            attempt <= 8 -> 10
            else -> 30
        }
    }
}
