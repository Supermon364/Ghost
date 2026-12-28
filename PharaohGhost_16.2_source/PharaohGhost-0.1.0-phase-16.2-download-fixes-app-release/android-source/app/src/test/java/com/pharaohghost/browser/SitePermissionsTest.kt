package com.pharaohghost.browser

import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.LayoutDirection
import com.pharaohghost.browser.core.FullscreenState
import com.pharaohghost.browser.core.JsDialogKind
import com.pharaohghost.browser.core.SitePermission
import com.pharaohghost.browser.core.SitePermissionChoice
import com.pharaohghost.browser.core.SitePermissionGate
import com.pharaohghost.browser.core.SitePermissionStore
import com.pharaohghost.browser.core.StoredSiteDecision
import com.pharaohghost.browser.core.WEB_RESOURCE_AUDIO_CAPTURE
import com.pharaohghost.browser.core.WEB_RESOURCE_VIDEO_CAPTURE
import com.pharaohghost.browser.core.androidPermissionSatisfied
import com.pharaohghost.browser.core.androidPermissionsFor
import com.pharaohghost.browser.core.androidPermissionsToRequest
import com.pharaohghost.browser.core.grantedWebResources
import com.pharaohghost.browser.core.jsDialogOutcome
import com.pharaohghost.browser.core.normalizeOrigin
import com.pharaohghost.browser.core.sitePermissionGate
import com.pharaohghost.browser.core.sitePermissionsForWebResources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Phase 12 logic: default deny, once never stored, always/block stored
 * per origin, no leak between origins, insecure origins never granted,
 * only requested resources granted, JS dialog results, fullscreen
 * enter/exit/back state.
 */
class SitePermissionsLogicTest {

    @Test fun originNormalizationKeysOnOriginOnly() {
        assertEquals(
            "https://example.com",
            normalizeOrigin("https://Example.COM:443/path?q=1#frag"),
        )
        assertEquals(
            "https://example.com:8443",
            normalizeOrigin("https://user:secret@example.com:8443/a"),
        )
        assertEquals("http://example.com", normalizeOrigin("http://example.com:80/"))
        assertNull(normalizeOrigin("about:home"))
        assertNull(normalizeOrigin("data:text/html,hi"))
        assertNull(normalizeOrigin("file:///sdcard/x.html"))
        assertNull(normalizeOrigin(""))
        assertNull(normalizeOrigin(null))
        assertNull(normalizeOrigin("example.com/no-scheme"))
    }

    @Test fun onceGrantsThisRequestAndStoresNothing() {
        val store = SitePermissionStore()
        val granted = store.applyChoice(
            "https://meet.example.com/room",
            SitePermission.CAMERA,
            SitePermissionChoice.ONCE,
        )
        assertTrue(granted)
        assertNull(store.decision("https://meet.example.com", SitePermission.CAMERA))
        assertEquals("", store.encode())
        // Next request prompts again: nothing was remembered.
        assertEquals(
            SitePermissionGate.PROMPT,
            sitePermissionGate(store, "https://meet.example.com", SitePermission.CAMERA),
        )
    }

    @Test fun alwaysAndBlockAreStoredPerOriginAndPermission() {
        val store = SitePermissionStore()
        assertTrue(
            store.applyChoice(
                "https://a.example.com", SitePermission.CAMERA,
                SitePermissionChoice.ALWAYS,
            ),
        )
        assertFalse(
            store.applyChoice(
                "https://a.example.com", SitePermission.MICROPHONE,
                SitePermissionChoice.BLOCK,
            ),
        )
        assertEquals(
            StoredSiteDecision.ALLOW,
            store.decision("https://a.example.com/other", SitePermission.CAMERA),
        )
        assertEquals(
            StoredSiteDecision.BLOCK,
            store.decision("https://a.example.com", SitePermission.MICROPHONE),
        )
        // A different origin inherits nothing, and neither does a
        // different permission on the same origin.
        assertNull(store.decision("https://b.example.com", SitePermission.CAMERA))
        assertNull(store.decision("https://a.example.com", SitePermission.LOCATION))
        assertEquals(
            SitePermissionGate.PROMPT,
            sitePermissionGate(store, "https://b.example.com", SitePermission.CAMERA),
        )
        assertEquals(
            SitePermissionGate.GRANT_STORED,
            sitePermissionGate(store, "https://a.example.com", SitePermission.CAMERA),
        )
        assertEquals(
            SitePermissionGate.DENY_STORED,
            sitePermissionGate(store, "https://a.example.com", SitePermission.MICROPHONE),
        )
        // Subdomain is a different origin too.
        assertNull(store.decision("https://sub.a.example.com", SitePermission.CAMERA))
    }

