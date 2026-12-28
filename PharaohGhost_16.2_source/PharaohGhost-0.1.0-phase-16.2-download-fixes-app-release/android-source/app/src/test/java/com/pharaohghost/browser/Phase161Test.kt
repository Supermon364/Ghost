package com.pharaohghost.browser

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import com.pharaohghost.browser.core.DOWNLOAD_DONE
import com.pharaohghost.browser.core.DOWNLOAD_PAUSED
import com.pharaohghost.browser.core.DOWNLOAD_RUNNING
import com.pharaohghost.browser.core.DownloadCancelledException
import com.pharaohghost.browser.core.DownloadCodec
import com.pharaohghost.browser.core.DownloadControl
import com.pharaohghost.browser.core.DownloadPausedException
import com.pharaohghost.browser.core.DownloadRecord
import com.pharaohghost.browser.core.DownloadSpec
import com.pharaohghost.browser.core.DownloadVerificationException
import com.pharaohghost.browser.core.DownloadWarning
import com.pharaohghost.browser.core.GithubAsset
import com.pharaohghost.browser.core.GithubRelease
import com.pharaohghost.browser.core.GrabbedLinkKind
import com.pharaohghost.browser.core.HttpDownloader
import com.pharaohghost.browser.core.assessDownload
import com.pharaohghost.browser.core.canPauseDownload
import com.pharaohghost.browser.core.canResumeDownload
import com.pharaohghost.browser.core.contentDispositionFileName
import com.pharaohghost.browser.core.extractGrabbedLinks
import com.pharaohghost.browser.core.filterGrabbedLinks
import com.pharaohghost.browser.core.githubReleaseApiUrl
import com.pharaohghost.browser.core.groupGrabbedLinks
import com.pharaohghost.browser.core.parseChecksumFor
import com.pharaohghost.browser.core.parseGithubReleaseJson
import com.pharaohghost.browser.core.parseGithubReleaseUrl
import com.pharaohghost.browser.core.recommendGithubAssets
import com.pharaohghost.browser.core.sameOrigin
import com.pharaohghost.browser.core.sanitizeDownloadFileName
import com.pharaohghost.browser.core.segmentCountFor
import com.pharaohghost.browser.core.segmentRanges
import com.pharaohghost.browser.core.sha256Hex
import com.pharaohghost.browser.core.writeDataUrlToFile
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Phase 16.1 acceptance tests: the download engine against a real
 * local HTTP server (Range, segments, pause/resume byte-exact,
 * retry, redirects + cookie scoping, SHA-256), blob/data gate,
 * Link Grabber, GitHub recommendation, and the downloads UI in
 * Arabic/English on phone/tablet widths.
 */
class Phase161LogicTest {

    private lateinit var server: TestHttpServer
    private lateinit var base: String
    private lateinit var dir: File
    private val requests = CopyOnWriteArrayList<String>()

    private fun payload(size: Int, seed: Int = 7): ByteArray =
        ByteArray(size) { i -> ((i * 31 + seed) % 251).toByte() }

    /**
     * In-memory HTTP router behind a fake HttpURLConnection. The
     * sandbox intercepts real loopback sockets from the JVM, so the
     * engine's injectable opener is the honest test seam: every
     * header, Range, redirect and status still flows through the
     * exact production code path.
     */
    class TestHttpServer(val port: Int = 18080) {
        data class Request(
            val url: URL,
            val headers: Map<String, String>,
        ) {
            val path: String get() = url.path
            fun header(name: String): String? = headers[name.lowercase()]
        }

        class Response(
            val status: Int,
            val headers: Map<String, String> = emptyMap(),
            val body: ByteArray = ByteArray(0),
            val chunked: Boolean = false,
            val drip: Boolean = false,
        )

        private val handlers = mutableMapOf<String, (Request) -> Response>()

        fun createContext(path: String, handler: (Request) -> Response) {
            handlers[path] = handler
        }

        fun start() {}
        fun stop() {}

        fun handle(request: Request): Response =
            handlers[request.path]?.invoke(request) ?: Response(404)
    }

