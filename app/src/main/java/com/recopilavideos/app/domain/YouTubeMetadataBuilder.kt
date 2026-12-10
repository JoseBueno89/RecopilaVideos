package com.recopilavideos.app.domain

import com.recopilavideos.app.data.model.Platform
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Datos mínimos necesarios para construir los metadatos de YouTube. */
data class UploadMetadataInput(
    val title: String,
    val platform: Platform,
    val originalUrl: String?,
    val category: String?,
    val subcategory: String?,
    val hashtags: List<String>,
    val addedAt: Long,
    val youtubeCategoryId: String?,
)

object YouTubeMetadataBuilder {
    const val PRIVACY_PRIVATE = "private"
    private const val MAX_TITLE = 100
    private const val MAX_DESCRIPTION_BYTES = 4900
    private const val MAX_TAGS_CHARS = 450

    /** YouTube rechaza '<' y '>' en título y descripción. */
    private fun sanitize(s: String) = s.replace("<", "‹").replace(">", "›").trim()

    fun title(raw: String): String {
        val clean = sanitize(raw).replace(Regex("\\s+"), " ")
        val t = if (clean.isBlank()) "Vídeo de RecopilaVideos" else clean
        return if (t.length <= MAX_TITLE) t else t.take(MAX_TITLE - 1).trimEnd() + "…"
    }

    fun description(input: UploadMetadataInput, timeZone: TimeZone = TimeZone.getDefault()): String {
        val df = SimpleDateFormat("dd/MM/yyyy", Locale("es", "ES")).apply { this.timeZone = timeZone }
        val lines = buildList {
            add("Plataforma original: ${input.platform.label}")
            input.originalUrl?.let { add("Enlace original: $it") }
            input.category?.let { add("Categoría: $it") }
            input.subcategory?.let { add("Subcategoría: $it") }
            if (input.hashtags.isNotEmpty()) add("Hashtags: " + input.hashtags.joinToString(" ") { "#$it" })
            add("Fecha de incorporación: ${df.format(Date(input.addedAt))}")
            add("")
            add("Archivado de forma privada con RecopilaVideos.")
        }
        var text = sanitize(lines.joinToString("\n"))
        while (text.toByteArray(Charsets.UTF_8).size > MAX_DESCRIPTION_BYTES) {
            text = text.dropLast(50)
        }
        return text
    }

    fun tags(hashtags: List<String>): List<String> {
        val out = mutableListOf<String>()
        var total = 0
        for (tag in hashtags) {
            val cost = tag.length + (if (tag.contains(' ')) 2 else 0) + 1
            if (total + cost > MAX_TAGS_CHARS) break
            out += tag
            total += cost
        }
        return out
    }

    /** Cuerpo JSON para videos.insert. privacyStatus SIEMPRE es "private". */
    fun videoResource(input: UploadMetadataInput): JsonObject = buildJsonObject {
        putJsonObject("snippet") {
            put("title", title(input.title))
            put("description", description(input))
            putJsonArray("tags") { tags(input.hashtags).forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
            put("categoryId", input.youtubeCategoryId?.takeIf { it.isNotBlank() } ?: "26")
        }
        putJsonObject("status") {
            put("privacyStatus", PRIVACY_PRIVATE)
        }
    }
}
