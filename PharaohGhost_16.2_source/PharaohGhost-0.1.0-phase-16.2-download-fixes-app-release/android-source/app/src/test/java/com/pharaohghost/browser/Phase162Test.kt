package com.pharaohghost.browser

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import com.pharaohghost.browser.core.DEFAULT_THEME_ID
import com.pharaohghost.browser.core.DownloadControl
import com.pharaohghost.browser.core.DownloadSpec
import com.pharaohghost.browser.core.HttpDownloader
import com.pharaohghost.browser.core.OnboardingChoices
import com.pharaohghost.browser.core.assessDownload
import com.pharaohghost.browser.core.correctedDownloadFileName
import com.pharaohghost.browser.core.initialStoreThemeId
import com.pharaohghost.browser.core.recommendedOnboardingChoices
import com.pharaohghost.browser.core.sha256Hex
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Phase 16.2 regressions from the owner's device:
 * 1) "HTTP 403: probe failed" — a CDN refusing the Range probe must
 *    fall back to a plain GET and complete.
 * 2) An APK named ".bin" must be recognised by mime/signature and
 *    renamed ".apk"; a genuine .bin and a real .apk stay untouched.
 * 3) Pirate Phantom defaults on a fresh install only, and the
 *    welcome theme step pre-selects it as recommended.
 */
class Phase162LogicTest {

    private fun payload(size: Int): ByteArray =
        ByteArray(size) { i -> ((i * 17 + 3) % 251).toByte() }

    /** Fake connection: 403 on any Range request, 200 on plain GET. */
    private inner class RangeRefusingConnection(
        url: URL,
        private val bytes: ByteArray,
        private val seenRanges: MutableList<String?>,
    ) : HttpURLConnection(url) {
        private val headers = mutableMapOf<String, String>()
        override fun setRequestProperty(key: String, value: String) {
            headers[key.lowercase()] = value
        }
        override fun getResponseCode(): Int {
            seenRanges.add(headers["range"])
            responseCode = if (headers.containsKey("range")) 403 else 200
            return responseCode
        }
        override fun getHeaderField(name: String?): String? =
            if (name.equals("Content-Type", ignoreCase = true)) {
                "application/octet-stream"
            } else {
                null
            }
        override fun getContentType(): String = "application/octet-stream"
        override fun getContentLengthLong(): Long =
            if (headers.containsKey("range")) -1L else bytes.size.toLong()
        override fun getInputStream(): InputStream {
            if (headers.containsKey("range")) {
                throw java.io.IOException("HTTP 403")
            }
            return ByteArrayInputStream(bytes)
        }
        override fun disconnect() {}
        override fun usingProxy(): Boolean = false
        override fun connect() {}
    }

