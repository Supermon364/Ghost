package com.pharaohghost.browser

import android.app.DownloadManager
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.LayoutDirection
import com.pharaohghost.browser.core.BookmarkCodec
import com.pharaohghost.browser.core.BrowserLink
import com.pharaohghost.browser.core.BrowserTab
import com.pharaohghost.browser.core.DOWNLOAD_CANCELLED
import com.pharaohghost.browser.core.DownloadCodec
import com.pharaohghost.browser.core.DownloadRecord
import com.pharaohghost.browser.core.HistoryCodec
import com.pharaohghost.browser.core.HistoryGroup
import com.pharaohghost.browser.core.SuggestionKind
import com.pharaohghost.browser.core.TabCodec
import com.pharaohghost.browser.core.canCancelDownload
import com.pharaohghost.browser.core.canRetryDownload
import com.pharaohghost.browser.core.deleteBookmarkFolder
import com.pharaohghost.browser.core.exportNetscapeBookmarks
import com.pharaohghost.browser.core.formatBytes
import com.pharaohghost.browser.core.groupedHistory
import com.pharaohghost.browser.core.historyGroupOf
import com.pharaohghost.browser.core.isDangerousDownload
import com.pharaohghost.browser.core.isInactiveTab
import com.pharaohghost.browser.core.legacyRemovedAutoUpdatePrefKeys
import com.pharaohghost.browser.core.normalizeBookmarkUrl
import com.pharaohghost.browser.core.omniboxSuggestions
import com.pharaohghost.browser.core.parseNetscapeBookmarks
import com.pharaohghost.browser.core.partitionTabs
import com.pharaohghost.browser.core.renameBookmarkFolder
import com.pharaohghost.browser.core.searchBookmarks
import com.pharaohghost.browser.core.sortedBookmarks
import java.time.LocalDateTime
import java.time.ZoneId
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

/** Phase 14 pure logic: codecs, folders, import, history, suggestions. */
class Phase14LogicTest {

    @Test fun bookmarkCodecUpgradesOldLinesWithoutLoss() {
        val old = "Example\thttps://example.com\nأخبار\thttps://news.example"
        val decoded = BookmarkCodec.decode(old)
        assertEquals(2, decoded.size)
        assertEquals("Example", decoded[0].title)
        assertEquals("", decoded[0].folder)
        assertFalse(decoded[0].pinned)
        val rich = listOf(
            BrowserLink("A", "https://a.example", folder = "شغل", pinned = true),
            BrowserLink("B", "https://b.example"),
        )
        assertEquals(rich, BookmarkCodec.decode(BookmarkCodec.encode(rich)))
    }

    @Test fun historyCodecUpgradesOldLinesAsUnknownTime() {
        val decoded = HistoryCodec.decode("قديم\thttps://old.example")
        assertEquals(1, decoded.size)
        assertEquals(0L, decoded[0].visitedAt)
        val rich = listOf(BrowserLink("A", "https://a.example", visitedAt = 123456L))
        assertEquals(rich, HistoryCodec.decode(HistoryCodec.encode(rich)))
    }

    @Test fun tabCodecUpgradesOldLinesWithFreshLastUsed() {
        val now = 9_000_000L
        val decoded = TabCodec.decode(
            "الرئيسية\tabout:home\nExample\thttps://example.com", now,
        )
        assertEquals(listOf(1, 2), decoded.map { it.id })
        assertTrue(decoded.all { it.lastUsedAt == now })
        // Upgraded tabs must not appear inactive immediately.
        assertTrue(decoded.none { isInactiveTab(it, activeTabId = 1, now) })
        val rich = listOf(BrowserTab(7, "A", "https://a.example", lastUsedAt = 555L))
        assertEquals(rich, TabCodec.decode(TabCodec.encode(rich), now))
    }

    @Test fun inactiveTabsGroupAfter14DaysAndActiveNever() {
        val day = 24L * 60 * 60 * 1000
        val now = 100 * day
        val fresh = BrowserTab(1, "Fresh", "https://a.example", now - day)
        val edge = BrowserTab(2, "Edge", "https://b.example", now - 14 * day)
        val old = BrowserTab(3, "Old", "https://c.example", now - 30 * day)
        val activeOld = BrowserTab(4, "Active", "https://d.example", now - 30 * day)
        assertFalse(isInactiveTab(fresh, activeTabId = 4, now))
        assertTrue(isInactiveTab(edge, activeTabId = 4, now))
        assertTrue(isInactiveTab(old, activeTabId = 4, now))
        assertFalse(isInactiveTab(activeOld, activeTabId = 4, now))
        val (current, inactive) = partitionTabs(
            listOf(fresh, edge, old, activeOld), activeTabId = 4, now,
        )
        assertEquals(listOf(1, 4), current.map { it.id })
        assertEquals(listOf(2, 3), inactive.map { it.id })
    }

