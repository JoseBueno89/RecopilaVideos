package com.recopilavideos.app.domain

import com.recopilavideos.app.data.model.Platform
import java.net.URI
import java.net.URLDecoder

/** Resultado del análisis de un enlace. */
data class ParsedLink(
    val platform: Platform,
    /** URL normalizada (sin parámetros de seguimiento) usada para evitar duplicados. */
    val canonicalUrl: String,
    /** Identificador del contenido en la plataforma, si se pudo extraer. */
    val contentId: String?,
    /** true si es un enlace corto (vm.tiktok.com, t.co…) que conviene resolver. */
    val isShortLink: Boolean = false,
)

sealed interface LinkValidation {
    data class Valid(val link: ParsedLink) : LinkValidation
    data class Invalid(val reason: String) : LinkValidation
}

object LinkParser {

    private val urlRegex = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

    /** Extrae la primera URL de un texto compartido ("Mira este vídeo https://…"). */
    fun extractUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val match = urlRegex.find(text) ?: return null
        return match.value.trimEnd('.', ',', ')', ']', '!', '?', ';')
    }

    fun parse(input: String): LinkValidation {
        val raw = extractUrl(input.trim()) ?: input.trim()
        if (raw.isBlank()) return LinkValidation.Invalid("Introduce una dirección.")
        val uri = try {
            URI(raw)
        } catch (e: Exception) {
            return LinkValidation.Invalid("La dirección no es válida.")
        }
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            return LinkValidation.Invalid("La dirección debe empezar por http:// o https://")
        }
        val host = uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.")
            ?: return LinkValidation.Invalid("La dirección no contiene un dominio válido.")
        val path = uri.rawPath.orEmpty()
        val segments = path.split('/').filter { it.isNotBlank() }
        val query = parseQuery(uri.rawQuery)

        return when {
            host == "youtube.com" || host == "music.youtube.com" || host == "youtube-nocookie.com" -> parseYouTube(segments, query)
            host == "youtu.be" -> {
                val id = segments.firstOrNull()?.takeIf { isYouTubeId(it) }
                    ?: return LinkValidation.Invalid("El enlace de YouTube no contiene un identificador de vídeo.")
                LinkValidation.Valid(youTube(id))
            }
            host == "instagram.com" || host.endsWith(".instagram.com") -> parseInstagram(segments)
            host == "tiktok.com" || host.endsWith(".tiktok.com") -> parseTikTok(host, segments)
            host == "x.com" || host == "twitter.com" || host == "mobile.twitter.com" ||
                host == "mobile.x.com" || host == "fxtwitter.com" -> parseX(segments)
            else -> LinkValidation.Valid(
                ParsedLink(
                    platform = Platform.WEB,
                    canonicalUrl = stripTracking(uri),
                    contentId = null,
                )
            )
        }
    }

    private fun parseYouTube(segments: List<String>, query: Map<String, String>): LinkValidation {
        val id = when {
            segments.firstOrNull() == "watch" -> query["v"]
            segments.firstOrNull() in setOf("shorts", "embed", "live", "v", "e") -> segments.getOrNull(1)
            else -> query["v"]
        }
        if (id == null || !isYouTubeId(id)) {
            return LinkValidation.Invalid("El enlace de YouTube no apunta a un vídeo concreto.")
        }
        return LinkValidation.Valid(youTube(id))
    }

    private fun youTube(id: String) = ParsedLink(
        platform = Platform.YOUTUBE,
        canonicalUrl = "https://www.youtube.com/watch?v=$id",
        contentId = id,
    )

    fun isYouTubeId(id: String) = Regex("^[A-Za-z0-9_-]{11}$").matches(id)

    private fun parseInstagram(segments: List<String>): LinkValidation {
        // /p/{code}, /reel/{code}, /reels/{code}, /tv/{code}, /{usuario}/reel/{code}
        val kinds = setOf("p", "reel", "reels", "tv")
        val idx = segments.indexOfFirst { it in kinds }
        val code = if (idx >= 0) segments.getOrNull(idx + 1) else null
        if (code.isNullOrBlank()) {
            return LinkValidation.Invalid("El enlace de Instagram no apunta a una publicación o reel.")
        }
        val kind = if (segments[idx] == "reels") "reel" else segments[idx]
        return LinkValidation.Valid(
            ParsedLink(Platform.INSTAGRAM, "https://www.instagram.com/$kind/$code/", code)
        )
    }

    private fun parseTikTok(host: String, segments: List<String>): LinkValidation {
        if (host == "vm.tiktok.com" || host == "vt.tiktok.com" || segments.firstOrNull() == "t") {
            val code = segments.lastOrNull()
                ?: return LinkValidation.Invalid("El enlace corto de TikTok no es válido.")
            return LinkValidation.Valid(
                ParsedLink(Platform.TIKTOK, "https://$host/${segments.joinToString("/")}/", code, isShortLink = true)
            )
        }
        // /@usuario/video/{id} o /@usuario/photo/{id}
        val idx = segments.indexOfFirst { it == "video" || it == "photo" }
        val id = if (idx >= 0) segments.getOrNull(idx + 1) else null
        val user = segments.firstOrNull { it.startsWith("@") }
        if (id == null || !id.all { it.isDigit() }) {
            return LinkValidation.Invalid("El enlace de TikTok no apunta a un vídeo concreto.")
        }
        val canonical = if (user != null) "https://www.tiktok.com/$user/video/$id"
        else "https://www.tiktok.com/video/$id"
        return LinkValidation.Valid(ParsedLink(Platform.TIKTOK, canonical, id))
    }

    private fun parseX(segments: List<String>): LinkValidation {
        // /{usuario}/status/{id}  o /i/web/status/{id}
        val idx = segments.indexOfFirst { it == "status" || it == "statuses" }
        val id = if (idx >= 0) segments.getOrNull(idx + 1) else null
        if (id == null || !id.all { it.isDigit() }) {
            return LinkValidation.Invalid("El enlace de X no apunta a una publicación concreta.")
        }
        val user = if (idx > 0) segments[idx - 1] else "i"
        val canonical = if (user == "web") "https://x.com/i/status/$id" else "https://x.com/$user/status/$id"
        return LinkValidation.Valid(ParsedLink(Platform.X, canonical, id))
    }

    private val trackingParams = setOf(
        "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
        "fbclid", "gclid", "igsh", "igshid", "si", "feature", "ref", "ref_src", "s", "t", "_r", "_t"
    )

    private fun stripTracking(uri: URI): String {
        val params = parseQuery(uri.rawQuery).filterKeys { it.lowercase() !in trackingParams }
        val q = if (params.isEmpty()) "" else "?" + params.entries.joinToString("&") { "${it.key}=${it.value}" }
        val host = uri.host.lowercase()
        val port = if (uri.port > 0) ":${uri.port}" else ""
        return "${uri.scheme.lowercase()}://$host$port${uri.rawPath.orEmpty()}$q"
    }

    private fun parseQuery(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return raw.split('&').mapNotNull { part ->
            val i = part.indexOf('=')
            if (i <= 0) null else part.substring(0, i) to try {
                URLDecoder.decode(part.substring(i + 1), "UTF-8")
            } catch (e: Exception) {
                part.substring(i + 1)
            }
        }.toMap(LinkedHashMap())
    }
}
