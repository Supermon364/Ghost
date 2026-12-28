package com.pharaohghost.browser

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import com.pharaohghost.browser.core.BrowserTab
import com.pharaohghost.browser.core.DownloadRejection
import com.pharaohghost.browser.core.DownloadWarning
import com.pharaohghost.browser.core.LiveSyncRole
import com.pharaohghost.browser.core.MainFrameIdentity
import com.pharaohghost.browser.core.OPAQUE_ABOUT_URL
import com.pharaohghost.browser.core.OPAQUE_BLOB_URL
import com.pharaohghost.browser.core.ShieldStatus
import com.pharaohghost.browser.core.SyncBundle
import com.pharaohghost.browser.core.SyncSecurityChange
import com.pharaohghost.browser.core.TabCodec
import com.pharaohghost.browser.core.assessDownload
import com.pharaohghost.browser.core.assessSyncSecurity
import com.pharaohghost.browser.core.buildLiveSyncHello
import com.pharaohghost.browser.core.decodeP256PublicKey
import com.pharaohghost.browser.core.displayAddressForTab
import com.pharaohghost.browser.core.establishLiveSyncSession
import com.pharaohghost.browser.core.generateP256KeyPair
import com.pharaohghost.browser.core.MergedFilterEngine
import com.pharaohghost.browser.core.isPrivateLanIpv4
import com.pharaohghost.browser.core.isValidAllowHost
import com.pharaohghost.browser.core.mainFrameIdentity
import com.pharaohghost.browser.core.sanitizeAllowHosts
import com.pharaohghost.browser.core.normalizeAllowHost
import com.pharaohghost.browser.core.opaqueTabUrl
import com.pharaohghost.browser.core.parseLiveSyncHello
import com.pharaohghost.browser.core.sanitizeDownloadFileName
import com.pharaohghost.browser.core.sanitizeExternalUrl
import com.pharaohghost.browser.core.sanitizeIntentUri
import com.pharaohghost.browser.core.shieldStatus
import com.pharaohghost.browser.core.syncSecurityChangeLines
import java.security.SecureRandom
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Phase 16.03 security P0 acceptance tests. Each approved P0 item has
 * a regression test on the same logic the UI/WebView callbacks call.
 */
class Phase1603LogicTest {

    private fun bundle(settings: Map<String, String>) = SyncBundle(
        bookmarks = emptyList(),
        history = emptyList(),
        settings = settings,
        theme = null,
    )

    private fun assertThrows(block: () -> Unit) {
        try {
            block()
            fail("expected failure")
        } catch (expected: Exception) {
            // Expected.
        }
    }

    // -- 1. LiveSync v2 ---------------------------------------------

    private class PairSessions {
        val random = SecureRandom()
        val hostKeys = generateP256KeyPair(random)
        val joinKeys = generateP256KeyPair(random)
        val hostHello = buildLiveSyncHello(
            LiveSyncRole.HOST, hostKeys, ByteArray(32) { 1 },
        )
        val joinHello = buildLiveSyncHello(
            LiveSyncRole.JOIN, joinKeys, ByteArray(32) { 2 },
        )
        val host = establishLiveSyncSession(
            LiveSyncRole.HOST, hostKeys, hostHello, joinHello,
        )
        val join = establishLiveSyncSession(
            LiveSyncRole.JOIN, joinKeys, hostHello, joinHello,
        )
    }

    @Test fun liveSyncSessionsAgreeAndFramesRoundTrip() {
        val pair = PairSessions()
        assertEquals(pair.host.confirmation, pair.join.confirmation)
        assertEquals(8, pair.host.confirmation.fingerprint.split(" ").size)
        val hostFrame = pair.host.encrypt(
            1, "host-payload".toByteArray(), pair.random,
        )
        assertArrayEquals(
            "host-payload".toByteArray(), pair.join.decrypt(1, hostFrame),
        )
        val joinFrame = pair.join.encrypt(
            1, "join-payload".toByteArray(), pair.random,
        )
        assertArrayEquals(
            "join-payload".toByteArray(), pair.host.decrypt(1, joinFrame),
        )
    }

