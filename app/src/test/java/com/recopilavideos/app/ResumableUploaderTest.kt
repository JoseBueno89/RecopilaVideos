package com.recopilavideos.app

import com.recopilavideos.app.data.model.Platform
import com.recopilavideos.app.domain.UploadMetadataInput
import com.recopilavideos.app.domain.YouTubeMetadataBuilder
import com.recopilavideos.app.youtube.ResumableUploader
import com.recopilavideos.app.youtube.YouTubeApi
import com.recopilavideos.app.youtube.YouTubeApiException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.random.Random

class ResumableUploaderTest {
    private lateinit var server: MockWebServer
    private lateinit var api: YouTubeApi
    private lateinit var file: File
    private val chunk = 256L * 1024
    private val size = 600 * 1024 // 3 fragmentos: 256K + 256K + 88K

    private val resource = YouTubeMetadataBuilder.videoResource(
        UploadMetadataInput("Mesa", Platform.YOUTUBE, null, null, null, emptyList(), 0, "26")
    )
    private val doneBody = """{"id":"abc123XYZ00","snippet":{"channelId":"UC_test"},"status":{"privacyStatus":"private","uploadStatus":"uploaded"}}"""

    @Before fun setUp() {
        server = MockWebServer()
        server.start()
        api = YouTubeApi(OkHttpClient(), apiBase = server.url("").toString().trimEnd('/'))
        file = File.createTempFile("video", ".mp4").apply {
            writeBytes(Random(1).nextBytes(size))
            deleteOnExit()
        }
    }

    @After fun tearDown() {
        server.shutdown()
        file.delete()
    }

    private fun uploader() = ResumableUploader(api, chunkSize = chunk, backoffBaseMs = 1)
    private val sessionUrl get() = server.url("/upload/session/1").toString()
    private fun sessionCreated() = MockResponse().setResponseCode(200).setHeader("Location", sessionUrl)
    private fun incomplete(lastByte: Long) = MockResponse().setResponseCode(308).setHeader("Range", "bytes=0-$lastByte")
    private fun done() = MockResponse().setResponseCode(200).setBody(doneBody)

    private suspend fun run(
        existing: String? = null,
        tokens: MutableList<Boolean> = mutableListOf(),
        sessions: MutableList<String> = mutableListOf(),
    ) = uploader().upload(
        file = file,
        contentType = "video/mp4",
        existingSession = existing,
        token = { force -> tokens += force; if (force) "token2" else "token1" },
        createSession = { t -> api.startResumableSession(t, resource, file.length(), "video/mp4") },
        onSession = { sessions += it },
        onProgress = {},
    )

    @Test fun fullUploadInChunks() = runTest {
        server.enqueue(sessionCreated())
        server.enqueue(incomplete(chunk - 1))
        server.enqueue(incomplete(2 * chunk - 1))
        server.enqueue(done())
        val sessions = mutableListOf<String>()
        val result = run(sessions = sessions)
        assertEquals("abc123XYZ00", result["id"]!!.jsonPrimitive.content)
        assertEquals(listOf(sessionUrl), sessions)

        val create = server.takeRequest()
        assertEquals("POST", create.method)
        assertTrue(create.path!!.contains("uploadType=resumable"))
        assertEquals("$size", create.getHeader("X-Upload-Content-Length"))
        assertEquals("Bearer token1", create.getHeader("Authorization"))
        assertTrue(create.body.readUtf8().contains("\"privacyStatus\":\"private\""))

        val c1 = server.takeRequest()
        assertEquals("PUT", c1.method)
        assertEquals("bytes 0-${chunk - 1}/$size", c1.getHeader("Content-Range"))
        assertEquals(chunk, c1.bodySize)
        val c2 = server.takeRequest()
        assertEquals("bytes $chunk-${2 * chunk - 1}/$size", c2.getHeader("Content-Range"))
        val c3 = server.takeRequest()
        assertEquals("bytes ${2 * chunk}-${size - 1}/$size", c3.getHeader("Content-Range"))
        assertEquals(size - 2 * chunk, c3.bodySize)
    }

    @Test fun resumesExistingSessionFromServerOffset() = runTest {
        server.enqueue(incomplete(chunk - 1)) // consulta de estado
        server.enqueue(incomplete(2 * chunk - 1))
        server.enqueue(done())
        val sessions = mutableListOf<String>()
        run(existing = sessionUrl, sessions = sessions)
        assertTrue("No debe crearse una sesión nueva", sessions.isEmpty())
        val q = server.takeRequest()
        assertEquals("bytes */$size", q.getHeader("Content-Range"))
        assertEquals(0L, q.bodySize)
        assertEquals("bytes $chunk-${2 * chunk - 1}/$size", server.takeRequest().getHeader("Content-Range"))
        assertEquals(3, server.requestCount)
    }

    @Test fun alreadyCompletedSessionIsNotUploadedAgain() = runTest {
        server.enqueue(MockResponse().setResponseCode(201).setBody(doneBody))
        val result = run(existing = sessionUrl)
        assertEquals("abc123XYZ00", result["id"]!!.jsonPrimitive.content)
        assertEquals("Solo una consulta, ningún byte reenviado", 1, server.requestCount)
    }

