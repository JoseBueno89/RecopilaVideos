package com.recopilavideos.app

import com.recopilavideos.app.data.model.Platform
import com.recopilavideos.app.domain.UploadMetadataInput
import com.recopilavideos.app.domain.YouTubeMetadataBuilder
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class YouTubeMetadataBuilderTest {
    private val input = UploadMetadataInput(
        title = "Cómo hacer una <mesa> de roble",
        platform = Platform.TIKTOK,
        originalUrl = "https://www.tiktok.com/@carpintero/video/7301234567890123456",
        category = "Muebles",
        subcategory = "Mesas",
        hashtags = listOf("roble", "ensamblajes"),
        addedAt = 1_765_000_000_000L,
        youtubeCategoryId = "26",
    )

    @Test fun privacyIsAlwaysPrivate() {
        val res = YouTubeMetadataBuilder.videoResource(input)
        assertEquals("private", res["status"]!!.jsonObject["privacyStatus"]!!.jsonPrimitive.content)
        assertEquals(1, res["status"]!!.jsonObject.size)
    }

    @Test fun snippetContents() {
        val snippet = YouTubeMetadataBuilder.videoResource(input)["snippet"]!!.jsonObject
        val title = snippet["title"]!!.jsonPrimitive.content
        assertFalse(title.contains('<') || title.contains('>'))
        assertEquals("26", snippet["categoryId"]!!.jsonPrimitive.content)
        assertEquals(listOf("roble", "ensamblajes"), snippet["tags"]!!.jsonArray.map { it.jsonPrimitive.content })
    }

    @Test fun descriptionHasAllFields() {
        val d = YouTubeMetadataBuilder.description(input, TimeZone.getTimeZone("Europe/Madrid"))
        assertTrue(d.contains("Plataforma original: TikTok"))
        assertTrue(d.contains("Enlace original: https://www.tiktok.com/@carpintero/video/7301234567890123456"))
        assertTrue(d.contains("Categoría: Muebles"))
        assertTrue(d.contains("Subcategoría: Mesas"))
        assertTrue(d.contains("Hashtags: #roble #ensamblajes"))
        assertTrue(d.contains("Fecha de incorporación: 06/12/2025"))
    }

    @Test fun longTitleIsTruncatedTo100() {
        val t = YouTubeMetadataBuilder.title("x".repeat(250))
        assertEquals(100, t.length)
        assertEquals("Vídeo de RecopilaVideos", YouTubeMetadataBuilder.title("   "))
    }

    @Test fun tagsRespectLimit() {
        val many = (1..200).map { "hashtag$it" }
        val total = YouTubeMetadataBuilder.tags(many).sumOf { it.length + 1 }
        assertTrue(total <= 450)
    }
}
