package com.recopilavideos.app.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.recopilavideos.app.AppContainer
import com.recopilavideos.app.BuildConfig
import com.recopilavideos.app.data.StorageSummary
import com.recopilavideos.app.data.prefs.GoogleConnection
import com.recopilavideos.app.data.prefs.ThemeMode
import com.recopilavideos.app.data.prefs.UserSettings
import com.recopilavideos.app.youtube.GoogleAuthManager
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import com.recopilavideos.app.domain.PendingLinksCsv
import kotlinx.coroutines.launch
import java.io.File

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    val connection: StateFlow<GoogleConnection> = container.connection.state
    val settings: StateFlow<UserSettings> = container.settings.state
    val sha1: String? = GoogleAuthManager.signingSha1(container.appContext)
    val version: String = BuildConfig.VERSION_NAME
    val updates: StateFlow<com.recopilavideos.app.update.UpdateState> = container.updates.state

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    fun testConnection() = viewModelScope.launch {
        _busy.value = true
        val r = container.youTubeSync.testConnection()
        _busy.value = false
        _messages.emit(r.message)
        if (r.ok) container.repository.resumeAfterAuthorization()
    }

    fun disconnect() = viewModelScope.launch {
        _busy.value = true
        val revoked = container.auth.disconnect()
        _busy.value = false
        _messages.emit(
            if (revoked) "Cuenta desconectada y acceso revocado en Google."
            else "Cuenta desconectada en este dispositivo. Si quieres, revisa también los accesos en myaccount.google.com › Seguridad."
        )
    }

    fun setTheme(mode: ThemeMode) = container.settings.update { it.copy(themeMode = mode) }
    fun setAutoUpload(on: Boolean) = container.settings.update { it.copy(autoUpload = on) }
    fun setWifiOnly(on: Boolean) = container.settings.update { it.copy(wifiOnly = on) }
    fun setAutoDeleteTemp(on: Boolean) = container.settings.update { it.copy(autoDeleteTemp = on) }
}

class BackupViewModel(private val container: AppContainer) : ViewModel() {
    private val manager = container.backups
    private val _backups = MutableStateFlow(manager.listInternalBackups())
    val backups: StateFlow<List<File>> = _backups.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    private fun task(block: suspend () -> String) = viewModelScope.launch {
        _busy.value = true
        val msg = try { block() } catch (e: Exception) { e.message ?: "Se ha producido un error." }
        _busy.value = false
        _backups.value = manager.listInternalBackups()
        _messages.emit(msg)
    }

    /** Vídeos que solo tienen el enlace guardado (sin archivo ni vídeo en YouTube). */
    val pendingLinksCount: StateFlow<Int> = container.repository.observeVideos()
        .map { PendingLinksCsv.select(it).size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    fun exportPendingLinks(uri: Uri) = task {
        val n = manager.exportPendingLinks(uri)
        if (n == 1) "Exportado 1 enlace sin vídeo." else "Exportados $n enlaces sin vídeo."
    }

    fun export(uri: Uri) = task { "Biblioteca exportada (${manager.exportTo(uri)} vídeos)." }
    fun import(uri: Uri) = task { "Importación completada. " + manager.importFrom(uri).summary }
    fun createBackup() = task { "Copia creada: ${manager.createInternalBackup().name}" }
    fun restore(file: File) = task { "Copia recuperada. " + manager.restoreInternal(file).summary }
    fun delete(file: File) = task { if (manager.deleteInternalBackup(file)) "Copia eliminada." else "No se pudo eliminar." }
}

class StorageViewModel(private val container: AppContainer) : ViewModel() {
    private val _summary = MutableStateFlow<StorageSummary?>(null)
    val summary: StateFlow<StorageSummary?> = _summary.asStateFlow()
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    init { refresh() }

    fun refresh() = viewModelScope.launch { _summary.value = container.storage.summary() }

    fun cleanConfirmed() = viewModelScope.launch {
        val n = container.storage.cleanConfirmedTempFiles()
        _messages.emit("Se han eliminado $n copias temporales de vídeos ya confirmados en YouTube.")
        refresh()
    }

    fun cleanOrphans() = viewModelScope.launch {
        val n = container.storage.cleanOrphans()
        _messages.emit("Se han eliminado $n archivos internos huérfanos.")
        refresh()
    }
}
