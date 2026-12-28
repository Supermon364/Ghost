package com.pharaohghost.browser

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pharaohghost.browser.core.BrowserLink
import com.pharaohghost.browser.core.BrowserShortcut
import com.pharaohghost.browser.core.BrowserTab
import com.pharaohghost.browser.core.ExternalDestination
import com.pharaohghost.browser.core.PHASE16_MENU_LABEL_SP
import com.pharaohghost.browser.core.PHASE16_MENU_WIDTH_DP
import com.pharaohghost.browser.core.adjacentTabId
import com.pharaohghost.browser.core.classifyExternalScheme
import com.pharaohghost.browser.core.cleanMainFrameUrl
import com.pharaohghost.browser.core.cookieExpiryHeaders
import com.pharaohghost.browser.core.cookieNamesFromHeader
import com.pharaohghost.browser.core.externalDestinationText
import com.pharaohghost.browser.core.intentPackageFromUri
import com.pharaohghost.browser.core.isLocalOrPrivateHost
import com.pharaohghost.browser.core.parentDomains
import com.pharaohghost.browser.core.shortcutFor
import com.pharaohghost.browser.core.shouldOfferHttpFallback
import com.pharaohghost.browser.core.siteDataOrigins
import com.pharaohghost.browser.core.stripTrackingParameters
import com.pharaohghost.browser.core.upgradeHttpToHttps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Phase 16 logic: tracking-parameter removal that cannot break
 * ordinary or login links, HTTPS upgrade with local/private and
 * session-exempt escapes, the explicit-only HTTP fallback gate,
 * external-app classification, single-site clearing helpers, and
 * hardware-keyboard shortcuts.
 */
class Phase16LogicTest {

    @Test fun trackingParametersRemovedOthersPreservedExactly() {
        assertEquals(
            "https://example.com/article?id=42&lang=ar#top",
            stripTrackingParameters(
                "https://example.com/article?utm_source=fb&id=42" +
                    "&utm_medium=cpc&fbclid=XYZ&lang=ar#top",
            ),
        )
        assertEquals(
            "https://shop.example/cart?item=7",
            stripTrackingParameters(
                "https://shop.example/cart?gclid=abc&item=7&msclkid=9",
            ),
        )
        // All tracking: the bare address remains, fragment intact.
        assertEquals(
            "https://example.com/page#section",
            stripTrackingParameters(
                "https://example.com/page?utm_campaign=x&ttclid=y#section",
            ),
        )
        // Case-insensitive names and utm_ prefix variants.
        assertEquals(
            "https://example.com/?a=1",
            stripTrackingParameters(
                "https://example.com/?UTM_Source=x&utm_custom=y&a=1",
            ),
        )
    }

    @Test fun loginAndOrdinaryLinksAreNotBroken() {
        // OAuth/login parameters are not tracking names: untouched.
        val login = "https://accounts.example/login?client_id=app" +
            "&redirect_uri=https%3A%2F%2Fexample.com%2Fcb&state=s3cr3t" +
            "&code=authcode&scope=openid&token=abc&ref=home&source=menu"
        assertEquals(login, stripTrackingParameters(login))
        // Search query, duplicates, valueless and encoded values stay.
        val search = "https://www.google.com/search?q=أخبار+مصر&hl=ar"
        assertEquals(search, stripTrackingParameters(search))
        assertEquals(
            "https://example.com/?a=1&a=2&flag&b=%D9%85%D8%B5%D8%B1",
            stripTrackingParameters(
                "https://example.com/?a=1&utm_term=x&a=2&flag" +
                    "&b=%D9%85%D8%B5%D8%B1",
            ),
        )
        // No query / non-http input returns byte-for-byte.
        assertEquals(
            "https://example.com/path",
            stripTrackingParameters("https://example.com/path"),
        )
        assertEquals(
            "mailto:a@example.com?subject=utm_source",
            stripTrackingParameters("mailto:a@example.com?subject=utm_source"),
        )
    }