    @Test fun liveSyncRelayKeySubstitutionChangesFingerprint() {
        val pair = PairSessions()
        val attackerKeys = generateP256KeyPair(pair.random)
        val attackerHello = buildLiveSyncHello(
            LiveSyncRole.JOIN, attackerKeys, ByteArray(32) { 2 },
        )
        val hostWithAttacker = establishLiveSyncSession(
            LiveSyncRole.HOST, pair.hostKeys, pair.hostHello, attackerHello,
        )
        // The fingerprint the host sees differs from the real joiner's,
        // so the user comparison catches the relay.
        assertNotEquals(
            pair.join.confirmation.fingerprint,
            hostWithAttacker.confirmation.fingerprint,
        )
        // And the real joiner's confirmation cannot be replayed into
        // the relay session.
        val joinConfirm = pair.join.encrypt(
            0, "PGSYNC-LIVE-2-CONFIRM".toByteArray(), pair.random,
        )
        assertThrows { hostWithAttacker.decrypt(0, joinConfirm) }
    }

    @Test fun liveSyncTamperReplayAndDirectionSwapFail() {
        val pair = PairSessions()
        val frame = pair.host.encrypt(1, "payload".toByteArray(), pair.random)
        val tampered = frame.copyOf().also {
            it[it.lastIndex] = (it[it.lastIndex] + 1).toByte()
        }
        assertThrows { pair.join.decrypt(1, tampered) }
        // Replay at the wrong sequence (confirm slot) fails AAD.
        assertThrows { pair.join.decrypt(0, frame) }
        assertThrows { pair.join.decrypt(2, frame) }
        // Direction swap: the host cannot decrypt its own frame as if
        // it came from the joiner.
        assertThrows { pair.host.decrypt(1, frame) }
        val joinFrame = pair.join.encrypt(
            1, "payload".toByteArray(), pair.random,
        )
        assertThrows { pair.join.decrypt(1, joinFrame) }
    }

    @Test fun liveSyncRejectsOldProtocolAndBadPublicKeys() {
        // Old protocol first frame was a 16-byte salt.
        assertThrows {
            parseLiveSyncHello(ByteArray(16) { 7 }, LiveSyncRole.JOIN)
        }
        // Zero point / infinity encoding.
        assertThrows {
            decodeP256PublicKey(byteArrayOf(0x04) + ByteArray(64))
        }
        // (1,1) is not on P-256.
        val offCurve = ByteArray(65)
        offCurve[0] = 0x04
        offCurve[32] = 1
        offCurve[64] = 1
        assertThrows { decodeP256PublicKey(offCurve) }
        // Compressed prefix and wrong length are refused.
        assertThrows { decodeP256PublicKey(ByteArray(33) { 2 }) }
        val pair = PairSessions()
        val compressed = pair.joinHello.publicKeyBytes.copyOf()
        compressed[0] = 0x02
        assertThrows { decodeP256PublicKey(compressed) }
        // Coordinate equal to p is out of range.
        val outOfRange = pair.joinHello.publicKeyBytes.copyOf()
        for (i in 1..32) outOfRange[i] = 0xFF.toByte()
        assertThrows { decodeP256PublicKey(outOfRange) }
        // Role confusion is refused.
        assertThrows {
            parseLiveSyncHello(pair.hostHello.frameBytes, LiveSyncRole.JOIN)
        }
    }

    @Test fun liveSyncAddressMustBePrivateLanIpv4() {
        assertTrue(isPrivateLanIpv4("192.168.1.5"))
        assertTrue(isPrivateLanIpv4("10.0.0.8"))
        assertTrue(isPrivateLanIpv4("172.16.0.1"))
        assertTrue(isPrivateLanIpv4("172.31.255.254"))
        assertFalse(isPrivateLanIpv4("172.32.0.1"))
        assertFalse(isPrivateLanIpv4("8.8.8.8"))
        assertFalse(isPrivateLanIpv4("1.1.1.1"))
        assertFalse(isPrivateLanIpv4("example.com"))
        assertFalse(isPrivateLanIpv4("192.168.1.999"))
        assertFalse(isPrivateLanIpv4("0192.168.1.5"))
        assertFalse(isPrivateLanIpv4("192.168.1"))
        assertFalse(isPrivateLanIpv4(null))
    }

    // -- 2. Sync downgrade ------------------------------------------

