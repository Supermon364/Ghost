package com.pharaohghost.browser

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import com.pharaohghost.browser.core.BrowserLink
import com.pharaohghost.browser.core.BrowserTab
import com.pharaohghost.browser.core.StoreTheme
import com.pharaohghost.browser.core.StoreThemeFile
import com.pharaohghost.browser.core.galleryIndexAfter
import com.pharaohghost.browser.core.parseThemeCatalog
import com.pharaohghost.browser.core.sha256Hex
import com.pharaohghost.browser.core.themeFileUrl
import com.pharaohghost.browser.core.verifyThemeFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Phase 11.1 theme-store logic: catalog, flat paths, fingerprints. */
class ThemeStoreLogicTest {

    private fun catalogJson(
        portraitPath: String = "themes/moon-ronin-portrait.webp",
        sha: String = "a".repeat(64),
    ): String = """
    {
      "schema": "pharaoh-ghost-theme-store",
      "version": 2,
      "licenseName": "Pharaoh Ghost Theme License 1.0",
      "imageThemes": [
        {
          "id": "moon-ronin",
          "name": { "ar": "رونين القمر", "en": "Moon Ronin" },
          "description": { "ar": "وصف", "en": "Desc" },
          "kind": "background",
          "minAppVersion": "0.1.0",
          "downloadSizeBytes": 999,
          "files": {
            "theme.json": { "path": "themes/moon-ronin/theme.json", "sizeBytes": 10, "sha256": "$sha" },
            "portrait.webp": { "path": "$portraitPath", "sizeBytes": 1000, "sha256": "$sha" },
            "landscape.webp": { "path": "themes/moon-ronin-landscape.webp", "sizeBytes": 2000, "sha256": "$sha" },
            "preview.jpg": { "path": "themes/moon-ronin-preview.jpg", "sizeBytes": 300, "sha256": "$sha" }
          }
        }
      ]
    }
    """.trimIndent()

    @Test fun catalogParsesFlatPathsAndIgnoresThemeJson() {
        val catalog = parseThemeCatalog(catalogJson())
        assertNotNull(catalog)
        val theme = catalog!!.themes.single()
        assertEquals("moon-ronin", theme.id)
        assertEquals("رونين القمر", theme.nameAr)
        assertEquals("Moon Ronin", theme.nameEn)
        assertEquals("themes/moon-ronin-portrait.webp", theme.portrait.path)
        assertEquals("themes/moon-ronin-landscape.webp", theme.landscape.path)
        assertEquals("themes/moon-ronin-preview.jpg", theme.preview.path)
        // Download size is portrait + landscape, recomputed not trusted.
        assertEquals(3000L, theme.downloadSizeBytes)
        assertEquals(
            "https://raw.githubusercontent.com/Supermon364/pharaoh-ghost-themes/main/" +
                "themes/moon-ronin-portrait.webp",
            themeFileUrl(theme.portrait.path),
        )
    }

    @Test fun catalogRejectsNestedPathsAndBadFingerprints() {
        assertNull(parseThemeCatalog(catalogJson(portraitPath = "themes/moon-ronin/portrait.webp")))
        assertNull(parseThemeCatalog(catalogJson(portraitPath = "themes/other-portrait.webp")))
        assertNull(parseThemeCatalog(catalogJson(sha = "not-a-sha")))
        assertNull(parseThemeCatalog(catalogJson(sha = "a".repeat(63))))
        assertNull(parseThemeCatalog("{}"))
        assertNull(themeFileUrl("../catalog.json"))
        assertNull(themeFileUrl("themes/nested/file.webp"))
    }

    @Test fun fingerprintVerificationRejectsWrongBytes() {
        val bytes = "theme-image-bytes".toByteArray()
        val good = StoreThemeFile("themes/x-portrait.webp", bytes.size.toLong(), sha256Hex(bytes))
        assertTrue(verifyThemeFile(bytes, good))
        // Wrong fingerprint: must not activate.
        assertFalse(verifyThemeFile(bytes, good.copy(sha256 = "b".repeat(64))))
        // Wrong size: must not activate.
        assertFalse(verifyThemeFile(bytes, good.copy(sizeBytes = bytes.size + 1L)))
        assertFalse(verifyThemeFile("tampered".toByteArray(), good))
    }

