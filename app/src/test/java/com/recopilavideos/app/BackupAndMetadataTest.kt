package com.recopilavideos.app

import com.recopilavideos.app.backup.BackupCategory
import com.recopilavideos.app.backup.BackupCodec
import com.recopilavideos.app.backup.BackupFile
import com.recopilavideos.app.backup.BackupVideo
import com.recopilavideos.app.data.model.UploadStatus
import com.recopilavideos.app.domain.LinkParser
import com.recopilavideos.app.domain.LinkValidation
import com.recopilavideos.app.importer.VideoImporter
import com.recopilavideos.app.net.FileAcquisition
import com.recopilavideos.app.net.MetadataFetcher
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class BackupAndMetadataTest {

    @Test fun backupRoundTripHasNoCredentials() {
        val b = BackupFile(
            exportedAt = 1, appVersion = "1.0.0",
            categories = listOf(BackupCategory("Muebles", "26", listOf("Mesas"))),
            hashtags = listOf("roble"),
            videos = listOf(
                BackupVideo(
                    originalUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ", platform = "YOUTUBE", title = "Mesa",
                    category = "Muebles", subcategory = "Mesas", hashtags = listOf("roble"), addedAt = 5,
                    favorite = true, uploadStatus = "UPLOADED", youtubeVideoId = "abc123XYZ00",
                    youtubeUrl = "https://www.youtube.com/watch?v=abc123XYZ00", channelId = "UC1", privacyStatus = "private"
                )
            )
        )
        val text = BackupCodec.encode(b)
        listOf("token", "password", "secret", "refresh").forEach { assertFalse(text.contains(it, ignoreCase = true)) }
        assertEquals(b, BackupCodec.decode(text))
    }

    @Test fun rejectsForeignOrNewerFiles() {
        try {
            BackupCodec.decode("""{"format":"otra-app","version":1,"exportedAt":1,"appVersion":"x"}""")
            fail()
        } catch (e: IllegalArgumentException) { }
        try {
            BackupCodec.decode("""{"format":"recopilavideos-backup","version":99,"exportedAt":1,"appVersion":"x"}""")
            fail()
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("versión"))
        }
        try {
            BackupCodec.decode("no es json")
            fail()
        } catch (e: IllegalArgumentException) { }
    }

    @Test fun importedStatus() {
        fun v(yt: String?, status: String) = BackupVideo(platform = "TIKTOK", title = "t", addedAt = 0, uploadStatus = status, youtubeVideoId = yt)
        assertEquals(UploadStatus.PENDING_IMPORT, BackupCodec.statusForImported(v(null, "UPLOADED")))
        assertEquals(UploadStatus.UPLOADED, BackupCodec.statusForImported(v("id", "UPLOADED")))
        assertEquals(UploadStatus.PROCESSING, BackupCodec.statusForImported(v("id", "UPLOADING")))
    }

    @Test fun openGraphParsing() {
        val html = """<html><head><meta property="og:title" content="Banco de trabajo &amp; trucos" />
            <meta content="https://cdn.example/img.jpg" property="og:image"></head></html>"""
        val m = MetadataFetcher.parseOpenGraph(html)
        assertEquals("Banco de trabajo & trucos", m.title)
        assertEquals("https://cdn.example/img.jpg", m.thumbnailUrl)
        assertEquals("Hola mundo enlace", MetadataFetcher.htmlToText("<blockquote><p lang=\"es\">Hola <br>mundo <a href=\"#\">enlace</a></p>&mdash; Autor</blockquote>"))
    }

    @Test fun oembedFetch() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""{"title":"Ensamblaje cola de milano","author_name":"Taller","thumbnail_url":"https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"}"""))
        server.start()
        val fetcher = MetadataFetcher(OkHttpClient(), MetadataFetcher.Endpoints(youtubeOembed = server.url("/oembed").toString()))
        val link = (LinkParser.parse("https://youtu.be/dQw4w9WgXcQ") as LinkValidation.Valid).link
        val meta = fetcher.fetch(link)
        assertEquals("Ensamblaje cola de milano", meta.title)
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg", meta.thumbnailUrl)
        val req = server.takeRequest()
        assertTrue(req.path!!.contains("url=https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3DdQw4w9WgXcQ"))
        server.shutdown()
    }

    @Test fun oembedFailureFallsBackToThumbnail() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(401))
        server.start()
        val fetcher = MetadataFetcher(OkHttpClient(), MetadataFetcher.Endpoints(youtubeOembed = server.url("/oembed").toString()))
        val link = (LinkParser.parse("https://youtu.be/dQw4w9WgXcQ") as LinkValidation.Valid).link
        val meta = fetcher.fetch(link)
        assertNull(meta.title)
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg", meta.thumbnailUrl)
        assertTrue(meta.note != null)
        server.shutdown()
    }

    @Test fun directFileProbe() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setHeader("Content-Type", "video/mp4").setHeader("Content-Length", "1000"))
        server.enqueue(MockResponse().setResponseCode(403))
        server.enqueue(MockResponse().setHeader("Content-Type", "text/html"))
        server.start()
        val acq = FileAcquisition(OkHttpClient())
        val ok = acq.probeDirectFile(server.url("/v.mp4").toString())
        assertTrue(ok.downloadable)
        assertEquals("video/mp4", ok.contentType)
        assertEquals("HEAD", server.takeRequest().method)
        assertFalse(acq.probeDirectFile(server.url("/privado.mp4").toString()).downloadable)
        assertFalse(acq.probeDirectFile(server.url("/pagina").toString()).downloadable)
        server.shutdown()
    }

    @Test fun platformsWithoutOfficialDownloadApiAreNotDownloadable() = runTest {
        val acq = FileAcquisition(OkHttpClient())
        listOf(
            "https://youtu.be/dQw4w9WgXcQ",
            "https://www.instagram.com/reel/C1a2B3c4D5e/",
            "https://www.tiktok.com/@a/video/7301234567890123456",
            "https://x.com/a/status/123",
        ).forEach { url ->
            val link = (LinkParser.parse(url) as LinkValidation.Valid).link
            val info = acq.analyze(link)
            assertFalse(info.downloadable)
            val m = info.message.lowercase()
            assertTrue(info.message, m.contains("import") || m.contains("impórt"))
        }
    }

    @Test fun thumbnailCropDecision() {
        assertFalse(VideoImporter.needsCrop(1280, 720))
        assertFalse(VideoImporter.needsCrop(640, 360))
        assertTrue(VideoImporter.needsCrop(1920, 1080))
        assertTrue(VideoImporter.needsCrop(1080, 1920))
        assertTrue(VideoImporter.needsCrop(800, 800))
    }

    @Test fun defaultCategoriesAreTrades() {
        assertEquals(
            listOf("Carpintería", "Electricidad", "Pladur", "Pintura", "Alicatado", "Soldadura"),
            com.recopilavideos.app.data.db.AppDatabase.DEFAULT_CATEGORIES.map { it.first }
        )
    }

    @Test fun readableFileNames() {
        assertNull(VideoImporter.readableName("1000000019.mp4"))
        assertNull(VideoImporter.readableName("3f2b8c1e-9a7d-4c1b-8e2f-1a2b3c4d5e6f.mp4"))
        assertNull(VideoImporter.readableName(null))
        assertEquals("banco trabajo", VideoImporter.readableName("banco_trabajo.mp4"))
        assertEquals("VID 20261209 1200", VideoImporter.readableName("VID_20261209_1200.mp4"))
    }

    @Test fun fingerprintDetectsSameContent() {
        val a = File.createTempFile("fp_a", ".mp4").apply { writeBytes(ByteArray(3_000_000) { (it % 251).toByte() }) }
        val b = File.createTempFile("fp_b", ".mp4").apply { writeBytes(a.readBytes()) }
        val c = File.createTempFile("fp_c", ".mp4").apply { writeBytes(a.readBytes().also { it[10] = 99 }) }
        assertEquals(VideoImporter.fingerprint(a), VideoImporter.fingerprint(b))
        assertNotEquals(VideoImporter.fingerprint(a), VideoImporter.fingerprint(c))
        listOf(a, b, c).forEach { it.delete() }
    }
}
