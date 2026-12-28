package com.pharaohghost.browser

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pharaohghost.browser.core.BrowserDataStore
import com.pharaohghost.browser.core.BrowserDatabase
import com.pharaohghost.browser.core.LegacyBrowserData
import com.pharaohghost.browser.core.StructuredDataStore
import com.pharaohghost.browser.core.BrowserDataSnapshot
import com.pharaohghost.browser.core.toSnapshot
import com.pharaohghost.browser.core.BrowserLink
import com.pharaohghost.browser.core.BrowserTab
import com.pharaohghost.browser.core.BookmarkCodec
import com.pharaohghost.browser.core.DeviceClass
import com.pharaohghost.browser.core.DownloadCodec
import com.pharaohghost.browser.core.DownloadRecord
import com.pharaohghost.browser.core.HistoryCodec
import com.pharaohghost.browser.core.LOW_STORAGE_BYTES
import com.pharaohghost.browser.core.LinkCodec
import com.pharaohghost.browser.core.SitePermission
import com.pharaohghost.browser.core.SitePermissionStore
import com.pharaohghost.browser.core.StoredSiteDecision
import com.pharaohghost.browser.core.TabCodec
import com.pharaohghost.browser.core.USER_DATA_EXPORT_SCHEMA
import com.pharaohghost.browser.core.buildUserDataExportJson
import com.pharaohghost.browser.core.decodeLegacyBrowserData
import com.pharaohghost.browser.core.livePageCapForRam
import com.pharaohghost.browser.core.livePageEvictions
import com.pharaohghost.browser.core.openBrowserDataStore
import com.pharaohghost.browser.core.shouldWarnLowStorage
import com.pharaohghost.browser.core.shouldWarnOldWebView
import com.pharaohghost.browser.core.webViewMajorVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Phase 15 logic: RAM tiers and LRU eviction, warning thresholds at
 * their boundaries, and the user-data export document (schema,
 * contents, and the absence of any secret-bearing key).
 */
class Phase15LogicTest {

    private val gib = 1024L * 1024L * 1024L

    @Test fun livePageCapFollowsRamTiers() {
        assertEquals(3, livePageCapForRam(0))
        assertEquals(3, livePageCapForRam(-1))
        assertEquals(3, livePageCapForRam(2 * gib))
        assertEquals(4, livePageCapForRam(3 * gib))
        assertEquals(5, livePageCapForRam(4 * gib))
        assertEquals(6, livePageCapForRam(6 * gib))
        assertEquals(8, livePageCapForRam(8 * gib))
        assertEquals(10, livePageCapForRam(12 * gib))
        assertEquals(10, livePageCapForRam(16 * gib))
    }

    @Test fun evictionIsLruAndNeverTouchesActiveTab() {
        val lastUsed = mapOf(1 to 100L, 2 to 200L, 3 to 300L, 4 to 50L, 5 to 400L)
        // Cap 3 with 5 live: two oldest non-active go, even though
        // the active tab (4) is the oldest of all.
        assertEquals(
            listOf(1, 2),
            livePageEvictions(setOf(1, 2, 3, 4, 5), lastUsed, activeTabId = 4, cap = 3),
        )
        // At or under the cap nothing is evicted.
        assertTrue(livePageEvictions(setOf(1, 2, 3), lastUsed, 1, cap = 3).isEmpty())
        assertTrue(livePageEvictions(setOf(1), lastUsed, 1, cap = 3).isEmpty())
        // Unknown last-used counts as oldest.
        assertEquals(
            listOf(9),
            livePageEvictions(setOf(9, 2, 3), lastUsed, activeTabId = 3, cap = 2),
        )
    }