    @Test fun httpsUpgradePublicHostsOnly() {
        assertEquals(
            "https://example.com/page?x=1",
            upgradeHttpToHttps("http://example.com/page?x=1"),
        )
        assertEquals(
            "https://example.com/page",
            upgradeHttpToHttps("http://example.com:80/page"),
        )
        assertEquals(
            "https://user@example.com/",
            upgradeHttpToHttps("http://user@example.com/"),
        )
        // Already HTTPS, non-standard port, and non-http stay put.
        assertEquals(
            "https://example.com/",
            upgradeHttpToHttps("https://example.com/"),
        )
        assertEquals(
            "http://example.com:8080/",
            upgradeHttpToHttps("http://example.com:8080/"),
        )
        assertEquals("about:home", upgradeHttpToHttps("about:home"))
    }

    @Test fun httpsUpgradeSkipsLocalPrivateAndExemptHosts() {
        for (url in listOf(
            "http://localhost:3000/dev",
            "http://192.168.1.1/admin",
            "http://10.0.0.5/",
            "http://172.16.0.9/",
            "http://127.0.0.1/",
            "http://router.local/",
            "http://nas/",
            "http://[::1]/",
        )) {
            assertEquals(url, upgradeHttpToHttps(url))
        }
        assertTrue(isLocalOrPrivateHost("192.168.0.1"))
        assertFalse(isLocalOrPrivateHost("example.com"))
        assertFalse(isLocalOrPrivateHost("8.8.8.8"))
        // The user's explicit session choice wins (no upgrade loop).
        assertEquals(
            "http://example.com/",
            upgradeHttpToHttps("http://example.com/", setOf("example.com")),
        )
    }

    @Test fun cleanNavigationCombinesStripAndUpgrade() {
        val cleaned = cleanMainFrameUrl(
            "http://example.com/a?utm_source=x&id=3#frag",
        )
        assertEquals("https://example.com/a?id=3#frag", cleaned.url)
        assertEquals("http://example.com/a?id=3#frag", cleaned.upgradedFromHttp)
        assertEquals("example.com", cleaned.host)
        val alreadySecure = cleanMainFrameUrl("https://example.com/?fbclid=z")
        assertEquals("https://example.com/", alreadySecure.url)
        assertNull(alreadySecure.upgradedFromHttp)
    }

    @Test fun httpFallbackOnlyForUnansweredUpgrade() {
        // ERROR_CONNECT / ERROR_TIMEOUT after our upgrade: offer.
        assertTrue(shouldOfferHttpFallback(-6, wasUpgraded = true))
        assertTrue(shouldOfferHttpFallback(-8, wasUpgraded = true))
        // Not upgraded, or another error kind: never offer a downgrade.
        assertFalse(shouldOfferHttpFallback(-6, wasUpgraded = false))
        assertFalse(shouldOfferHttpFallback(-2, wasUpgraded = true))
        assertFalse(shouldOfferHttpFallback(-11, wasUpgraded = true))
        assertFalse(shouldOfferHttpFallback(-1, wasUpgraded = true))
    }

