package com.pharaohghost.browser

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pharaohghost.browser.core.BlockCounts
import com.pharaohghost.browser.core.BlockSource
import com.pharaohghost.browser.core.CompiledFilterList
import com.pharaohghost.browser.core.FilterDecision
import com.pharaohghost.browser.core.FilterSnapshot
import com.pharaohghost.browser.core.MergedFilterEngine
import com.pharaohghost.browser.core.MergedStoreCatalog
import com.pharaohghost.browser.core.StoreControl
import com.pharaohghost.browser.core.WarningAction
import com.pharaohghost.browser.core.WarningKind
import com.pharaohghost.browser.core.blockedNoticeText
import com.pharaohghost.browser.core.buildSyncPayload
import com.pharaohghost.browser.core.deleteLegacyPhase141Files
import com.pharaohghost.browser.core.legacyPhase141PrefKeys
import com.pharaohghost.browser.core.parseSyncPayload
import com.pharaohghost.browser.core.removedPhase141ListIds
import com.pharaohghost.browser.core.shouldCancelBlockedNavigation
import java.io.File
import java.nio.file.Files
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

/**
 * Phase 14.1 logic: three-group store, upgrade cleanup, honest
 * source counter, cancelled blocked navigation with a transient
 * notice and no bypass anywhere.
 */
class Phase141LogicTest {

    @Test fun catalogIsExactlyThreeGroupsHaGeziTifAndNoRemovedLists() {
        assertEquals(
            listOf(
                "pro-mini", "tif-mini", "light", "normal", "pro",
                "pro-plus", "pro-plus-mini", "ultimate", "ultimate-mini",
                "tif-medium",
            ),
            MergedStoreCatalog.defs.map { it.id },
        )
        // Radios are exactly the 8 HaGeZi Multi tiers, one runs.
        assertEquals(
            setOf(
                "light", "normal", "pro", "pro-mini", "pro-plus",
                "pro-plus-mini", "ultimate", "ultimate-mini",
            ),
            MergedStoreCatalog.defs
                .filter { it.control == StoreControl.RADIO }.map { it.id }.toSet(),
        )
        // Toggles are exactly the two TIF variants.
        assertEquals(
            listOf("tif-mini", "tif-medium"),
            MergedStoreCatalog.defs
                .filter { it.control == StoreControl.TOGGLE }.map { it.id },
        )
        assertEquals(
            listOf("pro-mini"),
            MergedStoreCatalog.defs.filter { it.recommended }.map { it.id },
        )
        // Removed in 14.1: no row, no download URL, no licence text.
        for (removed in removedPhase141ListIds + "cosmetic") {
            assertNull("removed list still in store: $removed",
                MergedStoreCatalog.byId(removed))
        }
        assertTrue(MergedStoreCatalog.defs.none {
            it.nameEn.contains("Easy") || it.nameEn.contains("Liste") ||
                it.licenceEn.contains("CC BY-SA") ||
                it.sourceEn.contains("easylist", ignoreCase = true)
        })
        // Every remaining download is the official HaGeZi repo only.
        assertTrue(MergedStoreCatalog.defs.all { def ->
            def.downloadable &&
                def.downloadUrl!!.startsWith(
                    "https://raw.githubusercontent.com/hagezi/dns-blocklists/",
                ) &&
                def.allowedDownloadHosts == setOf("raw.githubusercontent.com") &&
                def.licenceEn == "GPL-3.0"
        })
        // TIF full does not exist in the store at all.
        assertTrue(MergedStoreCatalog.defs.none { it.id == "tif" })
        assertTrue(MergedStoreCatalog.defs.none {
            it.downloadUrl?.endsWith("/tif.txt") == true
        })
        // Sources are honest: tiers are HaGeZi, TIF variants are TIF.
        assertTrue(MergedStoreCatalog.defs.all { def ->
            if (def.id in MergedStoreCatalog.tifIds) {
                def.source == BlockSource.TIF
            } else {
                def.source == BlockSource.HAGEZI
            }
        })
    }

