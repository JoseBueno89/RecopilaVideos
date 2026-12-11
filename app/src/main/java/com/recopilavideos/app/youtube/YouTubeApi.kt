package com.recopilavideos.app.youtube

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class ChannelInfo(
    val id: String,
    val title: String,
    val thumbnailUrl: String?,
    val customUrl: String?,
)

data class RemoteVideoInfo(
    val id: String,
    val channelId: String?,
    val title: String?,
    val privacyStatus: String?,
    /** uploaded | processed | failed | rejected | deleted */
    val uploadStatus: String?,
    val failureReason: String?,
    val rejectionReason: String?,
    /** processing | succeeded | failed | terminated (solo visible para el propietario) */
    val processingStatus: String?,
)

/** Vídeo ya publicado en el canal del usuario. */
data class ChannelVideo(
    val id: String,
    val title: String,
    val thumbnailUrl: String?,
    /** Fecha ISO-8601 de publicación. */
    val publishedAt: String?,
    /** private | unlisted | public */
    val privacyStatus: String?,
    val channelId: String?,
)

data class ChannelVideoPage(val items: List<ChannelVideo>, val nextPageToken: String?)

sealed interface UploadState {
    data class Complete(val resource: JsonObject) : UploadState
    data class Incomplete(val nextOffset: Long) : UploadState
    data object SessionExpired : UploadState
}

/** Error devuelto por las APIs de Google, clasificado para decidir cómo reaccionar. */
class YouTubeApiException(
    val httpCode: Int,
    val reason: String?,
    val apiMessage: String?,
) : Exception("HTTP $httpCode ${reason.orEmpty()} ${apiMessage.orEmpty()}".trim()) {

    enum class Kind { AUTH, QUOTA, CONFIG, NO_CHANNEL, NOT_FOUND, TRANSIENT, OTHER }

    val kind: Kind
        get() = when {
            httpCode == 401 -> Kind.AUTH
            reason in setOf("quotaExceeded", "dailyLimitExceeded", "uploadLimitExceeded") -> Kind.QUOTA
            reason in setOf("rateLimitExceeded", "userRateLimitExceeded", "backendError") -> Kind.TRANSIENT
            reason in setOf("accessNotConfigured", "SERVICE_DISABLED") ||
                (apiMessage?.contains("has not been used in project") == true) ||
                (apiMessage?.contains("is disabled") == true) -> Kind.CONFIG
            reason == "youtubeSignupRequired" -> Kind.NO_CHANNEL
            reason in setOf("insufficientPermissions", "forbidden") && httpCode == 403 &&
                apiMessage?.contains("scope", ignoreCase = true) == true -> Kind.AUTH
            reason == "insufficientPermissions" -> Kind.AUTH
            httpCode == 404 -> Kind.NOT_FOUND
            httpCode == 429 || httpCode >= 500 -> Kind.TRANSIENT
            else -> Kind.OTHER
        }

    /** Mensaje en español para mostrar al usuario. */
    val userMessage: String
        get() = when (kind) {
            Kind.AUTH -> "La autorización de Google ha caducado o se ha revocado. Vuelve a autorizar la cuenta."
            Kind.QUOTA -> if (reason == "uploadLimitExceeded")
                "YouTube ha alcanzado el límite de subidas de tu canal. Inténtalo de nuevo más tarde."
            else
                "Se ha agotado la cuota diaria de YouTube Data API. La cuota se renueva a medianoche (hora del Pacífico); podrás reintentar entonces."
            Kind.CONFIG -> "YouTube Data API v3 no está habilitada en tu proyecto de Google Cloud. Habilítala y vuelve a intentarlo."
            Kind.NO_CHANNEL -> "La cuenta de Google no tiene un canal de YouTube. Crea un canal en YouTube y vuelve a intentarlo."
            Kind.NOT_FOUND -> "YouTube no ha encontrado el recurso solicitado."
            Kind.TRANSIENT -> "YouTube no está disponible temporalmente (HTTP $httpCode). Se reintentará."
            Kind.OTHER -> "YouTube ha rechazado la solicitud (HTTP $httpCode${reason?.let { ", $it" } ?: ""})" +
                (apiMessage?.let { ": $it" } ?: ".")
        }
}