    @Test fun foldersRenameDeleteSearchAndPinnedOrder() {
        val items = listOf(
            BrowserLink("B", "https://b.example", folder = "شغل"),
            BrowserLink("A", "https://a.example", folder = "شغل", pinned = true),
            BrowserLink("C", "https://c.example"),
        )
        assertEquals(listOf("A", "B", "C"), sortedBookmarks(items).map { it.title })
        assertEquals(
            listOf("A", "B"),
            searchBookmarks(items, "شغل").map { it.title },
        )
        val renamed = renameBookmarkFolder(items, "شغل", "عمل")
        assertTrue(renamed.take(2).all { it.folder == "عمل" })
        val deleted = deleteBookmarkFolder(items, "شغل")
        assertEquals(3, deleted.size) // bookmarks survive folder deletion
        assertTrue(deleted.all { it.folder.isEmpty() })
    }

    @Test fun bookmarkUrlValidation() {
        assertEquals("https://example.com", normalizeBookmarkUrl("example.com"))
        assertEquals(
            "https://example.com/path",
            normalizeBookmarkUrl(" https://example.com/path "),
        )
        assertNull(normalizeBookmarkUrl("javascript:alert(1)"))
        assertNull(normalizeBookmarkUrl("not a url"))
        assertNull(normalizeBookmarkUrl("ftp://example.com"))
        assertNull(normalizeBookmarkUrl(""))
    }

    @Test fun netscapeImportHandlesNestedFoldersEntitiesAndJunk() {
        val html = """
            <!DOCTYPE NETSCAPE-Bookmark-file-1>
            <DL><p>
              <DT><A HREF="https://example.com/?a=1&amp;b=2">Example &amp; Co</A>
              <DT><H3>شغل</H3>
              <DL><p>
                <DT><A HREF="https://work.example">Work</A>
                <DT><H3>مشاريع</H3>
                <DL><p>
                  <DT><A HREF='https://proj.example'>Proj &#39;X&#39;</A>
                </DL><p>
              </DL><p>
              <DT><A HREF="javascript:alert(1)">Bad</A>
              <DT><A HREF="data:text/html,hi">Data</A>
              <DT><A HREF="https://example.com/?a=1&amp;b=2">Duplicate</A>
              <DT><A HREF="https://already.example">Already</A>
            </DL><p>
        """.trimIndent()
        val result = parseNetscapeBookmarks(
            html, existingUrls = setOf("https://already.example"),
        )
        assertEquals(3, result.imported.size)
        assertEquals("Example & Co", result.imported[0].title)
        assertEquals("https://example.com/?a=1&b=2", result.imported[0].url)
        assertEquals("شغل", result.imported[1].folder)
        assertEquals("شغل / مشاريع", result.imported[2].folder)
        assertEquals("Proj 'X'", result.imported[2].title)
        assertEquals(2, result.duplicatesSkipped)
        assertEquals(2, result.invalidSkipped)
        assertFalse(result.truncated)
    }

    @Test fun netscapeExportRoundTripsFolders() {
        val items = listOf(
            BrowserLink("A & B", "https://a.example/?x=1&y=2", folder = "شغل"),
            BrowserLink("C", "https://c.example"),
        )
        val exported = exportNetscapeBookmarks(items)
        val back = parseNetscapeBookmarks(exported, existingUrls = emptySet())
        assertEquals(2, back.imported.size)
        val a = back.imported.first { it.url.startsWith("https://a.example") }
        assertEquals("A & B", a.title)
        assertEquals("شغل", a.folder)
        assertEquals("", back.imported.first { it.title == "C" }.folder)
    }

