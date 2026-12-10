package com.recopilavideos.app.ui.video

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.recopilavideos.app.AppContainer
import com.recopilavideos.app.data.db.VideoWithDetails
import com.recopilavideos.app.data.prefs.GoogleConnection
import com.recopilavideos.app.youtube.YouTubeSyncService.VerifyResult
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DetailState(val loading: Boolean = true, val item: VideoWithDetails? = null)

class VideoDetailViewModel(private val container: AppContainer, val videoId: Long) : ViewModel() {
    private val repo = container.repository

    val state: StateFlow<DetailState> = repo.observeVideo(videoId)
        .map { DetailState(false, it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DetailState())

    val connection: StateFlow<GoogleConnection> = container.connection.state

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _deleted = MutableStateFlow(false)
    val deleted: StateFlow<Boolean> = _deleted.asStateFlow()

    private fun run(block: suspend () -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            try {
                block()
            } catch (e: Exception) {
                _messages.emit(e.message ?: "Se ha producido un error.")
            } finally {
                _busy.value = false
            }
        }
    }

    fun toggleFavorite() = run {
        val v = state.value.item?.video ?: return@run
        repo.setFavorite(v.id, !v.favorite)
    }

    fun upload() = run {
        if (!container.connection.current.isConfigured) {
            _messages.emit("Conecta tu cuenta de Google en Ajustes para poder subir vídeos.")
            return@run
        }
        repo.requestUpload(videoId)
        _messages.emit("Subida programada. Puedes seguir el progreso en «Subidas».")
    }

    fun cancelUpload() = run {
        repo.cancelUpload(videoId)
        _messages.emit("Subida pausada. Se reanudará desde donde se quedó al reintentar.")
    }

    fun verifyNow() = run {
        val msg = when (val r = container.youTubeSync.verify(videoId)) {
            VerifyResult.Done -> "Estado actualizado desde YouTube."
            VerifyResult.Pending -> {
                container.scheduler.enqueueVerify(videoId, 1, 1)
                "YouTube sigue procesando el vídeo. Se volverá a comprobar automáticamente."
            }
            is VerifyResult.RetryLater -> r.message
            is VerifyResult.Failed -> r.message
        }
        _messages.emit(msg)
    }

    fun importFile(uri: Uri) = run {
        repo.startImportFromUri(videoId, uri)
        _messages.emit("Importando el archivo…")
    }

    val importer get() = container.importer

    /** Miniatura ya guardada (y recortada si hacía falta) por el editor de miniaturas. */
    fun setThumbnailPath(path: String) = run {
        repo.setCustomThumbnailPath(videoId, path)
        val v = repo.getVideo(videoId)?.video
        if (v?.youtubeVideoId != null) {
            _messages.emit(container.youTubeSync.pushThumbnail(videoId))
        } else {
            _messages.emit("Miniatura actualizada. Se enviará a YouTube al subir el vídeo.")
        }
    }

    fun restoreThumbnail() = run {
        repo.restoreAutomaticThumbnail(videoId)
        _messages.emit("Se usará la miniatura automática.")
    }

    fun pushThumbnail() = run { _messages.emit(container.youTubeSync.pushThumbnail(videoId)) }

    fun deleteTempFile() = run {
        val ok = repo.deleteTempFile(videoId)
        _messages.emit(if (ok) "Copia temporal eliminada." else "No había copia temporal que eliminar.")
    }

    fun deleteVideo() = run {
        repo.deleteVideo(videoId)
        _deleted.value = true
    }

    fun message(text: String) {
        viewModelScope.launch { _messages.emit(text) }
    }
}