    @Test fun allowHostValidationRejectsPublicSuffixes() {
        assertNull(normalizeAllowHost("com"))
        assertNull(normalizeAllowHost("co.uk"))
        assertNull(normalizeAllowHost("com.eg"))
        assertNull(normalizeAllowHost("localhost"))
        assertNull(normalizeAllowHost("192.168.1.1"))
        assertNull(normalizeAllowHost("-bad.example.com"))
        assertNull(normalizeAllowHost("bad-.example.com"))
        assertNull(normalizeAllowHost("bad_host.example.com"))
        assertNull(normalizeAllowHost("example.com:443"))
        assertNull(normalizeAllowHost("*.example.com"))
        assertNull(normalizeAllowHost("a".repeat(64) + ".example.com"))
        assertNull(normalizeAllowHost("example." + "a".repeat(250)))
        assertEquals("example.com", normalizeAllowHost("Example.COM."))
        assertEquals("example.co.uk", normalizeAllowHost("example.co.uk"))
        assertEquals("sub.example.com.eg", normalizeAllowHost("sub.example.com.eg"))
        assertTrue(isValidAllowHost("xn--nxasmq6b.example"))
        assertFalse(isValidAllowHost(""))
    }

    @Test fun legacyPublicSuffixExceptionNeverMatchesEngine() {
        // A stored `com` from before 16.03 must not allow any .com.
        val engine = MergedFilterEngine.builtInOnly(
            userAllowHosts = setOf("com", "co.uk", "ads.example.com"),
        )
        assertFalse(engine.isUserAllowed("anything.com"))
        assertFalse(engine.isUserAllowed("bank.co.uk"))
        assertTrue(engine.isUserAllowed("ads.example.com"))
        assertTrue(engine.isUserAllowed("sub.ads.example.com"))
        assertEquals(
            setOf("ads.example.com"),
            sanitizeAllowHosts(setOf("com", "co.uk", "Ads.Example.COM.")),
        )
    }

    @Test fun syncDowngradeRequiresConfirmationWithExactChanges() {
        val preview = assessSyncSecurity(
            bundle = bundle(
                mapOf(
                    "protection" to "false",
                    "popup_blocker" to "false",
                    "allow_hosts" to "com,co.uk,ads.example.com",
                ),
            ),
            protectionOn = true,
            popupBlockerOn = true,
            existingAllowHosts = emptySet(),
        )
        assertTrue(preview.requiresConfirmation)
        assertEquals(listOf("ads.example.com"), preview.validNewAllowHosts)
        assertEquals(listOf("com", "co.uk"), preview.rejectedAllowHosts)
        assertTrue(
            preview.changes.contains(SyncSecurityChange.DisableProtection),
        )
        assertTrue(
            preview.changes.contains(SyncSecurityChange.DisablePopupBlocker),
        )
        val lines = syncSecurityChangeLines(preview, arabic = false)
        assertTrue(lines.any { it.contains("ads.example.com") })
        assertTrue(lines.any { it.contains("com") })
    }

    @Test fun syncWithoutDowngradeNeedsNoConfirmation() {
        val preview = assessSyncSecurity(
            bundle = bundle(
                mapOf(
                    "protection" to "true",
                    "popup_blocker" to "true",
                    "allow_hosts" to "already.example.com",
                ),
            ),
            protectionOn = true,
            popupBlockerOn = true,
            existingAllowHosts = setOf("already.example.com"),
        )
        assertFalse(preview.requiresConfirmation)
        assertTrue(preview.validNewAllowHosts.isEmpty())
        // Already-off protection is not a new downgrade.
        val alreadyOff = assessSyncSecurity(
            bundle = bundle(mapOf("protection" to "false")),
            protectionOn = false,
            popupBlockerOn = true,
            existingAllowHosts = emptySet(),
        )
        assertFalse(alreadyOff.requiresConfirmation)
    }

    @Test fun syncAllowHostAdditionsAreCapped() {
        val many = (1..30).joinToString(",") { "host$it.example.com" }
        val preview = assessSyncSecurity(
            bundle = bundle(mapOf("allow_hosts" to many)),
            protectionOn = true,
            popupBlockerOn = true,
            existingAllowHosts = emptySet(),
        )
        assertEquals(20, preview.validNewAllowHosts.size)
        assertEquals(10, preview.rejectedAllowHosts.size)
        assertTrue(preview.requiresConfirmation)
    }

    // -- 3. Main-frame identity -------------------------------------

