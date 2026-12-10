package com.recopilavideos.app

import com.recopilavideos.app.update.UpdateChecker
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test fun versionComparison() {
        assertTrue(UpdateChecker.isNewer("1.0.1", "1.0.0"))
        assertTrue(UpdateChecker.isNewer("v1.1.0", "1.0.9"))
        assertTrue(UpdateChecker.isNewer("2.0", "1.9.9"))
        assertTrue(UpdateChecker.isNewer("1.10.0", "1.9.0"))
        assertFalse(UpdateChecker.isNewer("1.0.0", "1.0.0"))
        assertFalse(UpdateChecker.isNewer("0.9.9", "1.0.0"))
    }

    private val release = """{"tag_name":"v1.2.0","name":"RecopilaVideos 1.2.0","body":"- Novedad",
        "draft":false,"prerelease":false,"html_url":"https://github.com/u/RecopilaVideos/releases/tag/v1.2.0",
        "assets":[{"name":"notas.txt","browser_download_url":"https://x/notas.txt","size":10},
        {"name":"RecopilaVideos.apk","browser_download_url":"https://x/RecopilaVideos.apk","size":2400000}]}"""

    @Test fun readsLatestReleaseFromGitHub() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody(release))
        server.start()
        val checker = UpdateChecker(OkHttpClient(), repo = "u/RecopilaVideos", apiBase = server.url("").toString().trimEnd('/'))
        val r = checker.latest()!!
        assertEquals("1.2.0", r.version)
        assertEquals("https://x/RecopilaVideos.apk", r.apkUrl)
        assertEquals(2400000L, r.apkSize)
        assertEquals("- Novedad", r.notes)
        assertEquals("/repos/u/RecopilaVideos/releases/latest", server.takeRequest().path)
        server.shutdown()
    }

    @Test fun noReleaseOrNoApk() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(404))
        server.start()
        val checker = UpdateChecker(OkHttpClient(), repo = "u/r", apiBase = server.url("").toString().trimEnd('/'))
        assertNull(checker.latest())
        server.shutdown()
        assertNull(checker.parse("""{"tag_name":"v2.0.0","assets":[]}"""))
        assertNull(checker.parse(release.replace("\"prerelease\":false", "\"prerelease\":true")))
    }
}
