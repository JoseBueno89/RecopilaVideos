package com.recopilavideos.app

import com.recopilavideos.app.data.db.CategoryEntity
import com.recopilavideos.app.data.db.HashtagEntity
import com.recopilavideos.app.data.db.SubcategoryEntity
import com.recopilavideos.app.data.db.VideoEntity
import com.recopilavideos.app.data.db.VideoWithDetails
import com.recopilavideos.app.data.model.Platform
import com.recopilavideos.app.data.model.SortOrder
import com.recopilavideos.app.data.model.UploadStatus
import com.recopilavideos.app.domain.VideoFilter
import com.recopilavideos.app.domain.VideoSearch
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoSearchTest {
    private val muebles = CategoryEntity(1, "Muebles")
    private val herramientas = CategoryEntity(2, "Herramientas")
    private val mesas = SubcategoryEntity(10, 1, "Mesas")
    private val sierras = SubcategoryEntity(20, 2, "Sierras")

    private fun video(
        id: Long, title: String, cat: CategoryEntity?, sub: SubcategoryEntity?, tags: List<String>,
        platform: Platform, status: UploadStatus, fav: Boolean, addedAt: Long,
    ) = VideoWithDetails(
        VideoEntity(
            id = id, title = title, platform = platform, uploadStatus = status, favorite = fav,
            addedAt = addedAt, categoryId = cat?.id, subcategoryId = sub?.id
        ),
        cat, sub, tags.mapIndexed { i, t -> HashtagEntity(id * 100 + i, t) }
    )

    private val all = listOf(
        video(1, "Mesa de comedor en roble", muebles, mesas, listOf("roble", "ensamblajes"), Platform.YOUTUBE, UploadStatus.UPLOADED, true, 3),
        video(2, "Afilar la sierra de calar", herramientas, sierras, listOf("afilado"), Platform.TIKTOK, UploadStatus.PENDING_IMPORT, false, 1),
        video(3, "Ángulos perfectos con ingletadora", herramientas, sierras, listOf("ensamblajes", "cortes"), Platform.INSTAGRAM, UploadStatus.ERROR, true, 2),
        video(4, "Banco de trabajo plegable", null, null, emptyList(), Platform.X, UploadStatus.PROCESSING, false, 4),
    )

    private fun ids(f: VideoFilter) = VideoSearch.apply(all, f).map { it.video.id }

    @Test fun textSearchIgnoresAccentsAndCase() {
        assertEquals(listOf(3L), ids(VideoFilter(query = "angulos")))
        assertEquals(listOf(1L), ids(VideoFilter(query = "ROBLE comedor")))
    }

    @Test fun searchMatchesCategoryAndHashtag() {
        assertEquals(setOf(2L, 3L), ids(VideoFilter(query = "herramientas")).toSet())
        assertEquals(setOf(1L, 3L), ids(VideoFilter(query = "#ensamblajes")).toSet())
    }

    @Test fun combinedHashtagsRequireAll() {
        assertEquals(listOf(3L), ids(VideoFilter(hashtags = setOf("ensamblajes", "cortes"))))
    }

    @Test fun combinedFilters() {
        assertEquals(listOf(3L), ids(VideoFilter(categoryId = 2, favoritesOnly = true)))
        assertEquals(listOf(2L), ids(VideoFilter(subcategoryId = 20, statuses = setOf(UploadStatus.PENDING_IMPORT))))
        assertEquals(setOf(1L, 4L), ids(VideoFilter(platforms = setOf(Platform.YOUTUBE, Platform.X))).toSet())
        assertEquals(emptyList<Long>(), ids(VideoFilter(platforms = setOf(Platform.X), favoritesOnly = true)))
    }

    @Test fun sorting() {
        assertEquals(listOf(4L, 1L, 3L, 2L), ids(VideoFilter(sort = SortOrder.DATE_DESC)))
        assertEquals(listOf(2L, 3L, 1L, 4L), ids(VideoFilter(sort = SortOrder.DATE_ASC)))
        // Orden alfabético español: "Afilar", "Ángulos", "Banco", "Mesa"
        assertEquals(listOf(2L, 3L, 4L, 1L), ids(VideoFilter(sort = SortOrder.TITLE_ASC)))
        assertEquals(listOf(1L, 4L, 3L, 2L), ids(VideoFilter(sort = SortOrder.TITLE_DESC)))
    }
}
