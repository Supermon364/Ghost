package com.pharaohghost.browser

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.pharaohghost.browser.core.BlockCounts
import com.pharaohghost.browser.core.BrowserTab
import com.pharaohghost.browser.core.DOWNLOAD_DONE
import com.pharaohghost.browser.core.DOWNLOAD_PAUSED
import com.pharaohghost.browser.core.DOWNLOAD_RUNNING
import com.pharaohghost.browser.core.DeviceClass
import com.pharaohghost.browser.core.DownloadRecord
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Roborazzi golden screenshots (owner-approved QA package,
 * 2026-12-25). Test-only; never in the APK.
 *
 * Goldens live in src/test/screenshots and are verified on every
 * run-tests.sh run (roborazzi.test.verify=true). Re-record ONLY
 * for an intentional, owner-approved design change:
 *   ROBORAZZI_RECORD=1 ./run-tests.sh
 * An unexpected diff fails the run; inspect the *_compare.png
 * Roborazzi writes next to the golden before touching anything.
 *
 * JVM rendering complements, never replaces, the owner's
 * real-device check (WebView, gestures, hardware).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GoldenScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun content(body: @Composable () -> Unit) {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Rtl,
            ) { MaterialTheme { body() } }
        }
    }

    private fun capture(name: String) {
        composeRule.onRoot()
            .captureRoboImage("src/test/screenshots/$name.png")
    }

    // Deterministic stand-in for a downloaded image theme: a night
    // gradient with moon and pyramids, drawn the same every run.
    private fun themeBitmap(): Bitmap {
        val bitmap = Bitmap.createBitmap(720, 1080, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val sky = Paint().apply {
            shader = LinearGradient(
                0f, 0f, 0f, 1080f,
                0xFF0B1D3A.toInt(), 0xFF3A2A5A.toInt(),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, 720f, 1080f, sky)
        val star = Paint().apply { color = 0xFFFFFFFF.toInt() }
        var seed = 42
        repeat(90) {
            seed = (seed * 1103515245 + 12345) and 0x7fffffff
            val x = (seed % 720).toFloat()
            seed = (seed * 1103515245 + 12345) and 0x7fffffff
            val y = (seed % 620).toFloat()
            canvas.drawCircle(x, y, 2.2f, star)
        }
        val moon = Paint().apply { color = 0xFFF6E7C1.toInt() }
        canvas.drawCircle(540f, 210f, 74f, moon)
        val sand = Paint().apply { color = 0xFF8A6A3B.toInt() }
        canvas.drawPath(Path().apply {
            moveTo(60f, 1080f); lineTo(330f, 700f); lineTo(600f, 1080f); close()
        }, sand)
        val sandDark = Paint().apply { color = 0xFF6E532C.toInt() }
        canvas.drawPath(Path().apply {
            moveTo(330f, 700f); lineTo(600f, 1080f); lineTo(330f, 1080f); close()
        }, sandDark)
        return bitmap
    }

    @Composable
    private fun home(tablet: Boolean, themed: Boolean) {
        Column(Modifier.fillMaxSize()) {
            if (tablet) {
                TabletTabStrip(
                    tabs = listOf(BrowserTab(1, "الرئيسية", "about:home")),
                    activeTabId = 1,
                    primary = Color(0xFF06424A),
                    onSelect = {},
                    onNewTab = {},
                    onCloseTab = {},
                    arabic = true,
                )
            }
            ToolbarRow(
                arabic = true,
                activeTab = BrowserTab(1, "الرئيسية", "about:home"),
                blockedCount = 0,
                primary = Color(0xFF06424A),
                onNavigate = {},
                onShield = {},
                onMenu = {},
                onHistory = {},
            )
            Box(Modifier.weight(1f)) {
                HomeScreen(
                    themeBitmap = if (themed) themeBitmap() else null,
                    arabic = true,
                )
            }
            if (!tablet) {
                PhoneTabBar(
                    tabs = listOf(BrowserTab(1, "الرئيسية", "about:home")),
                    activeTabId = 1,
                    arabic = true,
                    onSelect = {},
                    onNewTab = {},
                    onCloseTab = {},
                )
            }
        }
    }

    private fun assertEmptyHomeWithHistoryClock() {
        // Approved rule: home is empty ALWAYS, History clock in the
        // toolbar, no gold button, no cards/text over background.
        composeRule.onNodeWithText("هتروح فين النهاردة؟").assertDoesNotExist()
        composeRule.onNodeWithText("اختصاراتك").assertDoesNotExist()
        composeRule.onNodeWithText("وصول سريع").assertDoesNotExist()
        composeRule.onNodeWithText("ش").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("السجل").assertIsDisplayed()
        composeRule.onNodeWithText("ابحث في Google أو اكتب عنوان موقع")
            .assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h915dp-xhdpi")
    fun phoneHomeEmptyNoTheme() {
        content { home(tablet = false, themed = false) }
        assertEmptyHomeWithHistoryClock()
        capture("phone-home-empty-no-theme")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h915dp-xhdpi")
    fun phoneHomeEmptyWithTheme() {
        content { home(tablet = false, themed = true) }
        assertEmptyHomeWithHistoryClock()
        composeRule.onNodeWithContentDescription("خلفية الثيم")
            .assertIsDisplayed()
        capture("phone-home-empty-with-theme")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h1280dp-hdpi")
    fun tabletHomeEmptyNoTheme() {
        content { home(tablet = true, themed = false) }
        assertEmptyHomeWithHistoryClock()
        capture("tablet-home-empty-no-theme")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h1280dp-hdpi")
    fun tabletHomeEmptyWithTheme() {
        content { home(tablet = true, themed = true) }
        assertEmptyHomeWithHistoryClock()
        composeRule.onNodeWithContentDescription("خلفية الثيم")
            .assertIsDisplayed()
        capture("tablet-home-empty-with-theme")
    }

    @Composable
    private fun menu(tablet: Boolean) {
        // Colourful page behind the menu (16.02): the golden must
        // show the page colours untouched — no grey layer over it.
        Box(Modifier.fillMaxSize().background(Color(0xFF0E7C86))) {
            MenuSheet(
                arabic = true,
                bookmarked = false,
                onClose = {},
                tablet = tablet,
                onNewTab = {},
                onBookmark = {},
                onShare = {},
                onLibrary = {},
                onShield = {},
                onSync = {},
                onSettings = {},
            )
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h915dp-xhdpi")
    fun phoneSlimMenu() {
        content { menu(tablet = false) }
        composeRule.onNodeWithTag("phase16-slim-menu")
            .assertIsDisplayed()
            .assertWidthIsEqualTo(224.dp)
        composeRule.onNodeWithContentDescription("الرئيسية")
            .assertIsDisplayed()
        capture("phone-slim-menu")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h1280dp-hdpi")
    fun tabletSlimMenu() {
        content { menu(tablet = true) }
        composeRule.onNodeWithTag("phase16-slim-menu")
            .assertIsDisplayed()
            .assertWidthIsEqualTo(252.dp)
        capture("tablet-slim-menu")
    }

    @Composable
    private fun filterStore() {
        FilterStoreSheet(
            arabic = true,
            activeIds = setOf("pro-mini"),
            installedIds = setOf("pro-mini"),
            entries = mapOf("pro-mini" to 124273),
            // 2025-12-25 midday UTC: same calendar day in Cairo and
            // most zones, so the golden does not flip with timezone.
            updatedAt = mapOf("pro-mini" to 1766664000000L),
            downloading = emptyMap(),
            errors = emptyMap(),
            message = "",
            onClose = {},
            onToggleList = { _, _ -> },
            onSelectTier = {},
            onDownload = {},
            onRemove = {},
        )
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h915dp-xhdpi")
    fun phoneFilterStore() {
        content { filterStore() }
        composeRule.onNodeWithText("متجر قوائم الحجب").assertIsDisplayed()
        composeRule.onNodeWithText("EasyList").assertDoesNotExist()
        composeRule.onNodeWithText("تحديث الكل").assertDoesNotExist()
        capture("phone-filter-store")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h1280dp-hdpi")
    fun tabletFilterStore() {
        content { filterStore() }
        composeRule.onNodeWithText("متجر قوائم الحجب").assertIsDisplayed()
        composeRule.onNodeWithText("EasyList").assertDoesNotExist()
        composeRule.onNodeWithText("تحديث الكل").assertDoesNotExist()
        capture("tablet-filter-store")
    }

    @Composable
    private fun shield() {
        ShieldSheet(
            arabic = true,
            url = "https://www.example.com/account",
            blockedCount = 6,
            protectionOn = true,
            onClose = {},
            onToggleProtection = {},
            onSync = {},
            filterSummary = "Multi Pro mini · 124273 نطاق",
            counts = BlockCounts(hagezi = 3, tif = 2, builtIn = 1),
            activeListNames = "HaGeZi Pro mini",
        )
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h915dp-xhdpi")
    fun phoneShield() {
        content { shield() }
        composeRule.onNodeWithText("درع شبحو").assertIsDisplayed()
        capture("phone-shield")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h1280dp-hdpi")
    fun tabletShield() {
        content { shield() }
        composeRule.onNodeWithText("درع شبحو").assertIsDisplayed()
        capture("tablet-shield")
    }

    @Composable
    private fun settings(tablet: Boolean) {
        SettingsSheet(
            arabic = true,
            protectionOn = true,
            deviceClass = if (tablet) DeviceClass.TABLET else DeviceClass.PHONE,
            onClose = {},
            onToggleLanguage = {},
            onToggleProtection = {},
            onToggleDesign = {},
            onSync = {},
            onClearHistory = {},
        )
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h915dp-xhdpi")
    fun phoneSettings() {
        content { settings(tablet = false) }
        composeRule.onNodeWithText("المظهر وتصميم الهاتف").assertExists()
        capture("phone-settings")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h1280dp-hdpi")
    fun tabletSettings() {
        content { settings(tablet = true) }
        composeRule.onNodeWithText("المظهر وتصميم التابلت").assertExists()
        capture("tablet-settings")
    }

    // Phase 16.1 downloads UI (engine + Link Grabber), Arabic RTL.
    @Composable
    private fun downloads() {
        Column(
            Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            DownloadsLibrary(
                arabic = true,
                downloads = listOf(
                    DownloadRecord(
                        id = 1, fileName = "big-file.zip",
                        sourceUrl = "https://example.com/big-file.zip",
                        mimeType = "application/zip", startedAt = 1,
                        status = DOWNLOAD_RUNNING,
                        downloadedBytes = 40_000_000,
                        totalBytes = 100_000_000,
                    ),
                    DownloadRecord(
                        id = 2, fileName = "later.apk",
                        sourceUrl = "https://example.com/later.apk",
                        mimeType = "application/vnd.android.package-archive",
                        startedAt = 2, status = DOWNLOAD_PAUSED,
                        downloadedBytes = 5_000_000,
                        totalBytes = 20_000_000,
                    ),
                    DownloadRecord(
                        id = 3, fileName = "done.pdf",
                        sourceUrl = "https://example.com/done.pdf",
                        mimeType = "application/pdf", startedAt = 3,
                        status = DOWNLOAD_DONE,
                        downloadedBytes = 2_000_000,
                        totalBytes = 2_000_000,
                        sha256 = "abcdef0123456789",
                    ),
                ),
                onRefreshDownloads = {},
                onOpenDownload = {},
                onShareDownload = {},
                onCancelDownload = {},
                onRetryDownload = {},
                onDeleteDownload = {},
                onDeleteDownloadFile = {},
            )
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h915dp-xhdpi")
    fun phoneDownloads161() {
        content { downloads() }
        composeRule.onNodeWithText("مجمّع الروابط", substring = true)
            .assertExists()
        capture("phone-downloads-161")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h1280dp-hdpi")
    fun tabletDownloads161() {
        content { downloads() }
        composeRule.onNodeWithText("مجمّع الروابط", substring = true)
            .assertExists()
        capture("tablet-downloads-161")
    }

    // Phase 16.2 approved design: welcome theme step with Pirate
    // Phantom recommended/pre-selected (new goldens, recorded for
    // this intentional owner-approved change).
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h915dp-xhdpi")
    fun phoneWelcomeThemes162() {
        content {
            OnboardingSheet(
                arabic = true, protectionOn = true,
                historyRetentionDays = 0,
                onLanguageChange = {}, onFinish = {},
            )
        }
        composeRule.onNodeWithText("التالي").performScrollTo().performClick()
        composeRule.onNodeWithText("اختار الثيم بتاعك 👻").assertExists()
        capture("phone-welcome-themes-162")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h1280dp-hdpi")
    fun tabletWelcomeThemes162() {
        content {
            OnboardingSheet(
                arabic = true, protectionOn = true,
                historyRetentionDays = 0,
                onLanguageChange = {}, onFinish = {},
            )
        }
        composeRule.onNodeWithText("التالي").performScrollTo().performClick()
        composeRule.onNodeWithText("اختار الثيم بتاعك 👻").assertExists()
        capture("tablet-welcome-themes-162")
    }
}
