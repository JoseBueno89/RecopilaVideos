package com.recopilavideos.app.update

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.recopilavideos.app.RecopilaApp
import com.recopilavideos.app.work.Notifications
import java.util.concurrent.TimeUnit

/** Comprueba una vez al día si hay una versión nueva y avisa con una notificación. */
class UpdateCheckWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val updates = (applicationContext as RecopilaApp).container.updates
        val release = updates.check() ?: return Result.success()
        if (updates.notifiedVersion != release.version) {
            updates.notifiedVersion = release.version
            Notifications.alert(
                applicationContext, Notifications.ID_UPDATE,
                "Nueva versión de RecopilaVideos",
                "La versión ${release.version} está disponible (tienes la ${updates.currentVersion}). Toca para actualizar.",
                Notifications.OPEN_UPDATE
            )
        }
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork("update-check", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
