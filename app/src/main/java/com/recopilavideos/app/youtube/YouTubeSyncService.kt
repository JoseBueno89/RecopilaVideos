package com.recopilavideos.app.youtube

import android.content.Context
import com.recopilavideos.app.data.LibraryRepository
import com.recopilavideos.app.data.model.UploadStatus
import com.recopilavideos.app.data.prefs.SecureConnectionStore
import com.recopilavideos.app.data.prefs.SettingsStore
import com.recopilavideos.app.domain.UploadMetadataInput
import com.recopilavideos.app.domain.YouTubeMetadataBuilder
import com.recopilavideos.app.importer.VideoImporter
import com.recopilavideos.app.work.Notifications
import com.recopilavideos.app.work.UploadScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import com.recopilavideos.app.youtube.ChannelVideoPage
import java.io.IOException

enum class WorkOutcome { SUCCESS, RETRY, FAILURE }

/** Resultado de la comprobación de conexión con YouTube. */
data class ConnectionCheck(val ok: Boolean, val message: String, val channel: ChannelInfo? = null)

/**
 * Lógica de negocio de la integración con YouTube: subida privada reanudable, verificación
 * del vídeo subido, miniaturas y comprobación de la conexión.
 */
class YouTubeSyncService(
    private val context: Context,
    private val repo: LibraryRepository,
    private val api: YouTubeApi,
    private val auth: GoogleAuthManager,
    private val connection: SecureConnectionStore,
    private val settings: SettingsStore,
    private val importer: VideoImporter,
    private val scheduler: UploadScheduler,
) {
    private val uploader = ResumableUploader(api)

    // ------------------------------------------------------------------ subida

    suspend fun upload(
        videoId: Long,
        isFinalAttempt: Boolean,
        onProgress: (sent: Long, total: Long) -> Unit,
    ): WorkOutcome {
        val details = repo.getVideo(videoId) ?: return WorkOutcome.FAILURE
        val v = details.video

        // 1. Nunca volver a subir un vídeo que ya tiene ID de YouTube.
        if (v.youtubeVideoId != null) {
            scheduler.enqueueVerify(videoId, 0, 0)
            return WorkOutcome.SUCCESS
        }
        val file = v.tempFilePath?.let { File(it) }
        if (file == null || !file.exists()) {
            repo.updateVideo(videoId) {
                it.copy(uploadStatus = UploadStatus.PENDING_IMPORT, tempFilePath = null,
                    lastError = "No hay archivo de vídeo disponible. Impórtalo de nuevo.")
            }
            return WorkOutcome.FAILURE
        }
        val conn = connection.current
        if (!conn.isConfigured) {
            markAuth(videoId, "Conecta tu cuenta de Google y selecciona un canal en Ajustes.", notify = false)
            return WorkOutcome.FAILURE
        }

        // 2. Evitar duplicados: mismo archivo ya subido desde otra ficha.
        repo.updateVideo(videoId) { it.copy(uploadStatus = UploadStatus.PREPARING, lastError = null, lastAttemptAt = System.currentTimeMillis()) }
        val fingerprint = v.fileFingerprint ?: runCatching { VideoImporter.fingerprint(file) }.getOrNull()
        if (fingerprint != null && v.uploadSessionUri == null) {
            val twin = repo.findUploadedByFingerprint(fingerprint, videoId)
            if (twin != null) {
                repo.updateVideo(videoId) {
                    it.copy(
                        fileFingerprint = fingerprint,
                        youtubeVideoId = twin.youtubeVideoId, youtubeUrl = twin.youtubeUrl,
                        channelId = twin.channelId, privacyStatus = twin.privacyStatus,
                        processingStatus = twin.processingStatus, uploadedAt = twin.uploadedAt,
                        uploadStatus = twin.uploadStatus,
                        lastError = "Este mismo archivo ya estaba subido («${twin.title}»): se reutiliza ese vídeo de YouTube en lugar de subirlo otra vez."
                    )
                }
                return WorkOutcome.SUCCESS
            }
        }

        try {
            // 3. Verificar que la cuenta autorizada corresponde al canal seleccionado.
            val channels = withRefresh { api.myChannels(it) }
            if (channels.none { it.id == conn.channelId }) {
                markAuth(
                    videoId,
                    "La cuenta autorizada no da acceso al canal seleccionado (${conn.channelTitle ?: conn.channelId}). Vuelve a autorizar o cambia de canal.",
                    notify = true
                )
                return WorkOutcome.FAILURE
            }

            // 4. Subida reanudable con privacyStatus = private.
            val resource = YouTubeMetadataBuilder.videoResource(
                UploadMetadataInput(
                    title = v.title,
                    platform = v.platform,
                    originalUrl = v.originalUrl,
                    category = details.category?.name,
                    subcategory = details.subcategory?.name,
                    hashtags = details.hashtags.map { it.name },
                    addedAt = v.addedAt,
                    youtubeCategoryId = details.category?.youtubeCategoryId,
                )
            )
            repo.updateVideo(videoId) { it.copy(uploadStatus = UploadStatus.UPLOADING, fileFingerprint = fingerprint) }
            val mime = v.mimeType ?: "video/*"
            val total = file.length()
            val result: JsonObject = uploader.upload(
                file = file,
                contentType = mime,
                existingSession = v.uploadSessionUri,
                token = { force -> if (force) auth.accessToken(forceRefresh = true) else auth.accessToken() },
                createSession = { t -> api.startResumableSession(t, resource, total, mime) },
                onSession = { uri ->
                    repo.updateVideo(videoId) {
                        it.copy(uploadSessionUri = uri, uploadSessionCreatedAt = System.currentTimeMillis())
                    }
                },
                onProgress = { sent -> onProgress(sent, total) },
            )
            return onUploaded(videoId, result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AuthRequiredException) {
            markAuth(videoId, e.message ?: "Se requiere autorización.", notify = true)
            return WorkOutcome.FAILURE
        } catch (e: YouTubeApiException) {
            return when (e.kind) {
                YouTubeApiException.Kind.AUTH -> {
                    markAuth(videoId, e.userMessage, notify = true); WorkOutcome.FAILURE
                }
                YouTubeApiException.Kind.TRANSIENT -> transientFailure(videoId, e.userMessage, isFinalAttempt)
                else -> {
                    fail(videoId, e.userMessage, keepSession = e.kind == YouTubeApiException.Kind.QUOTA)
                    WorkOutcome.FAILURE
                }
            }
        } catch (e: IOException) {
            return transientFailure(videoId, "Conexión interrumpida: ${e.message ?: "sin red"}.", isFinalAttempt)
        } catch (e: Exception) {
            fail(videoId, "Error inesperado: ${e.message ?: e.javaClass.simpleName}", keepSession = true)
            return WorkOutcome.FAILURE
        }
    }

    private suspend fun <T> withRefresh(block: suspend (String) -> T): T = try {
        block(auth.accessToken())
    } catch (e: YouTubeApiException) {
        if (e.httpCode != 401) throw e
        block(auth.accessToken(forceRefresh = true))
    }

    private suspend fun onUploaded(videoId: Long, resource: JsonObject): WorkOutcome {
        val id = resource["id"]?.jsonPrimitive?.contentOrNull
            ?: run {
                fail(videoId, "YouTube completó la subida pero no devolvió el ID del vídeo.", keepSession = true)
                return WorkOutcome.FAILURE
            }
        val status = resource["status"]?.jsonObject
        val privacy = status?.get("privacyStatus")?.jsonPrimitive?.contentOrNull
        val channelId = resource["snippet"]?.jsonObject?.get("channelId")?.jsonPrimitive?.contentOrNull
        val uploadStatus = status?.get("uploadStatus")?.jsonPrimitive?.contentOrNull
        repo.updateVideo(videoId) {
            it.copy(
                youtubeVideoId = id,
                youtubeUrl = "https://www.youtube.com/watch?v=$id",
                channelId = channelId ?: connection.current.channelId,
                privacyStatus = privacy,
                processingStatus = uploadStatus,
                uploadedAt = System.currentTimeMillis(),
                uploadSessionUri = null,
                uploadedBytes = it.fileSizeBytes ?: it.uploadedBytes,
                uploadSpeedBps = 0,
                uploadStatus = UploadStatus.PROCESSING,
                retryCount = 0,
                lastError = null,
            )
        }
        if (privacy != YouTubeMetadataBuilder.PRIVACY_PRIVATE) {
            privacyAlert(videoId, privacy)
        }
        val v = repo.getVideo(videoId)?.video
        if (v?.customThumbnail == true && v.localThumbnailPath != null) pushThumbnail(videoId)
        scheduler.enqueueVerify(videoId, attempt = 0, delayMinutes = 1)
        return WorkOutcome.SUCCESS
    }

    private suspend fun transientFailure(videoId: Long, message: String, isFinalAttempt: Boolean): WorkOutcome {
        return if (isFinalAttempt) {
            fail(videoId, "$message Se han agotado los reintentos automáticos; pulsa «Reintentar».", keepSession = true)
            WorkOutcome.FAILURE
        } else {
            repo.updateVideo(videoId) {
                it.copy(
                    uploadStatus = UploadStatus.PENDING_UPLOAD, uploadSpeedBps = 0,
                    retryCount = it.retryCount + 1,
                    lastError = "$message La subida se reanudará automáticamente."
                )
            }
            WorkOutcome.RETRY
        }
    }

    private suspend fun fail(videoId: Long, message: String, keepSession: Boolean) {
        repo.updateVideo(videoId) {
            it.copy(
                uploadStatus = UploadStatus.ERROR, uploadSpeedBps = 0, lastError = message,
                retryCount = it.retryCount + 1,
                uploadSessionUri = if (keepSession) it.uploadSessionUri else null,
            )
        }
        val title = repo.getVideo(videoId)?.video?.title.orEmpty()
        Notifications.alert(context, (2000 + videoId).toInt(), "Error al subir «$title»", message,
            Notifications.OPEN_VIDEO, videoId)
    }

    private suspend fun markAuth(videoId: Long, message: String, notify: Boolean) {
        repo.updateVideo(videoId) {
            it.copy(uploadStatus = UploadStatus.REQUIRES_AUTH, uploadSpeedBps = 0, lastError = message)
        }
        if (notify) {
            connection.update { it.copy(needsReauth = true) }
            Notifications.authRequired(context)
        }
    }

    private suspend fun privacyAlert(videoId: Long, privacy: String?) {
        val msg = "¡Atención! YouTube indica que el vídeo tiene visibilidad «${privacy ?: "desconocida"}» en lugar de privada. " +
            "Revísalo en YouTube Studio y cámbialo a Privado."
        repo.updateVideo(videoId) { it.copy(uploadStatus = UploadStatus.ERROR, lastError = msg) }
        Notifications.alert(context, (3000 + videoId).toInt(), "Comprobación de privacidad fallida", msg,
            Notifications.OPEN_VIDEO, videoId)
    }

    // ------------------------------------------------------------ verificación

    /**
     * Consulta el vídeo en YouTube: pertenece al canal, es privado y estado de procesamiento.
     * @return true si hay que volver a consultar más tarde (sigue procesándose).
     */
    suspend fun verify(videoId: Long): VerifyResult {
        val v = repo.getVideo(videoId)?.video ?: return VerifyResult.Done
        val ytId = v.youtubeVideoId ?: return VerifyResult.Done
        val conn = connection.current
        return try {
            val info = withRefresh { api.video(it, ytId) }
            if (info == null) {
                repo.updateVideo(videoId) {
                    it.copy(uploadStatus = UploadStatus.ERROR,
                        lastError = "El vídeo ya no existe en YouTube o no pertenece a la cuenta autorizada.")
                }
                return VerifyResult.Done
            }
            val wrongChannel = conn.channelId != null && info.channelId != null && info.channelId != conn.channelId
            // Solo es un error si lo subió la app; un vídeo vinculado del canal mantiene la visibilidad que eligió el usuario.
            val notPrivate = !v.linkedFromChannel &&
                info.privacyStatus != null && info.privacyStatus != YouTubeMetadataBuilder.PRIVACY_PRIVATE
            val processing = info.processingStatus ?: info.uploadStatus
            val newStatus = when {
                notPrivate -> UploadStatus.ERROR
                wrongChannel -> UploadStatus.ERROR
                info.uploadStatus == "processed" -> UploadStatus.UPLOADED
                info.uploadStatus == "failed" || info.uploadStatus == "rejected" || info.uploadStatus == "deleted" -> UploadStatus.ERROR
                else -> UploadStatus.PROCESSING
            }
            val error = when {
                notPrivate -> "¡Atención! El vídeo tiene visibilidad «${info.privacyStatus}». Cámbialo a Privado en YouTube Studio."
                wrongChannel -> "El vídeo pertenece a otro canal (${info.channelId}), no al seleccionado."
                info.uploadStatus == "failed" -> "YouTube no pudo procesar el vídeo (${info.failureReason ?: "motivo desconocido"})."
                info.uploadStatus == "rejected" -> "YouTube ha rechazado el vídeo (${info.rejectionReason ?: "motivo desconocido"})."
                info.uploadStatus == "deleted" -> "El vídeo se ha eliminado de YouTube."
                else -> null
            }
            repo.updateVideo(videoId) {
                it.copy(
                    channelId = info.channelId ?: it.channelId,
                    privacyStatus = info.privacyStatus ?: it.privacyStatus,
                    processingStatus = processing,
                    uploadStatus = newStatus,
                    lastError = error,
                )
            }
            if (notPrivate) privacyAlert(videoId, info.privacyStatus)
            if (newStatus == UploadStatus.UPLOADED && v.uploadStatus != UploadStatus.UPLOADED) {
                Notifications.alert(context, (4000 + videoId).toInt(), "Vídeo guardado en YouTube",
                    "«${v.title}» se ha subido como privado y YouTube ha terminado de procesarlo.",
                    Notifications.OPEN_VIDEO, videoId)
                if (settings.current.autoDeleteTemp && v.tempFilePath != null) {
                    repo.deleteTempFile(videoId)
                }
            }
            if (newStatus == UploadStatus.PROCESSING) VerifyResult.Pending else VerifyResult.Done
        } catch (e: CancellationException) {
            throw e
        } catch (e: AuthRequiredException) {
            markAuth(videoId, e.message ?: "Se requiere autorización.", notify = true)
            VerifyResult.Done
        } catch (e: YouTubeApiException) {
            when (e.kind) {
                YouTubeApiException.Kind.AUTH -> { markAuth(videoId, e.userMessage, true); VerifyResult.Done }
                YouTubeApiException.Kind.QUOTA, YouTubeApiException.Kind.TRANSIENT -> VerifyResult.RetryLater(e.userMessage)
                else -> VerifyResult.Failed(e.userMessage)
            }
        } catch (e: IOException) {
            VerifyResult.RetryLater("Sin conexión.")
        }
    }

    sealed interface VerifyResult {
        data object Done : VerifyResult
        data object Pending : VerifyResult
        data class RetryLater(val message: String) : VerifyResult
        data class Failed(val message: String) : VerifyResult
    }

    // --------------------------------------------------------------- miniaturas

    /** Intenta establecer la miniatura personalizada en YouTube (thumbnails.set). */
    suspend fun pushThumbnail(videoId: Long): String {
        val v = repo.getVideo(videoId)?.video ?: return "El vídeo no existe."
        val ytId = v.youtubeVideoId ?: return "El vídeo aún no está en YouTube."
        val file = v.localThumbnailPath?.let { File(it) }?.takeIf { it.exists() }
            ?: return "No hay miniatura local."
        val message = try {
            withRefresh { api.setThumbnail(it, ytId, file, "image/jpeg") }
            "Miniatura establecida en YouTube."
        } catch (e: CancellationException) {
            throw e
        } catch (e: YouTubeApiException) {
            if (e.httpCode == 403 && e.kind == YouTubeApiException.Kind.OTHER)
                "YouTube no permite miniaturas personalizadas en este canal (requiere verificarlo por teléfono). Se conserva en RecopilaVideos."
            else e.userMessage
        } catch (e: AuthRequiredException) {
            e.message ?: "Se requiere autorización."
        } catch (e: IOException) {
            "Sin conexión: no se pudo enviar la miniatura."
        }
        repo.updateVideo(videoId) { it.copy(youtubeThumbnailStatus = message) }
        return message
    }

    // ------------------------------------------------------- vídeos del canal

    @Volatile private var uploadsPlaylistCache: Pair<String, String>? = null

    /**
     * Carga una página de los vídeos ya subidos al canal configurado.
     * @throws AuthRequiredException si hay que volver a autorizar.
     * @throws YouTubeApiException / IOException ante errores de YouTube o de red.
     */
    suspend fun loadChannelVideos(pageToken: String?): ChannelVideoPage {
        val conn = connection.current
        if (!conn.isConfigured) throw AuthRequiredException(null, "Conecta tu cuenta de Google en Ajustes para ver los vídeos de tu canal.")
        val cached = uploadsPlaylistCache?.takeIf { it.first == conn.channelId }
        val (channelId, playlist) = cached ?: withRefresh { api.uploadsPlaylist(it) }
            ?: throw IOException("No se encontró la lista de vídeos subidos del canal.")
        if (channelId != conn.channelId) {
            throw AuthRequiredException(null, "La cuenta autorizada no corresponde al canal seleccionado. Vuelve a autorizar en Ajustes.")
        }
        uploadsPlaylistCache = channelId to playlist
        return try {
            withRefresh { api.channelVideos(it, playlist, pageToken) }
        } catch (e: YouTubeApiException) {
            // Un canal sin vídeos puede no tener todavía la lista de subidas.
            if (e.kind == YouTubeApiException.Kind.NOT_FOUND) ChannelVideoPage(emptyList(), null) else throw e
        }
    }

    // ---------------------------------------------------------------- conexión

    suspend fun testConnection(): ConnectionCheck {
        val conn = connection.current
        if (!conn.isConfigured) return ConnectionCheck(false, "No hay ninguna cuenta configurada.")
        val result = try {
            val channels = withRefresh { api.myChannels(it) }
            val ch = channels.firstOrNull { it.id == conn.channelId }
            if (ch != null) ConnectionCheck(true, "Conexión correcta con el canal «${ch.title}».", ch)
            else ConnectionCheck(false, "La cuenta autorizada ya no da acceso al canal seleccionado.")
        } catch (e: AuthRequiredException) {
            ConnectionCheck(false, e.message ?: "Se requiere autorización.")
        } catch (e: YouTubeApiException) {
            ConnectionCheck(false, e.userMessage)
        } catch (e: IOException) {
            ConnectionCheck(false, "Sin conexión a Internet.")
        }
        connection.update {
            it.copy(
                lastCheckAt = System.currentTimeMillis(), lastCheckOk = result.ok, lastCheckMessage = result.message,
                channelTitle = result.channel?.title ?: it.channelTitle,
                channelThumbnailUrl = result.channel?.thumbnailUrl ?: it.channelThumbnailUrl,
            )
        }
        return result
    }
}
