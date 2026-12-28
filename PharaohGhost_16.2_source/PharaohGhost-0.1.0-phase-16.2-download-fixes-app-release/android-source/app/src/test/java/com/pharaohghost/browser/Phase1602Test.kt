package com.pharaohghost.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pharaohghost.browser.core.BrowserTab
import com.pharaohghost.browser.core.PHASE16_MENU_LABEL_SP
import com.pharaohghost.browser.core.PHASE1602_HISTORY_VISUAL_DP
import com.pharaohghost.browser.core.PHASE1602_MENU_SCRIM_ARGB
import com.pharaohghost.browser.core.PHASE1602_OMNIBOX_DP
import com.pharaohghost.browser.core.PHASE1602_PHONE_CHROME_DP
import com.pharaohghost.browser.core.PHASE1602_PHONE_MENU_MAX_HEIGHT_FRACTION
import com.pharaohghost.browser.core.PHASE1602_PHONE_MENU_WIDTH_DP
import com.pharaohghost.browser.core.PHASE1602_PHONE_TAB_BAR_DP
import com.pharaohghost.browser.core.PHASE1602_TABLET_CHROME_DP
import com.pharaohghost.browser.core.PHASE1602_TABLET_MENU_WIDTH_DP
import com.pharaohghost.browser.core.PHASE1602_TABLET_TAB_STRIP_DP
import com.pharaohghost.browser.core.PHASE1602_TOOLBAR_DP
import com.pharaohghost.browser.core.PHASE1602_TOUCH_DP
import com.pharaohghost.browser.core.phase1602MenuWidthDp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Phase 16.02 acceptance tests: the owner-approved slim chrome
 * («اعتمد الشكل ده ونفّذ 16.02», 2026-12-26). Every approved point
 * has a test that fails if it regresses: slim dimensions per
 * device, transparent menu layer with outside-tap close, tablet
 * menu 252dp/font unchanged, phone menu 224dp + 58% + scroll,
 * fixed History clock (never PG) on home and web pages, Home row
 * first in the menu, and every visible control in the changed
 * screens actually wired.
 */
class Phase1602LogicTest {

    @Test fun approvedSlimDimensions() {
        // Tablet: tab strip 40 + toolbar 52 = 92 (was 128).
        assertEquals(40, PHASE1602_TABLET_TAB_STRIP_DP)
        assertEquals(52, PHASE1602_TOOLBAR_DP)
        assertEquals(92, PHASE1602_TABLET_CHROME_DP)
        // Phone: toolbar 52 + tab bar 44 = 96 (was 136).
        assertEquals(44, PHASE1602_PHONE_TAB_BAR_DP)
        assertEquals(96, PHASE1602_PHONE_CHROME_DP)
        // Address bar itself 40; button touch areas stay 48.
        assertEquals(40, PHASE1602_OMNIBOX_DP)
        assertEquals(40, PHASE1602_HISTORY_VISUAL_DP)
        assertEquals(48, PHASE1602_TOUCH_DP)
    }

