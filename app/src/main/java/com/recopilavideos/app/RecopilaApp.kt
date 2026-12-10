package com.recopilavideos.app

import android.app.Application
import com.recopilavideos.app.update.UpdateCheckWorker
import com.recopilavideos.app.work.Notifications

class RecopilaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifications.createChannels(this)
        if (container.updates.isConfigured) UpdateCheckWorker.schedule(this)
    }
}
