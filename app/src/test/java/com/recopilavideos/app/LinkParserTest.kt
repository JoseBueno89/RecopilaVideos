package com.recopilavideos.app

import com.recopilavideos.app.data.model.Platform
import com.recopilavideos.app.domain.Hashtags
import com.recopilavideos.app.domain.LinkParser
import com.recopilavideos.app.domain.LinkValidation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkParserTest {

    private fun valid(url: String) = (LinkParser.parse(url) as? LinkValidation.Valid)?.link
        ?: throw AssertionError("Se esperaba enlace válido: $url -> ${LinkParser.parse(url)}")

    @Test fun youtubeWatch() {
        val l = valid("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s&si=abc")
        assertEquals(Platform.YOUTUBE, l.platform)
        assertEquals("dQw4w9WgXcQ", l.contentId)
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", l.canonicalUrl)
    }

    @Test fun youtubeShortFormsMapToSameCanonical() {
        val a = valid("https://youtu.be/dQw4w9WgXcQ?si=xyz").canonicalUrl
        val b = valid("https://m.youtube.com/shorts/dQw4w9WgXcQ").canonicalUrl
        val c = valid("https://youtube.com/embed/dQw4w9WgXcQ").canonicalUrl
        assertEquals(a, b)
        assertEquals(b, c)
    }

    @Test fun youtubeChannelIsInvalid() {
        assertTrue(LinkParser.parse("https://www.youtube.com/@canal") is LinkValidation.Invalid)
    }

    @Test fun instagramReelStripsTracking() {
        val l = valid("https://www.instagram.com/reel/C1a2B3c4D5e/?igsh=MTIzNDU=")
        assertEquals(Platform.INSTAGRAM, l.platform)
        assertEquals("https://www.instagram.com/reel/C1a2B3c4D5e/", l.canonicalUrl)
        assertEquals(valid("https://instagram.com/reels/C1a2B3c4D5e").canonicalUrl, l.canonicalUrl)
    }

    @Test fun instagramProfileIsInvalid() {
        assertTrue(LinkParser.parse("https://www.instagram.com/usuario/") is LinkValidation.Invalid)
    }

    @Test fun tiktokFullAndShort() {
        val full = valid("https://www.tiktok.com/@carpintero/video/7301234567890123456?is_from_webapp=1")
        assertEquals(Platform.TIKTOK, full.platform)
        assertEquals("https://www.tiktok.com/@carpintero/video/7301234567890123456", full.canonicalUrl)
        val short = valid("https://vm.tiktok.com/ZMabc123/")
        assertTrue(short.isShortLink)
        assertEquals(Platform.TIKTOK, short.platform)
    }

    @Test fun xAndTwitter() {
        val a = valid("https://twitter.com/usuario/status/1234567890123?s=20")
        val b = valid("https://x.com/usuario/status/1234567890123")
        assertEquals(Platform.X, a.platform)
        assertEquals(a.canonicalUrl, b.canonicalUrl)
        assertEquals("1234567890123", a.contentId)
    }

    @Test fun otherWebsiteIsDirectLink() {
        val l = valid("https://ejemplo.com/videos/mesa.mp4?utm_source=x&id=3")
        assertEquals(Platform.WEB, l.platform)
        assertEquals("https://ejemplo.com/videos/mesa.mp4?id=3", l.canonicalUrl)
    }

    @Test fun invalidInputs() {
        assertTrue(LinkParser.parse("") is LinkValidation.Invalid)
        assertTrue(LinkParser.parse("hola mundo") is LinkValidation.Invalid)
        assertTrue(LinkParser.parse("ftp://servidor/video.mp4") is LinkValidation.Invalid)
    }

    @Test fun extractsUrlFromSharedText() {
        val text = "Mira este truco de carpintería 👉 https://vm.tiktok.com/ZMabc123/ ¡increíble!"
        assertEquals("https://vm.tiktok.com/ZMabc123/", LinkParser.extractUrl(text))
        assertNull(LinkParser.extractUrl("sin enlace"))
        assertEquals(Platform.TIKTOK, valid(text).platform)
    }

    @Test fun hashtagNormalization() {
        assertEquals("ensamblajes", Hashtags.normalize("#Ensamblajes"))
        assertEquals("cajadeherramientas", Hashtags.normalize("caja de herramientas"))
        assertEquals("diseño", Hashtags.normalize("#Diseño!"))
        assertNull(Hashtags.normalize("#"))
        assertEquals(listOf("mesa", "roble", "taller"), Hashtags.parseList("#mesa, #Roble  taller #mesa"))
    }
}