    @Test fun galleryArrowsWrapAround() {
        assertEquals(1, galleryIndexAfter(0, 16, 1))
        assertEquals(0, galleryIndexAfter(15, 16, 1))
        assertEquals(15, galleryIndexAfter(0, 16, -1))
        assertEquals(0, galleryIndexAfter(0, 0, 1))
    }
}

/** Phase 11.1 theme-store UI: gallery, active state, themed home. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThemeStoreUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun theme(id: String, ar: String, en: String) = StoreTheme(
        id = id,
        nameAr = ar,
        nameEn = en,
        descriptionAr = "وصف $ar",
        descriptionEn = "Desc $en",
        downloadSizeBytes = 1_200_000,
        portrait = StoreThemeFile("themes/$id-portrait.webp", 600_000, "a".repeat(64)),
        landscape = StoreThemeFile("themes/$id-landscape.webp", 600_000, "a".repeat(64)),
        preview = StoreThemeFile("themes/$id-preview.jpg", 30_000, "a".repeat(64)),
    )

    private val themes = listOf(
        theme("moon-ronin", "رونين القمر", "Moon Ronin"),
        theme("anubis-moon-temple", "معبد أنوبيس القمري", "Anubis Moon Temple"),
        theme("sakura-phantom", "شبح الساكورا", "Sakura Phantom"),
    )

    private fun arabicContent(content: @androidx.compose.runtime.Composable () -> Unit) {
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme { content() }
            }
        }
    }

    @Test fun galleryArrowsMoveCounterAndNameBothWays() {
        arabicContent {
            ThemeStoreScreen(
                arabic = true,
                themes = themes,
                previews = emptyMap(),
                activeThemeId = null,
                catalogLoading = false,
                catalogError = "",
                downloadingThemeId = null,
                downloadProgress = 0f,
                message = "",
                onClose = {},
                onRetryCatalog = {},
                onApply = {},
                onRemoveActive = {},
            )
        }
        composeRule.onNodeWithText("1 / 3").assertIsDisplayed()
        composeRule.onNodeWithText("رونين القمر").assertIsDisplayed()
        composeRule.onNodeWithText("تفعيل الثيم").assertIsDisplayed()
        // License note is always visible in the store.
        composeRule.onNodeWithText("جوه الشبح الفرعوني بس", substring = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("الثيم اللي بعده").performClick()
        composeRule.onNodeWithText("2 / 3").assertIsDisplayed()
        composeRule.onNodeWithText("معبد أنوبيس القمري").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("الثيم اللي قبله").performClick()
        composeRule.onNodeWithText("1 / 3").assertIsDisplayed()
        composeRule.onNodeWithText("رونين القمر").assertIsDisplayed()
        // Wraps around the start.
        composeRule.onNodeWithContentDescription("الثيم اللي قبله").performClick()
        composeRule.onNodeWithText("3 / 3").assertIsDisplayed()
        composeRule.onNodeWithText("شبح الساكورا").assertIsDisplayed()
    }

    @Test fun applyTapReportsThemeAndActiveStateShowsRemove() {
        var applied: String? = null
        var removed = false
        arabicContent {
            ThemeStoreScreen(
                arabic = true,
                themes = themes,
                previews = emptyMap(),
                activeThemeId = "moon-ronin",
                catalogLoading = false,
                catalogError = "",
                downloadingThemeId = null,
                downloadProgress = 0f,
                message = "",
                onClose = {},
                onRetryCatalog = {},
                onApply = { applied = it.id },
                onRemoveActive = { removed = true },
            )
        }
        // Opens on the active theme, marked active, with remove.
        composeRule.onNodeWithText("✓ مفعّل").assertIsDisplayed()
        composeRule.onNodeWithText("شيل الثيم").performClick()
        assertTrue(removed)
        composeRule.onNodeWithContentDescription("الثيم اللي بعده").performClick()
        composeRule.onNodeWithText("تفعيل الثيم").performClick()
        assertEquals("anubis-moon-temple", applied)
    }

    @Test fun catalogFailureShowsRetryAndKeepsScreenAlive() {
        var retried = false
        arabicContent {
            ThemeStoreScreen(
                arabic = true,
                themes = emptyList(),
                previews = emptyMap(),
                activeThemeId = "moon-ronin",
                catalogLoading = false,
                catalogError = "ما قدرناش نحمّل متجر الثيمات (HTTP 404).",
                downloadingThemeId = null,
                downloadProgress = 0f,
                message = "",
                onClose = {},
                onRetryCatalog = { retried = true },
                onApply = {},
                onRemoveActive = {},
            )
        }
        composeRule.onNodeWithText("HTTP 404", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("الثيم المفعّل عندك هيفضل شغال", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("إعادة المحاولة").performClick()
        assertTrue(retried)
    }

    @Test fun themedHomeIsImageOnlyAndRemovingThemeKeepsHomeEmpty() {
        val bitmap = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
        var themed by mutableStateOf<Bitmap?>(bitmap)
        arabicContent {
            HomeScreen(
                themeBitmap = themed,
                arabic = true,
                protectionOn = true,
                bookmarks = listOf(BrowserLink("Example", "https://example.com")),
                onOpen = {},
                onLibrary = {},
                onSync = {},
                onSettings = {},
            )
        }
        composeRule.onNodeWithContentDescription("خلفية الثيم").assertIsDisplayed()
        composeRule.onNodeWithText("اختصاراتك").assertDoesNotExist()
        composeRule.onNodeWithText("Your shortcuts").assertDoesNotExist()
        composeRule.onNodeWithText("وصول سريع").assertDoesNotExist()
        composeRule.onNodeWithText("Quick access").assertDoesNotExist()
        composeRule.onNodeWithText("هتروح فين النهاردة؟").assertDoesNotExist()
        composeRule.onNodeWithText("Google").assertDoesNotExist()
        // Owner rule 2026-12-25: removing the theme does NOT bring
        // the old home elements back; home stays empty always.
        composeRule.runOnIdle { themed = null }
        composeRule.onNodeWithContentDescription("الشاشة الرئيسية")
            .assertIsDisplayed()
        composeRule.onNodeWithText("هتروح فين النهاردة؟").assertDoesNotExist()
        composeRule.onNodeWithText("اختصاراتك").assertDoesNotExist()
        composeRule.onNodeWithText("وصول سريع").assertDoesNotExist()
    }

    @Test fun historyClockReplacesPgOnThemedHomeAndOpensHistory() {
        var historyOpened = false
        arabicContent {
            ToolbarRow(
                arabic = true,
                activeTab = BrowserTab(1, "الرئيسية", "about:home"),
                blockedCount = 0,
                primary = androidx.compose.ui.graphics.Color(0xFF06424A),
                onNavigate = {},
                onShield = {},
                onMenu = {},
                tabCount = 1,
                onTabs = {},
                onHistory = { historyOpened = true },
            )
        }
        composeRule.onNodeWithText("ش").assertDoesNotExist()
        composeRule.onNodeWithText("PG").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("السجل").performClick()
        assertTrue(historyOpened)
    }

    @Test fun historyClockFixedOnWebPageNeverPg() {
        // Phase 16.02 (owner-approved): the History clock is fixed
        // in the toolbar on a web page too and never turns into
        // PG/ش; returning home moved to the menu's Home row.
        var historyOpened = false
        arabicContent {
            ToolbarRow(
                arabic = true,
                activeTab = BrowserTab(1, "Example", "https://example.com"),
                blockedCount = 0,
                primary = androidx.compose.ui.graphics.Color(0xFF06424A),
                onNavigate = {},
                onShield = {},
                onMenu = {},
                tabCount = 1,
                onTabs = {},
                onHistory = { historyOpened = true },
            )
        }
        composeRule.onNodeWithText("ش").assertDoesNotExist()
        composeRule.onNodeWithText("PG").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("الرئيسية")
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription("السجل").performClick()
        assertTrue(historyOpened)
    }
}
