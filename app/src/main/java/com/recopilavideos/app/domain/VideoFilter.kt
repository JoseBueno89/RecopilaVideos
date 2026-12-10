package com.recopilavideos.app.domain

import com.recopilavideos.app.data.db.VideoWithDetails
import com.recopilavideos.app.data.model.Platform
import com.recopilavideos.app.data.model.SortOrder
import com.recopilavideos.app.data.model.UploadStatus
import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/** Conjunto de filtros combinables del buscador. */
data class VideoFilter(
    val query: String = "",
    val categoryId: Long? = null,
    val subcategoryId: Long? = null,
    /** Todos los hashtags indicados deben estar presentes (búsqueda combinada AND). */
    val hashtags: Set<String> = emptySet(),
    val platforms: Set<Platform> = emptySet(),
    val statuses: Set<UploadStatus> = emptySet(),
    val favoritesOnly: Boolean = false,
    val sort: SortOrder = SortOrder.DATE_DESC,
) {
    val activeCount: Int
        get() = listOf(
            categoryId != null, subcategoryId != null, hashtags.isNotEmpty(),
            platforms.isNotEmpty(), statuses.isNotEmpty(), favoritesOnly
        ).count { it }
}

object VideoSearch {
    private val collator: Collator = Collator.getInstance(Locale("es", "ES")).apply {
        strength = Collator.PRIMARY
    }

    fun fold(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase(Locale.ROOT)

    fun apply(videos: List<VideoWithDetails>, filter: VideoFilter): List<VideoWithDetails> {
        val terms = fold(filter.query).split(Regex("\\s+")).filter { it.isNotBlank() }
        val filtered = videos.filter { v ->
            val video = v.video
            if (filter.favoritesOnly && !video.favorite) return@filter false
            if (filter.categoryId != null && video.categoryId != filter.categoryId) return@filter false
            if (filter.subcategoryId != null && video.subcategoryId != filter.subcategoryId) return@filter false
            if (filter.platforms.isNotEmpty() && video.platform !in filter.platforms) return@filter false
            if (filter.statuses.isNotEmpty() && video.uploadStatus !in filter.statuses) return@filter false
            val tagNames = v.hashtags.map { it.name }.toSet()
            if (filter.hashtags.isNotEmpty() && !tagNames.containsAll(filter.hashtags)) return@filter false
            if (terms.isNotEmpty()) {
                val haystack = fold(
                    buildString {
                        append(video.title).append(' ')
                        append(video.notes).append(' ')
                        append(v.category?.name.orEmpty()).append(' ')
                        append(v.subcategory?.name.orEmpty()).append(' ')
                        append(video.platform.label).append(' ')
                        append(video.uploadStatus.label).append(' ')
                        tagNames.forEach { append('#').append(it).append(' ') }
                    }
                )
                // Cada término debe aparecer (los términos con '#' buscan hashtags exactos).
                val ok = terms.all { term ->
                    if (term.startsWith("#") && term.length > 1) {
                        tagNames.any { fold(it) == term.removePrefix("#") }
                    } else haystack.contains(term)
                }
                if (!ok) return@filter false
            }
            true
        }
        return when (filter.sort) {
            SortOrder.DATE_DESC -> filtered.sortedByDescending { it.video.addedAt }
            SortOrder.DATE_ASC -> filtered.sortedBy { it.video.addedAt }
            SortOrder.TITLE_ASC -> filtered.sortedWith { a, b -> collator.compare(a.video.title, b.video.title) }
            SortOrder.TITLE_DESC -> filtered.sortedWith { a, b -> collator.compare(b.video.title, a.video.title) }
        }
    }
}