    @Test fun historyGroupingBoundariesAndUnknownTime() {
        val zone = ZoneId.of("Africa/Cairo")
        fun at(dayOffset: Long, hour: Int = 12): Long =
            LocalDateTime.of(2026, 12, 25, hour, 0)
                .plusDays(dayOffset).atZone(zone).toInstant().toEpochMilli()
        val now = at(0, hour = 15)
        assertEquals(HistoryGroup.TODAY, historyGroupOf(at(0, 1), now, zone))
        assertEquals(HistoryGroup.YESTERDAY, historyGroupOf(at(-1, 23), now, zone))
        assertEquals(HistoryGroup.THIS_WEEK, historyGroupOf(at(-2), now, zone))
        assertEquals(HistoryGroup.THIS_WEEK, historyGroupOf(at(-7), now, zone))
        assertEquals(HistoryGroup.OLDER, historyGroupOf(at(-8), now, zone))
        assertEquals(HistoryGroup.OLDER, historyGroupOf(0L, now, zone))
        val groups = groupedHistory(
            listOf(
                BrowserLink("Today", "https://t.example", visitedAt = at(0)),
                BrowserLink("Ancient", "https://a.example", visitedAt = 0L),
            ),
            now, zone,
        )
        assertEquals(
            listOf(HistoryGroup.TODAY, HistoryGroup.OLDER),
            groups.map { it.first },
        )
    }

    @Test fun suggestionsRankPinnedAndTabsAndDedupe() {
        val bookmarks = listOf(
            BrowserLink("Example pinned", "https://pinned.example", pinned = true),
            BrowserLink("Example plain", "https://plain.example"),
            BrowserLink("Other", "https://other.example"),
        )
        val history = listOf(
            BrowserLink("Example history", "https://hist.example", visitedAt = 99L),
            BrowserLink("Example pinned copy", "https://pinned.example", visitedAt = 100L),
        )
        val tabs = listOf(
            BrowserTab(5, "Example tab", "https://tab.example", lastUsedAt = 50L),
            BrowserTab(6, "Home", "about:home", lastUsedAt = 60L),
        )
        val out = omniboxSuggestions("example", bookmarks, history, tabs)
        assertEquals("https://pinned.example", out.first().url)
        assertEquals(SuggestionKind.PINNED_BOOKMARK, out.first().kind)
        assertEquals(1, out.count { it.url == "https://pinned.example" })
        val tabSuggestion = out.first { it.kind == SuggestionKind.TAB }
        assertEquals(5, tabSuggestion.tabId)
        assertTrue(out.none { it.url == "about:home" })
        assertTrue(omniboxSuggestions("e", bookmarks, history, tabs).isEmpty())
        assertTrue(omniboxSuggestions("  ", bookmarks, history, tabs).isEmpty())
        assertTrue(omniboxSuggestions("zzzz", bookmarks, history, tabs).isEmpty())
    }

    @Test fun dangerousDownloadsAndRetryRules() {
        assertTrue(isDangerousDownload("app.apk", ""))
        assertTrue(isDangerousDownload("setup.EXE", "application/octet-stream"))
        assertTrue(isDangerousDownload("x.bin", "application/vnd.android.package-archive"))
        assertTrue(isDangerousDownload("run.sh", ""))
        assertFalse(isDangerousDownload("report.pdf", "application/pdf"))
        assertFalse(isDangerousDownload("photo.jpg", "image/jpeg"))
        assertTrue(canRetryDownload(DownloadManager.STATUS_FAILED))
        assertTrue(canRetryDownload(DOWNLOAD_CANCELLED))
        assertFalse(canRetryDownload(DownloadManager.STATUS_SUCCESSFUL))
        assertTrue(canCancelDownload(DownloadManager.STATUS_RUNNING))
        assertFalse(canCancelDownload(DownloadManager.STATUS_SUCCESSFUL))
        assertEquals("1.5 MB", formatBytes(1572864))
        assertEquals("", formatBytes(-1))
    }

    @Test fun downloadCodecUpgradesOldFiveFieldLines() {
        val old = "7\treport.pdf\thttps://example.com/report.pdf\tapplication/pdf\t123"
        val decoded = DownloadCodec.decode(old)
        assertEquals(1, decoded.size)
        assertEquals(7L, decoded[0].id)
        assertEquals(0, decoded[0].status)
        val rich = DownloadRecord(
            9L, "a.apk", "https://example.com/a.apk", "", 456L,
            status = DOWNLOAD_CANCELLED, downloadedBytes = 10, totalBytes = 100,
        )
        assertEquals(
            listOf(rich), DownloadCodec.decode(DownloadCodec.encode(listOf(rich))),
        )
    }