    @Test fun expiredSessionStartsNewOne() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(sessionCreated())
        server.enqueue(incomplete(chunk - 1))
        server.enqueue(incomplete(2 * chunk - 1))
        server.enqueue(done())
        val sessions = mutableListOf<String>()
        run(existing = server.url("/upload/viejo").toString(), sessions = sessions)
        assertEquals(1, sessions.size)
        server.takeRequest()
        assertEquals("POST", server.takeRequest().method)
    }

    @Test fun serverErrorMidUploadQueriesAndContinues() = runTest {
        server.enqueue(sessionCreated())
        server.enqueue(incomplete(chunk - 1))
        server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":{"code":503,"message":"backend"}}"""))
        server.enqueue(incomplete(chunk + 1023)) // YouTube recibió 1 KiB del segundo fragmento
        server.enqueue(incomplete(2 * chunk + 1023))
        server.enqueue(done())
        run()
        repeat(3) { server.takeRequest() }
        assertEquals("bytes */$size", server.takeRequest().getHeader("Content-Range"))
        assertEquals("bytes ${chunk + 1024}-${2 * chunk + 1023}/$size", server.takeRequest().getHeader("Content-Range"))
    }

    @Test fun quotaErrorIsReported() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(403).setBody(
                """{"error":{"code":403,"message":"quota","errors":[{"reason":"quotaExceeded","domain":"youtube.quota"}]}}"""
            )
        )
        try {
            run()
            fail("Debería lanzar excepción")
        } catch (e: YouTubeApiException) {
            assertEquals(YouTubeApiException.Kind.QUOTA, e.kind)
            assertTrue(e.userMessage.contains("cuota", ignoreCase = true))
        }
    }

    @Test fun unauthorizedRefreshesTokenOnce() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"code":401,"message":"Invalid Credentials"}}"""))
        server.enqueue(sessionCreated())
        server.enqueue(incomplete(chunk - 1))
        server.enqueue(incomplete(2 * chunk - 1))
        server.enqueue(done())
        val tokens = mutableListOf<Boolean>()
        run(tokens = tokens)
        assertEquals(false, tokens[0])
        assertEquals(true, tokens[1])
        server.takeRequest()
        assertEquals("Bearer token2", server.takeRequest().getHeader("Authorization"))
    }

    @Test fun videoStatusParsing() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"items":[{"id":"abc123XYZ00","snippet":{"channelId":"UC_test","title":"Mesa"},
                "status":{"privacyStatus":"private","uploadStatus":"processed"},
                "processingDetails":{"processingStatus":"succeeded"}}]}"""
            )
        )
        val info = api.video("t", "abc123XYZ00")!!
        assertEquals("UC_test", info.channelId)
        assertEquals("private", info.privacyStatus)
        assertEquals("processed", info.uploadStatus)
        assertEquals("succeeded", info.processingStatus)
        assertTrue(server.takeRequest().path!!.contains("part=snippet,status,processingDetails"))
    }

    @Test fun channelListing() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"items":[{"id":"UC123","snippet":{"title":"Mi taller","customUrl":"@mitaller",
                "thumbnails":{"default":{"url":"https://yt3.example/d.jpg"},"medium":{"url":"https://yt3.example/m.jpg"}}}}]}"""
            )
        )
        val channels = api.myChannels("t")
        assertEquals(1, channels.size)
        assertEquals("UC123", channels[0].id)
        assertEquals("Mi taller", channels[0].title)
        assertEquals("https://yt3.example/m.jpg", channels[0].thumbnailUrl)
        assertTrue(server.takeRequest().path!!.contains("mine=true"))
    }

    @Test fun channelUploadsListing() = runTest {
        server.enqueue(MockResponse().setBody(
            """{"items":[{"id":"UC123","contentDetails":{"relatedPlaylists":{"uploads":"UU123"}}}]}"""))
        server.enqueue(MockResponse().setBody(
            """{"nextPageToken":"P2","items":[
              {"snippet":{"title":"Mesa de roble","videoOwnerChannelId":"UC123",
                 "thumbnails":{"default":{"url":"d.jpg"},"high":{"url":"h.jpg"}},"publishedAt":"2026-01-02T10:00:00Z"},
               "contentDetails":{"videoId":"abc123XYZ00","videoPublishedAt":"2026-01-01T09:00:00Z"},
               "status":{"privacyStatus":"public"}}]}"""))
        assertEquals("UC123" to "UU123", api.uploadsPlaylist("t"))
        val page = api.channelVideos("t", "UU123", null)
        assertEquals("P2", page.nextPageToken)
        val v = page.items.single()
        assertEquals("abc123XYZ00", v.id)
        assertEquals("Mesa de roble", v.title)
        assertEquals("h.jpg", v.thumbnailUrl)
        assertEquals("public", v.privacyStatus)
        assertEquals("2026-01-01T09:00:00Z", v.publishedAt)
        assertTrue(server.takeRequest().path!!.contains("part=contentDetails&mine=true"))
        assertTrue(server.takeRequest().path!!.contains("playlistId=UU123"))
    }

    @Test fun errorClassification() {
        assertEquals(YouTubeApiException.Kind.AUTH, YouTubeApiException(401, null, null).kind)
        assertEquals(YouTubeApiException.Kind.CONFIG, YouTubeApiException(403, "accessNotConfigured", null).kind)
        assertEquals(YouTubeApiException.Kind.NO_CHANNEL, YouTubeApiException(401 + 2, "youtubeSignupRequired", null).kind)
        assertEquals(YouTubeApiException.Kind.QUOTA, YouTubeApiException(400, "uploadLimitExceeded", null).kind)
        assertEquals(YouTubeApiException.Kind.TRANSIENT, YouTubeApiException(500, null, null).kind)
        assertEquals(YouTubeApiException.Kind.OTHER, YouTubeApiException(400, "invalidTitle", "bad").kind)
    }
}
