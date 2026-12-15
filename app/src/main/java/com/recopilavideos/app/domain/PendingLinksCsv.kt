package com.recopilavideos.app.domain

import com.recopilavideos.app.data.db.VideoWithDetails
import com.recopilavideos.app.data.model.UploadStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * CSV con los vídeos que solo tienen el enlace guardado: no tienen archivo importado ni
 * están en YouTube. Sirve para descargarlos en el PC (por ejemplo con DescargaVideos) y
 * después importarlos en la app.
 *
 * Formato pensado para Excel en español: separador «;», UTF-8 con BOM y cabecera.
 */
object PendingLinksCsv {
    const val SEPARATOR = ';'
    val HEADER = listOf("titulo", "enlace", "plataforma", "categoria", "subcategoria", "hashtags", "fecha_incorporacion")

    /** Vídeos con enlace original, sin vídeo en YouTube y sin archivo local. */
    fun select(videos: List<VideoWithDetails>): List<VideoWithDetails> =
        videos.filter { v ->
            val e = v.video
            !e.originalUrl.isNullOrBlank() && e.youtubeVideoId == null && e.tempFilePath == null &&
                e.uploadStatus != UploadStatus.UPLOADED
        }.sortedBy { it.video.addedAt }

    fun build(videos: List<VideoWithDetails>, timeZone: TimeZone = TimeZone.getDefault()): String {
        val df = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("es", "ES")).apply { this.timeZone = timeZone }
        val sb = StringBuilder()
        sb.append('﻿') // BOM: Excel reconoce UTF-8 (tildes y ñ)
        sb.append(HEADER.joinToString(SEPARATOR.toString())).append("\r\n")
        for (v in videos) {
            val e = v.video
            val row = listOf(
                e.title,
                e.originalUrl.orEmpty(),
                e.platform.label,
                v.category?.name.orEmpty(),
                v.subcategory?.name.orEmpty(),
                v.hashtags.joinToString(" ") { "#${it.name}" },
                df.format(Date(e.addedAt)),
            )
            sb.append(row.joinToString(SEPARATOR.toString()) { escape(it) }).append("\r\n")
        }
        return sb.toString()
    }

    /** Comillas solo cuando hacen falta (separador, comillas o saltos de línea). */
    fun escape(value: String): String {
        val clean = value.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')
        val needs = clean.contains(SEPARATOR) || clean.contains('"') || clean.contains(',') ||
            clean.startsWith(" ") || clean.endsWith(" ")
        return if (needs) "\"" + clean.replace("\"", "\"\"") + "\"" else clean
    }
}
