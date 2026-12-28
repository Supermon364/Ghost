package com.pharaohghost.browser

import com.pharaohghost.browser.core.BackAction
import com.pharaohghost.browser.core.BrowserLink
import com.pharaohghost.browser.core.BrowserTab
import com.pharaohghost.browser.core.HOME_URL_CORE
import com.pharaohghost.browser.core.PassphraseCheck
import com.pharaohghost.browser.core.ShieldStatus
import com.pharaohghost.browser.core.DownloadCodec
import com.pharaohghost.browser.core.DownloadRecord
import com.pharaohghost.browser.core.TabSession
import com.pharaohghost.browser.core.pushRecentlyClosed
import com.pharaohghost.browser.core.searchTabs
import com.pharaohghost.browser.core.stepTextZoom
import com.pharaohghost.browser.core.backAction
import com.pharaohghost.browser.core.checkExportPassphrase
import com.pharaohghost.browser.core.checkImportPassphrase
import com.pharaohghost.browser.core.homeShortcuts
import com.pharaohghost.browser.core.shieldStatus
import com.pharaohghost.browser.core.toggleBookmark
import com.pharaohghost.browser.core.OnboardingProtection
import com.pharaohghost.browser.core.historyUrlsToPrune
import com.pharaohghost.browser.core.recommendedOnboardingChoices
import com.pharaohghost.browser.core.DefaultBrowserAction
import com.pharaohghost.browser.core.defaultBrowserAction
import com.pharaohghost.browser.core.deleteLegacyRemovedFeatureFiles
import com.pharaohghost.browser.core.legacyRemovedFeaturePrefKeys
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UI interaction tests with only the libraries already in the project.
 * They drive the exact functions MainActivity's click handlers call,
 * simulating tap sequences. They cannot verify pixels, touch targets
 * or WebView rendering — that still needs a device/emulator.
 */
class UiLogicTest {

    @Test fun defaultBrowserButtonAlwaysHasAVisiblePath() {
        // Regression (owner device): the welcome button tapped and
        // nothing happened. Every state must pick a visible action.
        // Already the default: say so, on any Android version.
        assertEquals(
            DefaultBrowserAction.ALREADY_DEFAULT,
            defaultBrowserAction(sdkInt = 35, roleAvailable = true, roleHeld = true),
        )
        assertEquals(
            DefaultBrowserAction.ALREADY_DEFAULT,
            defaultBrowserAction(sdkInt = 26, roleAvailable = null, roleHeld = true),
        )
        // Android 10+ with the browser role available: system request.
        assertEquals(
            DefaultBrowserAction.REQUEST_ROLE,
            defaultBrowserAction(sdkInt = 29, roleAvailable = true, roleHeld = false),
        )
        assertEquals(
            DefaultBrowserAction.REQUEST_ROLE,
            defaultBrowserAction(sdkInt = 35, roleAvailable = true, roleHeld = null),
        )
        // Older Android, role unavailable, or role state unreadable:
        // open system default-apps settings instead of silence.
        assertEquals(
            DefaultBrowserAction.OPEN_SETTINGS,
            defaultBrowserAction(sdkInt = 28, roleAvailable = null, roleHeld = false),
        )
        assertEquals(
            DefaultBrowserAction.OPEN_SETTINGS,
            defaultBrowserAction(sdkInt = 26, roleAvailable = null, roleHeld = null),
        )
        assertEquals(
            DefaultBrowserAction.OPEN_SETTINGS,
            defaultBrowserAction(sdkInt = 35, roleAvailable = false, roleHeld = false),
        )
        assertEquals(
            DefaultBrowserAction.OPEN_SETTINGS,
            defaultBrowserAction(sdkInt = 35, roleAvailable = null, roleHeld = null),
        )
    }

