package com.recopilavideos.app

import com.recopilavideos.app.data.db.CategoryEntity
import com.recopilavideos.app.data.db.HashtagEntity
import com.recopilavideos.app.data.db.VideoEntity
import com.recopilavideos.app.data.db.VideoWithDetails
import com.recopilavideos.app.data.model.Platform
import com.recopilavideos.app.data.model.UploadStatus
import com.recopilavideos.app.domain.PendingLinksCsv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class PendingLinksCsvTest {
    private fun v(id: Long, url: String?, yt: String? = null, file: String? = null, title: String = "Vídeo $id",
                  status: UploadStatus = UploadStatus.PENDING_IMPORT) = VideoWithDetails(
        VideoEntity(id = id, originalUrl = url, platform = Platform.TIKTOK, title = title, addedAt = 1_765_000_000_000L + id,
            uploadStatus = status, youtubeVideoId = yt, tempFilePath = file),
        CategoryEntity(1, "Carpintería"), null, listOf(HashtagEntity(1, "roble"))
    )

    @Test fun selectsOnlyLinkWithoutVideo() {
        val all = listOf(
            v(1, "https://www.tiktok.com/@a/video/1"),                          // solo enlace -> sí
            v(2, "https://www.tiktok.com/@a/video/2", yt = "abc123XYZ00",
                status = UploadStatus.UPLOADED),                                  // ya en YouTube -> no
            v(3, "https://www.tiktok.com/@a/video/3", file = "/data/v.mp4",
                status = UploadStatus.PENDING_UPLOAD),                            // tiene archivo -> no
            v(4, null),                                                           // sin enlace -> no
            v(5, "https://x.com/u/status/5", status = UploadStatus.ERROR),        // error sin archivo -> sí
        )
        assertEquals(listOf(1L, 5L), PendingLinksCsv.select(all).map { it.video.id })
    }

    @Test fun csvFormatForSpanishExcel() {
        val csv = PendingLinksCsv.build(
            listOf(v(1, "https://www.tiktok.com/@a/video/1", title = "Corte; \"ingletadora\" 45º")),
            TimeZone.getTimeZone("Europe/Madrid")
        )
        assertTrue(csv.startsWith("﻿titulo;enlace;plataforma;categoria;subcategoria;hashtags;fecha_incorporacion\r\n"))
        val row = csv.split("\r\n")[1]
        assertEquals("\"Corte; \"\"ingletadora\"\" 45º\";https://www.tiktok.com/@a/video/1;TikTok;Carpintería;;#roble;06/12/2025 06:46", row)
    }
}