    @Test fun opaqueMainFrameIdentityNeverKeepsPreviousSite() {
        assertEquals(
            MainFrameIdentity.OPAQUE_BLOB,
            mainFrameIdentity("blob:https://bank.example/123", true),
        )
        assertEquals(
            MainFrameIdentity.OPAQUE_ABOUT,
            mainFrameIdentity("about:blank", true),
        )
        assertEquals(
            MainFrameIdentity.BLOCKED_DATA,
            mainFrameIdentity("data:text/html,<h1>phish</h1>", true),
        )
        assertEquals(
            MainFrameIdentity.WEB,
            mainFrameIdentity("https://bank.example", true),
        )
        assertEquals(
            MainFrameIdentity.HOME,
            mainFrameIdentity("about:home", true),
        )
        // Subframe blob/data/about do not change top-level identity.
        assertEquals(
            MainFrameIdentity.OTHER,
            mainFrameIdentity("blob:https://bank.example/123", false),
        )
        assertEquals(
            MainFrameIdentity.OTHER,
            mainFrameIdentity("data:text/html,x", false),
        )
        assertEquals(
            OPAQUE_BLOB_URL,
            opaqueTabUrl(MainFrameIdentity.OPAQUE_BLOB),
        )
        assertEquals(
            OPAQUE_ABOUT_URL,
            opaqueTabUrl(MainFrameIdentity.OPAQUE_ABOUT),
        )
        // Redirect/POST top-level data: also loses the old identity.
        assertEquals(
            OPAQUE_ABOUT_URL,
            opaqueTabUrl(MainFrameIdentity.BLOCKED_DATA),
        )
        assertTrue(
            displayAddressForTab(OPAQUE_BLOB_URL, arabic = false)
                .contains("untrusted"),
        )
        assertFalse(
            displayAddressForTab(OPAQUE_BLOB_URL, arabic = true)
                .contains("bank"),
        )
        assertEquals(
            ShieldStatus.OPAQUE_UNTRUSTED, shieldStatus(OPAQUE_BLOB_URL),
        )
        assertEquals(
            ShieldStatus.OPAQUE_UNTRUSTED, shieldStatus(OPAQUE_ABOUT_URL),
        )
    }

    @Test fun opaqueTabPersistsAsSentinelNeverRawBlob() {
        val encoded = TabCodec.encode(
            listOf(BrowserTab(3, "Untrusted blob page", OPAQUE_BLOB_URL, 5L)),
        )
        assertFalse(encoded.contains("blob:https"))
        val decoded = TabCodec.decode(encoded, upgradeNow = 10L)
        assertEquals(OPAQUE_BLOB_URL, decoded.single().url)
        // A legacy raw blob tab is dropped, not restored misleadingly.
        val legacy = "Old\tblob:https://bank.example/123"
        assertTrue(TabCodec.decode(legacy, upgradeNow = 10L).isEmpty())
    }

    // -- 4. intent:// sanitizer -------------------------------------

    @Test fun intentSanitizerDropsActionExtrasFlagsAndType() {
        val sanitized = sanitizeIntentUri(
            "intent://open/path?x=1#Intent;scheme=exampleapp;" +
                "package=com.example.app;" +
                "action=com.example.SECRET_ACTION;" +
                "category=android.intent.category.DEFAULT;" +
                "type=text/plain;launchFlags=0x10000001;" +
                "S.browser_fallback_url=https%3A%2F%2Fexample.com%2Ffallback;" +
                "S.token=secret;i.count=3;end",
        )!!
        assertEquals("exampleapp://open/path?x=1", sanitized.dataUri)
        assertEquals("exampleapp", sanitized.scheme)
        assertEquals("com.example.app", sanitized.packageName)
        assertEquals("https://example.com/fallback", sanitized.fallbackUrl)
        assertTrue(sanitized.wasIntentUri)
        // Nothing page-supplied survives in the spec.
        assertFalse(sanitized.dataUri.contains("secret"))
        assertFalse(sanitized.dataUri.contains("SECRET_ACTION"))
    }