    @Test fun oldWebViewWarningBoundaries() {
        assertEquals(131, webViewMajorVersion("131.0.6778.39"))
        assertEquals(120, webViewMajorVersion("120.0.6099.43"))
        assertEquals(null, webViewMajorVersion(null))
        assertEquals(null, webViewMajorVersion(""))
        assertEquals(null, webViewMajorVersion("unknown"))
        assertTrue(shouldWarnOldWebView(119, lastWarnedMajor = 0))
        assertFalse(shouldWarnOldWebView(120, lastWarnedMajor = 0))
        assertFalse(shouldWarnOldWebView(131, lastWarnedMajor = 0))
        // Dismissed for this version: quiet. A different old version
        // (downgrade/reinstall) warns again.
        assertFalse(shouldWarnOldWebView(119, lastWarnedMajor = 119))
        assertTrue(shouldWarnOldWebView(118, lastWarnedMajor = 119))
        assertFalse(shouldWarnOldWebView(null, lastWarnedMajor = 0))
    }

    @Test fun lowStorageWarningBoundariesAndSnooze() {
        val now = 1_800_000_000_000L
        assertTrue(shouldWarnLowStorage(LOW_STORAGE_BYTES - 1, 0L, now))
        assertTrue(shouldWarnLowStorage(0L, 0L, now))
        assertFalse(shouldWarnLowStorage(LOW_STORAGE_BYTES, 0L, now))
        assertFalse(shouldWarnLowStorage(LOW_STORAGE_BYTES * 4, 0L, now))
        assertFalse(shouldWarnLowStorage(-1L, 0L, now))
        // Dismissed yesterday: snoozed. Dismissed 8 days ago: warn.
        assertFalse(
            shouldWarnLowStorage(1024L, now - 24L * 3600 * 1000, now),
        )
        assertTrue(
            shouldWarnLowStorage(1024L, now - 8L * 24 * 3600 * 1000, now),
        )
    }

    @Test fun exportDocumentCarriesUserDataAndNoSecrets() {
        val json = buildUserDataExportJson(
            exportedAtMillis = 123456789L,
            appVersionName = "0.1.0-phase15",
            bookmarks = listOf(
                BrowserLink("موقع \"مهم\"", "https://example.com", "شغل", pinned = true),
            ),
            bookmarkFolders = listOf("شغل"),
            history = listOf(
                BrowserLink("خبر", "https://news.example/a", visitedAt = 999L),
                BrowserLink("قديم", "https://old.example", visitedAt = 0L),
            ),
            downloads = listOf(
                DownloadRecord(7L, "file.pdf", "https://example.com/file.pdf",
                    "application/pdf", 555L, status = 8,
                    downloadedBytes = 10L, totalBytes = 10L),
            ),
            openTabs = listOf(
                BrowserTab(1, "الرئيسية", "about:home", 100L),
                BrowserTab(2, "مثال", "https://example.com", 200L),
            ),
            activeTabId = 2,
            recentlyClosed = listOf(BrowserLink("مقفول", "https://closed.example")),
            allowHosts = setOf("bank.example"),
            sitePermissions = mapOf(
                ("https://meet.example" to SitePermission.CAMERA) to
                    StoredSiteDecision.ALLOW,
            ),
            settings = mapOf("arabic" to "true", "hagezi_tier" to "pro-mini"),
            designProfilesJson = "{\"phone\":{}}",
            activeStoreThemeId = "anubis",
        )
        assertTrue(json.contains("\"schema\": \"$USER_DATA_EXPORT_SCHEMA\""))
        assertTrue(json.contains("\"schemaVersion\": 1"))
        assertTrue(json.contains("\"folder\":\"شغل\""))
        assertTrue(json.contains("\"pinned\":true"))
        assertTrue(json.contains("\\\"مهم\\\""))
        assertTrue(json.contains("\"visitedAt\":999"))
        assertTrue(json.contains("\"fileName\":\"file.pdf\""))
        assertTrue(json.contains("\"active\":true"))
        assertTrue(json.contains("\"active\":false"))
        assertTrue(json.contains("bank.example"))
        assertTrue(json.contains("\"permission\":\"CAMERA\""))
        assertTrue(json.contains("\"hagezi_tier\":\"pro-mini\""))
        assertTrue(json.contains("\"activeStoreThemeId\": \"anubis\""))
        assertTrue(json.contains("\"designProfiles\": {\"phone\":{}}"))
        val lower = json.lowercase()
        for (forbidden in listOf(
            "password", "cookie", "token", "autofill", "passphrase",
            "thumbnail", "favicon",
        )) {
            assertFalse("export must not contain $forbidden", lower.contains(forbidden))
        }
    }
}