    @Test fun comboTextNamesOnlyRemainingLists() {
        assertEquals(
            "HaGeZi Pro mini + TIF mini",
            MergedStoreCatalog.comboText(
                setOf("tif-mini", "pro-mini", "easylist", "cosmetic"),
                arabic = true,
            ),
        )
        assertEquals(
            "مفيش قوائم مفعّلة",
            MergedStoreCatalog.comboText(emptySet(), arabic = true),
        )
        assertEquals(
            "No lists active",
            MergedStoreCatalog.comboText(setOf("easyprivacy"), arabic = false),
        )
    }

    @Test fun upgradeCleanupPrefsRemoveOnlyRemovedListsAndCosmetic() {
        // A phase-14-shaped preference set.
        val phase14Keys = setOf(
            "arabic", "protection", "popup_blocker", "allow_hosts",
            "hagezi_tier", "hagezi_tif", "lists13_enabled",
            "cosmetic_hiding", "entries_easylist", "updated_easylist",
            "entries_easyprivacy", "updated_easyprivacy",
            "entries_liste-ar", "updated_liste-ar",
            "entries_pro-mini", "updated_pro-mini",
            "entries_tif-mini", "updated_tif-medium",
            "site_permissions_v1", "bookmarks", "history",
        )
        assertEquals(
            setOf(
                "lists13_enabled", "cosmetic_hiding",
                "entries_easylist", "updated_easylist",
                "entries_easyprivacy", "updated_easyprivacy",
                "entries_liste-ar", "updated_liste-ar",
            ),
            legacyPhase141PrefKeys(phase14Keys),
        )
        assertTrue(legacyPhase141PrefKeys(emptySet()).isEmpty())
        // Second run on the cleaned set is a no-op.
        assertTrue(
            legacyPhase141PrefKeys(phase14Keys - legacyPhase141PrefKeys(phase14Keys))
                .isEmpty(),
        )
    }