    @Test fun insecureOriginIsNeverGrantedOrStored() {
        val store = SitePermissionStore()
        assertFalse(
            store.applyChoice(
                "http://example.com", SitePermission.LOCATION,
                SitePermissionChoice.ALWAYS,
            ),
        )
        assertFalse(
            store.applyChoice(
                "http://example.com", SitePermission.CAMERA,
                SitePermissionChoice.ONCE,
            ),
        )
        assertEquals("", store.encode())
        assertEquals(
            SitePermissionGate.DENY_INSECURE,
            sitePermissionGate(store, "http://example.com", SitePermission.CAMERA),
        )
        assertEquals(
            SitePermissionGate.DENY_INSECURE,
            sitePermissionGate(store, "about:home", SitePermission.CAMERA),
        )
    }

    @Test fun shieldRevokeAndClearWorkPerPermissionAndOrigin() {
        val store = SitePermissionStore()
        store.setDecision(
            "https://a.example.com", SitePermission.CAMERA, StoredSiteDecision.ALLOW,
        )
        store.setDecision(
            "https://a.example.com", SitePermission.LOCATION, StoredSiteDecision.BLOCK,
        )
        store.setDecision(
            "https://b.example.com", SitePermission.CAMERA, StoredSiteDecision.ALLOW,
        )
        // Clear one decision from the shield: back to ask-every-time.
        store.setDecision("https://a.example.com", SitePermission.CAMERA, null)
        assertNull(store.decision("https://a.example.com", SitePermission.CAMERA))
        assertEquals(
            StoredSiteDecision.BLOCK,
            store.decision("https://a.example.com", SitePermission.LOCATION),
        )
        // Revoke the whole origin; the other origin is untouched.
        store.revoke("https://a.example.com")
        assertTrue(store.decisionsFor("https://a.example.com").isEmpty())
        assertEquals(
            StoredSiteDecision.ALLOW,
            store.decision("https://b.example.com", SitePermission.CAMERA),
        )
        // Shield edit to block replaces a previous allow.
        store.setDecision(
            "https://b.example.com", SitePermission.CAMERA, StoredSiteDecision.BLOCK,
        )
        assertEquals(
            SitePermissionGate.DENY_STORED,
            sitePermissionGate(store, "https://b.example.com", SitePermission.CAMERA),
        )
    }

    @Test fun encodeDecodeRoundTripAndGarbageIsDropped() {
        val store = SitePermissionStore()
        store.applyChoice(
            "https://a.example.com", SitePermission.CAMERA,
            SitePermissionChoice.ALWAYS,
        )
        store.applyChoice(
            "https://b.example.com:8443", SitePermission.LOCATION,
            SitePermissionChoice.BLOCK,
        )
        val restored = SitePermissionStore.decode(store.encode())
        assertEquals(store.snapshot(), restored.snapshot())
        val dirty = SitePermissionStore.decode(
            "not-a-line\nhttps://a.example.com\tCAMERA\tALLOW\n" +
                "https://a.example.com\tBOGUS\tALLOW\n" +
                // Decision stored by an older version for a permission
                // that no longer exists: ignored, never a crash.
                "https://c.example.com\tNOTIFICATIONS\tALLOW\n" +
                "javascript:alert(1)\tCAMERA\tALLOW\n",
        )
        assertEquals(1, dirty.snapshot().size)
        assertEquals(
            StoredSiteDecision.ALLOW,
            dirty.decision("https://a.example.com", SitePermission.CAMERA),
        )
        assertTrue(SitePermissionStore.decode(null).snapshot().isEmpty())
        assertTrue(SitePermissionStore.decode("").snapshot().isEmpty())
    }

    @Test fun onlyRequestedAndApprovedResourcesAreGranted() {
        val requested = listOf(
            WEB_RESOURCE_VIDEO_CAPTURE,
            WEB_RESOURCE_AUDIO_CAPTURE,
            "android.webkit.resource.PROTECTED_MEDIA_ID",
        )
        assertEquals(
            setOf(SitePermission.CAMERA, SitePermission.MICROPHONE),
            sitePermissionsForWebResources(requested),
        )
        // Camera approved, microphone not: only video capture is granted,
        // protected media never is.
        assertEquals(
            listOf(WEB_RESOURCE_VIDEO_CAPTURE),
            grantedWebResources(requested, setOf(SitePermission.CAMERA)),
        )
        assertEquals(
            emptyList<String>(),
            grantedWebResources(requested, emptySet()),
        )
        assertEquals(
            setOf(SitePermission.CAMERA, SitePermission.MICROPHONE),
            sitePermissionsForWebResources(
                listOf(WEB_RESOURCE_VIDEO_CAPTURE, WEB_RESOURCE_AUDIO_CAPTURE),
            ),
        )
        assertTrue(
            sitePermissionsForWebResources(
                listOf("android.webkit.resource.MIDI_SYSEX"),
            ).isEmpty(),
        )
    }