    @Test fun intentSanitizerRejectsDangerousInnerSchemes() {
        for (scheme in listOf(
            "file", "content", "javascript", "data", "blob", "about",
            "intent", "android-app", "view-source", "vbscript",
        )) {
            assertNull(
                scheme,
                sanitizeIntentUri(
                    "intent://open#Intent;scheme=$scheme;" +
                        "package=com.example.app;end",
                ),
            )
        }
        // Invalid package and missing scheme/end are refused.
        assertNull(
            sanitizeIntentUri(
                "intent://open#Intent;scheme=exampleapp;package=not a package;end",
            ),
        )
        assertNull(sanitizeIntentUri("intent://open#Intent;package=com.example.app;end"))
        assertNull(sanitizeIntentUri("intent://open#Intent;scheme=exampleapp"))
        // Non-http fallback is dropped, not kept.
        val sanitized = sanitizeIntentUri(
            "intent://open#Intent;scheme=exampleapp;" +
                "S.browser_fallback_url=file%3A%2F%2F%2Fetc%2Fpasswd;end",
        )!!
        assertNull(sanitized.fallbackUrl)
        // Ordinary external links sanitize; http stays internal.
        assertEquals("tel", sanitizeExternalUrl("tel:+201000000000")?.scheme)
        assertNull(sanitizeExternalUrl("https://example.com"))
        assertNull(sanitizeExternalUrl("file:///etc/passwd"))
        assertNull(sanitizeExternalUrl("javascript:alert(1)"))
    }

    // -- 5. Download gate -------------------------------------------

    @Test fun downloadAssessmentGatesSchemesAndWarns() {
        val https = assessDownload(
            "https://example.com/file.pdf", "application/pdf", 2048,
            "file.pdf",
        )
        assertTrue(https.allowed)
        assertEquals("example.com", https.host)
        assertTrue(https.warnings.isEmpty())

        val httpApk = assessDownload(
            "http://example.com/app.apk",
            "application/vnd.android.package-archive", -1, "app.apk",
        )
        assertTrue(httpApk.allowed)
        assertTrue(httpApk.warnings.contains(DownloadWarning.HTTP))
        assertTrue(httpApk.warnings.contains(DownloadWarning.DANGEROUS_TYPE))
        assertTrue(httpApk.warnings.contains(DownloadWarning.UNKNOWN_SIZE))

        // Phase 16.1: blob:/data: are allowed through the same
        // confirmation gate (covered in Phase161LogicTest); the
        // schemes below stay refused.
        for (url in listOf(
            "file:///etc/passwd",
            "intent://open#Intent;scheme=x;end",
        )) {
            val rejected = assessDownload(url, null, -1, "x.bin")
            assertFalse(url, rejected.allowed)
            assertEquals(
                DownloadRejection.UNSUPPORTED_SCHEME, rejected.rejection,
            )
        }
    }

