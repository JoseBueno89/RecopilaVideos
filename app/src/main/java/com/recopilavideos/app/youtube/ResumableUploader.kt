package com.recopilavideos.app.youtube

import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.io.IOException

/**
 * Orquesta una subida reanudable a YouTube (protocolo "resumable upload" de Google):
 *  - Si ya existe una sesión guardada, pregunta a YouTube cuántos bytes tiene y continúa
 *    desde ahí (o devuelve el vídeo si la subida ya había terminado) → nunca se sube dos veces.
 *  - Envía el archivo en fragmentos múltiplos de 256 KiB.
 *  - Ante cortes de red o errores 5xx, consulta el estado de la sesión y reanuda.
 */
class ResumableUploader(
    private val api: YouTubeApi,
    private val chunkSize: Long = DEFAULT_CHUNK,
    private val maxConsecutiveFailures: Int = 5,
    private val backoffBaseMs: Long = 2_000,
) {
    init {
        require(chunkSize % (256 * 1024) == 0L) { "chunkSize debe ser múltiplo de 256 KiB" }
    }

    /**
     * @param token proveedor de tokens; recibe `true` cuando hay que forzar uno nuevo (tras un 401).
     * @param existingSession URI de una sesión previa para reanudar, o null.
     * @param createSession crea una sesión nueva (videos.insert reanudable) y devuelve su URI.
     * @param onSession se invoca con la URI nada más crearla, para persistirla antes de enviar bytes.
     * @param onProgress bytes confirmados/enviados hasta el momento.
     * @return recurso de vídeo devuelto por YouTube.
     */
    suspend fun upload(
        file: File,
        contentType: String,
        existingSession: String?,
        token: suspend (forceRefresh: Boolean) -> String,
        createSession: suspend (token: String) -> String,
        onSession: suspend (String) -> Unit,
        onProgress: (Long) -> Unit,
    ): JsonObject {
        val total = file.length()
        if (total <= 0L) throw IOException("El archivo de vídeo está vacío o no existe.")

        var session: String? = existingSession
        var offset = 0L

        if (session != null) {
            when (val s = withAuthRetry(token) { api.queryUpload(it, session!!, total) }) {
                is UploadState.Complete -> return s.resource
                is UploadState.Incomplete -> offset = s.nextOffset
                UploadState.SessionExpired -> session = null
            }
        }
        if (session == null) {
            session = withAuthRetry(token) { createSession(it) }
            onSession(session)
            offset = 0
        }
        onProgress(offset)

        var failures = 0
        var sessionRestarts = 0
        while (true) {
            if (offset >= total) {
                // Todo enviado pero sin respuesta final: preguntamos el estado.
                when (val s = withAuthRetry(token) { api.queryUpload(it, session!!, total) }) {
                    is UploadState.Complete -> return s.resource
                    is UploadState.Incomplete -> {
                        if (s.nextOffset >= total) throw IOException("YouTube no confirmó la finalización de la subida.")
                        offset = s.nextOffset
                    }
                    UploadState.SessionExpired -> throw IOException("La sesión de subida ha caducado.")
                }
            }
            val length = minOf(chunkSize, total - offset)
            val start = offset
            val state: UploadState = try {
                withAuthRetry(token) {
                    api.putChunk(it, session!!, file, start, length, total, contentType) { sent ->
                        onProgress(start + sent)
                    }
                }
            } catch (e: Exception) {
                if (!isTransient(e)) throw e
                failures++
                if (failures > maxConsecutiveFailures) throw e
                delay(backoffBaseMs * (1L shl (failures - 1).coerceAtMost(5)))
                // Tras un fallo, la fuente de verdad es YouTube: preguntamos el offset real.
                try {
                    withAuthRetry(token) { api.queryUpload(it, session!!, total) }
                } catch (q: Exception) {
                    if (!isTransient(q)) throw q
                    continue
                }
            }
            when (state) {
                is UploadState.Complete -> {
                    onProgress(total)
                    return state.resource
                }
                is UploadState.Incomplete -> {
                    if (state.nextOffset > offset) failures = 0
                    offset = state.nextOffset
                    onProgress(offset)
                }
                UploadState.SessionExpired -> {
                    // La sesión caducó sin completarse: no existe vídeo en YouTube, se puede empezar de nuevo.
                    sessionRestarts++
                    if (sessionRestarts > 1) throw IOException("La sesión de subida ha caducado repetidamente.")
                    session = withAuthRetry(token) { createSession(it) }
                    onSession(session)
                    offset = 0
                    onProgress(0)
                }
            }
        }
    }

    private suspend fun <T> withAuthRetry(token: suspend (Boolean) -> String, block: suspend (String) -> T): T {
        return try {
            block(token(false))
        } catch (e: YouTubeApiException) {
            if (e.kind != YouTubeApiException.Kind.AUTH || e.httpCode != 401) throw e
            block(token(true))
        }
    }

    private fun isTransient(e: Exception): Boolean = when (e) {
        is YouTubeApiException -> e.kind == YouTubeApiException.Kind.TRANSIENT
        is IOException -> true
        else -> false
    }

    companion object {
        const val DEFAULT_CHUNK: Long = 8L * 1024 * 1024
    }
}