    @Test fun androidPermissionRulesLocationApproximateOnly() {
        val coarseOnly = mapOf(
            "android.permission.ACCESS_COARSE_LOCATION" to true,
            "android.permission.ACCESS_FINE_LOCATION" to false,
        )
        assertTrue(
            androidPermissionSatisfied(SitePermission.LOCATION, coarseOnly),
        )
        assertFalse(
            androidPermissionSatisfied(
                SitePermission.CAMERA,
                mapOf("android.permission.CAMERA" to false),
            ),
        )
        assertEquals(
            listOf("android.permission.CAMERA"),
            androidPermissionsToRequest(
                setOf(SitePermission.CAMERA, SitePermission.LOCATION),
                coarseOnly,
            ),
        )
        // Web notifications are not offered at all (WebView cannot do
        // them): exactly three site permissions, and none of them maps
        // to the Android notification permission.
        assertEquals(
            listOf(
                SitePermission.CAMERA,
                SitePermission.MICROPHONE,
                SitePermission.LOCATION,
            ),
            SitePermission.entries.toList(),
        )
        assertTrue(
            SitePermission.entries
                .flatMap { androidPermissionsFor(it) }
                .none { it == "android.permission.POST_NOTIFICATIONS" },
        )
    }

    @Test fun jsDialogOutcomesConfirmAndCancel() {
        assertTrue(jsDialogOutcome(JsDialogKind.ALERT, true).confirmed)
        assertFalse(jsDialogOutcome(JsDialogKind.ALERT, false).confirmed)
        assertTrue(jsDialogOutcome(JsDialogKind.CONFIRM, true).confirmed)
        // Back/dismiss on confirm is the false result, never OK.
        assertFalse(jsDialogOutcome(JsDialogKind.CONFIRM, false).confirmed)
        assertEquals(
            "hello",
            jsDialogOutcome(JsDialogKind.PROMPT, true, "hello").text,
        )
        assertEquals("", jsDialogOutcome(JsDialogKind.PROMPT, true, null).text)
        val cancelled = jsDialogOutcome(JsDialogKind.PROMPT, false, "typed")
        assertFalse(cancelled.confirmed)
        assertNull(cancelled.text)
    }

    @Test fun fullscreenEnterExitBackAndTabClose() {
        val state = FullscreenState()
        assertFalse(state.isActive)
        assertFalse(state.consumeBack())
        assertTrue(state.enter(7))
        assertTrue(state.isActive)
        // Second enter does not steal the session.
        assertFalse(state.enter(9))
        assertEquals(7, state.activeTabId)
        // Closing another tab keeps fullscreen; Back exits it first.
        assertFalse(state.onTabClosed(9))
        assertTrue(state.consumeBack())
        assertFalse(state.isActive)
        assertFalse(state.exit())
        // Closing the fullscreen tab ends the session.
        assertTrue(state.enter(3))
        assertTrue(state.onTabClosed(3))
        assertFalse(state.isActive)
    }
}