/**
 * In-memory [StructuredDataStore] with the same contract as the
 * SQLite implementation: migration is all-or-nothing (a duplicate
 * primary key aborts it and leaves prior state untouched), the
 * migrated flag makes it idempotent, and replacements are whole.
 * Robolectric's native SQLite runtime is not available offline in
 * this sandbox, so these tests cover migration orchestration
 * against this fake, while the exact schema SQL is executed
 * against a real SQLite engine in QA and the Android
 * SQLiteOpenHelper path itself is owner-device territory.
 */
private class FakeStructuredStore : StructuredDataStore {
    private var migrated = false
    private var data = LegacyBrowserData()

    override fun isMigrated(): Boolean = migrated

    override fun migrateLegacyIfNeeded(legacy: LegacyBrowserData): Boolean {
        if (migrated) return true
        // Primary-key conflicts abort before anything is stored,
        // mirroring the SQLite transaction rollback.
        require(legacy.downloads.map { it.id }.distinct().size ==
            legacy.downloads.size) { "duplicate download id" }
        require(legacy.tabs.map { it.id }.distinct().size ==
            legacy.tabs.size) { "duplicate tab id" }
        data = legacy.copy(
            history = legacy.history.take(BrowserDatabase.HISTORY_CAP),
            bookmarkFolders = legacy.bookmarkFolders.distinct(),
        )
        migrated = true
        return true
    }

    override fun loadSnapshot(freshInstall: Boolean): BrowserDataSnapshot =
        data.toSnapshot(freshInstall)

    override fun replaceLibrary(
        bookmarks: List<BrowserLink>,
        folders: List<String>,
        history: List<BrowserLink>,
    ) {
        data = data.copy(
            bookmarks = bookmarks,
            bookmarkFolders = folders.distinct(),
            history = history.take(BrowserDatabase.HISTORY_CAP),
        )
    }

    override fun replaceDownloads(downloads: List<DownloadRecord>) {
        data = data.copy(downloads = downloads)
    }

    override fun replaceTabs(tabs: List<BrowserTab>, activeTabId: Int) {
        data = data.copy(tabs = tabs, activeTabId = activeTabId)
    }

    override fun replaceAllowHosts(hosts: Set<String>) {
        data = data.copy(allowHosts = hosts)
    }

    override fun replaceSitePermissions(
        decisions: Map<Pair<String, SitePermission>, StoredSiteDecision>,
    ) {
        data = data.copy(sitePermissions = decisions)
    }

    override fun replaceRecentlyClosed(items: List<BrowserLink>) {
        data = data.copy(recentlyClosed = items)
    }

    override fun searchBookmarks(query: String): List<BrowserLink> {
        val q = query.trim().lowercase()
        return data.bookmarks.filter {
            q.isEmpty() || it.title.lowercase().contains(q) ||
                it.url.lowercase().contains(q) ||
                it.folder.lowercase().contains(q)
        }.sortedByDescending { it.pinned }
    }

    override fun searchHistory(query: String): List<BrowserLink> {
        val q = query.trim().lowercase()
        return data.history.filter {
            q.isEmpty() || it.title.lowercase().contains(q) ||
                it.url.lowercase().contains(q)
        }
    }
}