    @Test fun downloadFileNameSanitization() {
        assertEquals(
            "passwd", sanitizeDownloadFileName("../../etc/passwd"),
        )
        assertEquals(
            "evil.apk", sanitizeDownloadFileName("..\\..\\evil.apk"),
        )
        // The bidi override is stripped, so the name can no longer
        // visually spoof a different extension.
        assertEquals(
            "reportfdp.pdf",
            sanitizeDownloadFileName("report\u202Efdp.pdf"),
        )
        assertFalse(
            sanitizeDownloadFileName("report\u202Efdp.pdf")
                .contains('\u202E'),
        )
        assertEquals(
            "hidden.txt", sanitizeDownloadFileName("...hidden.txt"),
        )
        assertEquals("download", sanitizeDownloadFileName(""))
        assertEquals("download", sanitizeDownloadFileName(null))
        val long = sanitizeDownloadFileName("a".repeat(300) + ".pdf")
        assertTrue(long.length <= 120)
        assertTrue(long.endsWith(".pdf"))
        assertFalse(
            sanitizeDownloadFileName("a/b:c*d?e\"f<g>h|i.txt")
                .any { it in "/\\:*?\"<>|" },
        )
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Phase1603UiTest {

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
    @Config(sdk = [35], qualifiers = "w411dp-h915dp")
    fun syncApprovalDialogArabicPhoneCancelAndConfirm() {
        var cancelled = false
        var confirmed = false
        content(arabic = true) {
            SyncSecurityApprovalDialog(
                arabic = true,
                changeLines = listOf(
                    "إطفاء حماية الحجب بالكامل",
                    "إضافة استثناءات حماية لهذه النطاقات: ads.example.com",
                ),
                onCancel = { cancelled = true },
                onConfirm = { confirmed = true },
            )
        }
        composeRule.onNodeWithText("المزامنة هتضعّف الحماية")
            .assertIsDisplayed()
        composeRule.onNodeWithText("ads.example.com", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("إلغاء، ما تطبقش حاجة").performClick()
        assertTrue(cancelled)
        assertFalse(confirmed)
        composeRule.onNodeWithText("موافق، طبّق").performClick()
        assertTrue(confirmed)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h1280dp")
    fun downloadDialogEnglishTabletCancelAndConfirm() {
        var cancelled = false
        var confirmed = false
        content(arabic = false) {
            DownloadConfirmationDialog(
                arabic = false,
                scheme = "http",
                host = "example.com",
                fileName = "app.apk",
                mimeType = "application/vnd.android.package-archive",
                sizeText = "unknown",
                warningLines = listOf(
                    "Insecure HTTP: anyone on the network could change this file.",
                    "Dangerous or active file type: only open it if you trust the source.",
                ),
                onCancel = { cancelled = true },
                onConfirm = { confirmed = true },
            )
        }
        composeRule.onNodeWithText("Download this file?").assertIsDisplayed()
        composeRule.onNodeWithText("app.apk", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("example.com", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        assertTrue(cancelled)
        assertFalse(confirmed)
        composeRule.onNodeWithText("Download").performClick()
        assertTrue(confirmed)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h915dp")
    fun downloadDialogArabicPhoneShowsWarnings() {
        var confirmed = false
        content(arabic = true) {
            DownloadConfirmationDialog(
                arabic = true,
                scheme = "https",
                host = "example.com",
                fileName = "report.pdf",
                mimeType = "application/pdf",
                sizeText = "2 KB",
                warningLines = emptyList(),
                onCancel = {},
                onConfirm = { confirmed = true },
            )
        }
        composeRule.onNodeWithText("تنزيل الملف ده؟").assertIsDisplayed()
        composeRule.onNodeWithText("report.pdf", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("تنزيل").performClick()
        assertTrue(confirmed)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h1280dp")
    fun syncSheetHasNoPairingCodeFieldEnglishTablet() {
        content(arabic = false) {
            SyncSheet(
                arabic = false,
                bookmarks = emptyList(),
                history = emptyList(),
                onClose = {},
                onImportBookmarks = {},
                onImportHistory = {},
                onStatus = {},
            )
        }
        composeRule.onNodeWithText("Show pairing address on this device")
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Six-digit pairing code")
            .assertDoesNotExist()
        composeRule.onNodeWithText("code", substring = true)
            .assertDoesNotExist()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h915dp")
    fun opaqueToolbarAndShieldArabicPhone() {
        var shieldOpened = false
        content(arabic = true) {
            Column {
                ToolbarRow(
                    arabic = true,
                    activeTab = BrowserTab(
                        2, "صفحة blob غير موثوقة", OPAQUE_BLOB_URL,
                    ),
                    blockedCount = 0,
                    danger = true,
                    primary = Color(0xFF06424A),
                    onNavigate = {},
                    onShield = { shieldOpened = true },
                    onMenu = {},
                    tabCount = 1,
                    onTabs = {},
                    onHistory = {},
                )
                ShieldSheet(
                    arabic = true,
                    url = OPAQUE_BLOB_URL,
                    blockedCount = 0,
                    protectionOn = true,
                    onClose = {},
                    onToggleProtection = {},
                    onSync = {},
                )
            }
        }
        composeRule.onNodeWithText(
            "blob:opaque — صفحة من موقع، هوية غير موثوقة",
        ).assertIsDisplayed()
        composeRule.onNodeWithText("ما تدخلش باسورد", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            "درع الحماية، اتحجب 0",
        ).performClick()
        assertTrue(shieldOpened)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h1280dp")
    fun externalDialogShowsPackageSchemeAndActionEnglishTablet() {
        var opened = false
        var cancelled = false
        content(arabic = false) {
            ExternalAppDialog(
                arabic = false,
                destinationText = "an external app: Example App",
                url = "exampleapp://open/path",
                detailText = "ACTION_VIEW · exampleapp:\n" +
                    "package: com.example.app\n" +
                    "exampleapp://open/path",
                onCancel = { cancelled = true },
                onOpen = { opened = true },
            )
        }
        composeRule.onNodeWithText("Open an external app?")
            .assertIsDisplayed()
        composeRule.onNodeWithText("ACTION_VIEW", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("com.example.app", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        assertTrue(cancelled)
        assertFalse(opened)
        composeRule.onNodeWithText("Open").performClick()
        assertTrue(opened)
    }
}