    @Test fun legacyAutoUpdatePrefsAreCleaned() {
        val keys = setOf(
            "lists_auto_update", "lists_auto_check_at", "arabic", "bookmarks",
        )
        assertEquals(
            setOf("lists_auto_update", "lists_auto_check_at"),
            legacyRemovedAutoUpdatePrefKeys(keys),
        )
        assertTrue(legacyRemovedAutoUpdatePrefKeys(setOf("arabic")).isEmpty())
    }
}

/** Phase 14 Compose UI: suggestions, inactive tabs, library, downloads. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Phase14UiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun arabicContent(content: @androidx.compose.runtime.Composable () -> Unit) {
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme { content() }
            }
        }
    }

    @Test fun typingShowsLocalSuggestionAndTapOpensIt() {
        var picked: String? = null
        val bookmarks = listOf(
            BrowserLink("Example Site", "https://example.com", pinned = true),
        )
        arabicContent {
            ToolbarRow(
                arabic = true,
                activeTab = BrowserTab(1, "الرئيسية", "about:home"),
                blockedCount = 0,
                primary = Color(0xFF06424A),
                onNavigate = {},
                onShield = {},
                onMenu = {},
                suggestionProvider = { query ->
                    omniboxSuggestions(query, bookmarks, emptyList(), emptyList())
                },
                onSuggestion = { picked = it.url },
                suggestionsAbove = true,
            )
        }
        composeRule.onNodeWithText("ابحث في Google أو اكتب عنوان موقع")
            .performClick()
        composeRule.onNodeWithContentDescription("شريط العنوان والبحث في Google")
            .performTextInput("exam")
        composeRule.onNodeWithText(
            "من علاماتك وسجلك وتبويباتك على الجهاز بس",
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Example Site").performClick()
        assertEquals("https://example.com", picked)
    }

    @Test fun inactiveTabsAreGroupedCollapsedAndOpenable() {
        val day = 24L * 60 * 60 * 1000
        val now = 100 * day
        var selected: Int? = null
        val thumb = Bitmap.createBitmap(36, 24, Bitmap.Config.ARGB_8888)
        arabicContent {
            TabSwitcherSheet(
                arabic = true,
                tabs = listOf(
                    BrowserTab(1, "حالي", "https://a.example", now),
                    BrowserTab(2, "قديم خامل", "https://old.example", now - 20 * day),
                ),
                activeTabId = 1,
                recentlyClosed = emptyList(),
                thumbnails = mapOf(1 to thumb),
                nowMillis = now,
                onClose = {},
                onSelect = { selected = it },
                onCloseTab = {},
                onNewTab = {},
                onCloseAll = {},
                onRestore = {},
                onDeleteClosed = {},
            )
        }
        composeRule.onNodeWithContentDescription("صورة مصغرة لتبويب حالي")
            .assertIsDisplayed()
        composeRule.onNodeWithText("💤 خاملة من 14 يوم أو أكتر · 1")
            .assertIsDisplayed()
        composeRule.onNodeWithText("قديم خامل").assertDoesNotExist()
        composeRule.onNodeWithText("💤 خاملة من 14 يوم أو أكتر · 1")
            .performClick()
        composeRule.onNodeWithText("قديم خامل").performScrollTo().performClick()
        assertEquals(2, selected)
    }

    @Test fun bookmarksPinFolderFilterAndImportExportButtons() {
        var updated: List<BrowserLink>? = null
        var imported = false
        var exported = false
        val items = listOf(
            BrowserLink("Work Site", "https://work.example", folder = "شغل"),
            BrowserLink("Fun Site", "https://fun.example"),
        )
        arabicContent {
            LibrarySheet(
                arabic = true,
                tab = 0,
                onTab = {},
                bookmarks = items,
                history = emptyList(),
                folders = listOf("شغل"),
                onClose = {},
                onOpen = {},
                onDeleteBookmark = {},
                onDeleteHistory = {},
                onClearHistory = {},
                onUpdateBookmarks = { updated = it },
                onImportBookmarks = { imported = true },
                onExportBookmarks = { exported = true },
            )
        }
        composeRule.onNodeWithText("Work Site").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("تثبيت Work Site").performClick()
        assertTrue(updated!!.first { it.title == "Work Site" }.pinned)
        composeRule.onNodeWithText("📁 شغل").performClick()
        composeRule.onNodeWithText("Fun Site").assertDoesNotExist()
        composeRule.onNodeWithText("استيراد من ملف Chrome")
            .performScrollTo().performClick()
        composeRule.onNodeWithText("تصدير العلامات").performClick()
        assertTrue(imported)
        assertTrue(exported)
    }

    @Test fun historyGroupsAndDeleteSection() {
        var deletedGroup: List<BrowserLink>? = null
        val now = System.currentTimeMillis()
        val items = listOf(
            BrowserLink("Today Site", "https://today.example", visitedAt = now),
            BrowserLink("Ancient Site", "https://ancient.example", visitedAt = 0L),
        )
        arabicContent {
            LibrarySheet(
                arabic = true,
                tab = 1,
                onTab = {},
                bookmarks = emptyList(),
                history = items,
                onClose = {},
                onOpen = {},
                onDeleteBookmark = {},
                onDeleteHistory = {},
                onClearHistory = {},
                onDeleteHistoryGroup = { deletedGroup = it },
            )
        }
        composeRule.onNodeWithText("النهاردة · 1").assertIsDisplayed()
        composeRule.onNodeWithText("أقدم · 1").assertIsDisplayed()
        composeRule.onAllNodesWithText("حذف القسم")[0].performClick()
        assertEquals(listOf("Today Site"), deletedGroup!!.map { it.title })
    }

    @Test fun dangerousDownloadWarnsBeforeOpening() {
        var opened: Long? = null
        val record = DownloadRecord(
            3L, "app.apk", "https://example.com/app.apk",
            "application/vnd.android.package-archive", 1L,
            status = DownloadManager.STATUS_SUCCESSFUL,
            downloadedBytes = 2048, totalBytes = 2048,
        )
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
                downloads = listOf(record),
                onOpenDownload = { opened = it.id },
            )
        }
        // 16.1: the Link Grabber section sits above the list, so
        // scroll the record into view like the user would.
        composeRule.onNodeWithText("فتح").performScrollTo().performClick()
        composeRule.onNodeWithText("⚠️ ملف ممكن يشغّل كود على جهازك")
            .assertExists()
        assertNull(opened)
        composeRule.onNodeWithText("إلغاء، ما تفتحش").performClick()
        assertNull(opened)
        composeRule.onNodeWithText("فتح").performScrollTo().performClick()
        composeRule.onNodeWithText("فتح على مسؤوليتي").performClick()
        assertEquals(3L, opened)
    }

    @Test fun failedDownloadRetryAndDeleteFileConfirm() {
        var retried: Long? = null
        var deletedFile: Long? = null
        val record = DownloadRecord(
            4L, "big.zip", "https://example.com/big.zip",
            "application/zip", 1L,
            status = DownloadManager.STATUS_FAILED,
        )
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
                downloads = listOf(record),
                onRetryDownload = { retried = it.id },
                onDeleteDownloadFile = { deletedFile = it.id },
            )
        }
        composeRule.onNodeWithText("إعادة المحاولة")
            .performScrollTo().performClick()
        assertEquals(4L, retried)
        composeRule.onNodeWithText("حذف الملف نفسه")
            .performScrollTo().performClick()
        assertNull(deletedFile)
        composeRule.onNodeWithText("متأكد؟ احذف الملف من الجهاز")
            .performScrollTo().performClick()
        assertEquals(4L, deletedFile)
    }

    @Test fun selectedNotDownloadedProMiniHasDownloadButton() {
        var downloadId: String? = null
        arabicContent {
            FilterStoreSheet(
                arabic = true,
                activeIds = emptySet(),
                installedIds = emptySet(),
                entries = emptyMap(),
                updatedAt = emptyMap(),
                downloading = emptyMap(),
                errors = emptyMap(),
                message = "",
                onClose = {},
                onToggleList = { _, _ -> },
                onSelectTier = {},
                onDownload = { downloadId = it.id },
                onRemove = {},
            )
        }
        // Owner screenshot case: recommended tier, not downloaded.
        // It must show a clear Download button, and none of the
        // removed bars/cards/switches may exist.
        composeRule.onNodeWithText("الحماية مفعّلة", substring = true)
            .assertDoesNotExist()
        composeRule.onNodeWithText("تحديث تلقائي", substring = true)
            .assertDoesNotExist()
        composeRule.onNodeWithText("تحديث الكل").assertDoesNotExist()
        composeRule.onNodeWithText("المفعّل دلوقتي").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("تنزيل HaGeZi Pro mini")
            .performScrollTo().performClick()
        assertEquals("pro-mini", downloadId)
    }
}