    @Test fun externalSchemeClassification() {
        assertEquals(
            ExternalDestination.PHONE, classifyExternalScheme("tel"),
        )
        assertEquals(
            ExternalDestination.EMAIL, classifyExternalScheme("mailto"),
        )
        assertEquals(
            ExternalDestination.SMS, classifyExternalScheme("smsto"),
        )
        assertEquals(
            ExternalDestination.MAPS, classifyExternalScheme("geo"),
        )
        assertEquals(
            ExternalDestination.STORE, classifyExternalScheme("market"),
        )
        assertEquals(
            ExternalDestination.APP, classifyExternalScheme("intent"),
        )
        assertEquals(
            ExternalDestination.APP, classifyExternalScheme("whatsapp"),
        )
        assertEquals(
            ExternalDestination.INTERNAL, classifyExternalScheme("https"),
        )
        for (blocked in listOf(
            "file", "content", "javascript", "vbscript", "view-source",
            null, "",
        )) {
            assertEquals(
                ExternalDestination.BLOCKED, classifyExternalScheme(blocked),
            )
        }
        assertEquals(
            "com.example.app",
            intentPackageFromUri(
                "intent://open#Intent;scheme=ex;package=com.example.app;end",
            ),
        )
        assertNull(intentPackageFromUri("tel:+201000000000"))
        assertTrue(
            externalDestinationText(
                ExternalDestination.PHONE, "tel", null, null, arabic = true,
            ).contains("الاتصال"),
        )
        assertTrue(
            externalDestinationText(
                ExternalDestination.APP, "intent", "Example App",
                "com.example.app", arabic = false,
            ).contains("Example App"),
        )
    }

    @Test fun singleSiteClearingHelpersStayOnThatSite() {
        assertEquals(
            listOf(
                "https://www.example.com", "http://www.example.com",
                "https://www.example.com:443", "http://www.example.com:80",
            ),
            siteDataOrigins("www.example.com"),
        )
        assertTrue(siteDataOrigins("").isEmpty())
        assertTrue(siteDataOrigins("not a host").isEmpty())
        assertEquals(
            listOf("www.example.com", "example.com"),
            parentDomains("www.example.com"),
        )
        // Never climbs to a bare public suffix.
        assertEquals(
            listOf("shop.example.co.uk", "example.co.uk"),
            parentDomains("shop.example.co.uk"),
        )
        assertEquals(
            listOf("www.example.com.eg", "example.com.eg"),
            parentDomains("www.example.com.eg"),
        )
        assertEquals(
            listOf("session", "pref"),
            cookieNamesFromHeader("session=abc; pref=dark; session=again"),
        )
        assertTrue(cookieNamesFromHeader(null).isEmpty())
        val headers = cookieExpiryHeaders("session", "www.example.com")
        assertTrue(headers.all { it.startsWith("session=; Max-Age=0") })
        assertTrue(headers.any { it.contains("Domain=example.com") })
        assertTrue(headers.none { it.contains("other") })
    }

    @Test fun keyboardShortcutsAndTabCycling() {
        assertEquals(
            BrowserShortcut.NEW_TAB,
            shortcutFor(48, ctrl = true, alt = false, shift = false),
        )
        assertEquals(
            BrowserShortcut.CLOSE_TAB,
            shortcutFor(51, ctrl = true, alt = false, shift = false),
        )
        assertEquals(
            BrowserShortcut.FOCUS_ADDRESS,
            shortcutFor(40, ctrl = true, alt = false, shift = false),
        )
        assertEquals(
            BrowserShortcut.RELOAD,
            shortcutFor(46, ctrl = true, alt = false, shift = false),
        )
        assertEquals(
            BrowserShortcut.NEXT_TAB,
            shortcutFor(61, ctrl = true, alt = false, shift = false),
        )
        assertEquals(
            BrowserShortcut.PREVIOUS_TAB,
            shortcutFor(61, ctrl = true, alt = false, shift = true),
        )
        assertEquals(
            BrowserShortcut.BACK,
            shortcutFor(21, ctrl = false, alt = true, shift = false),
        )
        // Plain typing keys are never shortcuts.
        assertNull(shortcutFor(48, ctrl = false, alt = false, shift = false))
        assertNull(shortcutFor(29, ctrl = true, alt = false, shift = false))
        assertEquals(2, adjacentTabId(listOf(1, 2, 3), 1, forward = true))
        assertEquals(1, adjacentTabId(listOf(1, 2, 3), 3, forward = true))
        assertEquals(3, adjacentTabId(listOf(1, 2, 3), 1, forward = false))
        assertNull(adjacentTabId(listOf(1), 1, forward = true))
    }