/**
 * Phase 15 database orchestration: migration from exact 14.1
 * preference formats, idempotency, failure fallback without loss,
 * CRUD + search semantics, session save/restore, and the schema
 * definition itself.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Phase15DatabaseTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun prefs(name: String) =
        context.getSharedPreferences(name, Context.MODE_PRIVATE)

    /** Seed preferences exactly as 14.1 wrote them. */
    private fun seedLegacy141(name: String) {
        val bookmarks = listOf(
            BrowserLink("مثال", "https://example.com", "شغل", pinned = true),
            BrowserLink("أخبار", "https://news.example", "", pinned = false),
        )
        val history = listOf(
            BrowserLink("خبر النهارده", "https://news.example/a", visitedAt = 1700000000000L),
            BrowserLink("من غير تاريخ", "https://old.example/b", visitedAt = 0L),
            BrowserLink("وقته في المجموعة القديمة", "https://legacy.example/c", visitedAt = 0L),
        )
        val downloads = listOf(
            DownloadRecord(11L, "a.pdf", "https://example.com/a.pdf",
                "application/pdf", 1000L, status = 8,
                downloadedBytes = 50L, totalBytes = 50L),
            DownloadRecord(12L, "b.zip", "https://example.com/b.zip",
                "application/zip", 2000L, status = 2,
                downloadedBytes = 5L, totalBytes = 100L),
        )
        val tabs = listOf(
            BrowserTab(3, "الرئيسية", "about:home", 3000L),
            BrowserTab(5, "مثال", "https://example.com", 4000L),
            BrowserTab(8, "أخبار", "https://news.example", 5000L),
        )
        val permissions = SitePermissionStore(
            mapOf(
                ("https://meet.example" to SitePermission.CAMERA) to
                    StoredSiteDecision.ALLOW,
                ("https://maps.example" to SitePermission.LOCATION) to
                    StoredSiteDecision.BLOCK,
            ),
        )
        prefs(name).edit()
            .putString("bookmarks", BookmarkCodec.encode(bookmarks))
            .putString("bookmark_folders", "شغل\nفاضي")
            .putString("history", HistoryCodec.encode(history))
            .putStringSet(
                "history_times",
                setOf("https://legacy.example/c\t1600000000000"),
            )
            .putString("downloads", DownloadCodec.encode(downloads))
            .putString("tabs", TabCodec.encode(tabs))
            .putInt("activeTab", 5)
            .putStringSet("allow_hosts", setOf("bank.example"))
            .putString("site_permissions_v1", permissions.encode())
            .putString(
                "recently_closed",
                LinkCodec.encode(listOf("مقفول" to "https://closed.example")),
            )
            .putBoolean("onboarding_done", true)
            .putBoolean("arabic", true)
            .commit()
    }

    @Test fun migrationFrom141IsLosslessAndRemovesLegacyKeys() {
        val prefsName = "pg15_migrate"
        prefs(prefsName).edit().clear().commit()
        seedLegacy141(prefsName)
        val fake = FakeStructuredStore()

        val store = openBrowserDataStore(
            context, prefs(prefsName), 6000L, storeFactory = { fake },
        )
        assertTrue(store is BrowserDataStore.Database)
        val snap = store.snapshot
        assertFalse(snap.freshInstall)
        assertEquals(2, snap.bookmarks.size)
        assertEquals("شغل", snap.bookmarks[0].folder)
        assertTrue(snap.bookmarks[0].pinned)
        assertEquals(listOf("شغل", "فاضي"), snap.bookmarkFolders)
        assertEquals(3, snap.history.size)
        assertEquals(1700000000000L, snap.history[0].visitedAt)
        assertEquals(0L, snap.history[1].visitedAt)
        // Visit time that only existed in the legacy set survives.
        assertEquals(1600000000000L, snap.history[2].visitedAt)
        assertEquals(listOf(11L, 12L), snap.downloads.map { it.id })
        assertEquals(8, snap.downloads[0].status)
        assertEquals(listOf(3, 5, 8), snap.tabs.map { it.id })
        assertEquals(5, snap.activeTabId)
        assertEquals(setOf("bank.example"), snap.allowHosts)
        assertEquals(2, snap.sitePermissions.size)
        assertEquals(
            StoredSiteDecision.ALLOW,
            snap.sitePermissions["https://meet.example" to SitePermission.CAMERA],
        )
        assertEquals(1, snap.recentlyClosed.size)
        // Legacy structured keys are gone after the verified commit;
        // simple settings stay.
        val after = prefs(prefsName)
        for (key in listOf(
            "bookmarks", "bookmark_folders", "history", "history_times",
            "downloads", "tabs", "activeTab", "allow_hosts",
            "site_permissions_v1", "recently_closed",
        )) {
            assertFalse("legacy key $key removed", after.contains(key))
        }
        assertTrue(after.contains("onboarding_done"))
        assertTrue(after.contains("arabic"))

        // Reopening (next app start) reads the store, no dupes, and
        // does not re-migrate over newer data.
        val again = openBrowserDataStore(
            context, prefs(prefsName), 7000L, storeFactory = { fake },
        )
        assertTrue(again is BrowserDataStore.Database)
        assertEquals(2, again.snapshot.bookmarks.size)
        assertEquals(3, again.snapshot.history.size)
        assertEquals(3, again.snapshot.tabs.size)
        assertEquals(5, again.snapshot.activeTabId)
    }

    @Test fun migrationIsIdempotentWhenRunTwice() {
        val prefsName = "pg15_twice"
        prefs(prefsName).edit().clear().commit()
        seedLegacy141(prefsName)
        val legacy = decodeLegacyBrowserData(prefs(prefsName), 6000L)
        val fake = FakeStructuredStore()
        assertTrue(fake.migrateLegacyIfNeeded(legacy))
        assertTrue(fake.migrateLegacyIfNeeded(legacy))
        val snap = fake.loadSnapshot(freshInstall = false)
        assertEquals(2, snap.bookmarks.size)
        assertEquals(3, snap.tabs.size)
        assertEquals(1, snap.allowHosts.size)
    }

    @Test fun failedMigrationFallsBackToLegacyDataUntouched() {
        val prefsName = "pg15_fail"
        prefs(prefsName).edit().clear().commit()
        seedLegacy141(prefsName)
        // Corrupt the downloads blob with a duplicate DownloadManager
        // id: migration must abort and leave preferences untouched.
        val dup = listOf(
            DownloadRecord(11L, "a.pdf", "https://example.com/a.pdf",
                "application/pdf", 1000L),
            DownloadRecord(11L, "a2.pdf", "https://example.com/a2.pdf",
                "application/pdf", 1001L),
        )
        prefs(prefsName).edit()
            .putString("downloads", DownloadCodec.encode(dup)).commit()
        val fake = FakeStructuredStore()

        val store = openBrowserDataStore(
            context, prefs(prefsName), 6000L, storeFactory = { fake },
        )
        assertTrue(store is BrowserDataStore.LegacyFallback)
        // The app still opens on the user's data, nothing wiped.
        assertEquals(2, store.snapshot.bookmarks.size)
        assertEquals(3, store.snapshot.tabs.size)
        assertTrue(prefs(prefsName).contains("bookmarks"))
        assertTrue(prefs(prefsName).contains("tabs"))
        assertFalse(fake.isMigrated())

        // Fix the blob; the next start migrates cleanly, no dupes
        // from the aborted attempt.
        val fixed = listOf(
            DownloadRecord(11L, "a.pdf", "https://example.com/a.pdf",
                "application/pdf", 1000L),
        )
        prefs(prefsName).edit()
            .putString("downloads", DownloadCodec.encode(fixed)).commit()
        val retry = openBrowserDataStore(
            context, prefs(prefsName), 7000L, storeFactory = { fake },
        )
        assertTrue(retry is BrowserDataStore.Database)
        assertEquals(2, retry.snapshot.bookmarks.size)
        assertEquals(1, retry.snapshot.downloads.size)
        assertFalse(prefs(prefsName).contains("bookmarks"))
    }

    @Test fun freshInstallStartsEmptyAndMigrated() {
        val prefsName = "pg15_fresh"
        prefs(prefsName).edit().clear().commit()
        val fake = FakeStructuredStore()
        val store = openBrowserDataStore(
            context, prefs(prefsName), 1000L, storeFactory = { fake },
        )
        assertTrue(store is BrowserDataStore.Database)
        assertTrue(store.snapshot.freshInstall)
        assertTrue(store.snapshot.bookmarks.isEmpty())
        assertTrue(store.snapshot.tabs.isEmpty())
        assertTrue(fake.isMigrated())
    }

    @Test fun storeCrudSearchAndSessionRoundTrip() {
        val db = FakeStructuredStore()
        db.replaceLibrary(
            bookmarks = listOf(
                BrowserLink("وصفة 100% نجاح", "https://food.example", "طبخ", pinned = true),
                BrowserLink("أخبار الرياضة", "https://sport.example", "", pinned = false),
            ),
            folders = listOf("طبخ"),
            history = listOf(
                BrowserLink("أخبار الصباح", "https://news.example/morning", visitedAt = 10L),
                BrowserLink("طقس", "https://weather.example", visitedAt = 20L),
            ),
        )
        assertEquals(1, db.searchBookmarks("وصفة").size)
        assertEquals("وصفة 100% نجاح", db.searchBookmarks("100%")[0].title)
        assertEquals(1, db.searchBookmarks("طبخ").size)
        assertEquals(1, db.searchHistory("أخبار").size)
        assertEquals(1, db.searchHistory("weather").size)
        assertTrue(db.searchHistory("مش موجود").isEmpty())

        // Session: three tabs, middle active; restore keeps order
        // and active id. Closing one and saving keeps it closed.
        val tabs = listOf(
            BrowserTab(1, "الرئيسية", "about:home", 100L),
            BrowserTab(2, "مثال", "https://example.com", 200L),
            BrowserTab(3, "أخبار", "https://news.example", 300L),
        )
        db.replaceTabs(tabs, activeTabId = 2)
        var snap = db.loadSnapshot(freshInstall = false)
        assertEquals(listOf(1, 2, 3), snap.tabs.map { it.id })
        assertEquals(2, snap.activeTabId)
        assertEquals("https://example.com", snap.tabs[1].url)
        db.replaceTabs(tabs.filter { it.id != 3 }, activeTabId = 2)
        snap = db.loadSnapshot(freshInstall = false)
        assertEquals(listOf(1, 2), snap.tabs.map { it.id })
        // Close-all shape: exactly one Home tab saved.
        db.replaceTabs(
            listOf(BrowserTab(1, "الرئيسية", "about:home", 400L)),
            activeTabId = 1,
        )
        snap = db.loadSnapshot(freshInstall = false)
        assertEquals(1, snap.tabs.size)
        assertEquals("about:home", snap.tabs[0].url)

        db.replaceAllowHosts(setOf("a.example", "b.example"))
        db.replaceSitePermissions(
            mapOf(
                ("https://meet.example" to SitePermission.MICROPHONE) to
                    StoredSiteDecision.BLOCK,
            ),
        )
        db.replaceDownloads(
            listOf(
                DownloadRecord(9L, "x.bin", "https://example.com/x.bin",
                    "application/octet-stream", 42L, status = 8,
                    downloadedBytes = 3L, totalBytes = 3L),
            ),
        )
        db.replaceRecentlyClosed(
            listOf(BrowserLink("مقفول", "https://closed.example")),
        )
        snap = db.loadSnapshot(freshInstall = false)
        assertEquals(setOf("a.example", "b.example"), snap.allowHosts)
        assertEquals(
            StoredSiteDecision.BLOCK,
            snap.sitePermissions["https://meet.example" to SitePermission.MICROPHONE],
        )
        assertEquals(9L, snap.downloads[0].id)
        assertEquals(1, snap.recentlyClosed.size)
    }

    @Test fun schemaV1DefinesEveryTableAndIndex() {
        val schema = BrowserDatabase.SCHEMA_STATEMENTS.joinToString("\n")
        for (table in listOf(
            "meta", "bookmarks", "bookmark_folders", "history",
            "downloads", "tabs", "session_state", "allow_hosts",
            "site_permissions", "recently_closed",
        )) {
            assertTrue(
                "table $table",
                schema.contains("CREATE TABLE $table"),
            )
        }
        assertTrue(schema.contains("idx_bookmarks_url"))
        assertTrue(schema.contains("idx_history_url"))
        assertTrue(schema.contains("idx_history_visited"))
        assertEquals(13, BrowserDatabase.SCHEMA_STATEMENTS.size)
    }
}

