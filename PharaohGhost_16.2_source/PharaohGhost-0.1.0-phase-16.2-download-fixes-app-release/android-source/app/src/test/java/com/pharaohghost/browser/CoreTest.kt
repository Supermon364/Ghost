package com.pharaohghost.browser

import com.pharaohghost.browser.core.DesignProfiles
import com.pharaohghost.browser.core.DeviceClass
import com.pharaohghost.browser.core.FilterDecision
import com.pharaohghost.browser.core.FilterSnapshot
import com.pharaohghost.browser.core.HaGeziCatalog
import com.pharaohghost.browser.core.HaGeziKind
import com.pharaohghost.browser.core.isSaneHaGeziList
import com.pharaohghost.browser.core.mergedWith
import com.pharaohghost.browser.core.withUserExceptions
import com.pharaohghost.browser.core.buildPopupBlockerInjection
import com.pharaohghost.browser.core.isPopupBlockerExcluded
import com.pharaohghost.browser.core.parsePopupExcludePatterns
import com.pharaohghost.browser.core.builtInFilterSnapshot
import com.pharaohghost.browser.core.buildThemeFileJson
import com.pharaohghost.browser.core.contrastRatio
import com.pharaohghost.browser.core.parseThemeFile
import com.pharaohghost.browser.core.themeHasLowTextContrast
import com.pharaohghost.browser.core.themePresets
import com.pharaohghost.browser.core.SyncChoices
import com.pharaohghost.browser.core.SyncMerge
import com.pharaohghost.browser.core.SyncRecord
import com.pharaohghost.browser.core.SyncRecordType
import com.pharaohghost.browser.core.WindowLayout
import com.pharaohghost.browser.core.deviceClassFor
import com.pharaohghost.browser.core.windowLayoutFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    private val filter = FilterSnapshot.parse(
        sequenceOf(
            "! comment",
            "||ads.example.com^",
            "||tracker.example.net^",
            "@@||allowed.ads.example.com^",
            "||bad.example.com^\$script", // unsupported option: rejected
            "example.com##.banner",       // cosmetic: rejected in host engine
            "||com^",                      // bare TLD: rejected
        ),
        sourceName = "test",
    )

    @Test fun hostBlockingAndExceptions() {
        assertEquals(FilterDecision.BLOCK, filter.decide("ads.example.com"))
        assertEquals(FilterDecision.BLOCK, filter.decide("deep.ads.example.com"))
        assertEquals(FilterDecision.ALLOW, filter.decide("allowed.ads.example.com"))
        assertEquals(FilterDecision.ALLOW, filter.decide("x.allowed.ads.example.com"))
        assertEquals(FilterDecision.NO_MATCH, filter.decide("example.com"))
        assertEquals(FilterDecision.NO_MATCH, filter.decide("badexample.com"))
        assertEquals(FilterDecision.NO_MATCH, filter.decide(null))
        assertEquals(3, filter.rejectedRules)
    }

    @Test fun hageziCatalogMainListsOnlyNoTifFull() {
        assertEquals(8, HaGeziCatalog.multi.size)
        assertEquals(listOf("tif-mini", "tif-medium"), HaGeziCatalog.tif.map { it.id })
        assertTrue(HaGeziCatalog.lists.none { it.fileName == "tif.txt" })
        assertTrue(HaGeziCatalog.lists.all {
            it.downloadUrl.startsWith(
                "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/",
            )
        })
        val proMini = HaGeziCatalog.byId("pro-mini")!!
        assertTrue(proMini.recommended)
        assertEquals("pro.mini.txt", proMini.fileName)
        assertEquals(HaGeziKind.MULTI, proMini.kind)
    }

    @Test fun mergedListsAndUserExceptionWin() {
        val tier = FilterSnapshot.parse(sequenceOf("||ads.example.com^"), "tier")
        val tif = FilterSnapshot.parse(sequenceOf("||evil.example.net^"), "tif")
        val merged = tier.mergedWith(tif, "both").withUserExceptions(setOf("ads.example.com"))
        assertEquals(FilterDecision.ALLOW, merged.decide("ads.example.com"))
        assertEquals(FilterDecision.ALLOW, merged.decide("x.ads.example.com"))
        assertEquals(FilterDecision.BLOCK, merged.decide("evil.example.net"))
        assertFalse(tier.isSaneHaGeziList()) // tiny/truncated download must not activate
        val big = FilterSnapshot(
            blockedHosts = (1..20_000).map { "h$it.example.com" }.toSet(),
            exceptionHosts = emptySet(), rejectedRules = 10, sourceName = "big",
        )
        assertTrue(big.isSaneHaGeziList())
    }

    @Test fun deviceAndWindowClasses() {
        assertEquals(DeviceClass.PHONE, deviceClassFor(411))
        assertEquals(DeviceClass.TABLET, deviceClassFor(600))
        assertEquals(DeviceClass.TABLET, deviceClassFor(800))
        assertEquals(WindowLayout.COMPACT_BOTTOM_BAR, windowLayoutFor(599))
        assertEquals(WindowLayout.TABLET_TOP_TWO_ROW, windowLayoutFor(600))
    }

    @Test fun designProfilesAreIndependent() {
        val profiles = DesignProfiles()
        val edited = profiles.edited(DeviceClass.PHONE) { it.copy(shortcutColumns = 3) }
        assertEquals(3, edited.phone.shortcutColumns)
        assertEquals(6, edited.tablet.shortcutColumns)
        val editedTablet = edited.edited(DeviceClass.TABLET) { it.copy(shortcutColumns = 8) }
        assertEquals(3, editedTablet.phone.shortcutColumns)
        assertEquals(8, editedTablet.tablet.shortcutColumns)
    }

    @Test fun syncMergeLastWriterWinsWithTombstones() {
        val local = listOf(
            SyncRecord("b1", SyncRecordType.BOOKMARK, "{\"t\":\"old\"}", version = 2, deviceId = "phone"),
            SyncRecord("b2", SyncRecordType.BOOKMARK, "{}", version = 5, deviceId = "phone", deleted = true),
        )
        val remote = listOf(
            SyncRecord("b1", SyncRecordType.BOOKMARK, "{\"t\":\"new\"}", version = 3, deviceId = "tablet"),
            SyncRecord("b2", SyncRecordType.BOOKMARK, "{\"t\":\"alive\"}", version = 4, deviceId = "tablet"),
            SyncRecord("s1", SyncRecordType.PHONE_DESIGN, "{}", version = 1, deviceId = "tablet"),
        )
        val merged = SyncMerge.merge(local, remote).associateBy { it.id }
        assertEquals("{\"t\":\"new\"}", merged.getValue("b1").payloadJson)
        assertTrue(merged.getValue("b2").deleted) // newer tombstone beats older edit
        assertEquals(listOf("b2"), SyncMerge.pendingUpload(local, remote).map { it.id })
    }

    @Test fun syncChoicesGateHistoryAndTabs() {
        val choices = SyncChoices()
        assertTrue(choices.allows(SyncRecordType.BOOKMARK))
        assertTrue(choices.allows(SyncRecordType.PHONE_DESIGN))
        assertTrue(choices.allows(SyncRecordType.TABLET_DESIGN))
        assertFalse(choices.allows(SyncRecordType.HISTORY))
        assertFalse(choices.allows(SyncRecordType.OPEN_TAB))
    }

    @Test fun popupBlockerExcludeListAndInjectionWrapper() {
        val script = """
            // ==UserScript==
            // @name AdGuard Popup Blocker
            // @exclude https://*.google.com/*
            // @exclude https://www.linkedin.com/*
            // @exclude https://example.com/allowed/*
            // ==/UserScript==
            window.__originalScriptRan = true;
        """.trimIndent()
        val patterns = parsePopupExcludePatterns(script)
        assertEquals(3, patterns.size)
        assertTrue(isPopupBlockerExcluded("www.google.com", "/search", patterns))
        assertTrue(isPopupBlockerExcluded("google.com", "/", patterns))
        assertTrue(isPopupBlockerExcluded("www.linkedin.com", "/feed", patterns))
        assertFalse(isPopupBlockerExcluded("news.example.com", "/", patterns))
        assertTrue(isPopupBlockerExcluded("example.com", "/allowed/page", patterns))
        assertFalse(isPopupBlockerExcluded("example.com", "/other", patterns))
        val injection = buildPopupBlockerInjection(script)
        assertTrue(injection.contains("GM_getValue"))
        assertTrue(injection.contains("unsafeWindow"))
        assertTrue(injection.contains("window.__originalScriptRan = true;"))
        assertTrue(injection.contains("\"*.google.com\""))
    }

    @Test fun builtInBaselineBlocksOwnerReportedPopupDomain() {
        val baseline = builtInFilterSnapshot()
        assertEquals(FilterDecision.BLOCK, baseline.decide("handwriteouchsinner.com"))
        assertEquals(FilterDecision.BLOCK, baseline.decide("www.handwriteouchsinner.com"))
        assertEquals(FilterDecision.NO_MATCH, baseline.decide("example.com"))
    }

    @Test fun themeFileRoundTripPresetsAndContrast() {
        val royal = themePresets.first { it.id == "royal-shabahoo" }
        val exported = buildThemeFileJson(royal.profiles, onlyDevice = null)
        val parsed = parseThemeFile(exported)!!
        assertEquals(royal.profiles.phone.backgroundArgb, parsed.phone!!.backgroundArgb)
        assertEquals(royal.profiles.tablet.primaryArgb, parsed.tablet!!.primaryArgb)
        assertEquals(6, parsed.tablet!!.shortcutColumns)
        val phoneOnly = parseThemeFile(
            buildThemeFileJson(royal.profiles, onlyDevice = DeviceClass.PHONE),
        )!!
        assertTrue(phoneOnly.phone != null)
        assertEquals(null, phoneOnly.tablet)
        // Rejects wrong schema, future major versions, and junk.
        assertEquals(null, parseThemeFile("{\"schema\":\"other\",\"version\":2}"))
        assertEquals(
            null,
            parseThemeFile(
                "{\"schema\":\"pharaoh-ghost-theme\",\"version\":3," +
                    "\"profiles\":{\"phone\":{\"colors\":{\"background\":\"#FFFFFF\"}}}}",
            ),
        )
        assertEquals(null, parseThemeFile("not json"))
        // White bar colour falls back to a readable primary.
        val classic = parseThemeFile(
            "{\"schema\":\"pharaoh-ghost-theme\",\"version\":2," +
                "\"profiles\":{\"phone\":{\"colors\":{" +
                "\"background\":\"#FFF9EA\",\"primary\":\"#0B3B39\"," +
                "\"bottomBarBackground\":\"#FFFDF6\",\"warning\":\"#00FF00\"}}}}",
        )!!
        assertEquals(0xFF0B3B39, classic.phone!!.primaryArgb)
        assertTrue(contrastRatio(0xFF000000, 0xFFFFFFFF) > 20.0)
        assertFalse(themeHasLowTextContrast(royal.profiles.phone))
        assertTrue(
            themeHasLowTextContrast(
                royal.profiles.phone.copy(
                    backgroundArgb = 0xFFFFFFFF, textArgb = 0xFFEEEEEE,
                ),
            ),
        )
    }
}