    @Test fun upgradeCleanupFilesDeleteOnlyRemovedLists() {
        val dir = Files.createTempDirectory("pg-filters-141").toFile()
        try {
            // Phase-14 device state: removed lists downloaded with
            // staging files, HaGeZi/TIF choices downloaded too.
            for (id in removedPhase141ListIds) {
                File(dir, "$id.txt").writeText("old")
                File(dir, "$id.txt.tmp").writeText("old")
                File(dir, "$id.txt.bak").writeText("old")
            }
            File(dir, "pro-mini.txt").writeText("keep")
            File(dir, "tif-mini.txt").writeText("keep")
            File(dir, "tif-medium.txt.tmp").writeText("keep")
            File(dir, "easylist.txt.dir").mkdirs()
            assertEquals(9, deleteLegacyPhase141Files(dir))
            for (id in removedPhase141ListIds) {
                assertFalse(File(dir, "$id.txt").exists())
                assertFalse(File(dir, "$id.txt.tmp").exists())
                assertFalse(File(dir, "$id.txt.bak").exists())
            }
            assertTrue(File(dir, "pro-mini.txt").isFile)
            assertTrue(File(dir, "tif-mini.txt").isFile)
            assertTrue(File(dir, "tif-medium.txt.tmp").isFile)
            assertTrue(File(dir, "easylist.txt.dir").isDirectory)
            // Every later startup is a no-op.
            assertEquals(0, deleteLegacyPhase141Files(dir))
            assertEquals(
                0, deleteLegacyPhase141Files(File(dir, "does-not-exist")),
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun engineWith(
        allowHosts: Set<String> = emptySet(),
    ): MergedFilterEngine {
        val tier = CompiledFilterList.fromSnapshot(
            FilterSnapshot.parse(
                sequenceOf(
                    "||ads.example.com^",
                    "||shared.example.com^",
                    "@@||ok.ads.example.com^",
                ),
                "pro-mini",
            ),
            "pro-mini", BlockSource.HAGEZI,
        )
        val tif = CompiledFilterList.fromSnapshot(
            FilterSnapshot.parse(
                sequenceOf("||shared.example.com^", "||malware.example.com^"),
                "tif-mini",
            ),
            "tif-mini", BlockSource.TIF,
        )
        val builtIn = CompiledFilterList.fromSnapshot(
            com.pharaohghost.browser.core.builtInFilterSnapshot(),
            "built-in", BlockSource.BUILT_IN,
        )
        return MergedFilterEngine(listOf(builtIn, tier, tif), allowHosts)
    }

    @Test fun counterAttributesOnceToRemainingSourcesOnly() {
        val engine = engineWith()
        // Matched by HaGeZi and TIF: counted once, as TIF.
        val shared = engine.decide("shared.example.com")
        assertEquals(FilterDecision.BLOCK, shared.decision)
        assertEquals(BlockSource.TIF, shared.source)
        var counts = BlockCounts()
        counts += shared.source!!
        counts += engine.decide("ads.example.com").source!!
        counts += engine.decide("handwriteouchsinner.com").source!!
        counts += engine.decide("malware.example.com").source!!
        assertEquals(BlockCounts(hagezi = 1, tif = 2, builtIn = 1), counts)
        assertEquals(4, counts.total)
        // List exception and no-match stay uncounted decisions.
        assertEquals(
            FilterDecision.ALLOW, engine.decide("ok.ads.example.com").decision,
        )
        assertEquals(
            FilterDecision.NO_MATCH, engine.decide("news.example").decision,
        )
        assertNull(engine.decide("news.example").source)
    }

    @Test fun oldAllowExceptionStillWorksAndIsTheOnlyWayThrough() {
        // An exception the user made before 14.1 is preserved and
        // still wins, including for subdomains.
        val engine = engineWith(allowHosts = setOf("ads.example.com"))
        assertEquals(
            FilterDecision.ALLOW, engine.decide("ads.example.com").decision,
        )
        assertEquals(
            FilterDecision.ALLOW, engine.decide("www.ads.example.com").decision,
        )
        assertFalse(
            shouldCancelBlockedNavigation(
                true, "https://ads.example.com/", engine,
            ),
        )
        // Removing it from the shield (the manage/delete path) puts
        // the domain back under the lists.
        val without = engineWith(allowHosts = emptySet())
        assertTrue(
            shouldCancelBlockedNavigation(
                true, "https://ads.example.com/", without,
            ),
        )
    }

    @Test fun everyNavigationPathCancelsListedDomainWithNoticeOnly() {
        val engine = engineWith()
        // Typed address, link tap, redirect target, bookmark/history
        // open and new-tab link all share this one decision.
        for (url in listOf(
            "https://ads.example.com/",
            "https://ads.example.com/click/x",
            "https://malware.example.com/landing",
            "http://handwriteouchsinner.com/2140984/",
        )) {
            assertTrue(url, shouldCancelBlockedNavigation(true, url, engine))
        }
        // Not cancelled: normal site, search, internal home page,
        // and anything at all with protection off.
        assertFalse(
            shouldCancelBlockedNavigation(true, "https://news.example/", engine),
        )
        assertFalse(
            shouldCancelBlockedNavigation(
                true, "https://www.google.com/search?q=x", engine,
            ),
        )
        assertFalse(shouldCancelBlockedNavigation(true, "about:home", engine))
        assertFalse(
            shouldCancelBlockedNavigation(
                false, "https://ads.example.com/", engine,
            ),
        )
        // The notice names the domain and the lists, in both
        // languages, and offers no bypass.
        val ar = blockedNoticeText("ads.example.com", arabic = true)
        assertTrue(ar.contains("ads.example.com"))
        assertTrue(ar.contains("قوائم الحجب"))
        assertFalse(ar.contains("فتح مرة واحدة"))
        assertFalse(ar.contains("اسمح"))
        val en = blockedNoticeText("ads.example.com", arabic = false)
        assertTrue(en.contains("ads.example.com"))
        assertTrue(en.contains("block lists"))
        assertFalse(en.contains("Open once"))
        assertFalse(en.contains("Always allow"))
    }

    @Test fun noBlockedWarningKindOrBypassActionExists() {
        assertEquals(
            listOf(WarningKind.SSL, WarningKind.SAFE_BROWSING),
            WarningKind.entries.toList(),
        )
        assertEquals(
            listOf(
                WarningAction.BACK_TO_SAFETY,
                WarningAction.DETAILS,
                WarningAction.PROCEED_SESSION,
            ),
            WarningAction.entries.toList(),
        )
    }

    @Test fun syncNeverSendsAndIgnoresRemovedListKeys() {
        // This build never sends the removed keys, even if handed them.
        val sent = buildSyncPayload(
            bookmarks = listOf("Example" to "https://example.com"),
            history = emptyList(),
            settings = mapOf(
                "hagezi_tier" to "pro-mini",
                "hagezi_tif" to "tif-mini",
                "allow_hosts" to "mine.example.com",
                "lists13_enabled" to "easylist,easyprivacy",
                "cosmetic_hiding" to "true",
            ),
            themeJson = null,
        ).decodeToString()
        assertFalse(sent.contains("lists13_enabled"))
        assertFalse(sent.contains("cosmetic_hiding"))
        assertTrue(sent.contains("hagezi_tier"))
        // An older peer/backup carrying them still imports: the
        // removed keys are ignored, the rest applies, exceptions
        // and HaGeZi/TIF choices survive.
        val legacy = (
            "PHARAOH-GHOST-SYNC-1\n" +
                "B\tExample\thttps://example.com\n" +
                "S\tlists13_enabled\teasylist,liste-ar\n" +
                "S\tcosmetic_hiding\ttrue\n" +
                "S\thagezi_tier\tpro-mini\n" +
                "S\thagezi_tif\ttif-mini\n" +
                "S\tallow_hosts\tmine.example.com\n" +
                "END"
            ).toByteArray(Charsets.UTF_8)
        val bundle = parseSyncPayload(legacy)
        assertNotNull(bundle)
        assertEquals("pro-mini", bundle!!.settings["hagezi_tier"])
        assertEquals("tif-mini", bundle.settings["hagezi_tif"])
        assertEquals("mine.example.com", bundle.settings["allow_hosts"])
        assertFalse(bundle.settings.containsKey("lists13_enabled"))
        assertFalse(bundle.settings.containsKey("cosmetic_hiding"))
        assertEquals(1, bundle.bookmarks.size)
    }

    @Test fun haGeziSnapshotSanityFloorStillGuardsDownloads() {
        val def = MergedStoreCatalog.byId("pro-mini")!!
        val truncated = CompiledFilterList.fromSnapshot(
            FilterSnapshot.parse(sequenceOf("||ads.example.com^"), "pro-mini"),
            "pro-mini", BlockSource.HAGEZI,
        )
        assertFalse(truncated.isSane(def))
        val good = CompiledFilterList.fromSnapshot(
            FilterSnapshot.parse(
                (1..20_000).asSequence().map { "||ads$it.example.com^" },
                "pro-mini",
            ),
            "pro-mini", BlockSource.HAGEZI,
        )
        assertTrue(good.isSane(def))
        assertTrue(good.blocks("x.ads42.example.com"))
        assertFalse(good.blocks("badexample.com"))
    }
}

/** Phase 14.1 UI: three-group store without chips, honest shield. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h1100dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Phase141UiTest {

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

    private fun store(
        arabic: Boolean = true,
        activeIds: Set<String> = setOf("pro-mini", "tif-mini"),
        installedIds: Set<String> = setOf("pro-mini", "tif-mini"),
        downloading: Map<String, Float> = emptyMap(),
        errors: Map<String, String> = emptyMap(),
        popupOn: Boolean = true,
        onToggle: (String, Boolean) -> Unit = { _, _ -> },
        onSelect: (String) -> Unit = {},
        onDownload: (String) -> Unit = {},
        onPopup: (Boolean) -> Unit = {},
    ) {
        content(arabic) {
            FilterStoreSheet(
                arabic = arabic,
                activeIds = activeIds,
                installedIds = installedIds,
                entries = mapOf("pro-mini" to 124273, "tif-mini" to 125098),
                updatedAt = mapOf("pro-mini" to 1766707200000L),
                downloading = downloading,
                errors = errors,
                message = "",
                onClose = {},
                onToggleList = { def, on -> onToggle(def.id, on) },
                onSelectTier = { def -> onSelect(def.id) },
                onDownload = { def -> onDownload(def.id) },
                onRemove = {},
                popupBlockerOn = popupOn,
                popupsBlockedCount = 3,
                onPopupBlockerChange = onPopup,
            )
        }
    }

    /** LazyColumn only composes near-visible rows; swipe to the end. */
    private fun swipeStoreToEnd() {
        repeat(8) { composeRule.onRoot().performTouchInput { swipeUp() } }
    }

    @Test fun storeShowsThreeGroupsOnlyNoChipsNoRemovedLists() {
        var rowUpdate: String? = null
        store(onDownload = { rowUpdate = it })
        composeRule.onNodeWithText("متجر قوائم الحجب").assertIsDisplayed()
        composeRule.onNodeWithText("مرحلة 14.1").assertIsDisplayed()
        composeRule.onNodeWithText("HaGeZi Pro mini").assertIsDisplayed()
        composeRule.onNodeWithText("موصى به").assertExists()
        composeRule.onNodeWithText("TIF mini").assertExists()
        // Removed in 14.1: lists, cosmetic row, filter chips, badges.
        composeRule.onNodeWithText("EasyList").assertDoesNotExist()
        composeRule.onNodeWithText("EasyPrivacy").assertDoesNotExist()
        composeRule.onNodeWithText("Liste AR").assertDoesNotExist()
        composeRule.onNodeWithText("إخفاء عناصر الإعلانات").assertDoesNotExist()
        composeRule.onNodeWithText("الجديد في 13").assertDoesNotExist()
        composeRule.onNodeWithText("جديد 13").assertDoesNotExist()
        composeRule.onNodeWithText("الكل").assertDoesNotExist()
        composeRule.onNodeWithText("HaGeZi").assertDoesNotExist()
        // Still removed from 14: summary card, black bar, update-all,
        // auto-update.
        composeRule.onNodeWithText("الحماية مفعّلة", substring = true)
            .assertDoesNotExist()
        composeRule.onNodeWithText("المفعّل دلوقتي").assertDoesNotExist()
        composeRule.onNodeWithText("تحديث الكل").assertDoesNotExist()
        composeRule.onNodeWithText("تحديث تلقائي", substring = true)
            .assertDoesNotExist()
        // Manual per-row update still works for the active tier.
        composeRule.onAllNodesWithText("تحديث")[0].performClick()
        assertEquals("pro-mini", rowUpdate)
        // The third group: original Popup Blocker with its switch.
        swipeStoreToEnd()
        composeRule.onNodeWithText("AdGuard Popup Blocker الأصلي").assertExists()
    }

    @Test fun tifToggleTierRadioDownloadAndPopupSwitchFire() {
        var toggled: Pair<String, Boolean>? = null
        var selected: String? = null
        var downloaded: String? = null
        var popup: Boolean? = null
        store(
            activeIds = setOf("tif-mini"),
            installedIds = setOf("pro-mini", "tif-mini"),
            onToggle = { id, on -> toggled = id to on },
            onSelect = { id -> selected = id },
            onDownload = { id -> downloaded = id },
            onPopup = { on -> popup = on },
        )
        // TIF mini installed+active: its switch turns it off.
        composeRule.onNodeWithContentDescription("TIF mini").performClick()
        assertEquals("tif-mini" to false, toggled)
        // Installed inactive tier: radio selects it.
        composeRule.onNodeWithContentDescription("HaGeZi Pro mini")
            .performScrollTo().performClick()
        assertEquals("pro-mini", selected)
        // Not-installed tier shows a clear Download button.
        composeRule.onNodeWithContentDescription("تنزيل HaGeZi Light")
            .performScrollTo().performClick()
        assertEquals("light", downloaded)
        // Popup Blocker switch is wired.
        swipeStoreToEnd()
        composeRule.onNodeWithContentDescription("AdGuard Popup Blocker الأصلي")
            .performClick()
        assertEquals(false, popup)
    }

    @Test fun downloadProgressErrorAndRetryAreVisible() {
        var retried: String? = null
        store(
            activeIds = emptySet(),
            installedIds = emptySet(),
            downloading = mapOf("pro-mini" to 0.42f),
            errors = mapOf(
                "tif-mini" to "تنزيل TIF mini ما كملش. الشغالة زي ما هي.",
            ),
            onDownload = { id -> retried = id },
        )
        composeRule.onNodeWithText("بينزّل وبيتحقق… 42%").assertExists()
        composeRule.onNodeWithText("تنزيل TIF mini ما كملش. الشغالة زي ما هي.")
            .assertExists()
        composeRule.onNodeWithText("إعادة محاولة").performClick()
        assertEquals("tif-mini", retried)
    }

    @Test fun englishStoreRendersThreeGroupsOnly() {
        store(arabic = false)
        composeRule.onNodeWithText("Block-list store").assertIsDisplayed()
        composeRule.onNodeWithText("Phase 14.1").assertIsDisplayed()
        composeRule.onNodeWithText("Recommended").assertExists()
        composeRule.onNodeWithText("EasyList").assertDoesNotExist()
        composeRule.onNodeWithText("EasyPrivacy").assertDoesNotExist()
        composeRule.onNodeWithText("Liste AR").assertDoesNotExist()
        composeRule.onNodeWithText("Hide ad elements").assertDoesNotExist()
        composeRule.onNodeWithText("New in 13").assertDoesNotExist()
        composeRule.onNodeWithText("All").assertDoesNotExist()
        composeRule.onNodeWithText("Update all").assertDoesNotExist()
        composeRule.onNodeWithText("Auto-update", substring = true)
            .assertDoesNotExist()
        swipeStoreToEnd()
        composeRule.onNodeWithText("Original AdGuard Popup Blocker").assertExists()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w900dp-h1280dp")
    fun tabletRowShowsHaGeziSourceAndLicenceOnly() {
        content(arabic = true) {
            Box(Modifier.width(900.dp)) {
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
        }
        assertTrue(
            composeRule.onAllNodesWithText(
                "المصدر: مستودع HaGeZi الرسمي على GitHub · الترخيص: GPL-3.0",
            ).fetchSemanticsNodes().isNotEmpty(),
        )
        // No removed-list licence/source lines survive on tablet.
        composeRule.onNodeWithText("easylist.to", substring = true)
            .assertDoesNotExist()
        composeRule.onNodeWithText("CC BY-SA", substring = true)
            .assertDoesNotExist()
    }

    @Test fun shieldShowsSourceCounterListsAndPerSiteToggle() {
        var toggledHost: String? = null
        content(arabic = true) {
            ShieldSheet(
                arabic = true,
                protectionOn = true,
                url = "https://news.example/article",
                blockedCount = 6,
                counts = BlockCounts(hagezi = 3, tif = 2, builtIn = 1),
                activeListNames = "HaGeZi Pro mini + TIF mini",
                onClose = {},
                onToggleProtection = {},
                onSync = {},
                filterSummary = "HaGeZi Pro mini + TIF mini",
                allowHosts = emptySet(),
                onToggleAllowHost = { toggledHost = it },
            )
        }
        composeRule.onNodeWithText(
            "اتحجب في الصفحة دي: الإجمالي 6 (HaGeZi 3 · TIF 2 · " +
                "القائمة الأساسية 1)، وكل طلب بيتحسب مرة واحدة بس.",
        ).assertExists()
        // No ads/trackers/threats split from removed lists.
        composeRule.onNodeWithText("متتبعات", substring = true)
            .assertDoesNotExist()
        composeRule.onNodeWithText(
            "القوائم الشغالة: HaGeZi Pro mini + TIF mini",
        ).assertExists()
        composeRule.onNodeWithText(
            "إيقاف الحماية لهذا الموقع وإعادة تحميله لو الحجب كسره",
        ).performClick()
        assertEquals("news.example", toggledHost)
    }

    @Test fun shieldShowsPerSiteOffStateForReEnable() {
        var toggledHost: String? = null
        content(arabic = false) {
            ShieldSheet(
                arabic = false,
                protectionOn = true,
                url = "https://news.example/article",
                blockedCount = 0,
                counts = BlockCounts(),
                activeListNames = "HaGeZi Pro mini",
                onClose = {},
                onToggleProtection = {},
                onSync = {},
                allowHosts = setOf("news.example"),
                onToggleAllowHost = { toggledHost = it },
            )
        }
        // Existing exception is visible and deletable from the shield.
        composeRule.onNodeWithText(
            "Protection is off for this site · tap to re-enable and reload",
        ).performScrollTo().performClick()
        assertEquals("news.example", toggledHost)
        composeRule.onNodeWithText("Block-list store").performScrollTo().assertExists()
    }
}
