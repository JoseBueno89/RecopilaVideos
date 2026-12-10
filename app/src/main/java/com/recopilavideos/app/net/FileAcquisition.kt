package com.recopilavideos.app.net

import com.recopilavideos.app.data.model.Platform
import com.recopilavideos.app.domain.ParsedLink
import com.recopilavideos.app.youtube.call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/** Resultado del análisis de cómo obtener el archivo de vídeo de un enlace. */
data class AcquisitionInfo(
    /** true si existe un método automático y autorizado de descarga. */
    val downloadable: Boolean,
    /** Explicación para el usuario (por qué no se puede o qué se va a hacer). */
    val message: String,
    val contentType: String? = null,
    val contentLength: Long? = null,
)

/**
 * Determina si hay una vía legítima para obtener el archivo. Ninguna de las plataformas
 * soportadas ofrece una API oficial para descargar vídeos de terceros, por lo que en esos
 * casos se guarda el enlace y se ofrece la importación manual del archivo autorizado.
 * Solo se descarga automáticamente cuando el enlace apunta directamente a un archivo de
 * vídeo servido públicamente (sin saltarse autenticación ni protecciones).
 */
class FileAcquisition(private val client: OkHttpClient) {

    suspend fun analyze(link: ParsedLink): AcquisitionInfo = when (link.platform) {
        Platform.YOUTUBE -> AcquisitionInfo(
            false,
            "YouTube Data API v3 no permite descargar archivos de vídeo. Si el vídeo es tuyo, " +
                "descárgalo desde YouTube Studio (Contenido › ⋮ › Descargar) y luego usa «Importar archivo»."
        )
        Platform.INSTAGRAM -> AcquisitionInfo(
            false,
            "La API oficial de Instagram no permite descargar vídeos de otras cuentas. Si es tu publicación " +
                "o tienes permiso del autor, guarda el vídeo en el teléfono y después impórtalo."
        )
        Platform.TIKTOK -> AcquisitionInfo(
            false,
            "TikTok no ofrece una API pública de descarga. Si el autor permite descargas, usa «Guardar vídeo» " +
                "en TikTok (o el archivo original si es tuyo) y después impórtalo."
        )
        Platform.X -> AcquisitionInfo(
            false,
            "La API de X no permite descargar vídeos de terceros. Si el vídeo es tuyo, recupéralo de tu archivo " +
                "original o de la descarga de datos de tu cuenta de X y después impórtalo."
        )
        Platform.LOCAL -> AcquisitionInfo(false, "Importa el archivo desde el teléfono.")
        Platform.WEB -> probeDirectFile(link.canonicalUrl)
    }

    /** Comprueba (HEAD) si la URL es un archivo de vídeo accesible públicamente. */
    suspend fun probeDirectFile(url: String): AcquisitionInfo = try {
        val req = Request.Builder().url(url).head().header("User-Agent", "RecopilaVideos/1.0 (Android)").build()
        client.call(req) { resp ->
            val type = resp.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase()
            val length = resp.header("Content-Length")?.toLongOrNull()
            when {
                resp.code == 401 || resp.code == 403 -> AcquisitionInfo(
                    false, "El servidor exige autenticación o deniega el acceso (HTTP ${resp.code}). " +
                        "No se intentará saltar esa restricción: importa el archivo manualmente."
                )
                !resp.isSuccessful -> AcquisitionInfo(false, "El enlace no está disponible (HTTP ${resp.code}).")
                type != null && type.startsWith("video/") -> AcquisitionInfo(
                    true, "El enlace apunta directamente a un archivo de vídeo público y se puede descargar.",
                    type, length
                )
                else -> AcquisitionInfo(
                    false, "El enlace no apunta a un archivo de vídeo descargable. Si dispones del vídeo, impórtalo manualmente."
                )
            }
        }
    } catch (e: IOException) {
        AcquisitionInfo(false, "No se pudo comprobar el enlace: ${e.message ?: "sin conexión"}.")
    }
}