    @Test fun legacyRemovedFeatureCleanupTouchesNothingCurrent() {
        // Preference keys: only the removed feature's toggle and its
        // updated-stamp shape match; live settings never do.
        assertEquals(
            setOf("legacy_ads", "updated_legacy_ads"),
            legacyRemovedFeaturePrefKeys(
                setOf(
                    "legacy_ads", "updated_legacy_ads",
                    "arabic", "protection", "popup_blocker", "allow_hosts",
                    "hagezi_tier", "lists13_enabled", "cosmetic_hiding",
                    "updated_easylist", "entries_easylist",
                    "updated_pro-mini", "site_permissions_v1",
                ),
            ),
        )
        assertTrue(legacyRemovedFeaturePrefKeys(emptySet()).isEmpty())
        // Files: the removed list + temp go; current store lists and
        // their temp files stay; a same-named directory stays.
        val dir = Files.createTempDirectory("pg-filters").toFile()
        try {
            File(dir, "legacy-ads.txt").writeText("old")
            File(dir, "legacy-ads.txt.tmp").writeText("old")
            File(dir, "tif-mini.txt").writeText("current")
            File(dir, "tif-mini.txt.tmp").writeText("current")
            File(dir, "pro-mini.txt").writeText("current")
            File(dir, "tif-medium.txt").writeText("current")
            File(dir, "folder-ads.txt").mkdirs()
            assertEquals(2, deleteLegacyRemovedFeatureFiles(dir))
            assertFalse(File(dir, "legacy-ads.txt").exists())
            assertFalse(File(dir, "legacy-ads.txt.tmp").exists())
            assertTrue(File(dir, "tif-mini.txt").isFile)
            assertTrue(File(dir, "tif-mini.txt.tmp").isFile)
            assertTrue(File(dir, "pro-mini.txt").isFile)
            assertTrue(File(dir, "tif-medium.txt").isFile)
            assertTrue(File(dir, "folder-ads.txt").isDirectory)
            // Second run (every later startup) is a no-op.
            assertEquals(0, deleteLegacyRemovedFeatureFiles(dir))
            assertEquals(
                0,
                deleteLegacyRemovedFeatureFiles(File(dir, "does-not-exist")),
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun sessionOf(vararg tabs: BrowserTab, active: Int = tabs.first().id) =
        TabSession(tabs.toMutableList(), active)

    @Test fun tabletCloseButtonRemovesTab() {
        // Regression: owner screenshot, × on tablet tab strip did nothing.
        val session = sessionOf(
            BrowserTab(1, "الرئيسية", HOME_URL_CORE),
            BrowserTab(2, "Example Domain", "https://example.com"),
            active = 1,
        )
        session.close(2, "الرئيسية") // tap × on Example Domain
        assertEquals(1, session.tabs.size)
        assertEquals("الرئيسية", session.active().title)
        session.close(1, "الرئيسية") // tap × on the last tab
        assertEquals(1, session.tabs.size)
        assertEquals(HOME_URL_CORE, session.active().url)
    }

    @Test fun closingActiveTabMovesFocusAndNewTabOpensHome() {
        val session = sessionOf(
            BrowserTab(1, "A", "https://a.example"),
            BrowserTab(2, "B", "https://b.example"),
            BrowserTab(3, "C", "https://c.example"),
            active = 2,
        )
        session.close(2, "Home")
        assertEquals(listOf(1, 3), session.tabs.map { it.id })
        assertEquals(3, session.activeId)
        val created = session.newTab("Home") // tap + / New tab
        assertEquals(HOME_URL_CORE, created.url)
        assertEquals(created.id, session.activeId)
        session.select(1) // tap first chip
        assertEquals("A", session.active().title)
        session.select(999) // stale tap must not crash or move focus
        assertEquals(1, session.activeId)
    }

    @Test fun omniboxOpenReplacesActiveTabOnly() {
        val session = sessionOf(
            BrowserTab(1, "Home", HOME_URL_CORE),
            BrowserTab(2, "B", "https://b.example"),
            active = 1,
        )
        session.open("https://example.com", "Example")
        assertEquals("https://example.com", session.tabs[0].url)
        assertEquals("https://b.example", session.tabs[1].url)
    }

    @Test fun backButtonOrderAndExit() {
        assertEquals(BackAction.CLOSE_OVERLAY, backAction(true, "https://x.example", true, 2))
        assertEquals(BackAction.PAGE_BACK, backAction(false, "https://x.example", true, 1))
        assertEquals(BackAction.GO_HOME, backAction(false, "https://x.example", false, 1))
        assertEquals(BackAction.CLOSE_TAB, backAction(false, HOME_URL_CORE, false, 2))
        // Regression: Back on Home with one tab must exit, not trap the user.
        assertEquals(BackAction.EXIT, backAction(false, HOME_URL_CORE, false, 1))
    }

    @Test fun menuBookmarkToggleAddsThenRemoves() {
        val bookmarks = mutableListOf<BrowserLink>()
        val item = BrowserLink("Example", "https://example.com")
        assertTrue(toggleBookmark(bookmarks, item))
        assertEquals(listOf(item), bookmarks)
        assertFalse(toggleBookmark(bookmarks, item))
        assertTrue(bookmarks.isEmpty())
    }

    @Test fun homeShortcutsHaveNoRecentAndAreCapped() {
        val bookmarks = (1..6).map { BrowserLink("B$it", "https://b$it.example") }
        val defaults = listOf(
            BrowserLink("Google", "https://www.google.com"),
            BrowserLink("B1 duplicate", "https://b1.example"),
        )
        val shortcuts = homeShortcuts(bookmarks, defaults)
        assertEquals(5, shortcuts.size) // 4 bookmarks + Google, duplicate dropped
        assertEquals("B1", shortcuts.first().title)
        assertTrue(shortcuts.none { it.title.contains("Recent") || it.title.contains("قريب") })
    }

    @Test fun shieldWordsMatchConnection() {
        assertEquals(ShieldStatus.HTTPS, shieldStatus("https://example.com"))
        assertEquals(ShieldStatus.HTTP_NOT_SECURE, shieldStatus("http://example.com"))
        assertEquals(ShieldStatus.INTERNAL, shieldStatus(HOME_URL_CORE))
    }

    @Test fun syncPassphraseRules() {
        assertEquals(PassphraseCheck.TOO_SHORT, checkExportPassphrase("short"))
        assertEquals(PassphraseCheck.OK, checkExportPassphrase("12345678"))
        assertEquals(PassphraseCheck.EMPTY, checkImportPassphrase(""))
        assertEquals(PassphraseCheck.OK, checkImportPassphrase("x"))
    }

    @Test fun tabSearchRecentlyClosedAndZoom() {
        val tabs = listOf(
            BrowserTab(1, "أخبار مصر", "https://news.example"),
            BrowserTab(2, "Example", "https://example.com"),
        )
        assertEquals(listOf(1), searchTabs(tabs, "أخبار").map { it.id })
        assertEquals(listOf(2), searchTabs(tabs, "EXAMPLE.com").map { it.id })
        assertEquals(2, searchTabs(tabs, " ").size)
        var closed = pushRecentlyClosed(emptyList(), BrowserLink("A", "https://a.example"))
        closed = pushRecentlyClosed(closed, BrowserLink("B", "https://b.example"))
        closed = pushRecentlyClosed(closed, BrowserLink("A2", "https://a.example"))
        assertEquals(listOf("A2", "B"), closed.map { it.title })
        assertEquals(closed, pushRecentlyClosed(closed, BrowserLink("Home", HOME_URL_CORE)))
        assertEquals(125, stepTextZoom(100, 25))
        assertEquals(200, stepTextZoom(190, 25))
        assertEquals(50, stepTextZoom(60, -25))
    }

    @Test fun downloadCodecRoundTripsAndProgress() {
        val record = DownloadRecord(
            42L, "ملف\tتجربة.pdf", "https://example.com/f.pdf",
            "application/pdf", 123L, status = 2,
            downloadedBytes = 50, totalBytes = 200,
        )
        val decoded = DownloadCodec.decode(DownloadCodec.encode(listOf(record)))
        assertEquals(1, decoded.size)
        assertEquals(42L, decoded[0].id)
        assertEquals("ملف تجربة.pdf", decoded[0].fileName)
        assertEquals(25, record.progressPercent)
        assertTrue(DownloadCodec.decode("garbage").isEmpty())
    }

    @Test fun onboardingRecommendedAndHistoryRetention() {
        val recommended = recommendedOnboardingChoices(arabic = true)
        assertEquals(OnboardingProtection.STANDARD, recommended.protection)
        assertTrue(recommended.downloadProMini)
        assertEquals(0, recommended.historyRetentionDays)
        val now = 100L * 24 * 60 * 60 * 1000
        val times = mapOf(
            "https://old.example" to 0L,
            "https://new.example" to now,
        )
        assertEquals(
            setOf("https://old.example"),
            historyUrlsToPrune(
                listOf("https://old.example", "https://new.example", "https://unknown.example"),
                times, retentionDays = 30, nowMillis = now,
            ),
        )
        assertTrue(
            historyUrlsToPrune(listOf("https://old.example"), times, 0, now).isEmpty(),
        )
    }
}

/** Phase 11 warning-page rules: the exact locked decision logic. */
class WarningPagesLogicTest {

    @Test fun sslWarningHasBackOnlyAndNoProceedAction() {
        assertEquals(
            listOf(com.pharaohghost.browser.core.WarningAction.BACK_TO_SAFETY),
            com.pharaohghost.browser.core.availableWarningActions(
                com.pharaohghost.browser.core.WarningKind.SSL, detailsShown = false,
            ),
        )
        // Even with "details" somehow shown, SSL never gains proceed.
        assertEquals(
            listOf(com.pharaohghost.browser.core.WarningAction.BACK_TO_SAFETY),
            com.pharaohghost.browser.core.availableWarningActions(
                com.pharaohghost.browser.core.WarningKind.SSL, detailsShown = true,
            ),
        )
    }

    @Test fun safeBrowsingProceedOnlyAfterDetails() {
        val before = com.pharaohghost.browser.core.availableWarningActions(
            com.pharaohghost.browser.core.WarningKind.SAFE_BROWSING, detailsShown = false,
        )
        assertFalse(
            before.contains(com.pharaohghost.browser.core.WarningAction.PROCEED_SESSION),
        )
        assertTrue(
            before.contains(com.pharaohghost.browser.core.WarningAction.DETAILS),
        )
        val after = com.pharaohghost.browser.core.availableWarningActions(
            com.pharaohghost.browser.core.WarningKind.SAFE_BROWSING, detailsShown = true,
        )
        assertTrue(
            after.contains(com.pharaohghost.browser.core.WarningAction.PROCEED_SESSION),
        )
        assertTrue(
            after.contains(com.pharaohghost.browser.core.WarningAction.BACK_TO_SAFETY),
        )
    }

    @Test fun sessionDangerExceptionIsExactHostAndForgettable() {
        val session = com.pharaohghost.browser.core.SessionDangerExceptions()
        assertFalse(session.isAllowed("phishing.example"))
        assertTrue(session.allow("Phishing.Example"))
        assertTrue(session.isAllowed("phishing.example"))
        assertFalse(session.isAllowed("other.example"))
        assertFalse(session.isAllowed("sub.phishing.example"))
        assertEquals(setOf("phishing.example"), session.hosts)
        session.clear() // closing the app forgets it; nothing persisted
        assertFalse(session.isAllowed("phishing.example"))
    }

    @Test fun sslAndThreatCodesMapToPlainReasons() {
        assertEquals(
            com.pharaohghost.browser.core.SslReason.EXPIRED,
            com.pharaohghost.browser.core.sslReasonForPrimaryError(1),
        )
        assertEquals(
            com.pharaohghost.browser.core.SslReason.HOSTNAME_MISMATCH,
            com.pharaohghost.browser.core.sslReasonForPrimaryError(2),
        )
        assertEquals(
            com.pharaohghost.browser.core.SslReason.UNTRUSTED,
            com.pharaohghost.browser.core.sslReasonForPrimaryError(3),
        )
        assertEquals(
            com.pharaohghost.browser.core.SafeThreat.PHISHING,
            com.pharaohghost.browser.core.safeThreatForType(2),
        )
        assertEquals(
            com.pharaohghost.browser.core.SafeThreat.MALWARE,
            com.pharaohghost.browser.core.safeThreatForType(1),
        )
        assertEquals(
            "expired.badssl.com",
            com.pharaohghost.browser.core.hostOfUrl("https://expired.badssl.com/path?q=1"),
        )
        assertEquals(null, com.pharaohghost.browser.core.hostOfUrl("about:home"))
    }
}