    @Test fun probe403FallsBackToPlainGetAndCompletes() {
        val dir = Files.createTempDirectory("pg162").toFile()
        try {
            val bytes = payload(400_000)
            val seenRanges = mutableListOf<String?>()
            val part = File(dir, "niagara.part")
            val outcome = HttpDownloader.download(
                DownloadSpec(
                    url = "http://127.0.0.1:18081/niagara",
                    fileName = "Niagara Launcher v1.bin",
                ),
                part, DownloadControl(), { _, _, _ -> },
                sleeper = {},
                opener = { RangeRefusingConnection(it, bytes, seenRanges) },
            )
            assertEquals(bytes.size.toLong(), outcome.totalBytes)
            assertEquals(sha256Hex(bytes), outcome.sha256)
            assertTrue(part.readBytes().contentEquals(bytes))
            // First the refused probe, then a plain GET with no Range.
            assertEquals("bytes=0-0", seenRanges.first())
            assertNull(seenRanges.last())
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun zipFile(dir: File, name: String, entries: List<String>): File {
        val file = File(dir, name)
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { entry ->
                zip.putNextEntry(ZipEntry(entry))
                zip.write(payload(128))
                zip.closeEntry()
            }
        }
        return file
    }

    @Test fun apkContentNamedBinBecomesApk() {
        val dir = Files.createTempDirectory("pg162apk").toFile()
        try {
            val apk = zipFile(
                dir, "download.part",
                listOf("AndroidManifest.xml", "classes.dex"),
            )
            assertEquals(
                "Niagara Launcher v1.apk",
                correctedDownloadFileName(
                    "Niagara Launcher v1.bin",
                    "application/octet-stream", apk,
                ),
            )
            // Mime alone (before download) also names it .apk.
            assertEquals(
                "Niagara Launcher v1.apk",
                correctedDownloadFileName(
                    "Niagara Launcher v1.bin",
                    "application/vnd.android.package-archive",
                ),
            )
            assertEquals(
                "Niagara Launcher v1.apk",
                assessDownload(
                    "https://example.com/get?id=1",
                    "application/vnd.android.package-archive",
                    17_500_000,
                    "Niagara Launcher v1.bin",
                ).fileName,
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun genuineBinAndRealApkAndKnownNamesStay() {
        val dir = Files.createTempDirectory("pg162bin").toFile()
        try {
            val realBin = File(dir, "firmware.part").apply {
                writeBytes(payload(2048))
            }
            assertEquals(
                "firmware.bin",
                correctedDownloadFileName(
                    "firmware.bin", "application/octet-stream", realBin,
                ),
            )
            val apk = zipFile(dir, "app.part", listOf("AndroidManifest.xml"))
            assertEquals(
                "app.apk",
                correctedDownloadFileName("app.apk", "application/octet-stream", apk),
            )
            // A known extension is never renamed by content.
            assertEquals(
                "archive.zip",
                correctedDownloadFileName("archive.zip", null, apk),
            )
            // Clear signatures still correct an unknown name.
            val pdf = File(dir, "doc.part").apply {
                writeBytes("%PDF-1.7 rest".toByteArray())
            }
            assertEquals(
                "doc.pdf",
                correctedDownloadFileName("doc.bin", null, pdf),
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun pirateDefaultsOnFreshInstallOnly() {
        // Fresh install: nothing saved, welcome not done.
        assertEquals(DEFAULT_THEME_ID, initialStoreThemeId(null, false))
        // Existing install updating: saved theme wins, none stays none.
        assertEquals(
            "moon-ronin", initialStoreThemeId("moon-ronin", true),
        )
        assertNull(initialStoreThemeId(null, true))
        // Recommended welcome path applies Pirate Phantom.
        assertEquals(
            DEFAULT_THEME_ID,
            recommendedOnboardingChoices(arabic = true).themeId,
        )
        assertEquals(DEFAULT_THEME_ID, OnboardingChoices().themeId)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Phase162UiTest {

    @get:Rule val composeRule = createComposeRule()

    @Test fun welcomeThemeStepPreselectsPirateAndSkipAppliesIt() {
        var finished: OnboardingChoices? = null
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme {
                    OnboardingSheet(
                        arabic = true,
                        protectionOn = true,
                        historyRetentionDays = 0,
                        onLanguageChange = {},
                        onFinish = { finished = it },
                    )
                }
            }
        }
        composeRule.onNodeWithText("التالي").performScrollTo().performClick()
        composeRule.onNodeWithText("اختار الثيم بتاعك 👻")
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("شبح القراصنة · موصى به")
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("✓ شبح القراصنة · موصى به")
            .performScrollTo().assertIsDisplayed()
        // Choosing another card moves the selection mark.
        composeRule.onNodeWithContentDescription("رونين القمر")
            .performScrollTo().performClick()
        composeRule.onNodeWithText("✓ رونين القمر")
            .performScrollTo().assertIsDisplayed()
        // Skip still applies the recommended Pirate Phantom.
        composeRule.onNodeWithText("تخطي واستخدم الموصى به")
            .performScrollTo().performClick()
        assertEquals(DEFAULT_THEME_ID, finished?.themeId)
    }
}