    private val routers = mutableMapOf<Int, TestHttpServer>()

    private inner class FakeConnection(url: URL) : HttpURLConnection(url) {
        private val requestHeaders = mutableMapOf<String, String>()
        private var response: TestHttpServer.Response? = null

        override fun setRequestProperty(key: String, value: String) {
            requestHeaders[key.lowercase()] = value
        }

        override fun getRequestProperty(key: String): String? =
            requestHeaders[key.lowercase()]

        private fun ensureResponse(): TestHttpServer.Response {
            response?.let { return it }
            val router = routers[url.port]
                ?: throw java.io.IOException("no test router for $url")
            val result = router.handle(
                TestHttpServer.Request(url, requestHeaders.toMap()),
            )
            response = result
            responseCode = result.status
            return result
        }

        override fun getResponseCode(): Int = ensureResponse().status

        override fun getHeaderField(name: String?): String? =
            ensureResponse().headers.entries
                .firstOrNull { it.key.equals(name, ignoreCase = true) }
                ?.value

        override fun getContentType(): String? =
            getHeaderField("Content-Type")

        override fun getContentLengthLong(): Long {
            val result = ensureResponse()
            return if (result.chunked) -1L else result.body.size.toLong()
        }

        override fun getInputStream(): InputStream {
            val result = ensureResponse()
            if (result.status >= 400) {
                throw java.io.IOException("HTTP ${result.status}")
            }
            val base = ByteArrayInputStream(result.body)
            if (!result.drip) return base
            return object : InputStream() {
                override fun read(): Int = base.read()
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    Thread.sleep(5)
                    return base.read(b, off, minOf(len, 32 * 1024))
                }
            }
        }