    @Test fun slimMenuWidthIsTheApproved252AndFontUnchanged() {
        assertEquals(252, PHASE16_MENU_WIDTH_DP)
        // Owner: width only — label font stays the pre-16 15sp.
        assertEquals(15, PHASE16_MENU_LABEL_SP)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Phase16UiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun content(
        arabic: Boolean,
        fontScale: Float = 1f,
        body: @androidx.compose.runtime.Composable () -> Unit,
    ) {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides
                    if (arabic) LayoutDirection.Rtl else LayoutDirection.Ltr,
                LocalDensity provides Density(
                    density = LocalDensity.current.density,
                    fontScale = fontScale,
                ),
            ) { MaterialTheme { body() } }
        }
    }

    @Composable
    private fun menu(
        arabic: Boolean,
        tablet: Boolean = false,
        onNewTab: () -> Unit = {},
        onSettings: () -> Unit = {},
        onClose: () -> Unit = {},
        onZoom: (Int) -> Unit = {},
        onHome: () -> Unit = {},
    ) {
        MenuSheet(
            arabic = arabic,
            bookmarked = false,
            onClose = onClose,
            tablet = tablet,
            onHome = onHome,
            onNewTab = onNewTab,
            onBookmark = {},
            onShare = {},
            onLibrary = {},
            onShield = {},
            onSync = {},
            onSettings = onSettings,
            onZoom = onZoom,
        )
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h1280dp")
    fun slimMenuIs252DpOnTabletArabicAndRowsWork() {
        var newTab = false
        var settings = false
        var closed = false
        content(arabic = true) {
            menu(
                arabic = true,
                tablet = true,
                onNewTab = { newTab = true },
                onSettings = { settings = true },
                onClose = { closed = true },
            )
        }
        composeRule.onNodeWithTag("phase16-slim-menu")
            .assertIsDisplayed()
            .assertWidthIsEqualTo(252.dp)
        composeRule.onNodeWithContentDescription("تبويب جديد")
            .assertIsDisplayed().performClick()
        assertTrue(newTab)
        composeRule.onNodeWithContentDescription("الإعدادات")
            .performScrollTo().performClick()
        assertTrue(settings)
        composeRule.onNodeWithContentDescription("إغلاق القائمة")
            .performClick()
        assertTrue(closed)
        composeRule.onNodeWithText("تبويب خاص").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h915dp")
    fun slimMenuEnglishPhoneAt200PercentFontScrollsAndWorks() {
        var zoomDelta = 0
        var settings = false
        content(arabic = false, fontScale = 2f) {
            menu(
                arabic = false,
                onSettings = { settings = true },
                onZoom = { zoomDelta = it },
            )
        }
        composeRule.onNodeWithTag("phase16-slim-menu")
            .assertWidthIsEqualTo(224.dp)
        composeRule.onNodeWithContentDescription("Increase page text size")
            .performScrollTo().performClick()
        assertEquals(25, zoomDelta)
        composeRule.onNodeWithContentDescription("Settings")
            .performScrollTo().performClick()
        assertTrue(settings)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h1280dp")
    fun emptyHomeTabletNoThemeHistoryClockOpensHistory() {
        // The reported tablet case: no image theme, home must still
        // be empty and the clock (not gold ش) must open History.
        var showHistory by mutableStateOf(false)
        content(arabic = true) {
          if (showHistory) {
            LibrarySheet(
                arabic = true, tab = 1, onTab = {},
                bookmarks = emptyList(),
                history = listOf(BrowserLink("خبر محفوظ", "https://news.example")),
                onClose = {}, onOpen = {}, onDeleteBookmark = {},
                onDeleteHistory = {}, onClearHistory = {},
            )
          } else {
            Column {
                TabletTabStrip(
                    tabs = listOf(BrowserTab(1, "الرئيسية", "about:home")),
                    activeTabId = 1,
                    primary = Color(0xFF06424A),
                    onSelect = {},
                    onNewTab = {},
                    onCloseTab = {},
                    arabic = true,
                )
                ToolbarRow(
                    arabic = true,
                    activeTab = BrowserTab(1, "الرئيسية", "about:home"),
                    blockedCount = 0,
                    primary = Color(0xFF06424A),
                    onNavigate = {},
                    onShield = {},
                    onMenu = {},
                    onHistory = { showHistory = true },
                )
                HomeScreen(
                    themeBitmap = null,
                    arabic = true,
                    bookmarks = listOf(
                        BrowserLink("Example", "https://example.com"),
                    ),
                )
            }
          }
        }
        composeRule.onNodeWithText("هتروح فين النهاردة؟").assertDoesNotExist()
        composeRule.onNodeWithText("الحماية شغالة", substring = true)
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription("تبويب جديد")
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription("إغلاق تبويب الرئيسية")
            .assertWidthIsEqualTo(48.dp)
            .assertHeightIsEqualTo(36.dp)
        composeRule.onNodeWithText("اختصاراتك").assertDoesNotExist()
        composeRule.onNodeWithText("وصول سريع").assertDoesNotExist()
        composeRule.onNodeWithText("ش").assertDoesNotExist()
        composeRule.onNodeWithText("PG").assertDoesNotExist()
        composeRule.onNodeWithText("ابحث في Google أو اكتب عنوان موقع")
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription("السجل").performClick()
        // The tap must actually open History content, not just fire.
        composeRule.onNodeWithText("خبر محفوظ").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h915dp")
    fun emptyHomePhoneWithThemeImageHistoryClockOpensHistory() {
        var showHistory by mutableStateOf(false)
        val bitmap = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
        content(arabic = false) {
          if (showHistory) {
            LibrarySheet(
                arabic = false, tab = 1, onTab = {},
                bookmarks = emptyList(),
                history = listOf(
                    BrowserLink("Saved story", "https://news.example"),
                ),
                onClose = {}, onOpen = {}, onDeleteBookmark = {},
                onDeleteHistory = {}, onClearHistory = {},
            )
          } else {
            Column {
                ToolbarRow(
                    arabic = false,
                    activeTab = BrowserTab(1, "Home", "about:home"),
                    blockedCount = 0,
                    primary = Color(0xFF06424A),
                    onNavigate = {},
                    onShield = {},
                    onMenu = {},
                    onHistory = { showHistory = true },
                )
                Box(Modifier.weight(1f)) {
                    HomeScreen(themeBitmap = bitmap, arabic = false)
                }
                PhoneTabBar(
                    tabs = listOf(BrowserTab(1, "Home", "about:home")),
                    activeTabId = 1,
                    arabic = false,
                    onSelect = {},
                    onNewTab = {},
                    onCloseTab = {},
                )
            }
          }
        }
        composeRule.onNodeWithContentDescription("Theme background")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Where to today?").assertDoesNotExist()
        composeRule.onNodeWithText("Your shortcuts").assertDoesNotExist()
        composeRule.onNodeWithText("Quick access").assertDoesNotExist()
        composeRule.onNodeWithText("Protection on", substring = true)
            .assertDoesNotExist()
        composeRule.onNodeWithText("PG").assertDoesNotExist()
        // Tab close target is a full 48dp in English too.
        composeRule.onNodeWithContentDescription("Close tab Home")
            .assertWidthIsEqualTo(48.dp)
            .assertHeightIsEqualTo(36.dp)
        composeRule.onNodeWithContentDescription("History").performClick()
        composeRule.onNodeWithText("Saved story").assertIsDisplayed()
    }

    @Test fun bookmarksStillAvailableFromLibraryAfterEmptyHome() {
        content(arabic = true) {
            LibrarySheet(
                arabic = true,
                tab = 0,
                onTab = {},
                bookmarks = listOf(
                    BrowserLink("Example", "https://example.com"),
                ),
                history = listOf(
                    BrowserLink("أخبار", "https://news.example"),
                ),
                onClose = {},
                onOpen = {},
                onDeleteBookmark = {},
                onDeleteHistory = {},
                onClearHistory = {},
            )
        }
        composeRule.onNodeWithText("Example").assertIsDisplayed()
    }

    @Test fun externalAppDialogCancelAndOpenArabic() {
        var opened = false
        var cancelled = false
        content(arabic = true) {
            ExternalAppDialog(
                arabic = true,
                destinationText = "تطبيق الاتصال",
                url = "tel:+201000000000",
                onCancel = { cancelled = true },
                onOpen = { opened = true },
            )
        }
        composeRule.onNodeWithText("فتح تطبيق خارجي؟").assertIsDisplayed()
        composeRule.onNodeWithText("tel:+201000000000").assertIsDisplayed()
        composeRule.onNodeWithText("إلغاء").performClick()
        assertTrue(cancelled)
        assertFalse(opened)
        composeRule.onNodeWithText("فتح").performClick()
        assertTrue(opened)
    }

    @Test fun httpsFallbackDialogIsExplicitEnglish() {
        var openedHttp = false
        var cancelled = false
        content(arabic = false) {
            HttpsFallbackDialog(
                arabic = false,
                host = "example.com",
                onCancel = { cancelled = true },
                onOpenHttp = { openedHttp = true },
            )
        }
        composeRule.onNodeWithText("The site did not answer on HTTPS")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        assertTrue(cancelled)
        assertFalse(openedHttp)
        composeRule.onNodeWithText("Open insecure HTTP").performClick()
        assertTrue(openedHttp)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h1280dp")
    fun shieldClearSiteDataConfirmsThenCallsForThatHostOnly() {
        var clearedHost: String? = null
        content(arabic = true) {
            ShieldSheet(
                arabic = true,
                url = "https://www.example.com/account",
                blockedCount = 0,
                protectionOn = true,
                onClose = {},
                onToggleProtection = {},
                onSync = {},
                onClearSiteData = { clearedHost = it },
            )
        }
        val rowLabel = "مسح بيانات هذا الموقع (كوكيز وتخزينه بس)"
        composeRule.onNodeWithContentDescription(rowLabel)
            .performScrollTo().performClick()
        // Confirmation first, with the honest WebView limit stated.
        composeRule.onNodeWithText("مسح بيانات هذا الموقع؟")
            .assertIsDisplayed()
        composeRule.onNodeWithText("إلغاء").performClick()
        assertNull(clearedHost)
        composeRule.onNodeWithContentDescription(rowLabel)
            .performScrollTo().performClick()
        composeRule.onNodeWithText("مسح بيانات الموقع").performClick()
        assertEquals("www.example.com", clearedHost)
    }

    @Test fun toolbarEnglishLabelsAndMenuTap() {
        var menuOpened = false
        var shieldOpened = false
        content(arabic = false) {
            ToolbarRow(
                arabic = false,
                activeTab = BrowserTab(1, "Example", "https://example.com"),
                blockedCount = 2,
                primary = Color(0xFF06424A),
                onNavigate = {},
                onShield = { shieldOpened = true },
                onMenu = { menuOpened = true },
                tabCount = 3,
                onTabs = {},
            )
        }
        composeRule.onNodeWithContentDescription("Tabs, 3 open")
            .assertIsDisplayed()
            .assertWidthIsEqualTo(48.dp)
        composeRule.onNodeWithContentDescription(
            "Protection shield, 2 blocked",
        ).performClick()
        assertTrue(shieldOpened)
        composeRule.onNodeWithContentDescription("Menu").performClick()
        assertTrue(menuOpened)
        composeRule.onNodeWithContentDescription(
            "Address bar and Google search",
        ).assertExists()
    }
}