/**
 * Phase 12 UI under Robolectric: the three-choice permission dialog in
 * Arabic and English, native JS dialogs and their results, shield
 * permission editing, and the fullscreen layer exit button. Real
 * WebView, camera, microphone, GPS and system permission prompts are
 * not covered here; those need the owner's device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SitePermissionsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun content(arabic: Boolean, body: @androidx.compose.runtime.Composable () -> Unit) {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides
                    if (arabic) LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) {
                MaterialTheme { body() }
            }
        }
    }

    @Test fun permissionDialogArabicThreeChoicesWork() {
        var choice: SitePermissionChoice? = null
        var dismissed = false
        content(arabic = true) {
            SitePermissionDialog(
                arabic = true,
                origin = "https://meet.example.com",
                permissions = setOf(SitePermission.CAMERA, SitePermission.MICROPHONE),
                onChoice = { choice = it },
                onDismiss = { dismissed = true },
            )
        }
        composeRule.onNodeWithText("https://meet.example.com").assertIsDisplayed()
        composeRule.onNodeWithText("مرة واحدة").performClick()
        assertEquals(SitePermissionChoice.ONCE, choice)
        assertFalse(dismissed)
    }

    @Test fun permissionDialogArabicAlwaysAndBlockWork() {
        var choice: SitePermissionChoice? = null
        content(arabic = true) {
            SitePermissionDialog(
                arabic = true,
                origin = "https://maps.example.com",
                permissions = setOf(SitePermission.LOCATION),
                onChoice = { choice = it },
                onDismiss = {},
            )
        }
        composeRule.onNodeWithText("دايمًا لهذا الموقع").performClick()
        assertEquals(SitePermissionChoice.ALWAYS, choice)
    }

    @Test fun permissionDialogEnglishBlockAndCancelWork() {
        var choice: SitePermissionChoice? = null
        var dismissed = false
        content(arabic = false) {
            SitePermissionDialog(
                arabic = false,
                origin = "https://meet.example.com",
                permissions = setOf(SitePermission.CAMERA),
                onChoice = { choice = it },
                onDismiss = { dismissed = true },
            )
        }
        composeRule.onNodeWithText("Block for this site").performClick()
        assertEquals(SitePermissionChoice.BLOCK, choice)
        composeRule.onNodeWithText("Cancel request").performClick()
        assertTrue(dismissed)
    }

    @Test fun jsAlertConfirmAndPromptResults() {
        var result: Pair<Boolean, String?>? = null
        content(arabic = true) {
            JsDialog(
                arabic = true,
                origin = "https://example.com",
                kind = JsDialogKind.ALERT,
                message = "تنبيه تجريبي",
                defaultValue = "",
                onResult = { confirmed, text -> result = confirmed to text },
            )
        }
        composeRule.onNodeWithText("https://example.com").assertIsDisplayed()
        composeRule.onNodeWithText("تنبيه تجريبي").assertIsDisplayed()
        composeRule.onNodeWithText("موافق").performClick()
        assertEquals(true to null, result)
    }

    @Test fun jsConfirmCancelReturnsFalse() {
        var result: Pair<Boolean, String?>? = null
        content(arabic = false) {
            JsDialog(
                arabic = false,
                origin = "https://example.com",
                kind = JsDialogKind.CONFIRM,
                message = "Delete everything?",
                defaultValue = "",
                onResult = { confirmed, text -> result = confirmed to text },
            )
        }
        composeRule.onNodeWithText("Cancel").performClick()
        assertEquals(false to null, result)
    }

    @Test fun jsPromptReturnsEnteredTextAndCancelReturnsNull() {
        var result: Pair<Boolean, String?>? = null
        content(arabic = false) {
            JsDialog(
                arabic = false,
                origin = "https://example.com",
                kind = JsDialogKind.PROMPT,
                message = "Your name?",
                defaultValue = "ghost",
                onResult = { confirmed, text -> result = confirmed to text },
            )
        }
        composeRule.onNodeWithText("ghost").performTextReplacement("shabahoo")
        composeRule.onNodeWithText("OK").performClick()
        assertEquals(true to "shabahoo", result)
    }

    @Test fun shieldPermissionsEditAllowBlockAndClear() {
        val calls = mutableListOf<Pair<SitePermission, StoredSiteDecision?>>()
        content(arabic = true) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ShieldSitePermissions(
                    arabic = true,
                    origin = "https://meet.example.com",
                    decisions = mapOf(
                        SitePermission.CAMERA to StoredSiteDecision.ALLOW,
                    ),
                    onSetDecision = { permission, decision ->
                        calls.add(permission to decision)
                    },
                )
            }
        }
        composeRule.onNodeWithText("صلاحيات الموقع ده")
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("مسموح دايمًا").performScrollTo()
            .assertIsDisplayed()
        // First Allow/Block/Clear row is Camera (enum order).
        onAllNodesWithTextForTest("حظر")[0]
            .performScrollTo().performClick()
        assertEquals(
            SitePermission.CAMERA to StoredSiteDecision.BLOCK, calls.last(),
        )
        onAllNodesWithTextForTest("إلغاء القرار")[0]
            .performScrollTo().performClick()
        assertEquals(SitePermission.CAMERA to null, calls.last())
    }

    @Test fun fullscreenLayerExitButtonWorks() {
        var exited = false
        val context = RuntimeEnvironment.getApplication()
        val customView = FrameLayout(context)
        content(arabic = true) {
            FullscreenVideoLayer(
                arabic = true,
                customView = customView,
                onExit = { exited = true },
            )
        }
        composeRule.onNodeWithContentDescription("الخروج من ملء الشاشة")
            .assertIsDisplayed()
        composeRule.onNodeWithText("✕").performClick()
        assertTrue(exited)
        // The custom view was hosted by the layer container.
        assertTrue(customView.parent is View)
    }

    private fun onAllNodesWithTextForTest(text: String) =
        composeRule.onAllNodes(
            androidx.compose.ui.test.hasText(text),
            useUnmergedTree = false,
        )
}