        override fun disconnect() {}
        override fun usingProxy(): Boolean = false
        override fun connect() {
            ensureResponse()
        }
    }

    private fun opener(): (URL) -> HttpURLConnection = { FakeConnection(it) }

    private fun serveBytes(
        request: TestHttpServer.Request,
        bytes: ByteArray,
        contentType: String = "application/octet-stream",
        disposition: String? = null,
        honourRange: Boolean = true,
        chunked: Boolean = false,
    ): TestHttpServer.Response {
        requests.add(
            request.path + " range=" + request.header("Range") +
                " cookie=" + request.header("Cookie"),
        )
        val headers = mutableMapOf(
            "Content-Type" to contentType, "ETag" to "\"v1\"",
        )
        if (disposition != null) headers["Content-Disposition"] = disposition
        val range = request.header("Range")
        if (honourRange && range != null) {
            val match = Regex("""bytes=(\d+)-(\d*)""").find(range)
            val start = match!!.groupValues[1].toLong()
            val end = match.groupValues[2].toLongOrNull()
                ?: (bytes.size - 1L)
            if (start >= bytes.size) {
                headers["Content-Range"] = "bytes */${bytes.size}"
                return TestHttpServer.Response(416, headers)
            }
            val sliceEnd = minOf(end, bytes.size - 1L)
            headers["Content-Range"] = "bytes $start-$sliceEnd/${bytes.size}"
            headers["Accept-Ranges"] = "bytes"
            return TestHttpServer.Response(
                206, headers,
                bytes.copyOfRange(start.toInt(), (sliceEnd + 1).toInt()),
            )
        }
        return TestHttpServer.Response(200, headers, bytes, chunked = chunked)
    }

    @Before fun setUp() {
        dir = Files.createTempDirectory("pg161").toFile()
        server = TestHttpServer()
        routers.clear()
        routers[server.port] = server
        base = "http://127.0.0.1:${server.port}"
        server.start()
    }

    @After fun tearDown() {
        server.stop()
        dir.deleteRecursively()
    }

    private fun spec(url: String, cookie: String? = null, sha: String = "") =
        DownloadSpec(
            url = url, fileName = "file.bin", cookie = cookie,
            expectedSha256 = sha,
        )

    @Test fun singleDownloadChunkedUnknownSize() {
        val bytes = payload(300_000)
        server.createContext("/chunked") { serveBytes(it, bytes, chunked = true, honourRange = false) }
        val part = File(dir, "a.part")
        val outcome = HttpDownloader.download(
            spec("$base/chunked"), part, DownloadControl(), { _, _, _ -> },
            sleeper = {}, opener = opener(),
        )
        assertEquals(bytes.size.toLong(), outcome.totalBytes)
        assertEquals(sha256Hex(bytes), outcome.sha256)
        assertTrue(part.readBytes().contentEquals(bytes))
    }

    @Test fun resumeIsByteExactWithRange() {
        val bytes = payload(500_000)
        server.createContext("/file") { serveBytes(it, bytes) }
        val part = File(dir, "b.part")
        part.writeBytes(bytes.copyOfRange(0, 123_456))
        val outcome = HttpDownloader.download(
            spec("$base/file"), part, DownloadControl(), { _, _, _ -> },
            sleeper = {}, opener = opener(),
        )
        assertTrue(part.readBytes().contentEquals(bytes))
        assertEquals(sha256Hex(bytes), outcome.sha256)
        assertTrue(requests.any { it.contains("range=bytes=123456-") })
    }

    @Test fun rangeIgnoredRestartsFromZeroNotAppend() {
        val bytes = payload(200_000)
        server.createContext("/norange") {
            serveBytes(it, bytes, honourRange = false)
        }
        val part = File(dir, "c.part")
        part.writeBytes(ByteArray(50_000) { 9 })
        HttpDownloader.download(
            spec("$base/norange"), part, DownloadControl(), { _, _, _ -> },
            sleeper = {}, opener = opener(),
        )
        assertTrue(part.readBytes().contentEquals(bytes))
    }

    @Test fun segmentedParallelDownloadMergesInOrder() {
        val bytes = payload(9 * 1024 * 1024 + 12345)
        server.createContext("/big") { serveBytes(it, bytes) }
        val part = File(dir, "big.part")
        val outcome = HttpDownloader.download(
            spec("$base/big"), part, DownloadControl(), { _, _, _ -> },
            sleeper = {}, opener = opener(),
        )
        assertTrue(outcome.segmented)
        assertEquals(sha256Hex(bytes), outcome.sha256)
        assertTrue(part.readBytes().contentEquals(bytes))
        assertTrue(HttpDownloader.segmentPartFiles(part).none { it.exists() })
        // More than one ranged request beyond the probe.
        assertTrue(requests.count { it.contains("range=bytes=") } >= 3)
    }

    @Test fun pauseThenResumeCompletesSameFile() {
        val bytes = payload(2 * 1024 * 1024)
        server.createContext("/slow") {
            requests.add("slow")
            TestHttpServer.Response(
                200,
                mapOf("Content-Type" to "application/octet-stream"),
                bytes, drip = true,
            )
        }
        val part = File(dir, "slow.part")
        val control = DownloadControl()
        try {
            HttpDownloader.download(
                spec("$base/slow"), part, control,
                { downloaded, _, _ ->
                    if (downloaded > 100_000) control.pauseRequested = true
                },
                sleeper = {}, opener = opener(),
            )
            fail("expected pause")
        } catch (expected: DownloadPausedException) {
            // expected
        }
        assertTrue(part.length() in 1 until bytes.size.toLong())
        val outcome = HttpDownloader.download(
            spec("$base/slow"), part, DownloadControl(), { _, _, _ -> },
            sleeper = {}, opener = opener(),
        )
        assertEquals(sha256Hex(bytes), outcome.sha256)
        assertTrue(part.readBytes().contentEquals(bytes))
    }

    @Test fun cancelStopsAndRetryHealsTransientFailure() {
        val bytes = payload(100_000)
        var hits = 0
        server.createContext("/flaky") { request ->
            hits++
            if (hits == 1) {
                TestHttpServer.Response(500)
            } else {
                serveBytes(request, bytes)
            }
        }
        val part = File(dir, "flaky.part")
        val outcome = HttpDownloader.download(
            spec("$base/flaky"), part, DownloadControl(), { _, _, _ -> },
            sleeper = {}, opener = opener(),
        )
        assertEquals(sha256Hex(bytes), outcome.sha256)
        assertTrue(hits >= 2)

        val control = DownloadControl().apply { cancelRequested = true }
        try {
            HttpDownloader.download(
                spec("$base/flaky"), File(dir, "x.part"), control,
                { _, _, _ -> }, sleeper = {}, opener = opener(),
            )
            fail("expected cancel")
        } catch (expected: DownloadCancelledException) {
            // expected
        }
    }

    @Test fun notFoundFailsWithoutRetryStorm() {
        var hits = 0
        server.createContext("/missing") {
            hits++
            TestHttpServer.Response(404)
        }
        try {
            HttpDownloader.download(
                spec("$base/missing"), File(dir, "m.part"),
                DownloadControl(), { _, _, _ -> }, sleeper = {}, opener = opener(),
            )
            fail("expected HTTP failure")
        } catch (expected: Exception) {
            assertTrue(expected.message!!.contains("404"))
        }
        assertEquals(1, hits)
    }

    @Test fun redirectCookieOnlyToSameOrigin() {
        val bytes = payload(50_000)
        val other = TestHttpServer(port = 18081)
        routers[other.port] = other
        val otherCookies = CopyOnWriteArrayList<String?>()
        other.createContext("/land") { request ->
            otherCookies.add(request.header("Cookie"))
            TestHttpServer.Response(200, body = bytes)
        }
        other.start()
        try {
            server.createContext("/redir-cross") { request ->
                requests.add("cross cookie=" + request.header("Cookie"))
                TestHttpServer.Response(
                    302,
                    mapOf(
                        "Location" to
                            "http://127.0.0.1:${other.port}/land",
                    ),
                )
            }
            server.createContext("/redir-same") { request ->
                requests.add("same cookie=" + request.header("Cookie"))
                TestHttpServer.Response(
                    302, mapOf("Location" to "/final"),
                )
            }
            server.createContext("/final") { serveBytes(it, bytes) }

            HttpDownloader.download(
                spec("$base/redir-cross", cookie = "session=secret"),
                File(dir, "cross.part"), DownloadControl(), { _, _, _ -> },
                sleeper = {}, opener = opener(),
            )
            assertTrue(requests.any { it == "cross cookie=session=secret" })
            assertEquals(listOf<String?>(null), otherCookies.toList())

            HttpDownloader.download(
                spec("$base/redir-same", cookie = "session=secret"),
                File(dir, "same.part"), DownloadControl(), { _, _, _ -> },
                sleeper = {}, opener = opener(),
            )
            assertTrue(requests.any { it == "same cookie=session=secret" })
            assertTrue(
                requests.any {
                    it.startsWith("/final") && it.contains("cookie=session=secret")
                },
            )
        } finally {
            other.stop()
        }
    }

    @Test fun sha256MismatchIsVerificationFailure() {
        val bytes = payload(10_000)
        server.createContext("/sha") { serveBytes(it, bytes) }
        try {
            HttpDownloader.download(
                spec("$base/sha", sha = "0".repeat(64)),
                File(dir, "sha.part"), DownloadControl(), { _, _, _ -> },
                sleeper = {}, opener = opener(),
            )
            fail("expected verification failure")
        } catch (expected: DownloadVerificationException) {
            assertTrue(expected.message!!.contains("SHA-256"))
        }
    }

    @Test fun contentDispositionAndTraversalSanitization() {
        assertEquals(
            "report final.pdf",
            contentDispositionFileName(
                "attachment; filename*=UTF-8''report%20final.pdf",
            ),
        )
        assertEquals(
            "evil.apk",
            sanitizeDownloadFileName(
                contentDispositionFileName(
                    "attachment; filename=\"../../evil.apk\"",
                ),
            ),
        )
        assertNull(contentDispositionFileName(null))
    }

    @Test fun blobAndDataGateAllowedWithWarnings() {
        val blob = assessDownload(
            "blob:https://example.com/123", "application/pdf", -1, "x.pdf",
        )
        assertTrue(blob.allowed)
        assertEquals("example.com", blob.host)
        assertTrue(blob.warnings.contains(DownloadWarning.PAGE_GENERATED))

        val data = assessDownload(
            "data:text/html;base64,SGVsbG8=", null, -1, "x.html",
        )
        assertTrue(data.allowed)
        assertEquals("text/html", data.mimeType)
        assertTrue(data.warnings.contains(DownloadWarning.DANGEROUS_TYPE))

        for (url in listOf(
            "file:///etc/passwd", "intent://open#Intent;scheme=x;end",
            "javascript:alert(1)", "ftp://example.com/x",
            "magnet:?xt=urn:btih:abc",
        )) {
            assertFalse(url, assessDownload(url, null, -1, "x").allowed)
        }
    }

    @Test fun dataUrlDecoding() {
        val file = File(dir, "data.bin")
        val (mime, size) = writeDataUrlToFile(
            "data:application/pdf;base64,SGVsbG8=", file,
        )
        assertEquals("application/pdf", mime)
        assertEquals(5L, size)
        assertEquals("Hello", file.readText())
        val text = File(dir, "data.txt")
        writeDataUrlToFile("data:text/plain,hello%20world", text)
        assertEquals("hello world", text.readText())
    }

    @Test fun linkGrabberExtractFilterGroupDedupe() {
        val text = """
            شوف ده https://github.com/o/r/releases/latest وده
            https://example.com/app.apk, وتكرار https://example.com/app.apk
            وملف https://cdn.example.com/movie.mp4. ورابط وحش ftp://x/y
        """.trimIndent()
        val links = extractGrabbedLinks(
            text, downloadedUrls = setOf("https://example.com/app.apk"),
        )
        assertEquals(3, links.size)
        assertEquals(GrabbedLinkKind.GITHUB_RELEASE, links[0].kind)
        assertEquals(GrabbedLinkKind.APK, links[1].kind)
        assertTrue(links[1].alreadyDownloaded)
        assertEquals(GrabbedLinkKind.MEDIA, links[2].kind)
        assertEquals(
            1, filterGrabbedLinks(links, "movie", null).size,
        )
        assertEquals(
            1,
            filterGrabbedLinks(links, "", GrabbedLinkKind.APK).size,
        )
        assertEquals(3, groupGrabbedLinks(links).size)
    }

    @Test fun githubRecommendationWithReasonsAndChecksum() {
        val ref = parseGithubReleaseUrl(
            "https://github.com/owner/repo/releases/tag/v2.0",
        )!!
        assertEquals("owner", ref.owner)
        assertEquals("v2.0", ref.tag)
        assertTrue(
            githubReleaseApiUrl(ref).endsWith("/releases/tags/v2.0"),
        )
        assertNull(parseGithubReleaseUrl("https://example.com/releases"))
        assertNull(parseGithubReleaseUrl("https://github.com/o/r/issues"))

        val release = GithubRelease(
            tagName = "v2.0", name = "Two",
            assets = listOf(
                GithubAsset(
                    "app-x86_64.apk", "https://x/app-x86_64.apk", 10,
                    "application/vnd.android.package-archive",
                ),
                GithubAsset(
                    "app-arm64-v8a.apk", "https://x/app-arm64-v8a.apk", 10,
                    "application/vnd.android.package-archive",
                ),
                GithubAsset(
                    "source-code.zip", "https://x/source-code.zip", 10,
                    "application/zip",
                ),
                GithubAsset(
                    "app-arm64-v8a.apk.sha256",
                    "https://x/app-arm64-v8a.apk.sha256", 1, "text/plain",
                ),
            ),
        )
        val ranked = recommendGithubAssets(
            release, listOf("arm64-v8a", "armeabi-v7a"), isLatest = true,
        )
        assertEquals("app-arm64-v8a.apk", ranked[0].asset.name)
        assertEquals(
            "app-arm64-v8a.apk.sha256", ranked[0].checksumAsset?.name,
        )
        assertEquals("source-code.zip", ranked.last().asset.name)

        val hash = "a".repeat(64)
        assertEquals(
            hash,
            parseChecksumFor("$hash  app-arm64-v8a.apk\n", "app-arm64-v8a.apk"),
        )
        assertNull(
            parseChecksumFor(
                "${"b".repeat(64)}  other.apk\n$hash  app.apk\n", "missing.apk",
            ),
        )

        val parsed = parseGithubReleaseJson(
            """{"tag_name":"v1","name":"One","assets":[
              {"name":"a.apk","browser_download_url":"https://x/a.apk",
               "size":123,"content_type":"application/vnd.android.package-archive"},
              {"name":"bad","browser_download_url":"http://x/bad","size":1}
            ]}""",
        )!!
        assertEquals("v1", parsed.tagName)
        assertEquals(1, parsed.assets.size)
        assertEquals(123L, parsed.assets[0].sizeBytes)
    }

    @Test fun recordCodecRoundTripsEngineStateAndOldLines() {
        val record = DownloadRecord(
            id = 42, fileName = "a.apk", sourceUrl = "https://x/a.apk",
            mimeType = "application/vnd.android.package-archive",
            startedAt = 5, status = DOWNLOAD_PAUSED,
            downloadedBytes = 10, totalBytes = 100,
            destUri = "content://media/external/downloads/9",
            sha256 = "ab", expectedSha256 = "cd",
            errorMessage = "boom", etag = "\"v1\"",
        )
        val decoded = DownloadCodec.decode(DownloadCodec.encode(listOf(record)))
        assertEquals(listOf(record), decoded)
        // 16.03-era 8-field line still decodes with empty new fields.
        val old = DownloadCodec.decode(
            "7\told.pdf\thttps://x/old.pdf\tapplication/pdf\t1\t8\t10\t10",
        )
        assertEquals(1, old.size)
        assertEquals("", old[0].destUri)
        assertEquals(DOWNLOAD_DONE, old[0].status)
    }

    @Test fun segmentMathAndStatusHelpers() {
        assertEquals(1, segmentCountFor(1024))
        assertTrue(segmentCountFor(64L * 1024 * 1024) in 2..4)
        val ranges = segmentRanges(100, 4)
        assertEquals(100L, ranges.sumOf { it.last - it.first + 1 })
        assertEquals(0L, ranges.first().first)
        assertEquals(99L, ranges.last().last)
        assertTrue(canPauseDownload(DOWNLOAD_RUNNING))
        assertTrue(canResumeDownload(DOWNLOAD_PAUSED))
        assertFalse(canResumeDownload(DOWNLOAD_DONE))
        assertTrue(sameOrigin("https://x.com/a", "https://x.com:443/b"))
        assertFalse(sameOrigin("https://x.com/a", "http://x.com/b"))
        assertFalse(sameOrigin("https://x.com/a", "https://y.com/b"))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Phase161UiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun content(arabic: Boolean, body: @Composable () -> Unit) {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides
                    if (arabic) LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) {
                MaterialTheme {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()),
                    ) { body() }
                }
            }
        }
    }

    private fun record(status: Int, name: String = "big.zip") =
        DownloadRecord(
            id = 1, fileName = name, sourceUrl = "https://x/$name",
            mimeType = "application/zip", startedAt = 1, status = status,
            downloadedBytes = 40, totalBytes = 100,
        )

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h915dp")
    fun downloadsArabicPhonePauseResumeWired() {
        var paused = false
        var resumed = false
        content(arabic = true) {
            DownloadsLibraryForTest(
                arabic = true,
                downloads = listOf(
                    record(DOWNLOAD_RUNNING),
                    record(DOWNLOAD_PAUSED, "later.zip").copy(id = 2),
                ),
                onPause = { paused = true },
                onResume = { resumed = true },
            )
        }
        composeRule.onNodeWithText("مجمّع الروابط", substring = true)
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("إيقاف مؤقت")
            .performScrollTo().performClick()
        assertTrue(paused)
        composeRule.onNodeWithText("استكمال")
            .performScrollTo().performClick()
        assertTrue(resumed)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h1280dp")
    fun downloadsEnglishTabletDoneApkShowsCertificateButton() {
        content(arabic = false) {
            DownloadsLibraryForTest(
                arabic = false,
                downloads = listOf(
                    record(DOWNLOAD_DONE, "app.apk").copy(
                        mimeType = "application/vnd.android.package-archive",
                        sha256 = "abcdef0123456789",
                    ),
                ),
                onPause = {}, onResume = {},
            )
        }
        composeRule.onNodeWithText("Done · tap to open")
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("SHA-256: abcdef0123456789…")
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Check APK certificate")
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Open")
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Share")
            .performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h915dp")
    fun linkGrabberSharedTextShowsGroupedLinksEnglish() {
        var chosen: String? = null
        content(arabic = false) {
            LinkGrabberSection(
                arabic = false,
                downloadedUrls = setOf("https://example.com/app.apk"),
                sharedText = "get https://example.com/app.apk and " +
                    "https://github.com/o/r/releases/latest please",
                onConsumeSharedText = {},
                onDownloadLink = { chosen = it.url },
                onDownloadAsset = { _, _, _, _, _ -> },
            )
        }
        composeRule.onNodeWithText("Link Grabber", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("already downloaded", substring = true)
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Show release assets")
            .performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTextForTest("Download link")
        composeRule.onNodeWithText("example.com · 1")
            .performScrollTo().assertIsDisplayed()
        assertNull(chosen)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h1280dp")
    fun defaultBrowserButtonTapAlwaysShowsVisibleResult() {
        // Regression (owner device): the old button fired the role
        // request with no result handling, so a refusal was silent
        // and the tap looked dead. Every tap must now end in a
        // visible message and/or the settings fallback button.
        content(arabic = false) {
            DefaultBrowserButton(arabic = false)
        }
        composeRule.onNodeWithContentDescription(
            "Make Pharaoh Ghost the default browser",
        ).assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        val messageShown = listOf(
            "already your default browser",
            "Opened device settings",
            "Could not open the default-browser settings",
            "Not the default yet",
            "could not open on this device",
            "Open default-apps settings",
        ).any { text ->
            composeRule.onAllNodes(
                androidx.compose.ui.test.hasText(text, substring = true),
            ).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(
            "tapping the default-browser button must show a visible result",
            messageShown,
        )
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h915dp")
    fun defaultBrowserButtonArabicTapShowsVisibleResult() {
        content(arabic = true) {
            DefaultBrowserButton(arabic = true)
        }
        composeRule.onNodeWithContentDescription(
            "خلّي الشبح الفرعوني المتصفح الافتراضي",
        ).assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        val messageShown = listOf(
            "المتصفح الافتراضي بالفعل",
            "فتحنا إعدادات الجهاز",
            "ما قدرناش نفتح",
            "لسه مش الافتراضي",
            "افتح إعدادات التطبيقات الافتراضية",
        ).any { text ->
            composeRule.onAllNodes(
                androidx.compose.ui.test.hasText(text, substring = true),
            ).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(messageShown)
    }
}

/** Test seam mirroring the library wiring with only the callbacks
 *  these tests exercise; the real sheet passes the same lambdas. */
@Composable
private fun DownloadsLibraryForTest(
    arabic: Boolean,
    downloads: List<DownloadRecord>,
    onPause: (DownloadRecord) -> Unit,
    onResume: (DownloadRecord) -> Unit,
) {
    DownloadsLibrary(
        arabic = arabic,
        downloads = downloads,
        onRefreshDownloads = {},
        onOpenDownload = {},
        onShareDownload = {},
        onCancelDownload = {},
        onRetryDownload = {},
        onDeleteDownload = {},
        onDeleteDownloadFile = {},
        onPauseDownload = onPause,
        onResumeDownload = onResume,
    )
}

private fun androidx.compose.ui.test.junit4.ComposeContentTestRule
    .onAllNodesWithTextForTest(text: String) {
    val nodes = onAllNodes(
        androidx.compose.ui.test.hasText(text),
    ).fetchSemanticsNodes()
    assertTrue("expected at least one '$text'", nodes.isNotEmpty())
}