/**
 * Phase 15 UI: export-all-data in Settings (Arabic tablet, English
 * phone) and the dismissible stability warning card with both
 * buttons wired.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Phase15UiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun content(
        arabic: Boolean,
        body: @androidx.compose.runtime.Composable () -> Unit,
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
    fun settingsArabicTabletShowsExportAllDataWithWarning() {
        content(arabic = true) {
            SettingsSheet(
                arabic = true,
                protectionOn = true,
                deviceClass = DeviceClass.TABLET,
                onClose = {},
                onToggleLanguage = {},
                onToggleProtection = {},
                onToggleDesign = {},
                onSync = {},
                onClearHistory = {},
                exportUserDataJson = { "{}" },
            )
        }
        composeRule.onNodeWithText("تصدير كل بياناتي (JSON)")
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(
            "تصدير كل بياناتي بيكتب ملف JSON مقروء فيه علاماتك وسجل تصفحك " +
                "وتنزيلاتك وتبويباتك وإعداداتك، من غير أي باسوردات أو كوكيز. " +
                "الملف ده مش مشفر، فاحفظه في مكان آمن. وهو غير النسخة " +
                "المشفرة .pgsync، والتطبيق مش بيستورده تاني.",
        ).assertExists()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1100dp")
    fun settingsEnglishPhoneShowsExportAllData() {
        content(arabic = false) {
            SettingsSheet(
                arabic = false,
                protectionOn = true,
                deviceClass = DeviceClass.PHONE,
                onClose = {},
                onToggleLanguage = {},
                onToggleProtection = {},
                onToggleDesign = {},
                onSync = {},
                onClearHistory = {},
                exportUserDataJson = { "{}" },
            )
        }
        composeRule.onNodeWithText("Export all my data (JSON)")
            .performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1100dp")
    fun stabilityWarningCardButtonsAreWiredArabic() {
        var primary = false
        var dismissed = false
        content(arabic = true) {
            Box(Modifier.width(411.dp)) {
                StabilityWarningCard(
                    arabic = true,
                    text = "نسخة WebView على جهازك قديمة (إصدار 110).",
                    primaryLabel = "تحديث WebView",
                    onPrimary = { primary = true },
                    onDismiss = { dismissed = true },
                )
            }
        }
        composeRule.onNodeWithText(
            "نسخة WebView على جهازك قديمة (إصدار 110).",
        ).assertIsDisplayed()
        composeRule.onNodeWithText("تحديث WebView").performClick()
        assertTrue(primary)
        composeRule.onNodeWithText("إغلاق").performClick()
        assertTrue(dismissed)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h1280dp")
    fun stabilityWarningCardButtonsAreWiredEnglishTablet() {
        var primary = false
        var dismissed = false
        content(arabic = false) {
            Box(Modifier.width(800.dp)) {
                StabilityWarningCard(
                    arabic = false,
                    text = "Free storage is low (about 120 MB).",
                    primaryLabel = "Downloads",
                    onPrimary = { primary = true },
                    onDismiss = { dismissed = true },
                )
            }
        }
        composeRule.onNodeWithText("Free storage is low (about 120 MB).")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Downloads").performClick()
        assertTrue(primary)
        composeRule.onNodeWithText("Dismiss").performClick()
        assertTrue(dismissed)
    }
}
