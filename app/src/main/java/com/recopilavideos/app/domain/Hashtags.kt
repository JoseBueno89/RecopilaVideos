package com.recopilavideos.app.domain

import java.text.Normalizer

object Hashtags {
    /**
     * Normaliza un hashtag: sin '#', sin espacios, en minúsculas. Conserva tildes y ñ
     * (los hashtags en español las usan) pero elimina signos de puntuación.
     */
    fun normalize(raw: String): String? {
        val cleaned = Normalizer.normalize(raw.trim(), Normalizer.Form.NFC)
            .removePrefix("#")
            .lowercase()
            .replace(Regex("\\s+"), "")
            .filter { it.isLetterOrDigit() || it == '_' }
        return cleaned.takeIf { it.isNotEmpty() && it.length <= 60 }
    }

    /** Separa una cadena como "#mesa, #roble  taller" en hashtags normalizados y únicos. */
    fun parseList(text: String): List<String> =
        text.split(Regex("[\\s,;]+"))
            .mapNotNull { normalize(it) }
            .distinct()
}
