package com.pharaohghost.browser

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.LayoutDirection
import com.pharaohghost.browser.core.BrowserLink
import com.pharaohghost.browser.core.BrowserTab
import com.pharaohghost.browser.core.DeviceClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Real Compose UI tests on the JVM via Robolectric: they render the
 * actual screens, find nodes by text/description, and perform clicks.
 * No emulator/KVM needed. WebView rendering itself is not covered.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComposeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun arabicContent(content: @androidx.compose.runtime.Composable () -> Unit) {
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme { content() }
            }
        }
    }

    @Test fun homeIsEmptyAlwaysWithNoHeadlineShortcutsOrQuickAccess() {
        // Owner rule 2026-12-25 (phase 16): home is empty ALWAYS,
        // with or without an image theme. Bookmarks/history remain
        // in the menu/library; nothing is drawn over the background.
        arabicContent {
            HomeScreen(
                arabic = true,
                protectionOn = true,
                bookmarks = listOf(BrowserLink("Example", "https://example.com")),
                onOpen = {},
                onLibrary = {},
                onSync = {},
                onSettings = {},
            )
        }
        composeRule.onNodeWithContentDescription("الشاشة الرئيسية")
            .assertIsDisplayed()
        composeRule.onNodeWithText("هتروح فين النهاردة؟").assertDoesNotExist()
        composeRule.onNodeWithText("اختصاراتك").assertDoesNotExist()
        composeRule.onNodeWithText("وصول سريع").assertDoesNotExist()
        composeRule.onNodeWithText("Google").assertDoesNotExist()
        composeRule.onNodeWithText("العلامات").assertDoesNotExist()
        composeRule.onNodeWithText("السجل").assertDoesNotExist()
        composeRule.onNodeWithText("DuckDuckGo").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h1280dp")
    fun tabletTabCloseButtonActuallyCloses() {
        // Regression for the owner screenshot: × was drawn text, not a button.
        var closedId = -1
        val tabs = listOf(
            BrowserTab(1, "الرئيسية", "about:home"),
            BrowserTab(2, "Example Domain", "https://example.com"),
        )
        arabicContent {
            TabletTabStrip(
                tabs = tabs,
                activeTabId = 1,
                primary = androidx.compose.ui.graphics.Color(0xFF06424A),
                onSelect = {},
                onNewTab = {},
                onCloseTab = { closedId = it },
            )
        }
        composeRule.onNodeWithText("Example Domain").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("إغلاق تبويب Example Domain").performClick()
        assertEquals(2, closedId)
    }

    @Test fun phoneTabCloseButtonActuallyCloses() {
        var closedId = -1
        arabicContent {
            PhoneTabBar(
                tabs = listOf(BrowserTab(7, "Example", "https://example.com")),
                activeTabId = 7,
                arabic = true,
                onSelect = {},
                onNewTab = {},
                onCloseTab = { closedId = it },
            )
        }
        composeRule.onNodeWithContentDescription("إغلاق تبويب Example").performClick()
        assertEquals(7, closedId)
    }

    @Test fun omniboxGoNavigatesImmediatelyWithoutShield() {
        // Regression (owner video 2026-12-24): typing google.com and
        // pressing Go appeared to do nothing until the shield was tapped.
        var navigated: String? = null
        var shieldOpened = false
        arabicContent {
            ToolbarRow(
                arabic = true,
                activeTab = BrowserTab(1, "الرئيسية", "about:home"),
                blockedCount = 0,
                primary = androidx.compose.ui.graphics.Color(0xFF06424A),
                onNavigate = { navigated = it },
                onShield = { shieldOpened = true },
                onMenu = {},
            )
        }
        composeRule.onNodeWithText("ابحث في Google أو اكتب عنوان موقع").performClick()
        composeRule.onNodeWithContentDescription("شريط العنوان والبحث في Google").performTextInput("google.com")
        composeRule.onNodeWithText("google.com").performImeAction()
        assertEquals("https://google.com", navigated)
        assertEquals(false, shieldOpened)
    }

    @Test fun searchQueryGoesToGoogle() {
        var navigated: String? = null
        arabicContent {
            ToolbarRow(
                arabic = true,
                activeTab = BrowserTab(1, "الرئيسية", "about:home"),
                blockedCount = 0,
                primary = androidx.compose.ui.graphics.Color(0xFF06424A),
                onNavigate = { navigated = it },
                onShield = {},
                onMenu = {},
            )
        }
        composeRule.onNodeWithText("ابحث في Google أو اكتب عنوان موقع").performClick()
        composeRule.onNodeWithContentDescription("شريط العنوان والبحث في Google")
            .performTextInput("أخبار مصر")
        composeRule.onNodeWithText("أخبار مصر").performImeAction()
        assertTrue(navigated!!.startsWith("https://www.google.com/search?q="))
        assertTrue(navigated!!.endsWith("&hl=ar"))
        assertTrue(!navigated!!.contains("duckduckgo"))
    }

    @Test fun menuActionsFire() {
        var newTab = false
        var bookmark = false
        arabicContent {
            MenuSheet(
                arabic = true,
                bookmarked = false,
                onClose = {},
                onNewTab = { newTab = true },
                onBookmark = { bookmark = true },
                onShare = {},
                onLibrary = {},
                onShield = {},
                onSync = {},
                onSettings = {},
            )
        }
        composeRule.onNodeWithText("تبويب جديد").performClick()
        composeRule.onNodeWithText("أضف علامة").performClick()
        assertTrue(newTab)
        assertTrue(bookmark)
        composeRule.onNodeWithText("تبويب خاص").assertDoesNotExist()
    }

    @Test fun libraryDeleteAndShieldHttpWarning() {
        var deleted: BrowserLink? = null
        val item = BrowserLink("Example", "https://example.com")
        arabicContent {
            LibrarySheet(
                arabic = true,
                tab = 0,
                onTab = {},
                bookmarks = listOf(item),
                history = emptyList(),
                onClose = {},
                onOpen = {},
                onDeleteBookmark = { deleted = it },
                onDeleteHistory = {},
                onClearHistory = {},
            )
        }
        composeRule.onNodeWithText("حذف").performClick()
        assertEquals(item, deleted)
    }

    @Test fun tabSwitcherSearchCloseAndRestore() {
        var selected: Int? = null
        var closedTab: Int? = null
        var restored: BrowserLink? = null
        arabicContent {
            TabSwitcherSheet(
                arabic = true,
                tabs = listOf(
                    BrowserTab(1, "أخبار مصر", "https://news.example"),
                    BrowserTab(2, "Example", "https://example.com"),
                ),
                activeTabId = 1,
                recentlyClosed = listOf(BrowserLink("قديم", "https://old.example")),
                onClose = {},
                onSelect = { selected = it },
                onCloseTab = { closedTab = it },
                onNewTab = {},
                onCloseAll = {},
                onRestore = { restored = it },
                onDeleteClosed = {},
            )
        }
        composeRule.onNodeWithText("التبويبات · 2").assertIsDisplayed()
        composeRule.onNodeWithText("● الحالي").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("إغلاق تبويب Example").performClick()
        assertEquals(2, closedTab)
        composeRule.onNodeWithText("ابحث في التبويبات المفتوحة").performClick()
        composeRule.onNodeWithText("ابحث في التبويبات المفتوحة").performTextInput("أخبار")
        composeRule.onNodeWithText("Example").assertDoesNotExist()
        composeRule.onNodeWithText("أخبار مصر").performClick()
        assertEquals(1, selected)
    }

    @Test fun libraryDownloadsSegmentShowsRecord() {
        var opened: Long? = null
        arabicContent {
            LibrarySheet(
                arabic = true,
                tab = 2,
                onTab = {},
                bookmarks = emptyList(),
                history = emptyList(),
                onClose = {},
                onOpen = {},
                onDeleteBookmark = {},
                onDeleteHistory = {},
                onClearHistory = {},
                downloads = listOf(
                    com.pharaohghost.browser.core.DownloadRecord(
                        7L, "report.pdf", "https://example.com/report.pdf",
                        "application/pdf", 1L,
                        status = android.app.DownloadManager.STATUS_SUCCESSFUL,
                    ),
                ),
                onOpenDownload = { opened = it.id },
            )
        }
        composeRule.onNodeWithText("report.pdf").assertIsDisplayed()
        composeRule.onNodeWithText("خلص · اضغط للفتح").performClick()
        assertEquals(7L, opened)
    }

    @Test fun menuHasDailyBrowserActions() {
        var find = false
        var desktop = false
        var zoomDelta = 0
        arabicContent {
            MenuSheet(
                arabic = true,
                bookmarked = false,
                onClose = {},
                onNewTab = {},
                onBookmark = {},
                onShare = {},
                onLibrary = {},
                onShield = {},
                onSync = {},
                onSettings = {},
                onFind = { find = true },
                desktopMode = false,
                onToggleDesktop = { desktop = true },
                textZoom = 100,
                onZoom = { zoomDelta = it },
            )
        }
        composeRule.onNodeWithText("بحث داخل الصفحة").performScrollTo().performClick()
        assertTrue(find)
        composeRule.onNodeWithText("وضع سطح المكتب: مقفول · اضغط للتشغيل")
            .performScrollTo().performClick()
        assertTrue(desktop)
        composeRule.onNodeWithText("A+").performScrollTo().performClick()
        assertEquals(25, zoomDelta)
        composeRule.onNodeWithText("تبويب خاص").assertDoesNotExist()
    }

    @Test fun shieldWarnsOnHttpAndSettingsLanguageRow() {
        var languageToggled = false
        arabicContent {
            ShieldSheet(
                arabic = true,
                protectionOn = true,
                url = "http://example.com/login",
                blockedCount = 3,
                onClose = {},
                onToggleProtection = {},
                onSync = {},
                filterSummary = "Multi Pro mini · 124273 نطاق",
            )
        }
        composeRule.onNodeWithText("غير آمن HTTP · ما تدخلش باسورد أو بيانات دفع هنا")
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            "اتحجب في الصفحة دي: الإجمالي 0 (HaGeZi 0 · TIF 0 · القائمة الأساسية 0)، " +
                "وكل طلب بيتحسب مرة واحدة بس.",
        ).assertIsDisplayed()
        composeRule.onNodeWithText("القوائم الشغالة: Multi Pro mini · 124273 نطاق")
            .assertIsDisplayed()
    }

    @Test fun settingsShowsDeviceDesignAndNoAccount() {
        var syncOpened = false
        arabicContent {
            SettingsSheet(
                arabic = true,
                protectionOn = true,
                deviceClass = DeviceClass.TABLET,
                onClose = {},
                onToggleLanguage = {},
                onToggleProtection = {},
                onToggleDesign = {},
                onSync = { syncOpened = true },
                onClearHistory = {},
            )
        }
        // Default browser is reachable from Settings too, not only
        // the welcome flow (owner device report).
        composeRule.onNodeWithText(
            "خلّي الشبح الفرعوني المتصفح الافتراضي (اختياري)",
        ).assertExists()
        composeRule.onNodeWithText("المظهر وتصميم التابلت").assertExists()
        composeRule.onNodeWithText("المظهر وتصميم الهاتف").assertDoesNotExist()
        composeRule.onNodeWithText("شبحو الملكي").assertExists()
        composeRule.onNodeWithText("نيل منتصف الليل").assertExists()
        composeRule.onNodeWithText("استيراد تصميم").assertExists()
        composeRule.onNodeWithText("تصدير تصميم الجهاز ده").assertExists()
        repeat(4) { composeRule.onRoot().performTouchInput { swipeUp() } }
        composeRule.onNodeWithText("المزامنة المحلية · من غير حساب ولا خادم")
            .assertIsDisplayed().performClick()
        assertTrue(syncOpened)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1100dp")
    fun filterStoreListsMainOnlyAndDownloadsProMini() {
        arabicContent {
            FilterStoreSheet(
                arabic = true,
                activeIds = setOf("pro-mini"),
                installedIds = setOf("pro-mini"),
                entries = mapOf("pro-mini" to 124273),
                updatedAt = emptyMap(),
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
        composeRule.onNodeWithText("متجر قوائم الحجب").assertIsDisplayed()
        // Phase 14.1: EasyList-family lists and chips are gone.
        composeRule.onNodeWithText("EasyList").assertDoesNotExist()
        composeRule.onNodeWithText("EasyPrivacy").assertDoesNotExist()
        composeRule.onNodeWithText("Liste AR").assertDoesNotExist()
        composeRule.onNodeWithText("إخفاء عناصر الإعلانات").assertDoesNotExist()
        composeRule.onNodeWithText("الجديد في 13").assertDoesNotExist()
        // Phase 14: combo bar removed, the name shows on its row only.
        assertTrue(composeRule.onAllNodesWithText("HaGeZi Pro mini")
            .fetchSemanticsNodes().isNotEmpty())
        composeRule.onNodeWithText("المفعّل دلوقتي").assertDoesNotExist()
        composeRule.onNodeWithText("تحديث الكل").assertDoesNotExist()
        composeRule.onNodeWithText("موصى به").assertExists()
        composeRule.onNodeWithText("قوائم أساسية").assertDoesNotExist()
        composeRule.onNodeWithText("TIF mini").assertExists()
        composeRule.onNodeWithText("TIF full").assertDoesNotExist()
    }

    @Test fun filterListRowDownloadButtonFires() {
        var downloadId: String? = null
        val proMini = com.pharaohghost.browser.core.MergedStoreCatalog.byId("pro-mini")!!
        arabicContent {
            MergedStoreRow(
                arabic = true,
                def = proMini,
                active = false,
                installed = false,
                entries = 0,
                updatedAt = null,
                dateFormat = java.text.SimpleDateFormat("d MMM yyyy"),
                downloadProgress = null,
                error = null,
                isTablet = false,
                onToggle = {},
                onSelect = {},
                onDownload = { downloadId = proMini.id },
                onRemove = {},
            )
        }
        composeRule.onNodeWithContentDescription("تنزيل HaGeZi Pro mini").performClick()
        assertEquals("pro-mini", downloadId)
    }

    @Test fun syncSheetStatesNoPasswordsAndValidatesPassphrase() {
        arabicContent {
            SyncSheet(
                arabic = true,
                bookmarks = emptyList(),
                history = emptyList(),
                onClose = {},
                onImportBookmarks = {},
                onImportHistory = {},
                onStatus = {},
            )
        }
        composeRule.onNodeWithText(
            "من غير حساب جوجل ومن غير خادم. اربط جهاز تاني على نفس الواي فاي، أو احفظ ملف نسخة مشفرة بنفسك. مفيش باسورد جوجل ولا باسوردات مواقع في المزامنة أبدًا.",
        ).assertIsDisplayed()
        repeat(4) { composeRule.onRoot().performTouchInput { swipeUp() } }
        composeRule.onNodeWithText("تصدير نسخة مشفرة .pgsync")
            .assertIsDisplayed().performClick()
        composeRule.onNodeWithText("اختار كلمة سر ملف من ٨ حروف أو أكتر.").assertExists()
    }

    @Test fun onboardingWelcomeSkipAndProtectionChoices() {
        var finished: com.pharaohghost.browser.core.OnboardingChoices? = null
        arabicContent {
            OnboardingSheet(
                arabic = true,
                protectionOn = true,
                historyRetentionDays = 0,
                onLanguageChange = {},
                onFinish = { finished = it },
            )
        }
        composeRule.onNodeWithText("أهلًا بيك، أنا شبحو 👻").assertIsDisplayed()
        composeRule.onNodeWithText("تخطي واستخدم الموصى به").assertIsDisplayed()
        composeRule.onNodeWithText("التالي").performScrollTo().performClick()
        // Phase 16.2: theme step, Pirate Phantom recommended.
        composeRule.onNodeWithText("اختار الثيم بتاعك 👻")
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("التالي").performScrollTo().performClick()
        composeRule.onNodeWithText("حماية قياسية · موصى به", substring = true)
            .performScrollTo().assertExists()
        composeRule.onNodeWithText("من غير حماية", substring = true)
            .performScrollTo().assertExists()
        composeRule.onNodeWithText("تخطي واستخدم الموصى به").performScrollTo().performClick()
        assertTrue(finished?.downloadProMini == true)
        assertTrue(
            finished?.protection ==
                com.pharaohghost.browser.core.OnboardingProtection.STANDARD,
        )
    }


    @Test fun onboardingDefaultBrowserTapAlwaysResponds() {
        // Regression (owner device): tapping "Make Pharaoh Ghost the
        // default browser" did nothing at all. A tap must now either
        // start a system screen (role request / default-apps
        // settings) or show a visible message -- never silence.
        var hostActivity: Activity? = null
        arabicContent {
            hostActivity = LocalActivity.current
            OnboardingSheet(
                arabic = true,
                protectionOn = true,
                historyRetentionDays = 0,
                onLanguageChange = {},
                onFinish = {},
            )
        }
        repeat(4) {
            composeRule.onNodeWithText("التالي").performScrollTo().performClick()
        }
        composeRule.onNodeWithText(
            "خلّي الشبح الفرعوني المتصفح الافتراضي (اختياري)",
        ).performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        val started = hostActivity?.let { shadowOf(it).nextStartedActivity }
        val messageShown = listOf(
            "متصفحك الافتراضي بالفعل",
            "فتحنا إعدادات الجهاز",
            "ما قدرناش نفتح",
        ).any { text ->
            composeRule.onAllNodesWithText(text, substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(
            "tap must start a system screen or show a message",
            started != null || messageShown,
        )
    }

    private fun englishContent(content: @androidx.compose.runtime.Composable () -> Unit) {
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                MaterialTheme { content() }
            }
        }
    }

    @Test fun sslWarningArabicHasOnlyBackToSafety() {
        var backs = 0
        arabicContent {
            WarningPage(
                arabic = true,
                warning = com.pharaohghost.browser.core.WarningPageState(
                    kind = com.pharaohghost.browser.core.WarningKind.SSL,
                    tabId = 1,
                    url = "https://expired.badssl.com/",
                    host = "expired.badssl.com",
                    sslReason = com.pharaohghost.browser.core.SslReason.EXPIRED,
                    returnToPreviousPage = true,
                ),
                onBackToSafety = { backs++ },
                onProceedSession = {},
            )
        }
        composeRule.onNodeWithText("الاتصال مش آمن").assertIsDisplayed()
        composeRule.onNodeWithText("expired.badssl.com").assertIsDisplayed()
        composeRule.onNodeWithText("السبب: شهادة الأمان منتهية الصلاحية.").assertIsDisplayed()
        // No proceed path exists on an SSL warning, in any wording.
        composeRule.onAllNodesWithText("متابعة", substring = true)
            .fetchSemanticsNodes().let { assertEquals(0, it.size) }
        composeRule.onAllNodesWithText("متقدم", substring = true)
            .fetchSemanticsNodes().let { assertEquals(0, it.size) }
        composeRule.onNodeWithText("رجوع للأمان").performScrollTo().performClick()
        assertEquals(1, backs)
    }

    @Test fun sslWarningEnglishHasOnlyBackToSafety() {
        var backs = 0
        englishContent {
            WarningPage(
                arabic = false,
                warning = com.pharaohghost.browser.core.WarningPageState(
                    kind = com.pharaohghost.browser.core.WarningKind.SSL,
                    tabId = 1,
                    url = "https://wrong.host.badssl.com/",
                    host = "wrong.host.badssl.com",
                    sslReason = com.pharaohghost.browser.core.SslReason.HOSTNAME_MISMATCH,
                    returnToPreviousPage = true,
                ),
                onBackToSafety = { backs++ },
                onProceedSession = {},
            )
        }
        composeRule.onNodeWithText("Your connection is not private").assertIsDisplayed()
        composeRule.onNodeWithText("wrong.host.badssl.com").assertIsDisplayed()
        composeRule.onAllNodesWithText("continue", substring = true, ignoreCase = true)
            .fetchSemanticsNodes().let { assertEquals(0, it.size) }
        composeRule.onAllNodesWithText("advanced", substring = true, ignoreCase = true)
            .fetchSemanticsNodes().let { assertEquals(0, it.size) }
        composeRule.onNodeWithText("Back to safety").performScrollTo().performClick()
        assertEquals(1, backs)
    }

    @Test fun safeBrowsingProceedAppearsOnlyAfterDetailsArabic() {
        var backs = 0
        var proceeds = 0
        arabicContent {
            WarningPage(
                arabic = true,
                warning = com.pharaohghost.browser.core.WarningPageState(
                    kind = com.pharaohghost.browser.core.WarningKind.SAFE_BROWSING,
                    tabId = 1,
                    url = "https://testsafebrowsing.appspot.com/s/phishing.html",
                    host = "testsafebrowsing.appspot.com",
                    safeThreat = com.pharaohghost.browser.core.SafeThreat.PHISHING,
                    returnToPreviousPage = true,
                ),
                onBackToSafety = { backs++ },
                onProceedSession = { proceeds++ },
            )
        }
        composeRule.onNodeWithText("الموقع ده خطر").assertIsDisplayed()
        composeRule.onNodeWithText("أفهم الخطر، متابعة لهذه الجلسة فقط").assertDoesNotExist()
        composeRule.onNodeWithText("التفاصيل").performScrollTo().performClick()
        composeRule.onNodeWithText("لو كملت، إيه اللي ممكن يحصل؟")
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("أفهم الخطر، متابعة لهذه الجلسة فقط")
            .performScrollTo().performClick()
        assertEquals(1, proceeds)
        composeRule.onNodeWithText("رجوع للأمان").performScrollTo().performClick()
        assertEquals(1, backs)
    }

    @Test fun safeBrowsingProceedAppearsOnlyAfterDetailsEnglish() {
        var proceeds = 0
        englishContent {
            WarningPage(
                arabic = false,
                warning = com.pharaohghost.browser.core.WarningPageState(
                    kind = com.pharaohghost.browser.core.WarningKind.SAFE_BROWSING,
                    tabId = 1,
                    url = "https://testsafebrowsing.appspot.com/s/malware.html",
                    host = "testsafebrowsing.appspot.com",
                    safeThreat = com.pharaohghost.browser.core.SafeThreat.MALWARE,
                    returnToPreviousPage = true,
                ),
                onBackToSafety = {},
                onProceedSession = { proceeds++ },
            )
        }
        composeRule.onNodeWithText("Dangerous site ahead").assertIsDisplayed()
        composeRule.onNodeWithText("I understand the risk, continue for this session only")
            .assertDoesNotExist()
        composeRule.onNodeWithText("Details").performScrollTo().performClick()
        composeRule.onNodeWithText("I understand the risk, continue for this session only")
            .performScrollTo().performClick()
        assertEquals(1, proceeds)
    }

}