/** Cliente mínimo de YouTube Data API v3 basado en peticiones REST oficiales. */
class YouTubeApi(
    client: OkHttpClient,
    private val apiBase: String = "https://www.googleapis.com",
    private val userInfoUrl: String = "https://openidconnect.googleapis.com/v1/userinfo",
) {
    // Las respuestas 308 del protocolo reanudable NO son redirecciones: se desactivan.
    private val client: OkHttpClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    // ---------------------------------------------------------------- consultas

    /** channels.list(mine=true): canales de la cuenta autorizada (coste: 1 unidad). */
    suspend fun myChannels(token: String): List<ChannelInfo> {
        val req = Request.Builder()
            .url("$apiBase/youtube/v3/channels?part=snippet&mine=true&maxResults=50")
            .header("Authorization", "Bearer $token")
            .get().build()
        val body = executeJson(req)
        val items = body["items"] as? JsonArray ?: return emptyList()
        return items.map { item ->
            val o = item.jsonObject
            val snippet = o["snippet"]?.jsonObject
            val thumbs = snippet?.get("thumbnails")?.jsonObject
            val thumb = listOf("medium", "high", "default").firstNotNullOfOrNull { k ->
                thumbs?.get(k)?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            }
            ChannelInfo(
                id = o["id"]!!.jsonPrimitive.content,
                title = snippet?.get("title")?.jsonPrimitive?.contentOrNull ?: "(sin nombre)",
                thumbnailUrl = thumb,
                customUrl = snippet?.get("customUrl")?.jsonPrimitive?.contentOrNull,
            )
        }
    }

    /** ID de la lista «Subidas» del canal autorizado (channels.list, coste: 1 unidad). */
    suspend fun uploadsPlaylist(token: String): Pair<String, String>? {
        val req = Request.Builder()
            .url("$apiBase/youtube/v3/channels?part=contentDetails&mine=true")
            .header("Authorization", "Bearer $token")
            .get().build()
        val item = (executeJson(req)["items"] as? JsonArray)?.firstOrNull()?.jsonObject ?: return null
        val playlist = item["contentDetails"]?.jsonObject?.get("relatedPlaylists")?.jsonObject
            ?.get("uploads")?.jsonPrimitive?.contentOrNull ?: return null
        return item["id"]!!.jsonPrimitive.content to playlist
    }

    /** Una página (hasta 50) de los vídeos subidos al canal (playlistItems.list, coste: 1 unidad). */
    suspend fun channelVideos(token: String, playlistId: String, pageToken: String?): ChannelVideoPage {
        val url = buildString {
            append("$apiBase/youtube/v3/playlistItems?part=snippet,contentDetails,status&maxResults=50&playlistId=$playlistId")
            if (pageToken != null) append("&pageToken=$pageToken")
        }
        val req = Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()
        val body = executeJson(req)
        val items = (body["items"] as? JsonArray).orEmpty().mapNotNull { el ->
            val o = el.jsonObject
            val snippet = o["snippet"]?.jsonObject
            val id = o["contentDetails"]?.jsonObject?.get("videoId")?.jsonPrimitive?.contentOrNull
                ?: snippet?.get("resourceId")?.jsonObject?.get("videoId")?.jsonPrimitive?.contentOrNull
                ?: return@mapNotNull null
            val thumbs = snippet?.get("thumbnails")?.jsonObject
            ChannelVideo(
                id = id,
                title = snippet?.get("title")?.jsonPrimitive?.contentOrNull ?: "(sin título)",
                thumbnailUrl = listOf("high", "medium", "default").firstNotNullOfOrNull { k ->
                    thumbs?.get(k)?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
                },
                publishedAt = o["contentDetails"]?.jsonObject?.get("videoPublishedAt")?.jsonPrimitive?.contentOrNull
                    ?: snippet?.get("publishedAt")?.jsonPrimitive?.contentOrNull,
                privacyStatus = o["status"]?.jsonObject?.get("privacyStatus")?.jsonPrimitive?.contentOrNull,
                channelId = snippet?.get("videoOwnerChannelId")?.jsonPrimitive?.contentOrNull
                    ?: snippet?.get("channelId")?.jsonPrimitive?.contentOrNull,
            )
        }
        return ChannelVideoPage(items, body["nextPageToken"]?.jsonPrimitive?.contentOrNull)
    }

    /** videos.list: estado, privacidad, canal y procesamiento (coste: 1 unidad). */
    suspend fun video(token: String, videoId: String): RemoteVideoInfo? {
        val req = Request.Builder()
            .url("$apiBase/youtube/v3/videos?part=snippet,status,processingDetails&id=$videoId")
            .header("Authorization", "Bearer $token")
            .get().build()
        val body = executeJson(req)
        val item = (body["items"] as? JsonArray)?.firstOrNull()?.jsonObject ?: return null
        return parseVideo(item)
    }

    fun parseVideo(item: JsonObject): RemoteVideoInfo {
        val snippet = item["snippet"]?.jsonObject
        val status = item["status"]?.jsonObject
        val processing = item["processingDetails"]?.jsonObject
        return RemoteVideoInfo(
            id = item["id"]!!.jsonPrimitive.content,
            channelId = snippet?.get("channelId")?.jsonPrimitive?.contentOrNull,
            title = snippet?.get("title")?.jsonPrimitive?.contentOrNull,
            privacyStatus = status?.get("privacyStatus")?.jsonPrimitive?.contentOrNull,
            uploadStatus = status?.get("uploadStatus")?.jsonPrimitive?.contentOrNull,
            failureReason = status?.get("failureReason")?.jsonPrimitive?.contentOrNull,
            rejectionReason = status?.get("rejectionReason")?.jsonPrimitive?.contentOrNull,
            processingStatus = processing?.get("processingStatus")?.jsonPrimitive?.contentOrNull,
        )
    }

    /** Correo de la cuenta autorizada (requiere el ámbito userinfo.email). */
    suspend fun userEmail(token: String): String? {
        val req = Request.Builder().url(userInfoUrl)
            .header("Authorization", "Bearer $token").get().build()
        return try {
            executeJson(req)["email"]?.jsonPrimitive?.contentOrNull
        } catch (e: YouTubeApiException) {
            null
        }
    }

    // ---------------------------------------------------------- subida reanudable

    /** Inicia una sesión reanudable de videos.insert y devuelve su URI. */
    suspend fun startResumableSession(
        token: String,
        resource: JsonObject,
        contentLength: Long,
        contentType: String,
    ): String {
        val req = Request.Builder()
            .url("$apiBase/upload/youtube/v3/videos?uploadType=resumable&part=snippet,status")
            .header("Authorization", "Bearer $token")
            .header("X-Upload-Content-Length", contentLength.toString())
            .header("X-Upload-Content-Type", contentType)
            .post(resource.toString().toRequestBody("application/json; charset=UTF-8".toMediaType()))
            .build()
        return client.call(req) { resp ->
            if (!resp.isSuccessful) throw errorFrom(resp)
            resp.header("Location")
                ?: throw IOException("YouTube no devolvió la URI de la sesión de subida.")
        }
    }

    /** Consulta cuántos bytes ha recibido YouTube en una sesión reanudable. */
    suspend fun queryUpload(token: String, sessionUri: String, total: Long): UploadState {
        val req = Request.Builder().url(sessionUri)
            .header("Authorization", "Bearer $token")
            .header("Content-Range", "bytes */$total")
            .put(ByteArray(0).toRequestBody(null))
            .build()
        return client.call(req) { resp -> toUploadState(resp) }
    }

    /** Envía un fragmento [offset, offset+length) del archivo. */
    suspend fun putChunk(
        token: String,
        sessionUri: String,
        file: File,
        offset: Long,
        length: Long,
        total: Long,
        contentType: String,
        onBytesSent: (Long) -> Unit,
    ): UploadState {
        val body = FileRangeRequestBody(file, offset, length, contentType.toMediaType(), onBytesSent)
        val req = Request.Builder().url(sessionUri)
            .header("Authorization", "Bearer $token")
            .header("Content-Range", "bytes $offset-${offset + length - 1}/$total")
            .put(body)
            .build()
        return client.call(req) { resp -> toUploadState(resp) }
    }

    private fun toUploadState(resp: Response): UploadState = when (resp.code) {
        200, 201 -> UploadState.Complete(parseBody(resp))
        308 -> {
            val range = resp.header("Range")
            val next = range?.substringAfter("bytes=", "")?.substringAfter('-', "")?.toLongOrNull()
                ?.plus(1) ?: 0L
            UploadState.Incomplete(next)
        }
        404, 410 -> UploadState.SessionExpired
        else -> throw errorFrom(resp)
    }

    /** thumbnails.set: miniatura personalizada (requiere canal verificado). */
    suspend fun setThumbnail(token: String, videoId: String, image: File, contentType: String) {
        val req = Request.Builder()
            .url("$apiBase/upload/youtube/v3/thumbnails/set?videoId=$videoId&uploadType=media")
            .header("Authorization", "Bearer $token")
            .post(image.asRequestBody(contentType.toMediaType()))
            .build()
        executeJson(req)
    }

    /** Revoca el token en Google (desconexión de la cuenta). */
    suspend fun revokeToken(token: String, revokeUrl: String = "https://oauth2.googleapis.com/revoke") {
        val req = Request.Builder().url(revokeUrl)
            .post("token=$token".toRequestBody("application/x-www-form-urlencoded".toMediaType()))
            .build()
        client.call(req) { }
    }

    // ------------------------------------------------------------------ helpers

    private suspend fun executeJson(req: Request): JsonObject =
        client.call(req) { resp ->
            if (!resp.isSuccessful) throw errorFrom(resp)
            parseBody(resp)
        }

    private fun parseBody(resp: Response): JsonObject {
        val text = resp.body?.string().orEmpty()
        if (text.isBlank()) return JsonObject(emptyMap())
        return json.parseToJsonElement(text).jsonObject
    }

    private fun errorFrom(resp: Response): YouTubeApiException {
        val text = try { resp.body?.string().orEmpty() } catch (e: IOException) { "" }
        var reason: String? = null
        var message: String? = null
        try {
            val err = json.parseToJsonElement(text).jsonObject["error"]
            if (err is JsonObject) {
                message = err["message"]?.jsonPrimitive?.contentOrNull
                reason = err["errors"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("reason")?.jsonPrimitive?.contentOrNull
                    ?: err["status"]?.jsonPrimitive?.contentOrNull
            }
        } catch (_: Exception) {
            message = text.take(200).ifBlank { null }
        }
        return YouTubeApiException(resp.code, reason, message)
    }
}

/** Cuerpo que envía solo un rango del archivo y notifica los bytes escritos. */
private class FileRangeRequestBody(
    private val file: File,
    private val offset: Long,
    private val length: Long,
    private val mediaType: MediaType,
    private val onBytesSent: (Long) -> Unit,
) : RequestBody() {
    override fun contentType() = mediaType
    override fun contentLength() = length
    override fun writeTo(sink: BufferedSink) {
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(offset)
            val buffer = ByteArray(64 * 1024)
            var remaining = length
            var sent = 0L
            while (remaining > 0) {
                val read = raf.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                if (read < 0) throw IOException("El archivo se ha truncado durante la subida.")
                sink.write(buffer, 0, read)
                remaining -= read
                sent += read
                onBytesSent(sent)
            }
        }
    }
}

/**
 * Ejecuta la petición en Dispatchers.IO (también la lectura del cuerpo) de forma cancelable
 * y cierra la respuesta al terminar.
 */
suspend fun <T> OkHttpClient.call(request: Request, block: (Response) -> T): T =
    withContext(Dispatchers.IO) { newCall(request).await().use(block) }

/** Ejecuta la llamada de forma suspendida y cancelable. */
suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) = cont.resume(response)
        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCancelled) cont.resumeWithException(e)
        }
    })
    cont.invokeOnCancellation { runCatching { cancel() } }
}
