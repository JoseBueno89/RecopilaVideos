package com.recopilavideos.app.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.recopilavideos.app.data.prefs.SettingsStore
import java.util.concurrent.TimeUnit

/**
 * Programa las tareas en segundo plano con WorkManager. Cada vídeo tiene un trabajo
 * ÚNICO ("upload-<id>"), de modo que nunca puede haber dos subidas simultáneas del mismo vídeo.
 */
class UploadScheduler(context: Context, private val settings: SettingsStore) {
    private val wm = WorkManager.getInstance(context)

    fun enqueueUpload(videoId: Long, replace: Boolean = false) {
        val network = if (settings.current.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val request = OneTimeWorkRequestBuilder<UploadWorker>()
            .setInputData(workDataOf(UploadWorker.KEY_VIDEO_ID to videoId))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(TAG_UPLOAD)
            .build()
        wm.enqueueUniqueWork(
            uploadName(videoId),
            if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun enqueueVerify(videoId: Long, attempt: Int, delayMinutes: Long) {
        val request = OneTimeWorkRequestBuilder<VerifyWorker>()
            .setInputData(workDataOf(VerifyWorker.KEY_VIDEO_ID to videoId, VerifyWorker.KEY_ATTEMPT to attempt))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .addTag(TAG_VERIFY)
            .build()
        wm.enqueueUniqueWork(verifyName(videoId), ExistingWorkPolicy.REPLACE, request)
    }

    fun cancelUpload(videoId: Long) {
        wm.cancelUniqueWork(uploadName(videoId))
    }

    fun cancelAll(videoId: Long) {
        wm.cancelUniqueWork(uploadName(videoId))
        wm.cancelUniqueWork(verifyName(videoId))
    }

    companion object {
        const val TAG_UPLOAD = "upload"
        const val TAG_VERIFY = "verify"
        fun uploadName(id: Long) = "upload-$id"
        fun verifyName(id: Long) = "verify-$id"
    }
}
