package com.recopilavideos.app.net

import com.recopilavideos.app.data.model.Platform
import com.recopilavideos.app.domain.LinkParser
import com.recopilavideos.app.domain.LinkValidation
import com.recopilavideos.app.domain.ParsedLink
import com.recopilavideos.app.youtube.call
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

data class LinkMetadata(
    val title: String? = null,
    val thumbnailUrl: String? = null,
    val author: String? = null,
    /** Mensaje informativo si no se pudo obtener algún dato. */
    val note: String? = null,
)

/**
 * Obtiene título y miniatura usando únicamente mecanismos públicos y oficiales:
 *  - YouTube: endpoint oEmbed oficial.
 *  - TikTok: endpoint oEmbed oficial.
 *  - X: publish.twitter.com/oembed (texto de la publicación; X no expone miniatura).
 *  - Instagram / otros: etiquetas Open Graph públicas de la página, si están disponibles.
 */
class MetadataFetcher(
    private val client: OkHttpClient,
    private val endpoints: Endpoints = Endpoints(),
) {
    data class Endpoints(
        val youtubeOembed: String = "https://www.youtube.com/oembed",
        val tiktokOembed: String = "https://www.tiktok.com/oembed",
        val xOembed: String = "https://publish.twitter.com/oembed",
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Sigue redirecciones de enlaces cortos (vm.tiktok.com, t.co…) para obtener la URL real. */
    suspend fun resolveShortLink(link: ParsedLink): ParsedLink {
        if (!link.isShortLink) return link
        return try {
            val req = Request.Builder().url(link.canonicalUrl).header("User-Agent", UA).get().build()
            client.call(req) { resp ->
                val finalUrl = resp.request.url.toString()
                (LinkParser.parse(finalUrl) as? LinkValidation.Valid)?.link?.takeIf { !it.isShortLink } ?: link
            }
        } catch (e: IOException) {
            link
        }
    }

    suspend fun fetch(link: ParsedLink): LinkMetadata = try {
        when (link.platform) {
            Platform.YOUTUBE -> youtube(link)
            Platform.TIKTOK -> oembed(endpoints.tiktokOembed, link.canonicalUrl)?.let {
                LinkMetadata(it.str("title")?.ifBlank { null }, it.str("thumbnail_url"), it.str("author_name"))
            } ?: openGraph(link.canonicalUrl)
            Platform.X -> oembed(endpoints.xOembed, link.canonicalUrl, mapOf("omit_script" to "true"))?.let {
                val text = htmlToText(it.str("html").orEmpty())
                val author = it.str("author_name")
                LinkMetadata(
                    title = text.ifBlank { null }?.take(120) ?: author?.let { a -> "Publicación de $a" },
                    thumbnailUrl = null,
                    author = author,
                    note = "X no ofrece miniaturas mediante su servicio público; puedes añadir una manualmente."
                )
            } ?: LinkMetadata(note = "No se pudo obtener información de X.")
            Platform.INSTAGRAM -> openGraph(link.canonicalUrl).let {
                if (it.title == null && it.thumbnailUrl == null)
                    it.copy(note = "Instagram no ha facilitado título ni miniatura sin iniciar sesión. Complétalos manualmente.")
                else it
            }
            Platform.WEB, Platform.LOCAL -> openGraph(link.canonicalUrl)
        }
    } catch (e: IOException) {
        LinkMetadata(note = "Sin conexión: no se pudieron obtener título ni miniatura (${e.message}).")
    } catch (e: Exception) {
        LinkMetadata(note = "No se pudieron obtener título ni miniatura.")
    }

    private suspend fun youtube(link: ParsedLink): LinkMetadata {
        val fallbackThumb = link.contentId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
        val o = oembed(endpoints.youtubeOembed, link.canonicalUrl, mapOf("format" to "json"))
            ?: return LinkMetadata(
                thumbnailUrl = fallbackThumb,
                note = "YouTube no devolvió el título (el vídeo puede ser privado o no existir)."
            )
        return LinkMetadata(o.str("title"), o.str("thumbnail_url") ?: fallbackThumb, o.str("author_name"))
    }

    private suspend fun oembed(endpoint: String, url: String, extra: Map<String, String> = emptyMap()): JsonObject? {
        val httpUrl = endpoint.toHttpUrl().newBuilder().addQueryParameter("url", url).apply {
            extra.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()
        val req = Request.Builder().url(httpUrl).header("User-Agent", UA).get().build()
        return client.call(req) { resp ->
            val body = if (resp.isSuccessful) resp.body?.string() else null
            body?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
        }
    }

    private suspend fun openGraph(url: String): LinkMetadata {
        val req = Request.Builder().url(url).header("User-Agent", UA)
            .header("Accept", "text/html").get().build()
        return client.call(req) { resp ->
            val source = resp.body?.source()
            when {
                !resp.isSuccessful -> LinkMetadata(note = "La página respondió con HTTP ${resp.code}.")
                !resp.header("Content-Type").orEmpty().contains("html") || source == null -> LinkMetadata()
                else -> {
                    // Solo se leen los primeros 512 KB: las etiquetas OG están en <head>.
                    source.request(512 * 1024)
                    parseOpenGraph(source.buffer.snapshot().utf8())
                }
            }
        }
    }

    companion object {
        private const val UA = "RecopilaVideos/1.0 (Android)"

        fun parseOpenGraph(html: String): LinkMetadata {
            fun meta(prop: String): String? {
                val p1 = Regex(
                    """<meta[^>]+(?:property|name)\s*=\s*["']$prop["'][^>]*content\s*=\s*["']([^"']*)["']""",
                    RegexOption.IGNORE_CASE
                )
                val p2 = Regex(
                    """<meta[^>]+content\s*=\s*["']([^"']*)["'][^>]*(?:property|name)\s*=\s*["']$prop["']""",
                    RegexOption.IGNORE_CASE
                )
                return (p1.find(html) ?: p2.find(html))?.groupValues?.get(1)?.let { decodeEntities(it) }?.ifBlank { null }
            }
            val title = meta("og:title") ?: meta("twitter:title")
                ?: Regex("<title[^>]*>([^<]*)</title>", RegexOption.IGNORE_CASE).find(html)
                    ?.groupValues?.get(1)?.let { decodeEntities(it).trim() }?.ifBlank { null }
            val image = meta("og:image") ?: meta("twitter:image")
            return LinkMetadata(title = title, thumbnailUrl = image)
        }

        fun htmlToText(html: String): String {
            val p = Regex("<p[^>]*>(.*?)</p>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(html)?.groupValues?.get(1) ?: html
            return decodeEntities(p.replace(Regex("<br\\s*/?>"), " ").replace(Regex("<[^>]+>"), ""))
                .replace(Regex("\\s+"), " ").trim()
        }

        fun decodeEntities(s: String): String = s
            .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
            .replace("&#x27;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
            .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value }
            .replace(Regex("&#x([0-9a-fA-F]+);")) { m -> m.groupValues[1].toIntOrNull(16)?.let { String(Character.toChars(it)) } ?: m.value }
    }
}

private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