    @Test fun approvedMenuSizesAndTransparentScrim() {
        assertEquals(252, PHASE1602_TABLET_MENU_WIDTH_DP)
        assertEquals(224, PHASE1602_PHONE_MENU_WIDTH_DP)
        assertEquals(252, phase1602MenuWidthDp(tablet = true))
        assertEquals(224, phase1602MenuWidthDp(tablet = false))
        assertEquals(0.58f, PHASE1602_PHONE_MENU_MAX_HEIGHT_FRACTION)
        // Fully transparent: alpha byte is zero, page colours stay.
        assertEquals(0L, PHASE1602_MENU_SCRIM_ARGB ushr 24)
        // Tablet menu font unchanged (owner: tablet shape is good).
        assertEquals(15, PHASE16_MENU_LABEL_SP)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Phase1602UiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun content(
        arabic: Boolean,
        body: @Composable () -> Unit,
    ) {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides
                    if (arabic) LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) { MaterialTheme { body() } }
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h1280dp")
    fun tabletChromeIs92DpAndEveryButtonWorksOnWebPage() {
        val tapped = mutableSetOf<String>()
        content(arabic = true) {
            Column {
                TabletTabStrip(
                    tabs = listOf(
                        BrowserTab(1, "الرئيسية", "about:home"),
                        BrowserTab(2, "Example", "https://example.com"),
                    ),
                    activeTabId = 2,
                    primary = Color(0xFF06424A),
                    onSelect = { tapped += "select$it" },
                    onNewTab = { tapped += "newTab" },
                    onCloseTab = { tapped += "close$it" },
                    arabic = true,
                )
                ToolbarRow(
                    arabic = true,
                    activeTab = BrowserTab(2, "Example", "https://example.com"),
                    blockedCount = 3,
                    primary = Color(0xFF06424A),
                    onNavigate = {},
                    onShield = { tapped += "shield" },
                    onMenu = { tapped += "menu" },
                    tabCount = 2,
                    onTabs = { tapped += "tabs" },
                    onHistory = { tapped += "history" },
                )
            }
        }
        // Slim dimensions: strip 40 + toolbar 52 = 92, omnibox 40,
        // History touch area a full 48x48.
        composeRule.onNodeWithTag("phase1602-tablet-tab-strip")
            .assertHeightIsEqualTo(40.dp)
        composeRule.onNodeWithTag("phase1602-toolbar")
            .assertHeightIsEqualTo(52.dp)
        composeRule.onNodeWithTag("phase1602-omnibox")
            .assertHeightIsEqualTo(40.dp)
        composeRule.onNodeWithTag("phase1602-history-button")
            .assertWidthIsEqualTo(48.dp)
            .assertHeightIsEqualTo(48.dp)
        // History clock is fixed on a web page: never PG/ش, and its
        // tap opens History (not Home).
        composeRule.onNodeWithText("PG").assertDoesNotExist()
        composeRule.onNodeWithText("ش").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("الرئيسية")
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription("السجل").performClick()
        // Every other visible control is wired.
        composeRule.onNodeWithContentDescription("تبويب الرئيسية")
            .performClick()
        composeRule.onNodeWithContentDescription("إغلاق تبويب Example")
            .assertWidthIsEqualTo(48.dp)
            .assertHeightIsEqualTo(36.dp)
            .performClick()
        composeRule.onNodeWithContentDescription("تبويب جديد")
            .performClick()
        composeRule.onNodeWithContentDescription("التبويبات، 2 مفتوح")
            .assertWidthIsEqualTo(48.dp)
            .assertHeightIsEqualTo(48.dp)
            .performClick()
        composeRule.onNodeWithContentDescription("درع الحماية، اتحجب 3")
            .assertWidthIsEqualTo(48.dp)
            .assertHeightIsEqualTo(48.dp)
            .performClick()
        composeRule.onNodeWithContentDescription("القائمة")
            .assertWidthIsEqualTo(48.dp)
            .assertHeightIsEqualTo(48.dp)
            .performClick()
        assertEquals(
            setOf(
                "history", "select1", "close2", "newTab",
                "tabs", "shield", "menu",
            ),
            tapped,
        )
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h915dp")
    fun phoneChromeIs96DpAndEveryButtonWorksOnWebPage() {
        val tapped = mutableSetOf<String>()
        content(arabic = false) {
            Column {
                ToolbarRow(
                    arabic = false,
                    activeTab = BrowserTab(2, "Example", "https://example.com"),
                    blockedCount = 0,
                    primary = Color(0xFF06424A),
                    onNavigate = {},
                    onShield = { tapped += "shield" },
                    onMenu = { tapped += "menu" },
                    tabCount = 2,
                    onTabs = { tapped += "tabs" },
                    onHistory = { tapped += "history" },
                )
                PhoneTabBar(
                    tabs = listOf(
                        BrowserTab(1, "Home", "about:home"),
                        BrowserTab(2, "Example", "https://example.com"),
                    ),
                    activeTabId = 2,
                    arabic = false,
                    onSelect = { tapped += "select$it" },
                    onNewTab = { tapped += "newTab" },
                    onCloseTab = { tapped += "close$it" },
                )
            }
        }
        // Slim dimensions: toolbar 52 + tab bar 44 = 96.
        composeRule.onNodeWithTag("phase1602-toolbar")
            .assertHeightIsEqualTo(52.dp)
        composeRule.onNodeWithTag("phase1602-phone-tab-bar")
            .assertHeightIsEqualTo(44.dp)
        composeRule.onNodeWithTag("phase1602-omnibox")
            .assertHeightIsEqualTo(40.dp)
        composeRule.onNodeWithTag("phase1602-history-button")
            .assertWidthIsEqualTo(48.dp)
            .assertHeightIsEqualTo(48.dp)
        composeRule.onNodeWithText("PG").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Home")
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription("History").performClick()
        composeRule.onNodeWithContentDescription("Tab Home").performClick()
        composeRule.onNodeWithContentDescription("Close tab Example")
            .assertWidthIsEqualTo(48.dp)
            .assertHeightIsEqualTo(36.dp)
            .performClick()
        composeRule.onNodeWithContentDescription("New tab").performClick()
        composeRule.onNodeWithContentDescription("Tabs, 2 open")
            .performClick()
        composeRule.onNodeWithContentDescription("Protection shield, 0 blocked")
            .performClick()
        composeRule.onNodeWithContentDescription("Menu").performClick()
        assertEquals(
            setOf(
                "history", "select1", "close2", "newTab",
                "tabs", "shield", "menu",
            ),
            tapped,
        )
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h915dp")
    fun historyClockAlsoFixedOnHomePhoneEnglish() {
        var historyOpened = false
        content(arabic = false) {
            ToolbarRow(
                arabic = false,
                activeTab = BrowserTab(1, "Home", "about:home"),
                blockedCount = 0,
                primary = Color(0xFF06424A),
                onNavigate = {},
                onShield = {},
                onMenu = {},
                onHistory = { historyOpened = true },
            )
        }
        composeRule.onNodeWithText("PG").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("History").performClick()
        assertTrue(historyOpened)
    }

    @Composable
    private fun menuOverColouredPage(
        tablet: Boolean,
        onClose: () -> Unit,
        onHome: () -> Unit = {},
        onSettings: () -> Unit = {},
        record: (String) -> Unit = {},
    ) {
        Box(
            Modifier.fillMaxSize().background(Color(0xFF0E7C86)),
        ) {
            Text("صفحة ملونة")
            MenuSheet(
                arabic = true,
                bookmarked = false,
                onClose = onClose,
                tablet = tablet,
                onHome = onHome,
                onNewTab = { record("newTab") },
                onBookmark = { record("bookmark") },
                onShare = { record("share") },
                onLibrary = { record("library$it") },
                onShield = { record("shield") },
                onSync = { record("sync") },
                onSettings = onSettings,
                onFilterStore = { record("filterStore") },
                onTabs = { record("tabs") },
                onDownloads = { record("downloads") },
                onFind = { record("find") },
                onReload = { record("reload") },
                desktopMode = false,
                onToggleDesktop = { record("desktop") },
                textZoom = 100,
                onZoom = { record("zoom$it") },
            )
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h1280dp")
    fun tabletMenu252TransparentLayerOutsideTapCloses() {
        var showMenu by mutableStateOf(true)
        var homeOpened = false
        content(arabic = true) {
            if (showMenu) {
                menuOverColouredPage(
                    tablet = true,
                    onClose = { showMenu = false },
                    onHome = { homeOpened = true; showMenu = false },
                )
            } else {
                Text("رجعنا للصفحة")
            }
        }
        composeRule.onNodeWithTag("phase16-slim-menu")
            .assertIsDisplayed()
            .assertWidthIsEqualTo(252.dp)
        // The page is still composed under the transparent layer.
        composeRule.onNodeWithText("صفحة ملونة").assertExists()
        // Home is the first row (above New tab) and returns home.
        val homeTop = composeRule.onNodeWithContentDescription("الرئيسية")
            .fetchSemanticsNode().boundsInRoot.top
        val newTabTop = composeRule.onNodeWithContentDescription("تبويب جديد")
            .fetchSemanticsNode().boundsInRoot.top
        assertTrue(homeTop < newTabTop)
        composeRule.onNodeWithContentDescription("الرئيسية").performClick()
        assertTrue(homeOpened)
        composeRule.onNodeWithText("رجعنا للصفحة").assertIsDisplayed()

        // Reopen: a tap outside the menu (on the transparent
        // layer) closes it.
        composeRule.runOnIdle { showMenu = true }
        composeRule.onNodeWithTag("phase16-slim-menu").assertIsDisplayed()
        composeRule.onNodeWithTag("phase1602-menu-scrim").performClick()
        composeRule.onNodeWithTag("phase16-slim-menu").assertDoesNotExist()
        composeRule.onNodeWithText("رجعنا للصفحة").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h915dp")
    fun phoneMenu224Max58PercentScrollsAndOutsideTapCloses() {
        var showMenu by mutableStateOf(true)
        var settingsOpened = false
        content(arabic = true) {
            if (showMenu) {
                menuOverColouredPage(
                    tablet = false,
                    onClose = { showMenu = false },
                    onSettings = { settingsOpened = true },
                )
            } else {
                Text("رجعنا للصفحة")
            }
        }
        val menu = composeRule.onNodeWithTag("phase16-slim-menu")
            .assertIsDisplayed()
            .assertWidthIsEqualTo(224.dp)
        // At most 58% of the 915dp screen, and (content is taller)
        // actually capped there, so the rest must scroll.
        val heightDp = menu.fetchSemanticsNode().boundsInRoot.height /
            composeRule.density.density
        assertTrue("menu height ${heightDp}dp > 58% of 915dp",
            heightDp <= 915f * 0.58f + 1f)
        assertTrue("menu height ${heightDp}dp not capped near 58%",
            heightDp >= 915f * 0.58f - 2f)
        // Home first, visible without scrolling.
        composeRule.onNodeWithContentDescription("الرئيسية")
            .assertIsDisplayed()
        // The last row is reachable by scrolling inside the menu.
        composeRule.onNodeWithContentDescription("الإعدادات")
            .performScrollTo().performClick()
        assertTrue(settingsOpened)
        // Outside tap on the transparent layer closes it. (A real
        // coordinate outside the menu: the scrim node's centre is
        // inside the phone menu, so performClick would hit it.)
        composeRule.onNodeWithTag("phase1602-menu-scrim")
            .performTouchInput { click(Offset(350f, 100f)) }
        composeRule.onNodeWithTag("phase16-slim-menu").assertDoesNotExist()
        composeRule.onNodeWithText("رجعنا للصفحة").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h1280dp")
    fun everyMenuRowIsWired() {
        val tapped = mutableListOf<String>()
        content(arabic = true) {
            menuOverColouredPage(
                tablet = true,
                onClose = { tapped += "close" },
                onHome = { tapped += "home" },
                onSettings = { tapped += "settings" },
                record = { tapped += it },
            )
        }
        fun tapRow(label: String) {
            composeRule.onNodeWithContentDescription(label)
                .performScrollTo().performClick()
        }
        tapRow("الرئيسية")
        tapRow("تبويب جديد")
        tapRow("أضف علامة")
        tapRow("مشاركة الرابط")
        tapRow("التبويبات")
        tapRow("التنزيلات")
        tapRow("بحث داخل الصفحة")
        tapRow("إعادة تحميل الصفحة")
        tapRow("وضع سطح المكتب: مقفول · اضغط للتشغيل")
        composeRule.onNodeWithContentDescription("تصغير نص الصفحة")
            .performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("تكبير نص الصفحة")
            .performScrollTo().performClick()
        tapRow("حماية هذا الموقع")
        tapRow("متجر قوائم الحجب")
        tapRow("العلامات")
        tapRow("السجل")
        tapRow("المزامنة المحلية · من غير حساب")
        tapRow("الإعدادات")
        composeRule.onNodeWithContentDescription("إغلاق القائمة")
            .performScrollTo().performClick()
        assertEquals(
            listOf(
                "home", "newTab", "bookmark", "share", "tabs",
                "downloads", "find", "reload", "desktop", "zoom-25",
                "zoom25", "shield", "filterStore", "library0",
                "library1", "sync", "settings", "close",
            ),
            tapped,
        )
    }
}
