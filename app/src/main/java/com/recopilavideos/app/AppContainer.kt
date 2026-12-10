package com.recopilavideos.app

import android.content.Context
import android.net.Uri
import com.recopilavideos.app.backup.BackupManager
import com.recopilavideos.app.data.LibraryRepository
import com.recopilavideos.app.data.StorageManager
import com.recopilavideos.app.data.db.AppDatabase
import com.recopilavideos.app.data.prefs.SecureConnectionStore
import com.recopilavideos.app.data.prefs.SettingsStore
import com.recopilavideos.app.importer.VideoImporter
import com.recopilavideos.app.net.FileAcquisition
import com.recopilavideos.app.net.MetadataFetcher
import com.recopilavideos.app.update.UpdateManager
import com.recopilavideos.app.work.UploadScheduler
import com.recopilavideos.app.youtube.GoogleAuthManager
import com.recopilavideos.app.youtube.YouTubeApi
import com.recopilavideos.app.youtube.YouTubeSyncService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Contenido recibido desde otras apps o desde una notificación. */
sealed interface IncomingEvent {
    data class SharedText(val text: String) : IncomingEvent
    data class SharedVideos(val uris: List<Uri>) : IncomingEvent
    data class Open(val target: String, val videoId: Long?) : IncomingEvent
}

class ShareInbox {
    private val _pending = MutableStateFlow<IncomingEvent?>(null)
    val pending: StateFlow<IncomingEvent?> = _pending.asStateFlow()
    fun post(event: IncomingEvent) { _pending.value = event }
    fun consume() { _pending.value = null }
}

/** Inyección de dependencias manual: una única instancia de cada servicio. */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    val database: AppDatabase = AppDatabase.build(appContext)
    val settings = SettingsStore(appContext)
    val connection = SecureConnectionStore(appContext)
    val youTubeApi = YouTubeApi(httpClient)
    val auth = GoogleAuthManager(appContext, connection, youTubeApi)
    val scheduler = UploadScheduler(appContext, settings)
    val importer = VideoImporter(appContext, httpClient)
    val metadataFetcher = MetadataFetcher(httpClient)
    val fileAcquisition = FileAcquisition(httpClient)
    val repository = LibraryRepository(appContext, database, importer, scheduler, settings, connection, appScope)
    val youTubeSync = YouTubeSyncService(appContext, repository, youTubeApi, auth, connection, settings, importer, scheduler)
    val backups = BackupManager(appContext, database)
    val storage = StorageManager(appContext, repository)
    val inbox = ShareInbox()
    val updates = UpdateManager(appContext, httpClient)
}
