package com.pharaohghost.browser

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.DownloadManager
import android.content.Intent
import android.net.Uri as AndroidUri
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.os.StatFs
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.content.pm.PackageManager
import android.view.KeyEvent
import android.view.Window
import android.view.View
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.app.role.RoleManager
import android.os.Build
import android.provider.Settings
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.SafeBrowsingResponseCompat
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewClientCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.pharaohghost.browser.core.BrowserDataStore
import com.pharaohghost.browser.core.buildUserDataExportJson
import com.pharaohghost.browser.core.livePageCapForRam
import com.pharaohghost.browser.core.livePageEvictions
import com.pharaohghost.browser.core.lowStorageWarningText
import com.pharaohghost.browser.core.oldWebViewWarningText
import com.pharaohghost.browser.core.openBrowserDataStore
import com.pharaohghost.browser.core.shouldWarnLowStorage
import com.pharaohghost.browser.core.shouldWarnOldWebView
import com.pharaohghost.browser.core.webViewMajorVersion
import com.pharaohghost.browser.core.BackupCrypto
import com.pharaohghost.browser.core.BackAction
import com.pharaohghost.browser.core.BrowserLink
import com.pharaohghost.browser.core.BrowserTab
import com.pharaohghost.browser.core.DesignProfiles
import com.pharaohghost.browser.core.PassphraseCheck
import com.pharaohghost.browser.core.ShieldStatus
import com.pharaohghost.browser.core.TabSession
import com.pharaohghost.browser.core.backAction
import com.pharaohghost.browser.core.checkExportPassphrase
import com.pharaohghost.browser.core.checkImportPassphrase
import com.pharaohghost.browser.core.shieldStatus
import com.pharaohghost.browser.core.toggleBookmark
import com.pharaohghost.browser.core.LinkCodec
import com.pharaohghost.browser.core.BookmarkCodec
import com.pharaohghost.browser.core.HistoryCodec
import com.pharaohghost.browser.core.TabCodec
import com.pharaohghost.browser.core.HistoryGroup
import com.pharaohghost.browser.core.OmniboxSuggestion
import com.pharaohghost.browser.core.SuggestionKind
import com.pharaohghost.browser.core.bookmarkFolders
import com.pharaohghost.browser.core.canCancelDownload
import com.pharaohghost.browser.core.canPauseDownload
import com.pharaohghost.browser.core.canResumeDownload
import com.pharaohghost.browser.core.DOWNLOAD_DONE
import com.pharaohghost.browser.core.DOWNLOAD_FAILED
import com.pharaohghost.browser.core.DOWNLOAD_PAUSED
import com.pharaohghost.browser.core.DOWNLOAD_QUEUED
import com.pharaohghost.browser.core.DOWNLOAD_RUNNING
import com.pharaohghost.browser.core.DownloadSpec
import com.pharaohghost.browser.core.sanitizeDownloadFileName
import com.pharaohghost.browser.core.canRetryDownload
import com.pharaohghost.browser.core.deleteBookmarkFolder
import com.pharaohghost.browser.core.exportNetscapeBookmarks
import com.pharaohghost.browser.core.formatBytes
import com.pharaohghost.browser.core.groupedHistory
import com.pharaohghost.browser.core.isDangerousDownload
import com.pharaohghost.browser.core.normalizeBookmarkUrl
import com.pharaohghost.browser.core.omniboxSuggestions
import com.pharaohghost.browser.core.parseNetscapeBookmarks
import com.pharaohghost.browser.core.partitionTabs
import com.pharaohghost.browser.core.renameBookmarkFolder
import com.pharaohghost.browser.core.searchBookmarks
import com.pharaohghost.browser.core.searchHistory
import com.pharaohghost.browser.core.sortedBookmarks
import com.pharaohghost.browser.core.DOWNLOAD_CANCELLED
import com.pharaohghost.browser.core.MAX_BOOKMARK_IMPORT_BYTES
import com.pharaohghost.browser.core.legacyRemovedAutoUpdatePrefKeys
import com.pharaohghost.browser.core.parseOmniboxInput
import com.pharaohghost.browser.core.DeviceClass
import com.pharaohghost.browser.core.DownloadCodec
import com.pharaohghost.browser.core.DownloadRecord
import com.pharaohghost.browser.core.pushRecentlyClosed
import com.pharaohghost.browser.core.searchTabs
import com.pharaohghost.browser.core.stepTextZoom
import com.pharaohghost.browser.core.FilterDecision
import com.pharaohghost.browser.core.FilterSnapshot
import com.pharaohghost.browser.core.HaGeziCatalog
import com.pharaohghost.browser.core.HaGeziKind
import com.pharaohghost.browser.core.HaGeziList
import com.pharaohghost.browser.core.isSaneHaGeziList
import com.pharaohghost.browser.core.mergedWith
import com.pharaohghost.browser.core.withUserExceptions
import com.pharaohghost.browser.core.DefaultBrowserAction
import com.pharaohghost.browser.core.defaultBrowserAction
import com.pharaohghost.browser.core.deleteLegacyPhase141Files
import com.pharaohghost.browser.core.deleteLegacyRemovedFeatureFiles
import com.pharaohghost.browser.core.legacyPhase141PrefKeys
import com.pharaohghost.browser.core.legacyRemovedFeaturePrefKeys
import com.pharaohghost.browser.core.buildPopupBlockerInjection
import com.pharaohghost.browser.core.builtInFilterSnapshot
import com.pharaohghost.browser.core.BlockSource
import com.pharaohghost.browser.core.BlockCounts
import com.pharaohghost.browser.core.CompiledFilterList
import com.pharaohghost.browser.core.MergedFilterEngine
import com.pharaohghost.browser.core.MergedStoreCatalog
import com.pharaohghost.browser.core.StoreListDef
import com.pharaohghost.browser.core.SafeThreat
import com.pharaohghost.browser.core.SessionDangerExceptions
import com.pharaohghost.browser.core.SslReason
import com.pharaohghost.browser.core.WarningAction
import com.pharaohghost.browser.core.WarningKind
import com.pharaohghost.browser.core.WarningPageState
import com.pharaohghost.browser.core.blockedNoticeText
import com.pharaohghost.browser.core.shouldCancelBlockedNavigation
import com.pharaohghost.browser.core.hostOfUrl
import com.pharaohghost.browser.core.safeThreatForType
import com.pharaohghost.browser.core.sslReasonForPrimaryError
import com.pharaohghost.browser.core.OnboardingChoices
import com.pharaohghost.browser.core.OnboardingProtection
import com.pharaohghost.browser.core.historyUrlsToPrune
import com.pharaohghost.browser.core.recommendedOnboardingChoices
import com.pharaohghost.browser.core.DesignTokens
import com.pharaohghost.browser.core.ThemeFile
import com.pharaohghost.browser.core.buildThemeFileJson
import com.pharaohghost.browser.core.parseThemeFile
import com.pharaohghost.browser.core.themeHasLowTextContrast
import com.pharaohghost.browser.core.themePresets
import com.pharaohghost.browser.core.DEFAULT_THEME_ID
import com.pharaohghost.browser.core.ONBOARDING_THEME_IDS
import com.pharaohghost.browser.core.StoreTheme
import com.pharaohghost.browser.core.THEME_CATALOG_URL
import com.pharaohghost.browser.core.initialStoreThemeId
import com.pharaohghost.browser.core.onboardingThemeName
import com.pharaohghost.browser.core.parseThemeCatalog
import com.pharaohghost.browser.core.themeFileUrl
import com.pharaohghost.browser.core.verifyThemeFile
import com.pharaohghost.browser.core.DownloadAssessment
import com.pharaohghost.browser.core.DownloadWarning
import com.pharaohghost.browser.core.LiveSyncConfirmation
import com.pharaohghost.browser.core.LiveSyncHost
import com.pharaohghost.browser.core.LiveSyncJoin
import com.pharaohghost.browser.core.MainFrameIdentity
import com.pharaohghost.browser.core.SyncBundle
import com.pharaohghost.browser.core.SyncSecurityPreview
import com.pharaohghost.browser.core.assessDownload
import com.pharaohghost.browser.core.assessSyncSecurity
import com.pharaohghost.browser.core.displayAddressForTab
import com.pharaohghost.browser.core.isOpaqueTabUrl
import com.pharaohghost.browser.core.mainFrameIdentity
import com.pharaohghost.browser.core.normalizeAllowHost
import com.pharaohghost.browser.core.opaqueTabTitle
import com.pharaohghost.browser.core.opaqueTabUrl
import com.pharaohghost.browser.core.isPrivateLanIpv4
import com.pharaohghost.browser.core.sanitizeAllowHosts
import com.pharaohghost.browser.core.sanitizeExternalUrl
import com.pharaohghost.browser.core.syncSecurityChangeLines
import com.pharaohghost.browser.core.buildSyncPayload
import com.pharaohghost.browser.core.parseSyncPayload
import com.pharaohghost.browser.core.WindowLayout
import com.pharaohghost.browser.core.FullscreenState
import com.pharaohghost.browser.core.JsDialogKind
import com.pharaohghost.browser.core.SitePermission
import com.pharaohghost.browser.core.SitePermissionChoice
import com.pharaohghost.browser.core.SitePermissionStore
import com.pharaohghost.browser.core.StoredSiteDecision
import com.pharaohghost.browser.core.androidPermissionSatisfied
import com.pharaohghost.browser.core.androidPermissionsFor
import com.pharaohghost.browser.core.androidPermissionsToRequest
import com.pharaohghost.browser.core.grantedWebResources
import com.pharaohghost.browser.core.isGrantableOrigin
import com.pharaohghost.browser.core.jsDialogOutcome
import com.pharaohghost.browser.core.normalizeOrigin
import com.pharaohghost.browser.core.sitePermissionsForWebResources
import com.pharaohghost.browser.core.deviceClassFor
import com.pharaohghost.browser.core.windowLayoutFor
import com.pharaohghost.browser.core.BrowserShortcut
import com.pharaohghost.browser.core.CleanedNavigation
import com.pharaohghost.browser.core.ExternalDestination
import com.pharaohghost.browser.core.PHASE16_MENU_LABEL_SP
import com.pharaohghost.browser.core.PHASE1602_HISTORY_VISUAL_DP
import com.pharaohghost.browser.core.PHASE1602_MENU_SCRIM_ARGB
import com.pharaohghost.browser.core.PHASE1602_OMNIBOX_DP
import com.pharaohghost.browser.core.PHASE1602_PHONE_CHROME_DP
import com.pharaohghost.browser.core.PHASE1602_PHONE_MENU_MAX_HEIGHT_FRACTION
import com.pharaohghost.browser.core.PHASE1602_PHONE_TAB_BAR_DP
import com.pharaohghost.browser.core.PHASE1602_TAB_CHIP_DP
import com.pharaohghost.browser.core.PHASE1602_TABLET_CHROME_DP
import com.pharaohghost.browser.core.PHASE1602_TABLET_TAB_STRIP_DP
import com.pharaohghost.browser.core.PHASE1602_TOOLBAR_DP
import com.pharaohghost.browser.core.PHASE1602_TOUCH_DP
import com.pharaohghost.browser.core.phase1602MenuWidthDp
import com.pharaohghost.browser.core.adjacentTabId
import com.pharaohghost.browser.core.classifyExternalScheme
import com.pharaohghost.browser.core.cleanMainFrameUrl
import com.pharaohghost.browser.core.cookieExpiryHeaders
import com.pharaohghost.browser.core.cookieNamesFromHeader
import com.pharaohghost.browser.core.externalDestinationText
import com.pharaohghost.browser.core.hostOfHttpUrl
import com.pharaohghost.browser.core.intentPackageFromUri
import com.pharaohghost.browser.core.shortcutFor
import com.pharaohghost.browser.core.shouldOfferHttpFallback
import com.pharaohghost.browser.core.siteDataOrigins
import com.pharaohghost.browser.core.stripTrackingParameters
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.net.URLEncoder

/**
 * M0 spike shell. Proves: Compose chrome around an imperatively hosted
 * WebView, two live tabs, phone bottom bar vs tablet top two-row chrome,
 * in-app Arabic/English + RTL flip, separate phone/tablet design tokens,
 * host filtering interception, SSL errors cancelled with NO proceed path.
 *
 * Not production: no persistence, downloads, permissions broker, account
 * sign-in, or sync transport yet. See M0_REPORT.md.
 */
class MainActivity : ComponentActivity() {
    /**
     * Phase 16 hardware-keyboard shortcuts (tablet keyboard/mouse):
     * the composable registers its handler here; dispatch sees keys
     * before the WebView, so Ctrl+T/W/L/R work even while a page
     * field has focus, exactly like a desktop browser. Returning
     * false leaves the key to the page/app untouched.
     */
    var shortcutHandler: ((KeyEvent) -> Boolean)? = null

    /**
     * Text shared into the app (Link Grabber entry, 16.1). Only ever
     * scanned for links and shown for review; nothing downloads
     * without the normal confirmation gate.
     */
    var sharedText by mutableStateOf<String?>(null)
        private set

    private fun captureSharedText(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND &&
            intent.type?.startsWith("text/") == true
        ) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!text.isNullOrBlank()) sharedText = text.take(100_000)
        }
    }

    fun consumeSharedText() {
        sharedText = null
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureSharedText(intent)
    }

    private var filePathCallback: ValueCallback<Array<AndroidUri>>? = null
    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        filePathCallback?.onReceiveValue(
            if (uris.isEmpty()) null else uris.toTypedArray(),
        )
        filePathCallback = null
    }

    fun showFileChooser(callback: ValueCallback<Array<AndroidUri>>): Boolean {
        filePathCallback?.onReceiveValue(null)
        filePathCallback = callback
        return runCatching { fileChooserLauncher.launch(arrayOf("*/*")); true }
            .getOrElse { filePathCallback = null; false }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        captureSharedText(intent)
        // Intercept hardware keys at the window callback (public
        // API; ComponentActivity.dispatchKeyEvent is restricted and
        // lint rightly rejects overriding it). Unhandled keys fall
        // through to the original callback untouched.
        val originalCallback = window.callback
        window.callback = object : Window.Callback by originalCallback {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.action == KeyEvent.ACTION_DOWN &&
                    shortcutHandler?.invoke(event) == true
                ) {
                    return true
                }
                return originalCallback.dispatchKeyEvent(event)
            }
        }
        setContent { PharaohGhostApp(this) }
    }

    /** Immersive system bars while a video is fullscreen (phase 12). */
    fun setFullscreenSystemBars(fullscreen: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (fullscreen) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

private class PendingPermissionPrompt(
    val origin: String,
    val undecided: Set<SitePermission>,
    val alreadyApproved: Set<SitePermission>,
    val grant: (Set<SitePermission>) -> Unit,
    val deny: () -> Unit,
)

private class PendingJsDialog(
    val origin: String,
    val kind: JsDialogKind,
    val message: String,
    val defaultValue: String,
    val finish: (Boolean, String?) -> Unit,
)

private class PendingExternalApp(
    val url: String,
    val destinationText: String,
    val detailText: String,
    val intent: Intent,
    val fallbackUrl: String?,
)

private class PendingDownload(
    val assessment: DownloadAssessment,
    val url: String,
    val userAgent: String?,
    val retryRecordId: Long?,
    // Phase 16.1: session cookie for the download origin, memory
    // only; expected SHA-256 (GitHub checksum pairing); the page
    // WebView for blob: fetches; SAF destination the user picked.
    val cookie: String? = null,
    val expectedSha256: String = "",
    val webView: WebView? = null,
    var destUri: String = "",
)

private class PendingSyncApproval(
    val bundle: SyncBundle,
    val preview: SyncSecurityPreview,
    val onResult: (String?, Boolean) -> Unit,
)

private class PendingHttpsFallback(
    val tabId: Int,
    val httpUrl: String,
    val host: String,
)

private typealias TabState = BrowserTab
private typealias LinkItem = BrowserLink
private enum class Overlay { NONE, MENU, LIBRARY, SETTINGS, SYNC, SHIELD, FILTER_STORE, THEME_STORE, TABS, FIND }

private const val DESKTOP_UA =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"
private const val HOME_URL = "about:home"

private val sampleFilter = builtInFilterSnapshot()

@Composable
private fun PharaohGhostApp(activity: MainActivity) {
    val context0 = LocalContext.current
    val prefs = remember { context0.getSharedPreferences("pharaoh_ghost", android.content.Context.MODE_PRIVATE) }
    // Compliance upgrade cleanup, once at startup: a feature removed
    // from the code leaves its downloaded list file and its settings
    // behind on upgraded devices; delete both so nothing of it stays
    // active or stored. Current lists/settings never match the
    // legacy shapes (see BrowserUi.kt).
    remember {
        deleteLegacyRemovedFeatureFiles(File(context0.filesDir, "filters"))
        // Phase 14.1 upgrade cleanup: EasyList/EasyPrivacy/Liste AR
        // files and the cosmetic-hiding settings go; the HaGeZi
        // tier, TIF choice, Popup Blocker switch and per-site allow
        // exceptions are preserved exactly.
        deleteLegacyPhase141Files(File(context0.filesDir, "filters"))
        val staleKeys = legacyRemovedFeaturePrefKeys(prefs.all.keys) +
            legacyRemovedAutoUpdatePrefKeys(prefs.all.keys) +
            legacyPhase141PrefKeys(prefs.all.keys)
        if (staleKeys.isNotEmpty()) {
            prefs.edit().apply { staleKeys.forEach { remove(it) } }.apply()
        }
        true
    }
    // Phase 15: structured data lives in platform SQLite now. The
    // store migrates the 14.1 preference blobs in one verified
    // transaction; if the database cannot open or migrate, the app
    // runs on the legacy data untouched and retries next start.
    val dataStore = remember {
        openBrowserDataStore(context0, prefs, System.currentTimeMillis())
    }
    val dataSnapshot = dataStore.snapshot
    val database = (dataStore as? BrowserDataStore.Database)?.database
    var arabic by remember { mutableStateOf(prefs.getBoolean("arabic", true)) }
    var protectionOn by remember { mutableStateOf(prefs.getBoolean("protection", true)) }
    var showOnboarding by remember { mutableStateOf(!prefs.getBoolean("onboarding_done", false)) }
    var historyRetentionDays by remember { mutableIntStateOf(prefs.getInt("history_retention_days", 0)) }
    var overlay by remember { mutableStateOf(Overlay.NONE) }
    var libraryTab by remember { mutableIntStateOf(0) }
    LaunchedEffect(activity.sharedText) {
        if (activity.sharedText != null) {
            libraryTab = 2
            overlay = Overlay.LIBRARY
        }
    }
    val recentlyClosed = remember {
        mutableStateListOf<LinkItem>().apply { addAll(dataSnapshot.recentlyClosed) }
    }
    // Phase 16.1: the download engine manager is the source of
    // truth (it also runs from the foreground service while the UI
    // is closed); this list mirrors it for Compose.
    val downloads = remember {
        DownloadEngineManager.init(context0, dataSnapshot.downloads)
        mutableStateListOf<DownloadRecord>().apply {
            addAll(DownloadEngineManager.snapshot())
        }
    }
    DisposableEffect(Unit) {
        val mainHandler = Handler(Looper.getMainLooper())
        DownloadEngineManager.listener = { current ->
            mainHandler.post {
                downloads.clear()
                downloads.addAll(current)
            }
        }
        onDispose { DownloadEngineManager.listener = null }
    }
    var pendingDownload by remember { mutableStateOf<PendingDownload?>(null) }
    var desktopMode by remember { mutableStateOf(prefs.getBoolean("desktop_mode", false)) }
    var textZoom by remember { mutableIntStateOf(prefs.getInt("text_zoom", 100)) }
    fun saveRecentlyClosed() {
        if (database != null) {
            runCatching { database.replaceRecentlyClosed(recentlyClosed) }
        } else {
            prefs.edit().putString(
                "recently_closed",
                LinkCodec.encode(recentlyClosed.map { it.title to it.url }),
            ).apply()
        }
    }
    fun saveDownloads() {
        // The engine manager persists every change itself; this
        // keeps the legacy fallback path honest if it is ever used
        // outside the manager.
        if (database != null) {
            runCatching { database.replaceDownloads(downloads) }
        } else {
            prefs.edit().putString("downloads", DownloadCodec.encode(downloads)).apply()
        }
    }
    fun refreshDownloads() {
        val current = DownloadEngineManager.snapshot()
        downloads.clear()
        downloads.addAll(current)
    }
    // HaGeZi store state. Lists live in app-private files; only the
    // selected tier/TIF ids and per-site exceptions are in prefs.
    var activeFilter by remember { mutableStateOf(MergedFilterEngine.builtInOnly()) }
    var activeTierId by remember { mutableStateOf(prefs.getString("hagezi_tier", null)) }
    var activeTifId by remember { mutableStateOf(prefs.getString("hagezi_tif", null)) }
    var installedListIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var installedEntries by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var updatedAtById by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var downloadingLists by remember { mutableStateOf<Map<String, Float>>(emptyMap()) }
    var listErrors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var filterStoreMessage by remember { mutableStateOf("") }
    // Phase 14.1 store: HaGeZi tiers + TIF only (the Popup Blocker
    // row has its own switch below). No auto-update at all; every
    // list updates manually from its own row, at the user's request.
    fun computeActiveStoreIds(): Set<String> {
        val active = mutableSetOf<String>()
        activeTierId?.takeIf { it in installedListIds }?.let { active.add(it) }
        activeTifId?.takeIf { it in installedListIds }?.let { active.add(it) }
        return active
    }
    // Phase 16.03: legacy invalid exceptions (e.g. a stored `com`)
    // are dropped at load and the cleaned set is persisted, so they
    // can never open a whole TLD again after upgrading.
    var allowHosts by remember {
        mutableStateOf(sanitizeAllowHosts(dataSnapshot.allowHosts))
    }
    fun saveAllowHosts(hosts: Set<String>) {
        val clean = sanitizeAllowHosts(hosts)
        if (database != null) {
            runCatching { database.replaceAllowHosts(clean) }
        } else {
            prefs.edit().putStringSet("allow_hosts", clean).apply()
        }
    }
    LaunchedEffect(Unit) {
        if (allowHosts != dataSnapshot.allowHosts) saveAllowHosts(allowHosts)
    }
    // Phase 11 native warning pages (SSL / Safe Browsing). Safe
    // Browsing exceptions live in memory only, never in prefs. A
    // listed domain has no page since 14.1: the navigation is
    // cancelled and this small transient notice names the domain.
    var warning by remember { mutableStateOf<WarningPageState?>(null) }
    var blockedNotice by remember { mutableStateOf("") }
    val sessionDanger = remember { SessionDangerExceptions() }
    var sessionDangerHosts by remember { mutableStateOf<Set<String>>(emptySet()) }
    val pendingSafeBrowsing = remember { HashMap<Int, SafeBrowsingResponseCompat>() }
    // Phase 12 site permissions: remembered allow/block per origin in
    // ordinary prefs only. Never synced, never backed up, no secrets.
    val sitePermissionStore = remember {
        SitePermissionStore(dataSnapshot.sitePermissions)
    }
    var sitePermissionsVersion by remember { mutableIntStateOf(0) }
    var pendingPermissionPrompt by remember { mutableStateOf<PendingPermissionPrompt?>(null) }
    var pendingJsDialog by remember { mutableStateOf<PendingJsDialog?>(null) }
    val fullscreenState = remember { FullscreenState() }
    var fullscreenView by remember { mutableStateOf<View?>(null) }
    var fullscreenCallback by remember {
        mutableStateOf<WebChromeClient.CustomViewCallback?>(null)
    }
    fun persistSitePermissions() {
        if (database != null) {
            runCatching {
                database.replaceSitePermissions(sitePermissionStore.snapshot())
            }
        } else {
            prefs.edit()
                .putString("site_permissions_v1", sitePermissionStore.encode())
                .apply()
        }
        sitePermissionsVersion++
    }
    // Android runtime permissions, one system prompt at a time, queued.
    var androidPermissionCallback by remember {
        mutableStateOf<((Map<String, Boolean>) -> Unit)?>(null)
    }
    var androidPermissionInFlight by remember { mutableStateOf(false) }
    val androidPermissionQueue = remember {
        ArrayDeque<Pair<List<String>, (Map<String, Boolean>) -> Unit>>()
    }
    val androidPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val callback = androidPermissionCallback
        androidPermissionCallback = null
        androidPermissionInFlight = false
        callback?.invoke(result)
    }
    fun pumpAndroidPermissions() {
        if (androidPermissionInFlight) return
        val next = androidPermissionQueue.removeFirstOrNull() ?: return
        androidPermissionInFlight = true
        androidPermissionCallback = { result ->
            next.second(result)
            pumpAndroidPermissions()
        }
        runCatching { androidPermissionLauncher.launch(next.first.toTypedArray()) }
            .onFailure {
                androidPermissionInFlight = false
                androidPermissionCallback = null
                next.second(emptyMap())
                pumpAndroidPermissions()
            }
    }
    fun androidGrantedMap(androidPermissions: List<String>): Map<String, Boolean> =
        androidPermissions.associateWith { permission ->
            ContextCompat.checkSelfPermission(context0, permission) ==
                PackageManager.PERMISSION_GRANTED
        }
    /**
     * Grants only the approved subset whose Android runtime permission
     * is actually held after asking the system. Default is deny: any
     * failure or refusal yields an empty set.
     */
    fun grantAfterAndroidPermissions(
        approved: Set<SitePermission>,
        grant: (Set<SitePermission>) -> Unit,
        deny: () -> Unit,
    ) {
        if (approved.isEmpty()) { deny(); return }
        val allAndroid = approved.flatMap { androidPermissionsFor(it) }.distinct()
        val grantedNow = androidGrantedMap(allAndroid)
        val toRequest = androidPermissionsToRequest(approved, grantedNow)
        fun finish(grantedMap: Map<String, Boolean>) {
            val granted = approved.filter { permission ->
                androidPermissionSatisfied(permission, grantedMap)
            }.toSet()
            if (granted.isEmpty()) deny() else grant(granted)
        }
        if (toRequest.isEmpty()) {
            finish(grantedNow)
        } else {
            androidPermissionQueue.addLast(toRequest to { result ->
                finish(grantedNow + result)
            })
            pumpAndroidPermissions()
        }
    }
    /**
     * One gate for camera/microphone (PermissionRequest) and location
     * (geolocation prompt): insecure origin denied with no prompt,
     * stored block denied with no prompt, stored allow granted after
     * the Android permission check, otherwise the native three-choice
     * dialog. Only one prompt at a time; a second undecided request is
     * refused this time rather than stacked or silently granted.
     */
    fun requestSitePermissions(
        originRaw: String?,
        permissions: Set<SitePermission>,
        grant: (Set<SitePermission>) -> Unit,
        deny: () -> Unit,
    ) {
        val origin = normalizeOrigin(originRaw)
        if (!isGrantableOrigin(origin) || permissions.isEmpty()) { deny(); return }
        val approved = permissions.filter {
            sitePermissionStore.decision(origin, it) == StoredSiteDecision.ALLOW
        }.toSet()
        val undecided = permissions.filter {
            sitePermissionStore.decision(origin, it) == null
        }.toSet()
        if (undecided.isEmpty() || pendingPermissionPrompt != null) {
            grantAfterAndroidPermissions(approved, grant, deny)
            return
        }
        pendingPermissionPrompt = PendingPermissionPrompt(
            origin = origin!!,
            undecided = undecided,
            alreadyApproved = approved,
            grant = grant,
            deny = deny,
        )
    }
    fun resolvePermissionPrompt(choice: SitePermissionChoice?) {
        val pending = pendingPermissionPrompt ?: return
        pendingPermissionPrompt = null
        if (choice == null) {
            // Dismiss/back: refuse the undecided part, store nothing.
            grantAfterAndroidPermissions(
                pending.alreadyApproved, pending.grant, pending.deny,
            )
            return
        }
        var approved = pending.alreadyApproved
        pending.undecided.forEach { permission ->
            if (sitePermissionStore.applyChoice(pending.origin, permission, choice)) {
                approved = approved + permission
            }
        }
        persistSitePermissions()
        grantAfterAndroidPermissions(approved, pending.grant, pending.deny)
    }
    fun requestGeolocation(
        originRaw: String,
        callback: GeolocationPermissions.Callback,
    ) {
        // retain=false always: our own per-origin store is the record,
        // WebView must not keep a second hidden decision.
        requestSitePermissions(
            originRaw,
            setOf(SitePermission.LOCATION),
            grant = { callback.invoke(originRaw, true, false) },
            deny = { callback.invoke(originRaw, false, false) },
        )
    }
    fun requestJsDialog(
        url: String?,

    /** Request POST_NOTIFICATIONS permission on Android 13+. */
    private fun requestPostNotificationsIfNeeded() {
        if (android.os.Build.VERSION.SdkInt < android.os.Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        // Show a one‑time in‑app explanation.
        val builder = AlertDialog.Builder(this)
            .setTitle(R.string.notifications_title)
            .setMessage(R.string.notifications_message)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1001)
            }
            .setNegativeButton(android.R.string.cancel) { _, _ -> }
        builder.create().show()
    }

    /** Show a short toast from the UI thread. */
    private fun Toast(text: String, duration: Int = Toast.LENGTH_SHORT) {
        Toast.makeText(this, text, duration).show()
    }
        kind: JsDialogKind,
        message: String,
        defaultValue: String,
        finish: (Boolean, String?) -> Unit,
    ) {
        if (pendingJsDialog != null) { finish(false, null); return }
        val origin = normalizeOrigin(url)
            ?: hostOfUrl(url)?.let { "https://$it" }
            ?: if (arabic) "موقع غير معروف" else "Unknown site"
        pendingJsDialog = PendingJsDialog(origin, kind, message, defaultValue, finish)
    }
    fun resolveJsDialog(confirmed: Boolean, text: String?) {
        val pending = pendingJsDialog ?: return
        pendingJsDialog = null
        val outcome = jsDialogOutcome(pending.kind, confirmed, text)
        pending.finish(outcome.confirmed, outcome.text)
    }
    fun enterFullscreen(
        tabId: Int,
        view: View,
        callback: WebChromeClient.CustomViewCallback,
    ) {
        if (!fullscreenState.enter(tabId)) {
            callback.onCustomViewHidden()
            return
        }
        fullscreenView = view
        fullscreenCallback = callback
        overlay = Overlay.NONE
        activity.setFullscreenSystemBars(true)
    }
    fun exitFullscreen() {
        val callback = fullscreenCallback
        fullscreenCallback = null
        fullscreenView = null
        fullscreenState.exit()
        activity.setFullscreenSystemBars(false)
        callback?.onCustomViewHidden()
    }
    val webViews = remember { HashMap<Int, WebView>() }
    // AdGuard add-on: the original Popup Blocker script bundled in
    // assets (below), plus a native popup guard as backstop.
    var popupBlockerOn by remember { mutableStateOf(prefs.getBoolean("popup_blocker", true)) }
    var popupsBlockedCount by remember { mutableIntStateOf(0) }
    var pendingPopupUrl by remember { mutableStateOf<String?>(null) }
    // Original AdGuard Popup Blocker userscript, bundled unmodified in
    // assets/adguard/ (LGPL-3.0) and injected at document start.
    // Phase 16 performance: the bundled script is ~413 KB; reading it
    // and building the injection string used to happen synchronously
    // on the main thread during the first composition of every cold
    // start. It now loads on the existing background executor and is
    // registered into live pages when ready; a page that starts
    // before that gets the same script through the onPageStarted
    // fallback below instead of blocking startup on it.
    var popupInjectionScript by remember { mutableStateOf<String?>(null) }
    val popupScriptHandlers = remember { mutableMapOf<Int, ScriptHandler>() }
    val documentStartSupported = remember {
        WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
    }
    fun registerPopupScript(tabId: Int, webView: WebView) {
        val script = popupInjectionScript ?: return
        if (!documentStartSupported || popupScriptHandlers.containsKey(tabId)) return
        runCatching {
            popupScriptHandlers[tabId] =
                WebViewCompat.addDocumentStartJavaScript(webView, script, setOf("*"))
        }
    }
    val filterExecutor = remember { Executors.newSingleThreadExecutor() }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    LaunchedEffect(Unit) {
        filterExecutor.execute {
            val script = runCatching {
                val raw = context0.assets.open("adguard/popupblocker.user.js")
                    .bufferedReader().use { it.readText() }
                buildPopupBlockerInjection(raw)
            }.getOrNull()
            if (script != null) {
                mainHandler.post {
                    popupInjectionScript = script
                    if (popupBlockerOn) {
                        webViews.forEach { (tabId, webView) ->
                            registerPopupScript(tabId, webView)
                        }
                    }
                }
            }
        }
    }
    fun filterDir(): File = File(context0.filesDir, "filters").apply { mkdirs() }
    fun rebuildFilter(
        tierId: String? = activeTierId,
        tifId: String? = activeTifId,
        exceptions: Set<String> = allowHosts,
    ) {
        filterExecutor.execute {
            val compiled = mutableListOf(
                CompiledFilterList.fromSnapshot(
                    builtInFilterSnapshot(), "built-in", BlockSource.BUILT_IN,
                ),
            )
            val installed = mutableSetOf<String>()
            val entries = mutableMapOf<String, Int>()
            val updated = mutableMapOf<String, Long>()
            MergedStoreCatalog.defs.filter { it.downloadable }.forEach { def ->
                if (File(filterDir(), "${def.id}.txt").isFile) {
                    installed.add(def.id)
                    entries[def.id] = prefs.getInt("entries_${def.id}", 0)
                    val at = prefs.getLong("updated_${def.id}", 0L)
                    if (at > 0) updated[def.id] = at
                }
            }
            val activeDefs = listOfNotNull(
                MergedStoreCatalog.byId(tierId),
                MergedStoreCatalog.byId(tifId),
            ).distinctBy { it.id }
            activeDefs.forEach { def ->
                val file = File(filterDir(), "${def.id}.txt")
                if (!file.isFile) return@forEach
                runCatching {
                    val snapshot = file.bufferedReader().useLines { lines ->
                        FilterSnapshot.parse(lines, def.id)
                    }
                    require(snapshot.isSaneHaGeziList()) { "insane list" }
                    val parsed = CompiledFilterList.fromSnapshot(
                        snapshot, def.id, def.source,
                    )
                    compiled.add(parsed)
                    entries[def.id] = parsed.ruleCount
                }
            }
            mainHandler.post {
                activeFilter = MergedFilterEngine(
                    compiled, sanitizeAllowHosts(exceptions),
                )
                installedListIds = installed
                installedEntries = entries
                updatedAtById = updated
            }
        }
    }

    /**
     * Synchronous download+verify+atomic-activate for one store list.
     * Must run on filterExecutor. On any failure the previously
     * working file is left exactly as it was.
     */
    fun downloadListSync(
        def: StoreListDef,
        onProgress: (Float) -> Unit,
    ): Result<Int> = runCatching {
        val url = URL(def.downloadUrl ?: error("not downloadable"))
        require(url.protocol == "https" && url.host in def.allowedDownloadHosts) {
            "untrusted list host"
        }
        val connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.setRequestProperty("User-Agent", "PharaohGhost/0.1 Android")
        try {
            require(connection.responseCode == 200) { "HTTP ${connection.responseCode}" }
            require(connection.url.host in def.allowedDownloadHosts) {
                "untrusted redirect host"
            }
            val total = connection.contentLengthLong
            val bytes = connection.inputStream.use { input ->
                val buffer = ByteArray(64 * 1024)
                val out = java.io.ByteArrayOutputStream()
                var lastPercent = -1
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    require(out.size() <= def.maxBytes) { "list too large" }
                    if (total > 0) {
                        val percent = (out.size() * 100 / total).toInt()
                        if (percent != lastPercent) {
                            lastPercent = percent
                            onProgress(percent / 100f)
                        }
                    }
                }
                out.toByteArray()
            }
            val parsed = FilterSnapshot.parse(
                bytes.decodeToString().lineSequence(), def.id,
            )
            require(parsed.isSaneHaGeziList()) {
                "parsed only ${parsed.blockedHosts.size} rules"
            }
            val ruleCount = parsed.blockedHosts.size
            val dir = filterDir()
            val temp = File(dir, "${def.id}.txt.tmp")
            val target = File(dir, "${def.id}.txt")
            val backup = File(dir, "${def.id}.txt.bak")
            temp.writeBytes(bytes)
            if (backup.exists()) backup.delete()
            if (target.exists()) {
                require(target.renameTo(backup)) { "could not stage list file" }
            }
            if (!temp.renameTo(target)) {
                if (backup.exists()) backup.renameTo(target)
                error("could not activate list file")
            }
            if (backup.exists()) backup.delete()
            prefs.edit()
                .putInt("entries_${def.id}", ruleCount)
                .putLong("updated_${def.id}", System.currentTimeMillis())
                .apply()
            ruleCount
        } finally {
            connection.disconnect()
        }
    }

    fun activateDownloaded(def: StoreListDef) {
        when {
            def.id in MergedStoreCatalog.tifIds -> {
                activeTifId = def.id
                prefs.edit().putString("hagezi_tif", def.id).apply()
                rebuildFilter(tifId = def.id)
            }
            else -> {
                activeTierId = def.id
                prefs.edit().putString("hagezi_tier", def.id).apply()
                rebuildFilter(tierId = def.id)
            }
        }
    }

    fun downloadStoreList(def: StoreListDef, activateAfter: Boolean) {
        if (def.id in downloadingLists) return
        downloadingLists = downloadingLists + (def.id to -1f)
        listErrors = listErrors - def.id
        filterStoreMessage = if (arabic) {
            "بنزّل ${def.nameAr} من مصدرها الرسمي…"
        } else {
            "Downloading ${def.nameEn} from its official source…"
        }
        filterExecutor.execute {
            val result = downloadListSync(def) { progress ->
                mainHandler.post {
                    downloadingLists = downloadingLists + (def.id to progress)
                }
            }
            mainHandler.post {
                downloadingLists = downloadingLists - def.id
                result.onSuccess { count ->
                    installedListIds = installedListIds + def.id
                    installedEntries = installedEntries + (def.id to count)
                    updatedAtById = updatedAtById +
                        (def.id to System.currentTimeMillis())
                    filterStoreMessage = if (arabic) {
                        "تمام، ${def.nameAr} اتفعّلت: $count قاعدة."
                    } else {
                        "Done, ${def.nameEn} is active: $count rules."
                    }
                    if (activateAfter) activateDownloaded(def) else rebuildFilter()
                }.onFailure { error ->
                    val text = if (arabic) {
                        "تنزيل ${def.nameAr} ما كملش (${error.message}). " +
                            "القائمة اللي شغالة زي ما هي."
                    } else {
                        "${def.nameEn} download did not finish (${error.message}). " +
                            "Your current list is unchanged."
                    }
                    listErrors = listErrors + (def.id to text)
                    filterStoreMessage = text
                }
            }
        }
    }

    fun toggleStoreList(def: StoreListDef, on: Boolean) {
        // TIF is the only toggle list left in 14.1; HaGeZi tiers are
        // radios (selectTier) and the Popup Blocker has its own switch.
        if (def.id !in MergedStoreCatalog.tifIds) return
        if (on && def.id !in installedListIds) {
            downloadStoreList(def, activateAfter = true)
        } else if (on) {
            // One TIF variant at a time: selecting replaces.
            activeTifId = def.id
            prefs.edit().putString("hagezi_tif", def.id).apply()
            rebuildFilter(tifId = def.id)
        } else if (activeTifId == def.id) {
            activeTifId = null
            prefs.edit().remove("hagezi_tif").apply()
            rebuildFilter(tifId = null)
        }
    }

    fun selectTier(def: StoreListDef) {
        activeTierId = def.id
        prefs.edit().putString("hagezi_tier", def.id).apply()
        rebuildFilter(tierId = def.id)
    }

    fun removeStoreList(def: StoreListDef) {
        filterExecutor.execute { File(filterDir(), "${def.id}.txt").delete() }
        installedListIds = installedListIds - def.id
        installedEntries = installedEntries - def.id
        updatedAtById = updatedAtById - def.id
        listErrors = listErrors - def.id
        var tier = activeTierId
        var tif = activeTifId
        if (tier == def.id) {
            tier = null
            activeTierId = null
            prefs.edit().remove("hagezi_tier").apply()
        }
        if (tif == def.id) {
            tif = null
            activeTifId = null
            prefs.edit().remove("hagezi_tif").apply()
        }
        rebuildFilter(tierId = tier, tifId = tif)
        filterStoreMessage = if (arabic) {
            "اتحذفت ${def.nameAr} من الجهاز."
        } else {
            "${def.nameEn} was deleted from this device."
        }
    }

    // Legacy entry points (onboarding choice, sync selection).
    fun selectList(list: HaGeziList) {
        val def = MergedStoreCatalog.byId(list.id) ?: return
        if (list.kind == HaGeziKind.MULTI) selectTier(def)
        else toggleStoreList(def, true)
    }

    fun downloadList(list: HaGeziList) {
        val def = MergedStoreCatalog.byId(list.id) ?: return
        downloadStoreList(def, activateAfter = true)
    }

    LaunchedEffect(Unit) {
        rebuildFilter()
    }
    DisposableEffect(Unit) { onDispose { filterExecutor.shutdown() } }
    val filterSummary: String = run {
        val active = computeActiveStoreIds()
        if (active.isEmpty()) {
            if (arabic) "قائمة أساسية صغيرة · افتح متجر قوائم الحجب لقوائم كاملة مجانية"
            else "Small built-in list · open the block-list store for full free lists"
        } else {
            MergedStoreCatalog.comboText(active, arabic) +
                if (arabic) " · ${activeFilter.totalRules} قاعدة"
                else " · ${activeFilter.totalRules} rules"
        }
    }
    // Phase 15: bookmarks (folder/pin), folders and history (visit
    // times) load from the SQLite snapshot; the 14.1 text codecs
    // now only decode legacy data during migration. Sync/backup
    // still send title+URL only. The starter Example bookmark is
    // for a brand-new install only, so deleting every bookmark no
    // longer resurrects it.
    val bookmarks = remember {
        mutableStateListOf<LinkItem>().apply {
            if (dataSnapshot.bookmarks.isEmpty() && dataSnapshot.freshInstall) {
                add(LinkItem("Example", "https://example.com"))
            } else {
                addAll(dataSnapshot.bookmarks)
            }
        }
    }
    val bookmarkFolderNames = remember {
        mutableStateListOf<String>().apply {
            addAll(dataSnapshot.bookmarkFolders)
            bookmarkFolders(bookmarks).forEach { if (it !in this) add(it) }
        }
    }
    var libraryMessage by remember { mutableStateOf("") }
    val history = remember {
        mutableStateListOf<LinkItem>().apply { addAll(dataSnapshot.history) }
    }
    fun saveLinks(arabicValue: Boolean = arabic, protectionValue: Boolean = protectionOn) {
        if (database != null) {
            runCatching {
                database.replaceLibrary(bookmarks, bookmarkFolderNames, history)
            }
            prefs.edit()
                .putBoolean("arabic", arabicValue)
                .putBoolean("protection", protectionValue)
                .apply()
        } else {
            prefs.edit()
                .putString("bookmarks", BookmarkCodec.encode(bookmarks))
                .putString("bookmark_folders", bookmarkFolderNames.joinToString("\n"))
                .putString("history", HistoryCodec.encode(history.take(300)))
                .putStringSet(
                    "history_times",
                    history.filter { it.visitedAt > 0 }
                        .map { "${it.url}\t${it.visitedAt}" }.toSet(),
                )
                .putBoolean("arabic", arabicValue)
                .putBoolean("protection", protectionValue)
                .apply()
        }
    }
    fun replaceBookmarks(next: List<LinkItem>) {
        bookmarks.clear(); bookmarks.addAll(next)
        bookmarkFolders(next).forEach {
            if (it !in bookmarkFolderNames) bookmarkFolderNames.add(it)
        }
        saveLinks()
    }
    fun replaceBookmarkFolders(next: List<String>) {
        bookmarkFolderNames.clear()
        bookmarkFolderNames.addAll(next.map { it.trim() }.filter { it.isNotEmpty() }.distinct())
        saveLinks()
    }
    // Bookmark file import/export: the user picks the file with the
    // system picker; no other app's data is ever read.
    val bookmarkImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val result = runCatching {
            val bytes = context0.contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(64 * 1024)
                val out = java.io.ByteArrayOutputStream()
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    require(out.size() <= MAX_BOOKMARK_IMPORT_BYTES) {
                        if (arabic) "الملف أكبر من 5 ميجا" else "file larger than 5 MB"
                    }
                }
                out.toByteArray()
            } ?: error(if (arabic) "ما قدرناش نقرا الملف" else "could not read the file")
            parseNetscapeBookmarks(
                bytes.decodeToString(),
                bookmarks.map { it.url }.toSet(),
            )
        }
        result.onSuccess { parsed ->
            bookmarks.addAll(parsed.imported)
            bookmarkFolders(parsed.imported).forEach {
                if (it !in bookmarkFolderNames) bookmarkFolderNames.add(it)
            }
            saveLinks()
            libraryMessage = if (arabic) {
                "دخلت ${parsed.imported.size} علامة جديدة، واتخطينا " +
                    "${parsed.duplicatesSkipped} مكررة و${parsed.invalidSkipped} غير صالحة" +
                    if (parsed.truncated) "، ووقفنا عند حد الاستيراد الأقصى." else "."
            } else {
                "Imported ${parsed.imported.size} new bookmarks, skipped " +
                    "${parsed.duplicatesSkipped} duplicates and ${parsed.invalidSkipped} invalid" +
                    if (parsed.truncated) ", and stopped at the import limit." else "."
            }
        }.onFailure { error ->
            libraryMessage = if (arabic) {
                "الاستيراد ما كملش (${error.message}). علاماتك زي ما هي."
            } else {
                "Import did not finish (${error.message}). Your bookmarks are unchanged."
            }
        }
    }
    val bookmarkExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/html"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context0.contentResolver.openOutputStream(uri)?.use { output ->
                output.write(
                    exportNetscapeBookmarks(bookmarks).toByteArray(Charsets.UTF_8),
                )
            } ?: error("no output stream")
        }.onSuccess {
            libraryMessage = if (arabic) {
                "اتصدّرت ${bookmarks.size} علامة بمجلداتها في الملف اللي اخترته."
            } else {
                "Exported ${bookmarks.size} bookmarks with their folders to your file."
            }
        }.onFailure { error ->
            libraryMessage = if (arabic) {
                "التصدير ما كملش (${error.message}). جرّب مكان تاني."
            } else {
                "Export did not finish (${error.message}). Try another location."
            }
        }
    }
    fun historyTimes(): Map<String, Long> =
        if (database != null) emptyMap()
        else (prefs.getStringSet("history_times", emptySet()) ?: emptySet())
            .mapNotNull { entry ->
                val parts = entry.split("\t")
                if (parts.size == 2) parts[0] to (parts[1].toLongOrNull() ?: return@mapNotNull null)
                else null
            }.toMap()
    fun recordHistoryTime(url: String) {
        // With the database the visit time is a column on the
        // history row itself, written by saveLinks; the separate
        // legacy time set only exists on the fallback path.
        if (database != null) return
        val next = historyTimes().toMutableMap()
        next[url] = System.currentTimeMillis()
        prefs.edit().putStringSet(
            "history_times",
            next.entries.map { "${it.key}\t${it.value}" }.toSet(),
        ).apply()
    }
    fun pruneHistory() {
        val times = history.filter { it.visitedAt > 0 }
            .associate { it.url to it.visitedAt } + historyTimes()
        val drop = historyUrlsToPrune(
            history.map { it.url }, times,
            historyRetentionDays, System.currentTimeMillis(),
        )
        if (drop.isNotEmpty()) {
            history.removeAll { it.url in drop }
            saveLinks()
        }
    }
    LaunchedEffect(Unit) { pruneHistory() }
    val configuration = LocalConfiguration.current
    val deviceClass = deviceClassFor(configuration.smallestScreenWidthDp)
    var profiles by remember {
        mutableStateOf(
            prefs.getString("design_profiles", null)
                ?.let { parseThemeFile(it) }
                ?.let { saved ->
                    DesignProfiles(
                        phone = saved.phone ?: DesignProfiles().phone,
                        tablet = saved.tablet ?: DesignProfiles().tablet,
                    )
                } ?: DesignProfiles(),
        )
    }
    val tokens = profiles.forDevice(deviceClass)
    fun saveProfiles(next: DesignProfiles) {
        profiles = next
        prefs.edit().putString("design_profiles", buildThemeFileJson(next, null)).apply()
    }

    // Phase 11.1 theme store. Catalog and previews come from the
    // owner's public GitHub repo (anonymous raw reads, no token).
    // Downloaded theme files live in app-private storage and are
    // verified by SHA-256 against the catalog before activation;
    // the active theme id persists in prefs and works offline.
    var storeThemes by remember { mutableStateOf<List<StoreTheme>>(emptyList()) }
    var storePreviews by remember { mutableStateOf<Map<String, Bitmap>>(emptyMap()) }
    var themeCatalogLoading by remember { mutableStateOf(false) }
    var themeCatalogError by remember { mutableStateOf("") }
    var downloadingThemeId by remember { mutableStateOf<String?>(null) }
    var themeDownloadProgress by remember { mutableStateOf(0f) }
    var themeStoreMessage by remember { mutableStateOf("") }
    var activeStoreThemeId by remember {
        // Phase 16.2: Pirate Phantom defaults on a fresh install
        // only (welcome not done, nothing saved) and is persisted
        // immediately so removing it later sticks. An existing
        // install keeps its saved theme, or none, untouched.
        val initial = initialStoreThemeId(
            prefs.getString("store_theme_id", null),
            prefs.getBoolean("onboarding_done", false),
        )
        if (initial == DEFAULT_THEME_ID &&
            prefs.getString("store_theme_id", null) == null
        ) {
            prefs.edit().putString("store_theme_id", DEFAULT_THEME_ID).apply()
        }
        mutableStateOf(initial)
    }
    val themeExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) { onDispose { themeExecutor.shutdown() } }
    fun themeStoreDir(): File = File(context0.filesDir, "theme-store").apply { mkdirs() }
    fun storeThemeLocalFile(themeId: String, portrait: Boolean): File =
        File(themeStoreDir(), "themes/$themeId-${if (portrait) "portrait.webp" else "landscape.webp"}")
    val activeThemeBitmap: Bitmap? = remember(activeStoreThemeId, deviceClass) {
        activeStoreThemeId?.let { id ->
            val portrait = deviceClass == DeviceClass.PHONE
            decodeThemeBitmap(storeThemeLocalFile(id, portrait))
                // Phase 16.2: the bundled Pirate Phantom works from
                // the first open with no network or store download.
                ?: if (id == DEFAULT_THEME_ID) {
                    runCatching {
                        context0.assets.open(
                            "themes/pirate-phantom-" +
                                if (portrait) "portrait.webp" else "landscape.webp",
                        ).use { BitmapFactory.decodeStream(it) }
                    }.getOrNull()
                } else {
                    null
                }
        }
    }
    fun downloadThemeBytes(
        urlText: String,
        maxBytes: Int,
        onProgress: ((Long) -> Unit)? = null,
    ): ByteArray {
        val url = URL(urlText)
        require(
            url.protocol == "https" && url.host == "raw.githubusercontent.com" &&
                url.path.startsWith("/Supermon364/pharaoh-ghost-themes/main/"),
        ) { "untrusted theme host" }
        val connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.setRequestProperty("User-Agent", "PharaohGhost/0.1 Android")
        try {
            require(connection.responseCode == 200) { "HTTP ${connection.responseCode}" }
            return connection.inputStream.use { input ->
                val buffer = ByteArray(64 * 1024)
                val out = java.io.ByteArrayOutputStream()
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    require(out.size() <= maxBytes) { "theme file too large" }
                    onProgress?.invoke(out.size().toLong())
                }
                out.toByteArray()
            }
        } finally {
            connection.disconnect()
        }
    }
    fun loadStorePreviews(themes: List<StoreTheme>) {
        themeExecutor.execute {
            themes.forEach { theme ->
                if (storePreviews.containsKey(theme.id)) return@forEach
                val cache = File(themeStoreDir(), "previews/${theme.id}-preview.jpg")
                val bitmap = runCatching {
                    val cached = if (cache.isFile) cache.readBytes() else null
                    val bytes = if (cached != null && verifyThemeFile(cached, theme.preview)) {
                        cached
                    } else {
                        val url = themeFileUrl(theme.preview.path) ?: error("bad preview path")
                        val downloaded = downloadThemeBytes(url, 512 * 1024)
                        require(verifyThemeFile(downloaded, theme.preview)) {
                            "preview fingerprint mismatch"
                        }
                        cache.parentFile?.mkdirs()
                        val temp = File(cache.parentFile, cache.name + ".tmp")
                        temp.writeBytes(downloaded)
                        if (cache.exists()) cache.delete()
                        temp.renameTo(cache)
                        downloaded
                    }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }.getOrNull()
                if (bitmap != null) {
                    mainHandler.post { storePreviews = storePreviews + (theme.id to bitmap) }
                }
            }
        }
    }
    fun loadThemeCatalog() {
        if (themeCatalogLoading) return
        themeCatalogLoading = true
        themeCatalogError = ""
        themeExecutor.execute {
            val result = runCatching {
                val bytes = downloadThemeBytes(THEME_CATALOG_URL, 512 * 1024)
                parseThemeCatalog(bytes.decodeToString())
                    ?: error(if (arabic) "كتالوج الثيمات مش صالح" else "invalid theme catalog")
            }
            mainHandler.post {
                themeCatalogLoading = false
                result.onSuccess { catalog ->
                    storeThemes = catalog.themes
                    loadStorePreviews(catalog.themes)
                }.onFailure { error ->
                    themeCatalogError = if (arabic)
                        "ما قدرناش نحمّل متجر الثيمات (${error.message})."
                    else "Could not load the theme store (${error.message})."
                }
            }
        }
    }
    fun openThemeStore() {
        overlay = Overlay.THEME_STORE
        themeStoreMessage = ""
        if (storeThemes.isEmpty()) loadThemeCatalog() else loadStorePreviews(storeThemes)
    }
    fun applyStoreTheme(theme: StoreTheme) {
        if (downloadingThemeId != null) return
        downloadingThemeId = theme.id
        themeDownloadProgress = 0f
        themeStoreMessage = ""
        themeExecutor.execute {
            val portraitFile = storeThemeLocalFile(theme.id, portrait = true)
            val landscapeFile = storeThemeLocalFile(theme.id, portrait = false)
            val result = runCatching {
                val total = theme.downloadSizeBytes.coerceAtLeast(1)
                var done = 0L
                fun fetch(
                    catalogFile: com.pharaohghost.browser.core.StoreThemeFile,
                    target: File,
                ) {
                    val existing = if (target.isFile) target.readBytes() else null
                    if (existing != null && verifyThemeFile(existing, catalogFile)) {
                        done += catalogFile.sizeBytes
                        mainHandler.post {
                            themeDownloadProgress = (done.toFloat() / total).coerceIn(0f, 1f)
                        }
                        return
                    }
                    val url = themeFileUrl(catalogFile.path) ?: error("bad theme path")
                    val base = done
                    val bytes = downloadThemeBytes(url, 8 * 1024 * 1024) { read ->
                        mainHandler.post {
                            themeDownloadProgress =
                                ((base + read).toFloat() / total).coerceIn(0f, 1f)
                        }
                    }
                    require(verifyThemeFile(bytes, catalogFile)) {
                        if (arabic) "بصمة ملف الثيم مش مطابقة للكتالوج، فما اتفعّلش حاجة"
                        else "theme file fingerprint does not match the catalog; nothing was activated"
                    }
                    target.parentFile?.mkdirs()
                    val temp = File(target.parentFile, target.name + ".tmp")
                    temp.writeBytes(bytes)
                    if (target.exists()) target.delete()
                    require(temp.renameTo(target)) { "could not store theme file" }
                    done += catalogFile.sizeBytes
                }
                // Both files must download and verify before activation;
                // on any failure the current theme stays untouched.
                fetch(theme.portrait, portraitFile)
                fetch(theme.landscape, landscapeFile)
            }
            mainHandler.post {
                downloadingThemeId = null
                themeDownloadProgress = 0f
                result.onSuccess {
                    activeStoreThemeId = theme.id
                    prefs.edit().putString("store_theme_id", theme.id).apply()
                    themeStoreMessage = if (arabic)
                        "تمام، ثيم «${theme.nameAr}» اتفعّل. ارجع للرئيسية هتلاقي الصورة بس."
                    else "Done, “${theme.nameEn}” is active. Go home to see the clean image."
                }.onFailure { error ->
                    themeStoreMessage = if (arabic)
                        "تنزيل الثيم ما كملش (${error.message}). الثيم الحالي زي ما هو، جرّب تاني."
                    else "Theme download did not finish (${error.message}). Your current theme is unchanged; try again."
                }
            }
        }
    }
    fun removeStoreTheme() {
        activeStoreThemeId = null
        prefs.edit().remove("store_theme_id").apply()
        themeStoreMessage = if (arabic)
            "اتشال الثيم، والرئيسية رجعت بشكلها العادي بالاختصارات."
        else "Theme removed; home is back to its normal shortcuts layout."
    }

    // Phase 15 session restore: open tabs and the active tab come
    // back from the database after the system kills the app. Only
    // the active tab gets a WebView and loads; the rest stay as
    // title/URL/thumbnail until tapped. Tabs the user closed were
    // removed before saving, so they never come back, and closing
    // everything leaves exactly one Home tab saved.
    val tabs = remember {
        mutableStateListOf<TabState>().apply {
            addAll(dataSnapshot.tabs)
            if (isEmpty()) {
                add(TabState(1, "الرئيسية", HOME_URL, System.currentTimeMillis()))
            }
        }
    }
    var activeTabId by remember {
        mutableIntStateOf(
            dataSnapshot.activeTabId
                .takeIf { saved -> tabs.any { it.id == saved } } ?: tabs.first().id,
        )
    }
    fun saveTabs() {
        if (database != null) {
            runCatching { database.replaceTabs(tabs, activeTabId) }
        } else {
            prefs.edit()
                .putString("tabs", TabCodec.encode(tabs))
                .putInt("activeTab", activeTabId)
                .apply()
        }
    }
    // Phase 14 tab thumbnails + favicons: app-private files only,
    // small and capped, deleted with their tab, and never part of
    // sync or backup.
    fun tabThumbDir(): File = File(context0.filesDir, "tab-thumbs").apply { mkdirs() }
    fun tabFaviconDir(): File = File(context0.filesDir, "tab-favicons").apply { mkdirs() }
    fun thumbFile(tabId: Int): File = File(tabThumbDir(), "tab-$tabId.jpg")
    fun faviconFile(tabId: Int): File = File(tabFaviconDir(), "tab-$tabId.png")
    var tabThumbnails by remember {
        mutableStateOf<Map<Int, Bitmap>>(
            tabs.mapNotNull { tab ->
                val file = File(context0.filesDir, "tab-thumbs/tab-${tab.id}.jpg")
                if (file.isFile) {
                    BitmapFactory.decodeFile(file.absolutePath)?.let { tab.id to it }
                } else null
            }.toMap(),
        )
    }
    var tabFavicons by remember {
        mutableStateOf<Map<Int, Bitmap>>(
            tabs.mapNotNull { tab ->
                val file = File(context0.filesDir, "tab-favicons/tab-${tab.id}.png")
                if (file.isFile) {
                    BitmapFactory.decodeFile(file.absolutePath)?.let { tab.id to it }
                } else null
            }.toMap(),
        )
    }
    fun pruneTabImages() {
        // Caps: thumbnails 8 MB total, favicons 100 files; oldest go
        // first, and files of tabs that no longer exist always go.
        val liveIds = tabs.map { it.id }.toSet()
        val thumbs = tabThumbDir().listFiles()?.filter { it.isFile }.orEmpty()
        thumbs.filter { file ->
            file.name.removePrefix("tab-").removeSuffix(".jpg").toIntOrNull() !in liveIds
        }.forEach { it.delete() }
        var total = tabThumbDir().listFiles()?.filter { it.isFile }
            ?.sumOf { it.length() } ?: 0L
        if (total > 8L * 1024 * 1024) {
            tabThumbDir().listFiles()?.filter { it.isFile }
                ?.sortedBy { it.lastModified() }?.forEach { file ->
                    if (total > 8L * 1024 * 1024) {
                        total -= file.length(); file.delete()
                    }
                }
        }
        val favicons = tabFaviconDir().listFiles()?.filter { it.isFile }.orEmpty()
        favicons.filter { file ->
            file.name.removePrefix("tab-").removeSuffix(".png").toIntOrNull() !in liveIds
        }.forEach { it.delete() }
        val kept = tabFaviconDir().listFiles()?.filter { it.isFile }
            ?.sortedBy { it.lastModified() }.orEmpty()
        if (kept.size > 100) kept.take(kept.size - 100).forEach { it.delete() }
    }
    fun captureTabThumbnail(tabId: Int) {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        if (!tab.url.startsWith("http")) return
        val webView = webViews[tabId] ?: return
        if (webView.width <= 0 || webView.height <= 0) return
        runCatching {
            val targetWidth = 360
            val scale = targetWidth.toFloat() / webView.width
            val targetHeight = (webView.height * scale).toInt().coerceIn(120, 640)
            val bitmap = Bitmap.createBitmap(
                targetWidth, targetHeight, Bitmap.Config.ARGB_8888,
            )
            val canvas = Canvas(bitmap)
            canvas.scale(scale, scale)
            webView.draw(canvas)
            var bytes = java.io.ByteArrayOutputStream().also { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 70, out)
            }.toByteArray()
            if (bytes.size > 120 * 1024) {
                bytes = java.io.ByteArrayOutputStream().also { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 45, out)
                }.toByteArray()
            }
            if (bytes.size <= 160 * 1024) {
                thumbFile(tabId).writeBytes(bytes)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { decoded ->
                    tabThumbnails = tabThumbnails + (tabId to decoded)
                }
                pruneTabImages()
            }
            bitmap.recycle()
        }
    }
    fun saveTabFavicon(tabId: Int, icon: Bitmap) {
        runCatching {
            val scaled = if (icon.width > 64 || icon.height > 64) {
                Bitmap.createScaledBitmap(icon, 64, 64, true)
            } else icon
            val bytes = java.io.ByteArrayOutputStream().also { out ->
                scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
            }.toByteArray()
            if (bytes.size <= 32 * 1024) {
                faviconFile(tabId).writeBytes(bytes)
                tabFavicons = tabFavicons + (tabId to scaled)
                pruneTabImages()
            }
        }
    }
    fun deleteTabImages(tabId: Int) {
        runCatching { thumbFile(tabId).delete() }
        runCatching { faviconFile(tabId).delete() }
        tabThumbnails = tabThumbnails - tabId
        tabFavicons = tabFavicons - tabId
    }
    val session = remember { TabSession(tabs, activeTabId) }
    var currentUrl by remember { mutableStateOf(tabs.first { it.id == activeTabId }.url) }
    var pageLoading by remember { mutableStateOf(false) }
    fun syncActive() {
        activeTabId = session.activeId
        currentUrl = tabs.first { it.id == session.activeId }.url
        pageLoading = false
    }
    fun openUrl(url: String, title: String = url) {
        warning?.let { pendingSafeBrowsing.remove(it.tabId)?.backToSafety(false) }
        warning = null
        session.open(url, title)
        currentUrl = url
        pageLoading = url != HOME_URL
        saveTabs()
        overlay = Overlay.NONE
    }
    fun newTab() {
        captureTabThumbnail(session.activeId)
        session.newTab(if (arabic) "الرئيسية" else "Home")
        syncActive()
        saveTabs()
        overlay = Overlay.NONE
    }
    val requestedUrls = remember { HashMap<Int, String>() }
    // Phase 15 live-page cap by device RAM (tiers in Phase15.kt).
    // Consulted only when a tab is opened or selected — no memory
    // monitoring in the background. Evicted tabs keep title/URL/
    // thumbnail and reload when reselected; the active tab is
    // never evicted.
    val livePageCap = remember {
        val manager = context0.getSystemService(ActivityManager::class.java)
        val info = ActivityManager.MemoryInfo()
        runCatching { manager?.getMemoryInfo(info) }
        livePageCapForRam(info.totalMem)
    }
    fun evictLivePages(protectTabId: Int = -1) {
        val victims = livePageEvictions(
            liveTabIds = webViews.keys,
            lastUsedAtById = tabs.associate { it.id to it.lastUsedAt },
            activeTabId = session.activeId,
            cap = livePageCap,
        ).filter { it != protectTabId }
        victims.forEach { id ->
            requestedUrls.remove(id)
            popupScriptHandlers.remove(id)
            val evicted = webViews.remove(id)
            (evicted?.parent as? ViewGroup)?.removeView(evicted)
            evicted?.destroy()
        }
    }
    fun selectTab(id: Int) {
        if (id != session.activeId) captureTabThumbnail(session.activeId)
        session.select(id)
        syncActive()
        saveTabs()
        evictLivePages()
    }
    fun openTabSwitcher() {
        captureTabThumbnail(session.activeId)
        overlay = Overlay.TABS
    }
    fun setPopupBlocker(on: Boolean) {
        popupBlockerOn = on
        prefs.edit().putBoolean("popup_blocker", on).apply()
        webViews.forEach { (tabId, webView) ->
            if (on) registerPopupScript(tabId, webView)
            else popupScriptHandlers.remove(tabId)?.remove()
        }
        filterStoreMessage = if (on) {
            if (arabic) "AdGuard Popup Blocker الأصلي شغال من أول تحميل صفحة جاي."
            else "The original AdGuard Popup Blocker runs from the next page load."
        } else {
            if (arabic) "AdGuard Popup Blocker وقف من أول تحميل صفحة جاي؛ الصفحة المفتوحة دلوقتي محتاجة تحديث."
            else "AdGuard Popup Blocker stops from the next page load; the open page needs a reload."
        }
    }
    fun closeTab(id: Int) {
        tabs.firstOrNull { it.id == id }?.let { closing ->
            val next = pushRecentlyClosed(
                recentlyClosed.toList(), LinkItem(closing.title, closing.url),
            )
            recentlyClosed.clear(); recentlyClosed.addAll(next); saveRecentlyClosed()
        }
        if (fullscreenState.onTabClosed(id)) {
            fullscreenView = null
            val callback = fullscreenCallback
            fullscreenCallback = null
            activity.setFullscreenSystemBars(false)
            callback?.onCustomViewHidden()
        }
        requestedUrls.remove(id)
        deleteTabImages(id)
        popupScriptHandlers.remove(id)
        pendingSafeBrowsing.remove(id)?.backToSafety(false)
        if (warning?.tabId == id) warning = null
        val webView = webViews.remove(id)
        (webView?.parent as? ViewGroup)?.removeView(webView)
        webView?.destroy()
        session.close(id, if (arabic) "الرئيسية" else "Home")
        syncActive()
        saveTabs()
    }
    fun closeAllTabs() {
        exitFullscreen()
        val next = tabs.fold(recentlyClosed.toList()) { acc, tab ->
            pushRecentlyClosed(acc, LinkItem(tab.title, tab.url))
        }
        recentlyClosed.clear(); recentlyClosed.addAll(next); saveRecentlyClosed()
        webViews.values.forEach { (it.parent as? ViewGroup)?.removeView(it); it.destroy() }
        pendingSafeBrowsing.values.forEach { it.backToSafety(false) }
        pendingSafeBrowsing.clear(); warning = null
        webViews.clear(); requestedUrls.clear(); popupScriptHandlers.clear()
        tabs.forEach { deleteTabImages(it.id) }
        tabThumbDir().listFiles()?.forEach { it.delete() }
        tabFaviconDir().listFiles()?.forEach { it.delete() }
        tabThumbnails = emptyMap(); tabFavicons = emptyMap()
        tabs.clear()
        tabs.add(
            TabState(
                1, if (arabic) "الرئيسية" else "Home", HOME_URL,
                System.currentTimeMillis(),
            ),
        )
        session.select(1); syncActive(); saveTabs(); overlay = Overlay.NONE
    }
    fun applyPageSettings(desktop: Boolean, zoom: Int, reload: Boolean) {
        webViews.values.forEach { webView ->
            with(webView.settings) {
                textZoom = zoom
                useWideViewPort = desktop
                loadWithOverviewMode = desktop
                userAgentString = if (desktop) DESKTOP_UA else null
            }
        }
        if (reload && currentUrl.startsWith("http")) {
            webViews[session.activeId]?.reload()
        }
    }
    // Per-page shield counter split by list source (HaGeZi / TIF /
    // built-in baseline since 14.1). Reset on each user navigation;
    // every blocked request counts exactly once.
    var blockedCounts by remember { mutableStateOf(BlockCounts()) }
    val blockedCount: Int = blockedCounts.total
    var statusLine by remember { mutableStateOf("") }
    val context = LocalContext.current

    // Phase 16.1 download gate: a page download never enqueues by
    // itself. It stops at a confirmation naming scheme/host,
    // sanitized file name, MIME, size and warnings; only the user's
    // Download tap queues it in our own engine. blob:/data: files
    // are fetched from the page after that same confirmation.
    var notificationPermissionAsked by remember {
        mutableStateOf(prefs.getBoolean("notif_permission_asked", false))
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* Granted or not, the download already proceeds (option A). */ }

    fun maybeRequestNotificationPermission() {
        // Option A: asked on the first download only, never at
        // install/open, and never nagged again after a refusal.
        if (Build.VERSION.SDK_INT < 33 || notificationPermissionAsked) return
        notificationPermissionAsked = true
        prefs.edit().putBoolean("notif_permission_asked", true).apply()
        if (ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            runCatching {
                notificationPermissionLauncher.launch(
                    android.Manifest.permission.POST_NOTIFICATIONS,
                )
            }
        }
    }

    val downloadDestLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*"),
    ) { uri ->
        val pending = pendingDownload
        if (uri != null && pending != null) {
            pending.destUri = uri.toString()
            statusLine = if (arabic) {
                "هيتحفظ في المكان اللي اخترته. دوس «تنزيل» للتأكيد."
            } else {
                "It will save to the location you picked. Tap Download to confirm."
            }
        }
    }

    fun requestDownload(
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
        contentLength: Long,
        guessedFileName: String? = null,
        retryRecordId: Long? = null,
        cookie: String? = null,
        expectedSha256: String = "",
        webView: WebView? = null,
    ) {
        val guessed = guessedFileName ?: runCatching {
            URLUtil.guessFileName(url, contentDisposition, mimeType)
        }.getOrNull()
        val assessment = assessDownload(url, mimeType, contentLength, guessed)
        if (!assessment.allowed) {
            statusLine = if (arabic) {
                "وقفنا تنزيل من نوع مش مسموح: ${assessment.scheme ?: "غير معروف"}"
            } else {
                "Blocked a download of an unsupported type: ${assessment.scheme ?: "unknown"}"
            }
            return
        }
        if (pendingDownload != null) {
            statusLine = if (arabic) {
                "فيه تنزيل مستني تأكيدك الأول."
            } else {
                "Another download is waiting for your confirmation first."
            }
            return
        }
        pendingDownload = PendingDownload(
            assessment = assessment,
            url = url,
            userAgent = userAgent,
            retryRecordId = retryRecordId,
            cookie = cookie,
            expectedSha256 = expectedSha256,
            webView = webView,
        )
        overlay = Overlay.NONE
    }

    /**
     * blob: files exist only inside the page. After confirmation we
     * ask the page itself to hand over the bytes in chunks via
     * evaluateJavascript — deliberately NO persistent JavaScript
     * bridge is exposed to web content. The blob origin must match
     * the page origin, and navigating away fails with a clear
     * message instead of downloading something else.
     */
    fun fetchBlobDownload(pending: PendingDownload, record: DownloadRecord) {
        val webView = pending.webView
        val pageUrl = webView?.url.orEmpty()
        val blobOrigin = pending.url.removePrefix("blob:")
        if (webView == null ||
            !com.pharaohghost.browser.core.sameOrigin(blobOrigin, pageUrl)
        ) {
            statusLine = if (arabic) {
                "الملف ده اتعمل جوه صفحة ومش قادرين نوصله دلوقتي. ارجع للصفحة وجرّب التنزيل تاني."
            } else {
                "This file was created inside a page and is no longer reachable. Go back to the page and try again."
            }
            return
        }
        statusLine = if (arabic) {
            "بنجيب الملف من الصفحة…"
        } else {
            "Fetching the file from the page…"
        }
        val quoted = org.json.JSONObject.quote(pending.url)
        val startScript = """
            (function(){
              window.__pgBlobState='pending'; window.__pgBlob=null;
              fetch($quoted).then(function(r){return r.arrayBuffer();})
              .then(function(buf){
                window.__pgBlob=new Uint8Array(buf);
                window.__pgBlobState='done:'+window.__pgBlob.length;
              }).catch(function(e){
                window.__pgBlobState='error:'+(e&&e.message?e.message:e);
              });
              return 'started';
            })()
        """.trimIndent()
        val partFile = File(
            File(context.cacheDir, "blob-downloads"),
            "${record.id}.part",
        )
        partFile.parentFile?.mkdirs()
        if (partFile.exists()) partFile.delete()
        var attempts = 0
        lateinit var poll: Runnable
        val handler = Handler(Looper.getMainLooper())
        fun fail(messageAr: String, messageEn: String) {
            runCatching { partFile.delete() }
            statusLine = if (arabic) messageAr else messageEn
        }
        fun readChunks(offset: Long, total: Long) {
            if (offset >= total) {
                DownloadEngineManager.enqueueFetchedLocalFile(
                    context, record, partFile,
                )
                statusLine = if (arabic) {
                    "بدأ حفظ الملف: ${record.fileName} · في المكتبة ← التنزيلات"
                } else {
                    "Saving the file: ${record.fileName} · in Library → Downloads"
                }
                return
            }
            val chunkScript = """
                (function(){
                  var b=window.__pgBlob; if(!b) return 'error:gone';
                  var slice=b.subarray($offset, Math.min(b.length, ${offset + 262144}));
                  var bin=''; var step=32768;
                  for(var i=0;i<slice.length;i+=step){
                    bin+=String.fromCharCode.apply(null, slice.subarray(i, Math.min(slice.length, i+step)));
                  }
                  return btoa(bin);
                })()
            """.trimIndent()
            webView.evaluateJavascript(chunkScript) { raw ->
                val base64 = raw?.trim()?.removeSurrounding("\"")
                    ?.replace("\\/", "/")
                if (base64.isNullOrBlank() || base64.startsWith("error:")) {
                    fail(
                        "الصفحة اتغيرت قبل ما الملف يكمل. ارجع وجرّب تاني.",
                        "The page changed before the file finished. Go back and try again.",
                    )
                    return@evaluateJavascript
                }
                val bytes = runCatching {
                    android.util.Base64.decode(
                        base64, android.util.Base64.DEFAULT,
                    )
                }.getOrNull()
                if (bytes == null) {
                    fail(
                        "الملف اللي جاي من الصفحة مش سليم، فوقفنا التنزيل.",
                        "The file from the page was not readable, so the download stopped.",
                    )
                    return@evaluateJavascript
                }
                partFile.appendBytes(bytes)
                readChunks(offset + bytes.size, total)
            }
        }
        poll = Runnable {
            attempts++
            if (attempts > 150) {
                fail(
                    "الصفحة ما ردتش بالملف في الوقت المناسب. جرّب تاني من الصفحة.",
                    "The page did not hand over the file in time. Try again from the page.",
                )
                return@Runnable
            }
            webView.evaluateJavascript(
                "window.__pgBlobState || 'missing'",
            ) { raw ->
                val state = raw?.trim()?.removeSurrounding("\"").orEmpty()
                when {
                    state.startsWith("done:") -> {
                        val total = state.removePrefix("done:")
                            .toLongOrNull() ?: 0L
                        readChunks(0L, total)
                    }
                    state.startsWith("error:") -> fail(
                        "الصفحة رفضت تسليم الملف. جرّب من الصفحة تاني.",
                        "The page refused to hand over the file. Try again from the page.",
                    )
                    else -> handler.postDelayed(poll, 200)
                }
            }
        }
        webView.evaluateJavascript(startScript) {
            handler.postDelayed(poll, 200)
        }
    }

    fun confirmPendingDownload() {
        val pending = pendingDownload ?: return
        pendingDownload = null
        val assessment = pending.assessment
        maybeRequestNotificationPermission()
        val id = pending.retryRecordId
            ?: (System.currentTimeMillis() * 1000 +
                (0..999).random())
        val storedSource = when (assessment.scheme) {
            // Never store a data: payload in the database.
            "data" -> "data:" + assessment.mimeType
            else -> pending.url
        }
        val record = DownloadRecord(
            id = id,
            fileName = assessment.fileName,
            sourceUrl = storedSource,
            mimeType = assessment.mimeType,
            startedAt = System.currentTimeMillis(),
            status = DOWNLOAD_QUEUED,
            totalBytes = assessment.contentLength,
            destUri = pending.destUri,
            expectedSha256 = pending.expectedSha256,
        )
        when (assessment.scheme) {
            "blob" -> fetchBlobDownload(pending, record)
            else -> {
                DownloadEngineManager.enqueue(
                    context,
                    record,
                    DownloadSpec(
                        url = pending.url,
                        fileName = assessment.fileName,
                        mimeType = assessment.mimeType,
                        userAgent = pending.userAgent,
                        cookie = pending.cookie,
                        expectedSha256 = pending.expectedSha256,
                    ),
                )
                statusLine = if (arabic) {
                    "بدأ التنزيل: ${assessment.fileName} · هتلاقيه في المكتبة ← التنزيلات، وتقدر توقفه وتكمله من هناك أو من الإشعار."
                } else {
                    "Download started: ${assessment.fileName} · find it in Library → Downloads; pause/resume there or from the notification."
                }
            }
        }
    }

    fun cancelPendingDownload() {
        if (pendingDownload == null) return
        pendingDownload = null
        statusLine = if (arabic) {
            "اتلغى التنزيل، وما اتعملش أي سجل تنزيل."
        } else {
            "Download cancelled; no download record was created."
        }
    }

    fun downloadWarningLines(assessment: DownloadAssessment): List<String> =
        assessment.warnings.map { warning ->
            when (warning) {
                DownloadWarning.HTTP -> if (arabic) {
                    "اتصال HTTP غير آمن: أي حد على الشبكة ممكن يغيّر الملف."
                } else {
                    "Insecure HTTP: anyone on the network could change this file."
                }
                DownloadWarning.DANGEROUS_TYPE -> if (arabic) {
                    "نوع ملف خطير أو نشط: ما تفتحوش إلا لو واثق في المصدر."
                } else {
                    "Dangerous or active file type: only open it if you trust the source."
                }
                DownloadWarning.UNKNOWN_SIZE -> if (arabic) {
                    "الحجم غير معروف قبل التنزيل."
                } else {
                    "Size is unknown before downloading."
                }
                DownloadWarning.PAGE_GENERATED -> if (arabic) {
                    "الملف ده الصفحة عملته بنفسها (blob/data)، مش جاي من رابط مباشر."
                } else {
                    "This file was generated by the page itself (blob/data), not a direct link."
                }
            }
        }

    // Phase 16.1 download actions on our own engine: pause/resume
    // are byte-exact, cancel deletes the partial bytes, retry goes
    // through the confirmation gate and resumes from disk.
    fun finishedDownloadUri(record: DownloadRecord): AndroidUri? {
        if (record.destUri.isNotBlank()) {
            val uri = AndroidUri.parse(record.destUri)
            if (uri.scheme == "file") {
                val file = uri.path?.let { File(it) } ?: return null
                if (!file.isFile) return null
                return runCatching {
                    FileProvider.getUriForFile(
                        context, "com.pharaohghost.browser.files", file,
                    )
                }.getOrNull()
            }
            return uri
        }
        // Legacy DownloadManager-era record.
        val manager = context.getSystemService(
            android.content.Context.DOWNLOAD_SERVICE,
        ) as? DownloadManager
        return manager?.getUriForDownloadedFile(record.id)
    }

    fun openDownload(record: DownloadRecord) {
        val uri = finishedDownloadUri(record)
        if (uri == null) {
            statusLine = if (arabic) {
                "الملف لسه ما خلصش أو اتنقل من مكانه."
            } else "The file is not finished yet or was moved."
            return
        }
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, record.mimeType.ifBlank { "*/*" })
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
            )
        }.onFailure {
            statusLine = if (arabic) "ما فيش تطبيق يفتح الملف ده."
            else "No app can open this file."
        }
    }
    fun shareDownload(record: DownloadRecord) {
        val uri = finishedDownloadUri(record)
        if (uri == null) {
            statusLine = if (arabic) {
                "الملف لسه ما خلصش، فمش هينفع يتشارك دلوقتي."
            } else "The file is not finished yet, so it cannot be shared now."
            return
        }
        runCatching {
            context.startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = record.mimeType.ifBlank { "*/*" }
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, record.fileName)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                    if (arabic) "مشاركة الملف" else "Share file",
                ),
            )
        }.onFailure {
            statusLine = if (arabic) "ما قدرناش نفتح المشاركة للملف ده."
            else "Could not open sharing for this file."
        }
    }
    fun pauseDownload(record: DownloadRecord) {
        DownloadEngineManager.pause(record.id)
        statusLine = if (arabic) {
            "بيتوقف تنزيل «${record.fileName}» مؤقتًا، والاستكمال هيكمل من نفس البايت."
        } else {
            "Pausing “${record.fileName}”; resume continues from the same byte."
        }
    }
    fun resumeDownload(record: DownloadRecord) {
        maybeRequestNotificationPermission()
        DownloadEngineManager.resume(context, record.id)
        statusLine = if (arabic) {
            "بيكمل تنزيل «${record.fileName}» من مكان ما وقف."
        } else {
            "Resuming “${record.fileName}” from where it stopped."
        }
    }
    fun cancelDownload(record: DownloadRecord) {
        DownloadEngineManager.cancel(record.id)
        statusLine = if (arabic) {
            "اتلغى تنزيل «${record.fileName}» واتمسحت البايتات المؤقتة."
        } else {
            "Cancelled “${record.fileName}” and deleted the partial bytes."
        }
    }
    fun retryDownload(record: DownloadRecord) {
        // Retry goes through the same confirmation gate; the engine
        // then resumes from the bytes already on disk.
        if (record.sourceUrl.startsWith("data:") ||
            record.sourceUrl.startsWith("blob:")
        ) {
            statusLine = if (arabic) {
                "الملف ده كان من صفحة (blob/data)، فابدأه من الصفحة نفسها تاني."
            } else {
                "This file came from a page (blob/data); start it again from that page."
            }
            return
        }
        requestDownload(
            url = record.sourceUrl,
            userAgent = null,
            contentDisposition = null,
            mimeType = record.mimeType.ifBlank { null },
            contentLength = record.totalBytes,
            guessedFileName = record.fileName,
            retryRecordId = record.id,
            cookie = runCatching {
                CookieManager.getInstance().getCookie(record.sourceUrl)
            }.getOrNull(),
            expectedSha256 = record.expectedSha256,
        )
    }
    fun deleteDownloadFromList(record: DownloadRecord) {
        DownloadEngineManager.removeRecord(record.id)
        statusLine = if (arabic) {
            "اتشال «${record.fileName}» من القائمة بس، والملف نفسه لسه على الجهاز."
        } else {
            "Removed “${record.fileName}” from the list only; the file stays on the device."
        }
    }
    fun deleteDownloadFile(record: DownloadRecord) {
        if (record.destUri.isBlank() && record.status == DOWNLOAD_DONE) {
            // Legacy DownloadManager file.
            runCatching {
                (context.getSystemService(
                    android.content.Context.DOWNLOAD_SERVICE,
                ) as? DownloadManager)?.remove(record.id)
            }
            DownloadEngineManager.removeRecord(record.id)
        } else {
            DownloadEngineManager.deleteFileAndRecord(context, record)
        }
        statusLine = if (arabic) {
            "اتحذف ملف «${record.fileName}» من الجهاز."
        } else "Deleted the file “${record.fileName}” from the device."
    }

    DisposableEffect(Unit) {
        onDispose {
            webViews.values.forEach { it.destroy() }
            webViews.clear()
        }
    }

    // Phase 16.2: a non-bundled welcome theme is downloaded from
    // the store catalog after the welcome finishes; Pirate Phantom
    // (bundled) or "no theme" apply instantly, offline.
    var pendingWelcomeThemeId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(storeThemes, pendingWelcomeThemeId) {
        val wanted = pendingWelcomeThemeId ?: return@LaunchedEffect
        val theme = storeThemes.firstOrNull { it.id == wanted }
        if (theme != null) {
            pendingWelcomeThemeId = null
            applyStoreTheme(theme)
        }
    }

    fun applyOnboarding(choices: OnboardingChoices) {
        arabic = choices.arabic
        when (choices.themeId) {
            null -> {
                activeStoreThemeId = null
                prefs.edit().remove("store_theme_id").apply()
            }
            DEFAULT_THEME_ID -> {
                activeStoreThemeId = DEFAULT_THEME_ID
                prefs.edit().putString("store_theme_id", DEFAULT_THEME_ID).apply()
            }
            else -> {
                pendingWelcomeThemeId = choices.themeId
                if (storeThemes.isEmpty()) loadThemeCatalog()
            }
        }
        val protection = choices.protection != OnboardingProtection.OFF
        protectionOn = protection
        historyRetentionDays = choices.historyRetentionDays
        prefs.edit()
            .putBoolean("onboarding_done", true)
            .putInt("history_retention_days", choices.historyRetentionDays)
            .apply()
        saveLinks(arabicValue = choices.arabic, protectionValue = protection)
        setPopupBlocker(protection)
        pruneHistory()
        showOnboarding = false
        if (choices.downloadProMini && protection &&
            "pro-mini" !in installedListIds && activeTierId != "pro-mini"
        ) {
            HaGeziCatalog.byId("pro-mini")?.let { downloadList(it) }
            statusLine = if (choices.arabic)
                "أهلًا بيك! بنزّل قائمة HaGeZi Pro mini الموصى بها في الخلفية، وتقدر تتابعها من متجر الحجب."
            else "Welcome! Downloading the recommended HaGeZi Pro mini list in the background; follow it in the block-list store."
        } else {
            statusLine = if (choices.arabic) "أهلًا بيك في الشبح الفرعوني 👻"
            else "Welcome to Pharaoh Ghost 👻"
        }
    }
    // ---- Phase 16: HTTPS upgrade, tracking removal, external-app
    // confirmation, single-site data clearing, keyboard shortcuts.
    // Hosts the user explicitly chose plain HTTP for, this session
    // only: never persisted, never synced, so the next start tries
    // HTTPS again and no silent permanent downgrade can form.
    var httpExemptHosts by remember { mutableStateOf<Set<String>>(emptySet()) }
    // tabId -> cleaned HTTP original, while its HTTPS upgrade loads.
    val pendingUpgrades = remember { HashMap<Int, String>() }
    var pendingExternalApp by remember { mutableStateOf<PendingExternalApp?>(null) }
    var pendingSyncApproval by remember {
        mutableStateOf<PendingSyncApproval?>(null)
    }
    var pendingHttpsFallback by remember {
        mutableStateOf<PendingHttpsFallback?>(null)
    }
    val omniboxFocusRequester = remember { FocusRequester() }

    fun cleanNavigation(url: String): CleanedNavigation =
        cleanMainFrameUrl(url, httpExemptHosts)

    fun registerUpgrade(tabId: Int, cleaned: CleanedNavigation) {
        val original = cleaned.upgradedFromHttp
        if (original != null) pendingUpgrades[tabId] = original
        else pendingUpgrades.remove(tabId)
    }

    /**
     * A page link to another app stops here first (phase 16): the
     * dialog names the destination, and only the user's Open tap
     * launches anything. Blocked schemes never reach the dialog.
     */
    fun requestExternalApp(url: String) {
        val scheme = AndroidUri.parse(url).scheme?.lowercase()
        when (classifyExternalScheme(scheme)) {
            ExternalDestination.INTERNAL -> return
            ExternalDestination.BLOCKED -> {
                statusLine = if (arabic) {
                    "وقفنا رابط من نوع مش مسموح يفتح برّه المتصفح: $scheme"
                } else {
                    "Blocked a link type that may not leave the browser: $scheme"
                }
                return
            }
            else -> Unit
        }
        if (pendingExternalApp != null) return
        // Phase 16.03 (P0): never launch Intent.parseUri output. The
        // page's action/extras/type/component/selector/launchFlags
        // are discarded; we rebuild ACTION_VIEW with fixed categories
        // and flags from the sanitized spec only.
        val sanitized = sanitizeExternalUrl(url)
        if (sanitized == null) {
            statusLine = if (arabic) {
                "وقفنا رابط خارجي غير آمن أو غير صالح."
            } else {
                "Blocked an unsafe or invalid external link."
            }
            return
        }
        val intent = Intent(
            Intent.ACTION_VIEW, AndroidUri.parse(sanitized.dataUri),
        ).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (sanitized.packageName != null) {
                setPackage(sanitized.packageName)
            }
        }
        val packageName = sanitized.packageName
        val appLabel = runCatching {
            val pm = context0.packageManager
            pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() }
                ?: packageName?.let {
                    pm.getApplicationLabel(pm.getApplicationInfo(it, 0)).toString()
                }
        }.getOrNull()
        val detailText = buildString {
            append("ACTION_VIEW · ").append(sanitized.scheme).append(":")
            if (packageName != null) {
                append("\npackage: ").append(packageName)
            }
            append("\n").append(sanitized.dataUri)
            if (sanitized.fallbackUrl != null) {
                append("\nfallback: ").append(sanitized.fallbackUrl)
            }
        }
        pendingExternalApp = PendingExternalApp(
            url = sanitized.dataUri,
            destinationText = externalDestinationText(
                classifyExternalScheme(sanitized.scheme),
                sanitized.scheme,
                appLabel,
                packageName,
                arabic,
            ),
            detailText = detailText,
            intent = intent,
            fallbackUrl = sanitized.fallbackUrl,
        )
        overlay = Overlay.NONE
    }

    /**
     * Main-frame load error. Only an HTTPS upgrade that got no
     * answer (connection refused/timeout) earns the explicit
     * plain-HTTP choice; certificate errors never come through
     * here, and every other error keeps WebView's own error page.
     */
    fun onMainFrameLoadError(tabId: Int, url: String?, errorCode: Int) {
        val original = pendingUpgrades[tabId] ?: return
        val host = hostOfHttpUrl(original) ?: return
        if (url != null && hostOfHttpUrl(url) != host) return
        if (!shouldOfferHttpFallback(errorCode, wasUpgraded = true)) {
            pendingUpgrades.remove(tabId)
            return
        }
        pendingUpgrades.remove(tabId)
        if (tabId != session.activeId) return
        val webView = webViews[tabId]
        webView?.stopLoading()
        if (webView?.canGoBack() == true) {
            webView.goBack()
        } else {
            openUrl(HOME_URL, if (arabic) "الرئيسية" else "Home")
        }
        pendingHttpsFallback = PendingHttpsFallback(tabId, original, host)
    }

    /**
     * Clear exactly one site's data (shield, phase 16): WebStorage
     * for that host's http/https origins, plus expiring every cookie
     * name CookieManager shows for it, host-only and per parent
     * domain at Path=/. The dialog already stated the honest limit:
     * cookies under other paths and subdomain storage may remain.
     * No other site, and no global clear, is ever touched.
     */
    fun clearSiteData(host: String) {
        val origins = siteDataOrigins(host)
        if (origins.isEmpty()) return
        runCatching {
            origins.forEach { WebStorage.getInstance().deleteOrigin(it) }
        }
        val cookieManager = CookieManager.getInstance()
        val names = origins
            .flatMap { cookieNamesFromHeader(cookieManager.getCookie(it)) }
            .distinct()
        origins.forEach { origin ->
            names.forEach { name ->
                cookieExpiryHeaders(name, host).forEach { header ->
                    cookieManager.setCookie(origin, header)
                }
            }
        }
        cookieManager.flush()
        statusLine = if (arabic) {
            "اتمسحت بيانات $host من الجهاز (${names.size} كوكيز باينة " +
                "للمتصفح + تخزين الموقع). لو لسه مسجل دخول بعد التحديث، " +
                "ممكن كوكيز بمسار تاني تكون فضلت — دي حدود WebView."
        } else {
            "Cleared $host data on this device (${names.size} cookies " +
                "visible to the browser + site storage). If you are still " +
                "signed in after reload, a cookie under another path may " +
                "remain — that is a WebView limit."
        }
        if (hostOfHttpUrl(currentUrl) == host.lowercase()) {
            webViews[session.activeId]?.reload()
        }
    }

    // Hardware keyboard (tablet): Ctrl+T/W/L/R, Ctrl+Tab, Alt+arrows.
    // Dialogs and onboarding keep their keys; nothing here runs in
    // the background or while the app is not in front of the user.
    DisposableEffect(activity) {
        activity.shortcutHandler = handler@{ event ->
            if (showOnboarding || pendingPermissionPrompt != null ||
                pendingJsDialog != null || pendingExternalApp != null ||
                pendingHttpsFallback != null || fullscreenView != null
            ) {
                return@handler false
            }
            val action = shortcutFor(
                keyCode = event.keyCode,
                ctrl = event.isCtrlPressed,
                alt = event.isAltPressed,
                shift = event.isShiftPressed,
            ) ?: return@handler false
            when (action) {
                BrowserShortcut.NEW_TAB -> { newTab(); true }
                BrowserShortcut.CLOSE_TAB -> {
                    overlay = Overlay.NONE
                    closeTab(session.activeId)
                    true
                }
                BrowserShortcut.FOCUS_ADDRESS -> {
                    overlay = Overlay.NONE
                    runCatching { omniboxFocusRequester.requestFocus() }
                    true
                }
                BrowserShortcut.RELOAD -> {
                    webViews[session.activeId]?.reload()
                    true
                }
                BrowserShortcut.NEXT_TAB, BrowserShortcut.PREVIOUS_TAB -> {
                    val next = adjacentTabId(
                        tabs.map { it.id },
                        session.activeId,
                        forward = action == BrowserShortcut.NEXT_TAB,
                    ) ?: return@handler false
                    selectTab(next)
                    true
                }
                BrowserShortcut.BACK -> {
                    val webView = webViews[session.activeId]
                    if (webView?.canGoBack() == true) {
                        webView.goBack(); true
                    } else false
                }
                BrowserShortcut.FORWARD -> {
                    val webView = webViews[session.activeId]
                    if (webView?.canGoForward() == true) {
                        webView.goForward(); true
                    } else false
                }
            }
        }
        onDispose { activity.shortcutHandler = null }
    }

    fun webViewFor(tab: TabState): WebView = webViews.getOrPut(tab.id) {
        val created = createWebView(
            context = context,
            onBlocked = { source -> blockedCounts = blockedCounts.plus(source) },
            protectionEnabled = { protectionOn },
            filterProvider = { activeFilter },
            onMainFrameBlocked = { url, returnToPrevious ->
                // Phase 14.1: no blocked page, no bypass button. The
                // navigation is cancelled, a small transient notice
                // names the domain, and the user stays where they
                // were. A server redirect that already replaced the
                // page goes back to the previous page (or Home when
                // there is none), so the tab title/address never
                // settle on the blocked domain.
                blockedNotice = blockedNoticeText(hostOfUrl(url) ?: url, arabic)
                overlay = Overlay.NONE
                if (returnToPrevious) {
                    val webView = webViews[tab.id]
                    if (webView?.canGoBack() == true) {
                        webView.goBack()
                        if (tab.id == session.activeId) pageLoading = true
                    } else if (tab.id == session.activeId) {
                        openUrl(HOME_URL, if (arabic) "الرئيسية" else "Home")
                    } else {
                        tab.url = HOME_URL
                        tab.title = if (arabic) "الرئيسية" else "Home"
                        val index = tabs.indexOfFirst { it.id == tab.id }
                        if (index >= 0) tabs[index] = tab.copy()
                        saveTabs()
                    }
                }
                if (tab.id == session.activeId && !returnToPrevious) {
                    pageLoading = false
                }
            },
            onWarning = { state ->
                warning = state.copy(tabId = tab.id)
                overlay = Overlay.NONE
                if (tab.id == session.activeId) pageLoading = false
            },
            isSessionDangerAllowed = { host -> sessionDanger.isAllowed(host) },
            onSafeBrowsingPending = { response ->
                pendingSafeBrowsing[tab.id] = response
            },
            onPage = { title, url ->
                val identity = mainFrameIdentity(url, isMainFrame = true)
                val opaqueUrl = opaqueTabUrl(identity)
                if (opaqueUrl != null) {
                    // Phase 16.03: a top-level blob/about page must
                    // never keep the previous site's address, shield
                    // or permissions. The raw blob URL is not stored
                    // in history or session restore.
                    tab.title = opaqueTabTitle(opaqueUrl, arabic)
                    tab.url = opaqueUrl
                    requestedUrls[tab.id] = opaqueUrl
                    val index = tabs.indexOfFirst { it.id == tab.id }
                    if (index >= 0) tabs[index] = tab.copy()
                    saveTabs()
                    if (tab.id == session.activeId) {
                        currentUrl = opaqueUrl
                        pageLoading = false
                    }
                } else if (url != null &&
                    (url.startsWith("http://") || url.startsWith("https://"))
                ) {
                    tab.title = title?.takeIf { it.isNotBlank() } ?: tab.title
                    tab.url = url
                    requestedUrls[tab.id] = url
                    val index = tabs.indexOfFirst { it.id == tab.id }
                    if (index >= 0) tabs[index] = tab.copy()
                    saveTabs()
                    if (tab.id == session.activeId) {
                        currentUrl = url
                        pageLoading = false
                    }
                    recordHistoryTime(url)
                    // One entry per URL, newest visit first, stamped
                    // with the visit time for the grouped history.
                    history.removeAll { it.url == url }
                    history.add(
                        0,
                        LinkItem(
                            tab.title, url,
                            visitedAt = System.currentTimeMillis(),
                        ),
                    )
                    while (history.size > 300) history.removeAt(history.lastIndex)
                    saveLinks()
                }
            },
            onStatus = { statusLine = it },
            onRendererGone = {
                pendingSafeBrowsing.remove(tab.id)?.backToSafety(false)
                if (warning?.tabId == tab.id) warning = null
                requestedUrls.remove(tab.id)
                popupScriptHandlers.remove(tab.id)
                webViews.remove(tab.id)?.destroy()
                tab.url = HOME_URL
                tab.title = if (arabic) "الرئيسية" else "Home"
                val index = tabs.indexOfFirst { it.id == tab.id }
                if (index >= 0) tabs[index] = tab.copy()
                if (tab.id == session.activeId) {
                    currentUrl = HOME_URL
                    pageLoading = false
                }
                saveTabs()
            },
            onShowFileChooser = { callback -> activity.showFileChooser(callback) },
            onSitePermissionRequest = { request ->
                val permissions = sitePermissionsForWebResources(
                    request.resources.toList(),
                )
                if (permissions.isEmpty()) {
                    request.deny()
                } else {
                    requestSitePermissions(
                        request.origin?.toString(),
                        permissions,
                        grant = { approved ->
                            val resources = grantedWebResources(
                                request.resources.toList(), approved,
                            )
                            if (resources.isEmpty()) request.deny()
                            else request.grant(resources.toTypedArray())
                        },
                        deny = { request.deny() },
                    )
                }
            },
            onPermissionRequestCanceled = { request ->
                if (pendingPermissionPrompt?.origin ==
                    normalizeOrigin(request.origin?.toString())
                ) {
                    pendingPermissionPrompt = null
                }
            },
            onGeolocation = { origin, callback ->
                requestGeolocation(origin, callback)
            },
            onJsDialog = { url, kind, message, defaultValue, finish ->
                requestJsDialog(url, kind, message, defaultValue, finish)
            },
            onShowCustomView = { view, callback ->
                enterFullscreen(tab.id, view, callback)
            },
            onHideCustomView = {
                fullscreenView = null
                fullscreenCallback = null
                fullscreenState.exit()
                activity.setFullscreenSystemBars(false)
            },
            onMainFrameStarted = {
                if (tab.id == activeTabId) blockedCounts = BlockCounts()
            },
            popupBlockerEnabled = { popupBlockerOn },
            onPopupBlocked = {
                popupsBlockedCount++
                statusLine = if (arabic)
                    "الحارس الاحتياطي وقف نافذة فتحت من غير ما تدوس. دوس على الرابط بنفسك لو عاوزه."
                else "The backstop stopped a window that opened without your tap. Tap the link yourself if you want it."
            },
            onOpenPopupTab = { url -> pendingPopupUrl = url },
            navigationCleaner = { url -> cleanNavigation(url) },
            onCleanedNavigation = { cleaned -> registerUpgrade(tab.id, cleaned) },
            onExternalApp = { url -> requestExternalApp(url) },
            onMainFrameError = { url, errorCode ->
                onMainFrameLoadError(tab.id, url, errorCode)
            },
            popupFallbackScript = {
                // Document-start registration is the normal path; the
                // fallback covers WebViews without it and the brief
                // window before the async script load finishes.
                if (popupScriptHandlers.containsKey(tab.id)) null
                else popupInjectionScript
            },
            initialDesktopMode = desktopMode,
            initialTextZoom = textZoom,
            onDownloadRequest = { url, userAgent, disposition, mime, length, page, cookie ->
                requestDownload(
                    url, userAgent, disposition, mime, length,
                    cookie = cookie, webView = page,
                )
            },
            onBlockedMainFrameData = {
                statusLine = if (arabic) {
                    "وقفنا صفحة data: علوية عشان ما تخدعش شريط العنوان."
                } else {
                    "Blocked a top-level data: page so it cannot spoof the address bar."
                }
            },
            onFavicon = { icon -> saveTabFavicon(tab.id, icon) },
            onPageFinishedCapture = {
                webViews[tab.id]?.postDelayed({ captureTabThumbnail(tab.id) }, 350)
            },
        )
        if (popupBlockerOn) registerPopupScript(tab.id, created)
        created
    }.also { evictLivePages(protectTabId = tab.id) }

    /**
     * True when a main-frame navigation to [url] must be cancelled
     * because its domain is on the active lists (14.1). Existing
     * per-site allow exceptions still win inside the engine.
     */
    fun isBlockedNavigation(url: String): Boolean =
        shouldCancelBlockedNavigation(protectionOn, url, activeFilter)

    fun showBlockedNotice(url: String) {
        blockedNotice = blockedNoticeText(hostOfUrl(url) ?: url, arabic)
        overlay = Overlay.NONE
        pageLoading = false
    }

    /**
     * Single-load navigation: update state, then load the page once.
     * Phase 16: every user-initiated main-frame navigation (typed,
     * bookmark, history, shortcut, restored tab, popup tab) first
     * loses known tracking parameters and upgrades HTTP to HTTPS,
     * except local/private hosts and hosts the user explicitly
     * chose plain HTTP for in this session.
     */
    fun navigateTo(url: String, title: String = url) {
        // Central main-frame allowlist: only http(s), Home and the
        // opaque sentinels may be loaded by the app itself.
        val identity = mainFrameIdentity(url, isMainFrame = true)
        if (identity != MainFrameIdentity.WEB &&
            identity != MainFrameIdentity.HOME &&
            !isOpaqueTabUrl(url)
        ) {
            statusLine = if (arabic) {
                "وقفنا رابط من نوع مش مسموح يفتح كصفحة رئيسية."
            } else {
                "Blocked a link type that may not open as a main page."
            }
            return
        }
        val cleaned = cleanNavigation(url)
        val target = cleaned.url
        if (isBlockedNavigation(target)) {
            // Cancelled before anything changes: current page, tab
            // title and address stay exactly as they were, with a
            // small transient notice and no bypass button (14.1).
            showBlockedNotice(target)
            return
        }
        if (target.startsWith("http")) blockedCounts = BlockCounts()
        openUrl(target, title)
        if (target != HOME_URL && !isOpaqueTabUrl(target)) {
            val tab = tabs.first { it.id == activeTabId }
            registerUpgrade(tab.id, cleaned)
            requestedUrls[tab.id] = target
            webViewFor(tab).loadUrl(target)
        }
    }

    /** Only the dialog's Open tap reaches this (phase 16). */
    fun openPendingExternalApp() {
        val pending = pendingExternalApp ?: return
        pendingExternalApp = null
        runCatching { context.startActivity(pending.intent) }
            .onFailure {
                val fallback = pending.fallbackUrl
                if (fallback != null) {
                    navigateTo(fallback)
                } else {
                    statusLine = if (arabic) {
                        "ما فيش تطبيق على الجهاز يفتح الرابط ده، وفضلت على صفحتك."
                    } else {
                        "No app on this device opens that link; you stayed on your page."
                    }
                }
            }
    }

    /**
     * The user's explicit plain-HTTP choice after an HTTPS upgrade
     * got no answer: exempt this host for the session (no upgrade
     * loop) and load exactly the original address, tracking
     * parameters already removed. Never called for SSL errors.
     */
    fun openHttpsFallbackHttp() {
        val pending = pendingHttpsFallback ?: return
        pendingHttpsFallback = null
        httpExemptHosts = httpExemptHosts + pending.host
        navigateTo(pending.httpUrl, pending.host)
    }

    /** Safe choice on any warning page, also what system Back does. */
    fun dismissWarningToSafety(state: WarningPageState) {
        warning = null
        if (state.kind == WarningKind.SAFE_BROWSING) {
            // backToSafety itself leaves the dangerous page.
            pendingSafeBrowsing.remove(state.tabId)?.backToSafety(false)
            if (webViews[state.tabId]?.canGoBack() != true && state.tabId == activeTabId) {
                openUrl(HOME_URL, if (arabic) "الرئيسية" else "Home")
            }
            return
        }
        if (state.returnToPreviousPage) {
            val webView = webViews[state.tabId]
            if (webView?.canGoBack() == true) {
                webView.goBack()
                if (state.tabId == activeTabId) pageLoading = true
            } else if (state.tabId == activeTabId) {
                openUrl(HOME_URL, if (arabic) "الرئيسية" else "Home")
            }
        }
        // Otherwise navigation never started; the previous page is
        // still intact underneath and dismissing is the safe choice.
    }

    fun loadWarningTarget(state: WarningPageState) {
        warning = null
        overlay = Overlay.NONE
        val tab = tabs.firstOrNull { it.id == state.tabId } ?: return
        if (state.tabId == activeTabId) {
            openUrl(state.url, state.host)
        } else {
            tab.url = state.url
            tab.title = state.host
            val index = tabs.indexOfFirst { it.id == tab.id }
            if (index >= 0) tabs[index] = tab.copy()
            saveTabs()
        }
        requestedUrls[tab.id] = state.url
        webViewFor(tab).loadUrl(state.url)
    }

    fun proceedSafeBrowsingSession(state: WarningPageState) {
        sessionDanger.allow(state.host)
        sessionDangerHosts = sessionDanger.hosts
        warning = null
        val response = pendingSafeBrowsing.remove(state.tabId)
        if (response != null) response.proceed(false) else loadWarningTarget(state)
    }

    fun restoreClosed(item: LinkItem) {
        if (isBlockedNavigation(item.url)) {
            // Stay exactly where we are; the closed tab stays in the
            // recently-closed list and only the notice shows (14.1).
            showBlockedNotice(item.url)
            return
        }
        recentlyClosed.remove(item); saveRecentlyClosed()
        session.newTab(if (arabic) "الرئيسية" else "Home")
        syncActive(); saveTabs()
        navigateTo(item.url, item.title)
    }


    fun buildLocalSyncPayload(includeHistory: Boolean): ByteArray = buildSyncPayload(
        bookmarks = bookmarks.map { it.title to it.url },
        history = if (includeHistory) history.map { it.title to it.url } else emptyList(),
        settings = mapOf(
            "arabic" to arabic.toString(),
            "protection" to protectionOn.toString(),
            "popup_blocker" to popupBlockerOn.toString(),
            "history_retention_days" to historyRetentionDays.toString(),
            "desktop_mode" to desktopMode.toString(),
            "text_zoom" to textZoom.toString(),
            "hagezi_tier" to (activeTierId ?: ""),
            "hagezi_tif" to (activeTifId ?: ""),
            "allow_hosts" to allowHosts.mapNotNull { normalizeAllowHost(it) }.joinToString(","),
        ),
        themeJson = buildThemeFileJson(profiles, null),
    )

    /** Merge an approved (or non-weakening) bundle; returns a summary. */
    fun applyLocalSyncBundle(
        bundle: SyncBundle,
        preview: SyncSecurityPreview,
    ): String {
        var newBookmarks = 0
        bundle.bookmarks.forEach { (title, url) ->
            if (bookmarks.none { it.url == url }) {
                bookmarks.add(LinkItem(title, url)); newBookmarks++
            }
        }
        var newHistory = 0
        bundle.history.forEach { (title, url) ->
            if (history.none { it.url == url }) {
                history.add(LinkItem(title, url)); newHistory++
            }
        }
        val settings = bundle.settings
        settings["arabic"]?.toBooleanStrictOrNull()?.let { arabic = it }
        settings["protection"]?.toBooleanStrictOrNull()?.let { protectionOn = it }
        settings["popup_blocker"]?.toBooleanStrictOrNull()?.let { setPopupBlocker(it) }
        settings["history_retention_days"]?.toIntOrNull()
            ?.takeIf { it in setOf(0, 30, 90, 365) }?.let { days ->
                historyRetentionDays = days
                prefs.edit().putInt("history_retention_days", days).apply()
            }
        settings["desktop_mode"]?.toBooleanStrictOrNull()?.let { desktopMode = it }
        settings["text_zoom"]?.toIntOrNull()?.let { textZoom = it.coerceIn(50, 200) }
        prefs.edit()
            .putBoolean("desktop_mode", desktopMode)
            .putInt("text_zoom", textZoom)
            .apply()
        // Only the validated, previewed additions are merged. Invalid
        // entries such as `com` or `co.uk` never reach the engine.
        if (preview.validNewAllowHosts.isNotEmpty()) {
            val existingValid = allowHosts
                .mapNotNull { normalizeAllowHost(it) }
                .toSet()
            val merged = existingValid + preview.validNewAllowHosts
            if (merged != allowHosts) {
                allowHosts = merged
                saveAllowHosts(merged)
                rebuildFilter(exceptions = merged)
            }
        }
        listOf(settings["hagezi_tier"], settings["hagezi_tif"]).forEach { id ->
            val list = HaGeziCatalog.byId(id?.ifBlank { null }) ?: return@forEach
            val current = if (list.kind == HaGeziKind.MULTI) activeTierId else activeTifId
            if (current != list.id) {
                // Selection syncs; the list file itself re-downloads from
                // official HaGeZi on this device, never transfers.
                if (list.id in installedListIds) selectList(list) else downloadList(list)
            }
        }
        // Legacy lists13_enabled / cosmetic_hiding keys from an
        // older peer or backup never reach here: the sync parser
        // ignores them (14.1), so nothing removed can switch back on.
        bundle.theme?.let { theme ->
            saveProfiles(
                DesignProfiles(
                    phone = theme.phone ?: profiles.phone,
                    tablet = theme.tablet ?: profiles.tablet,
                ),
            )
        }
        saveLinks(arabicValue = arabic, protectionValue = protectionOn)
        pruneHistory()
        val rejectedNote = if (preview.rejectedAllowHosts.isEmpty()) {
            ""
        } else if (arabic) {
            " واترفضت استثناءات غير صالحة: " +
                preview.rejectedAllowHosts.joinToString("، ") + "."
        } else {
            " Refused invalid exceptions: " +
                preview.rejectedAllowHosts.joinToString(", ") + "."
        }
        return if (arabic) {
            "اتزامن: $newBookmarks علامة جديدة و$newHistory سجل، واتطبقت الإعدادات والتصاميم. مفيش باسوردات اتنقلت.$rejectedNote"
        } else {
            "Synced: $newBookmarks new bookmarks and $newHistory history items; settings and designs applied. No passwords transferred.$rejectedNote"
        }
    }

    /**
     * Phase 16.03 (P0): inspect a received bundle before applying it.
     * If it would disable protection/popup blocker or add allow-host
     * exceptions, nothing is applied until the user approves the exact
     * changes in the dialog; cancelling applies nothing from the
     * bundle. [onResult] receives (summary, applied).
     */
    fun requestApplyLocalSyncPayload(
        bytes: ByteArray,
        onResult: (String?, Boolean) -> Unit,
    ) {
        val bundle = parseSyncPayload(bytes)
        if (bundle == null) {
            onResult(null, false)
            return
        }
        val preview = assessSyncSecurity(
            bundle = bundle,
            protectionOn = protectionOn,
            popupBlockerOn = popupBlockerOn,
            existingAllowHosts = allowHosts,
        )
        if (!preview.requiresConfirmation) {
            onResult(applyLocalSyncBundle(bundle, preview), true)
            return
        }
        if (pendingSyncApproval != null) {
            onResult(
                if (arabic) {
                    "فيه مزامنة مستنية موافقتك الأول، فما اتطبقش حاجة جديدة."
                } else {
                    "Another sync is waiting for your approval first; nothing new was applied."
                },
                false,
            )
            return
        }
        pendingSyncApproval = PendingSyncApproval(bundle, preview, onResult)
        overlay = Overlay.NONE
    }

    fun approvePendingSync() {
        val pending = pendingSyncApproval ?: return
        pendingSyncApproval = null
        val summary = applyLocalSyncBundle(pending.bundle, pending.preview)
        pending.onResult(summary, true)
    }

    fun cancelPendingSync() {
        val pending = pendingSyncApproval ?: return
        pendingSyncApproval = null
        pending.onResult(
            if (arabic) {
                "اتلغت المزامنة، وما اتطبقش أي حاجة من الحزمة."
            } else {
                "Sync cancelled; nothing from the bundle was applied."
            },
            false,
        )
    }

    LaunchedEffect(pendingPopupUrl) {
        val url = pendingPopupUrl ?: return@LaunchedEffect
        pendingPopupUrl = null
        if (isBlockedNavigation(url)) {
            // A tapped link that would open a new tab to a listed
            // domain: no tab is created, the user stays on the
            // current page with the transient notice (14.1).
            showBlockedNotice(url)
            return@LaunchedEffect
        }
        session.newTab(if (arabic) "الرئيسية" else "Home")
        syncActive(); saveTabs()
        navigateTo(url)
    }
    // The blocked-domain notice is transient: it clears itself
    // after a few seconds and has no button (14.1).
    LaunchedEffect(blockedNotice) {
        if (blockedNotice.isNotEmpty()) {
            kotlinx.coroutines.delay(4_500)
            blockedNotice = ""
        }
    }
    // Phase 15 stability warnings. Old WebView: one dismissible
    // warning per WebView version, checked at startup only. Low
    // storage: checked at startup and when Settings/Downloads open,
    // dismissible with a 7-day snooze. No background checks either
    // way, and neither warning ever blocks using the app.
    var webViewWarningMajor by remember { mutableStateOf<Int?>(null) }
    var storageWarningFreeBytes by remember { mutableStateOf<Long?>(null) }
    fun refreshStorageWarning() {
        val free = runCatching {
            StatFs(context0.filesDir.absolutePath).availableBytes
        }.getOrDefault(-1L)
        storageWarningFreeBytes = if (
            shouldWarnLowStorage(
                free,
                prefs.getLong("storage_warned_at", 0L),
                System.currentTimeMillis(),
            )
        ) free else null
    }
    LaunchedEffect(Unit) {
        val major = webViewMajorVersion(
            runCatching {
                WebViewCompat.getCurrentWebViewPackage(context0)?.versionName
            }.getOrNull(),
        )
        if (shouldWarnOldWebView(major, prefs.getInt("webview_warned_major", 0))) {
            webViewWarningMajor = major
        }
        refreshStorageWarning()
    }
    LaunchedEffect(overlay, libraryTab) {
        if (overlay == Overlay.SETTINGS ||
            (overlay == Overlay.LIBRARY && libraryTab == 2)
        ) {
            refreshStorageWarning()
        }
    }
    val direction = if (arabic) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        MaterialTheme {
            Surface(modifier = Modifier.fillMaxSize(), color = Color(tokens.backgroundArgb)) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val layout = windowLayoutFor(maxWidth.value.toInt())
                    val activeTab = tabs.first { it.id == activeTabId }
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (layout == WindowLayout.TABLET_TOP_TWO_ROW) {
                            TabletTabStrip(
                                tabs = tabs,
                                activeTabId = activeTabId,
                                primary = Color(tokens.primaryArgb),
                                onSelect = { selectTab(it) },
                                onNewTab = { newTab() },
                                onCloseTab = { closeTab(it) },
                                arabic = arabic,
                            )
                            ToolbarRow(
                                arabic = arabic,
                                activeTab = activeTab,
                                blockedCount = blockedCount,
                                danger = isOpaqueTabUrl(currentUrl) ||
                                    hostOfUrl(currentUrl) in sessionDangerHosts ||
                                    (warning?.tabId == activeTabId && warning?.kind == WarningKind.SAFE_BROWSING),
                                primary = Color(tokens.primaryArgb),
                                onNavigate = { url -> navigateTo(url) },
                                onShield = { overlay = Overlay.SHIELD },
                                onMenu = { overlay = Overlay.MENU },
                                tabCount = tabs.size,
                                onTabs = { openTabSwitcher() },
                                onHistory = { libraryTab = 1; overlay = Overlay.LIBRARY },
                                focusRequester = omniboxFocusRequester,
                                suggestionProvider = { query ->
                                    omniboxSuggestions(query, bookmarks, history, tabs)
                                },
                                onSuggestion = { suggestion ->
                                    if (suggestion.kind == SuggestionKind.TAB) {
                                        selectTab(suggestion.tabId)
                                    } else {
                                        navigateTo(suggestion.url, suggestion.title)
                                    }
                                },
                            )
                        }
                        if (pageLoading) {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = Color(0xFFE8B33D),
                                trackColor = Color(0xFF06424A),
                            )
                        }
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            if (currentUrl == HOME_URL) {
                                HomeScreen(
                                    themeBitmap = activeThemeBitmap,
                                    background = Color(tokens.backgroundArgb),
                                    arabic = arabic,
                                    protectionOn = protectionOn,
                                    filterSummary = filterSummary,
                                    bookmarks = bookmarks,
                                    onOpen = { item -> navigateTo(item.url, item.title) },
                                    onLibrary = { libraryTab = it; overlay = Overlay.LIBRARY },
                                    onSync = { overlay = Overlay.SYNC },
                                    onSettings = { overlay = Overlay.SETTINGS },
                                    onFilterStore = { overlay = Overlay.FILTER_STORE },
                                    onTabs = { openTabSwitcher() },
                                    onDownloads = { libraryTab = 2; overlay = Overlay.LIBRARY },
                                )
                            } else AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { ctx -> FrameLayout(ctx) },
                                update = { container ->
                                    val webView = webViewFor(activeTab)
                                    if (webView.parent !== container) {
                                        (webView.parent as? ViewGroup)?.removeView(webView)
                                        container.removeAllViews()
                                        container.addView(
                                            webView,
                                            FrameLayout.LayoutParams(
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                            ),
                                        )
                                    }
                                    if (requestedUrls[activeTab.id] == null &&
                                        currentUrl != HOME_URL &&
                                        !isOpaqueTabUrl(currentUrl)
                                    ) {
                                        val cleaned = cleanNavigation(currentUrl)
                                        registerUpgrade(activeTab.id, cleaned)
                                        requestedUrls[activeTab.id] = cleaned.url
                                        webView.loadUrl(cleaned.url)
                                    }
                                },
                            )
                            if (blockedNotice.isNotEmpty()) {
                                Text(
                                    text = blockedNotice,
                                    color = Color(0xFF5C3D00),
                                    fontSize = 13.sp,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(12.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0xFFFFF4D6))
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                )
                            }
                            if (statusLine.isNotEmpty()) {
                                Text(
                                    text = statusLine,
                                    color = Color(0xFF7F1D1D),
                                    fontSize = 13.sp,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(12.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0xFFFDECEA))
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                )
                            }
                            val warningMajor = webViewWarningMajor
                            val warningFree = storageWarningFreeBytes
                            if (warningMajor != null) {
                                StabilityWarningCard(
                                    arabic = arabic,
                                    text = oldWebViewWarningText(arabic, warningMajor),
                                    primaryLabel = if (arabic) "تحديث WebView"
                                    else "Update WebView",
                                    onPrimary = {
                                        runCatching {
                                            context.startActivity(
                                                Intent(
                                                    Intent.ACTION_VIEW,
                                                    AndroidUri.parse(
                                                        "market://details?id=" +
                                                            "com.google.android.webview",
                                                    ),
                                                ),
                                            )
                                        }.onFailure {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(
                                                        Intent.ACTION_VIEW,
                                                        AndroidUri.parse(
                                                            "https://play.google.com/" +
                                                                "store/apps/details?id=" +
                                                                "com.google.android.webview",
                                                        ),
                                                    ),
                                                )
                                            }
                                        }
                                    },
                                    onDismiss = {
                                        prefs.edit()
                                            .putInt("webview_warned_major", warningMajor)
                                            .apply()
                                        webViewWarningMajor = null
                                    },
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(12.dp),
                                )
                            } else if (warningFree != null) {
                                StabilityWarningCard(
                                    arabic = arabic,
                                    text = lowStorageWarningText(arabic, warningFree),
                                    primaryLabel = if (arabic) "التنزيلات"
                                    else "Downloads",
                                    onPrimary = {
                                        libraryTab = 2
                                        overlay = Overlay.LIBRARY
                                    },
                                    onDismiss = {
                                        prefs.edit().putLong(
                                            "storage_warned_at",
                                            System.currentTimeMillis(),
                                        ).apply()
                                        storageWarningFreeBytes = null
                                    },
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(12.dp),
                                )
                            }
                        }
                        warning?.takeIf { it.tabId == activeTabId }?.let { state ->
                            WarningPage(
                                arabic = arabic,
                                warning = state,
                                onBackToSafety = { dismissWarningToSafety(state) },
                                onProceedSession = { proceedSafeBrowsingSession(state) },
                            )
                        }
                        // Overlays live above the page; browser stays composed underneath.
                        when (overlay) {
                            Overlay.NONE, Overlay.THEME_STORE -> Unit
                            // MENU renders as a true overlay below (16.02).
                            Overlay.MENU -> Unit
                            Overlay.TABS -> TabSwitcherSheet(
                                arabic = arabic,
                                tabs = tabs,
                                activeTabId = activeTabId,
                                recentlyClosed = recentlyClosed,
                                thumbnails = tabThumbnails,
                                favicons = tabFavicons,
                                onClose = { overlay = Overlay.NONE },
                                onSelect = { selectTab(it); overlay = Overlay.NONE },
                                onCloseTab = { closeTab(it) },
                                onNewTab = { newTab() },
                                onCloseAll = { closeAllTabs() },
                                onRestore = { restoreClosed(it) },
                                onDeleteClosed = { recentlyClosed.remove(it); saveRecentlyClosed() },
                            )
                            Overlay.FIND -> FindSheet(
                                arabic = arabic,
                                onClose = {
                                    webViews[activeTab.id]?.clearMatches()
                                    overlay = Overlay.NONE
                                },
                                onSearch = { query ->
                                    if (query.isBlank()) webViews[activeTab.id]?.clearMatches()
                                    else webViews[activeTab.id]?.findAllAsync(query)
                                },
                                onNext = { forward -> webViews[activeTab.id]?.findNext(forward) },
                            )
                            Overlay.LIBRARY -> LibrarySheet(
                                arabic = arabic,
                                tab = libraryTab,
                                onTab = { libraryTab = it },
                                bookmarks = bookmarks,
                                history = history,
                                folders = bookmarkFolderNames,
                                libraryMessage = libraryMessage,
                                onClose = { overlay = Overlay.NONE },
                                onOpen = { item -> navigateTo(item.url, item.title) },
                                onDeleteBookmark = { bookmarks.remove(it); saveLinks() },
                                onUpdateBookmarks = { replaceBookmarks(it) },
                                onUpdateFolders = { replaceBookmarkFolders(it) },
                                onImportBookmarks = {
                                    bookmarkImportLauncher.launch(
                                        arrayOf("text/html", "text/plain", "*/*"),
                                    )
                                },
                                onExportBookmarks = {
                                    bookmarkExportLauncher.launch(
                                        "pharaoh-ghost-bookmarks.html",
                                    )
                                },
                                onDeleteHistory = { history.remove(it); saveLinks() },
                                onDeleteHistoryGroup = { group ->
                                    history.removeAll(group.toSet()); saveLinks()
                                },
                                onClearHistory = { history.clear(); saveLinks() },
                                downloads = downloads,
                                onRefreshDownloads = { refreshDownloads() },
                                onOpenDownload = { openDownload(it) },
                                onShareDownload = { shareDownload(it) },
                                onCancelDownload = { cancelDownload(it) },
                                onRetryDownload = { retryDownload(it) },
                                onDeleteDownload = { deleteDownloadFromList(it) },
                                onDeleteDownloadFile = { deleteDownloadFile(it) },
                                onPauseDownload = { pauseDownload(it) },
                                onResumeDownload = { resumeDownload(it) },
                                sharedText = activity.sharedText,
                                onConsumeSharedText = {
                                    activity.consumeSharedText()
                                },
                                onGrabberDownloadLink = { link ->
                                    requestDownload(
                                        url = link.url,
                                        userAgent = null,
                                        contentDisposition = null,
                                        mimeType = null,
                                        contentLength = -1L,
                                        cookie = runCatching {
                                            CookieManager.getInstance()
                                                .getCookie(link.url)
                                        }.getOrNull(),
                                    )
                                },
                                onGrabberDownloadAsset = { url, name, mime, size, sha ->
                                    requestDownload(
                                        url = url,
                                        userAgent = null,
                                        contentDisposition = null,
                                        mimeType = mime.ifBlank { null },
                                        contentLength = size,
                                        guessedFileName = name,
                                        expectedSha256 = sha,
                                    )
                                },
                            )
                            Overlay.SETTINGS -> SettingsSheet(
                                arabic = arabic,
                                protectionOn = protectionOn,
                                deviceClass = deviceClass,
                                onClose = { overlay = Overlay.NONE },
                                onToggleLanguage = { val next = !arabic; arabic = next; saveLinks(arabicValue = next) },
                                onToggleProtection = { protectionOn = it; saveLinks(protectionValue = it) },
                                onToggleDesign = {
                                    saveProfiles(
                                        profiles.edited(deviceClass) {
                                            it.copy(
                                                primaryArgb = if (it.primaryArgb == 0xFF06424A) {
                                                    0xFF0D1420
                                                } else 0xFF06424A,
                                            )
                                        },
                                    )
                                },
                                tokens = tokens,
                                onApplyPreset = { presetTokens ->
                                    saveProfiles(profiles.edited(deviceClass) { presetTokens })
                                    statusLine = if (arabic) "اتطبق التصميم على ${if (deviceClass == DeviceClass.PHONE) "الهاتف" else "التابلت"} بس، والتاني زي ما هو."
                                    else "Design applied to this ${if (deviceClass == DeviceClass.PHONE) "phone" else "tablet"} only; the other profile is unchanged."
                                },
                                onImportTheme = { theme, both ->
                                    saveProfiles(
                                        if (both) {
                                            DesignProfiles(
                                                phone = theme.phone ?: profiles.phone,
                                                tablet = theme.tablet ?: profiles.tablet,
                                            )
                                        } else {
                                            profiles.edited(deviceClass) { current ->
                                                theme.forDevice(deviceClass) ?: current
                                            }
                                        },
                                    )
                                    statusLine = if (arabic) "اتطبق تصميم «${theme.nameAr}»."
                                    else "Applied theme “${theme.nameEn}”."
                                },
                                exportThemeJson = buildThemeFileJson(profiles, deviceClass),
                                onResetDesign = {
                                    saveProfiles(
                                        profiles.edited(deviceClass) {
                                            DesignProfiles().forDevice(deviceClass)
                                        },
                                    )
                                },
                                popupBlockerOn = popupBlockerOn,
                                onPopupBlockerChange = { setPopupBlocker(it) },
                                historyRetentionDays = historyRetentionDays,
                                onRetentionChange = { days ->
                                    historyRetentionDays = days
                                    prefs.edit().putInt("history_retention_days", days).apply()
                                    pruneHistory()
                                },
                                onDownloads = { libraryTab = 2; overlay = Overlay.LIBRARY },
                                onSync = { overlay = Overlay.SYNC },
                                onClearHistory = { history.clear(); saveLinks() },
                                filterSummary = filterSummary,
                                onFilterStore = { overlay = Overlay.FILTER_STORE },
                                onReplayOnboarding = {
                                    overlay = Overlay.NONE
                                    showOnboarding = true
                                },
                                onThemeStore = { openThemeStore() },
                                activeStoreThemeName = activeStoreThemeId?.let { id ->
                                    storeThemes.firstOrNull { it.id == id }
                                        ?.let { if (arabic) it.nameAr else it.nameEn } ?: id
                                },
                                onRemoveStoreTheme = { removeStoreTheme() },
                                exportUserDataJson = {
                                    buildUserDataExportJson(
                                        exportedAtMillis =
                                            System.currentTimeMillis(),
                                        appVersionName = "0.1.0-phase16.1-download-engine",
                                        bookmarks = bookmarks,
                                        bookmarkFolders = bookmarkFolderNames,
                                        history = history,
                                        downloads = downloads,
                                        openTabs = tabs,
                                        activeTabId = activeTabId,
                                        recentlyClosed = recentlyClosed,
                                        allowHosts = allowHosts,
                                        sitePermissions =
                                            sitePermissionStore.snapshot(),
                                        settings = mapOf(
                                            "arabic" to arabic.toString(),
                                            "protection" to protectionOn.toString(),
                                            "popup_blocker" to
                                                popupBlockerOn.toString(),
                                            "history_retention_days" to
                                                historyRetentionDays.toString(),
                                            "desktop_mode" to desktopMode.toString(),
                                            "text_zoom" to textZoom.toString(),
                                            "hagezi_tier" to (activeTierId ?: ""),
                                            "hagezi_tif" to (activeTifId ?: ""),
                                        ),
                                        designProfilesJson =
                                            buildThemeFileJson(profiles, null),
                                        activeStoreThemeId = activeStoreThemeId,
                                    )
                                },
                            )
                            Overlay.SYNC -> SyncSheet(
                                arabic = arabic,
                                bookmarks = bookmarks,
                                history = history,
                                onClose = { overlay = Overlay.NONE },
                                onImportBookmarks = { imported ->
                                    imported.forEach { item ->
                                        if (bookmarks.none { it.url == item.url }) bookmarks.add(item)
                                    }
                                    saveLinks()
                                },
                                onImportHistory = { imported ->
                                    imported.forEach { item ->
                                        if (history.none { it.url == item.url }) history.add(item)
                                    }
                                    saveLinks()
                                },
                                onStatus = { statusLine = it },
                                buildPayload = { include -> buildLocalSyncPayload(include) },
                                applyPayload = { bytes, onResult ->
                                    requestApplyLocalSyncPayload(bytes, onResult)
                                },
                            )
                            Overlay.SHIELD -> ShieldSheet(
                                arabic = arabic,
                                url = activeTab.url,
                                siteOrigin = normalizeOrigin(activeTab.url),
                                siteDecisions = run {
                                    sitePermissionsVersion
                                    sitePermissionStore.decisionsFor(
                                        normalizeOrigin(activeTab.url),
                                    )
                                },
                                onSetSiteDecision = { permission, decision ->
                                    val origin = normalizeOrigin(activeTab.url)
                                    if (origin != null) {
                                        sitePermissionStore.setDecision(
                                            origin, permission, decision,
                                        )
                                        persistSitePermissions()
                                        if (decision == StoredSiteDecision.ALLOW) {
                                            // Explicit tap in the shield: now
                                            // ask Android itself. The site
                                            // decision stays saved either way;
                                            // without the Android grant the
                                            // site still gets nothing.
                                            grantAfterAndroidPermissions(
                                                setOf(permission),
                                                grant = {},
                                                deny = {
                                                    statusLine = if (arabic)
                                                        "قرار الموقع اتحفظ، بس صلاحية أندرويد نفسها لسه مش ممنوحة، فالموقع مش هياخد حاجة لحد ما توافق عليها."
                                                    else "Site decision saved, but the Android permission itself is not granted yet, so the site gets nothing until you allow it."
                                                },
                                            )
                                        }
                                    }
                                },
                                blockedCount = blockedCount,
                                counts = blockedCounts,
                                activeListNames = MergedStoreCatalog.comboText(
                                    computeActiveStoreIds(), arabic,
                                ),
                                protectionOn = protectionOn,
                                filterSummary = filterSummary,
                                allowHosts = allowHosts,
                                onClose = { overlay = Overlay.NONE },
                                onToggleProtection = { protectionOn = it; saveLinks(protectionValue = it) },
                                onSync = { overlay = Overlay.SYNC },
                                onFilterStore = { overlay = Overlay.FILTER_STORE },
                                onClearSiteData = { host -> clearSiteData(host) },
                                onToggleAllowHost = { rawHost ->
                                    // Per-site protection pause for the
                                    // current site, and removal of an
                                    // existing allow exception. There is
                                    // no way to create an exception from
                                    // a blocked navigation (14.1). Phase
                                    // 16.03: only a valid full host can
                                    // become an exception, never a TLD
                                    // or public suffix.
                                    val host = normalizeAllowHost(rawHost)
                                    if (host == null) {
                                        statusLine = if (arabic) {
                                            "ما ينفعش استثناء حماية لنطاق عام زي ده."
                                        } else {
                                            "A protection exception cannot cover a public suffix."
                                        }
                                        return@ShieldSheet
                                    }
                                    val next = if (host in allowHosts) allowHosts - host else allowHosts + host
                                    allowHosts = next
                                    saveAllowHosts(next)
                                    rebuildFilter(exceptions = next)
                                    if (currentUrl.startsWith("http")) {
                                        overlay = Overlay.NONE
                                        blockedCounts = BlockCounts()
                                        webViews[activeTabId]?.reload()
                                    }
                                },
                            )
                            Overlay.FILTER_STORE -> FilterStoreSheet(
                                arabic = arabic,
                                activeIds = computeActiveStoreIds(),
                                installedIds = installedListIds,
                                entries = installedEntries,
                                updatedAt = updatedAtById,
                                downloading = downloadingLists,
                                errors = listErrors,
                                message = filterStoreMessage,
                                onClose = { overlay = Overlay.NONE },
                                onToggleList = { def, on -> toggleStoreList(def, on) },
                                onSelectTier = { def ->
                                    if (def.id in installedListIds) selectTier(def)
                                    else downloadStoreList(def, activateAfter = true)
                                },
                                onDownload = { def ->
                                    downloadStoreList(
                                        def,
                                        activateAfter = def.id !in installedListIds,
                                    )
                                },
                                onRemove = { def -> removeStoreList(def) },
                                popupBlockerOn = popupBlockerOn,
                                popupsBlockedCount = popupsBlockedCount,
                                onPopupBlockerChange = { setPopupBlocker(it) },
                            )
                        }
                        if (showOnboarding) {
                            OnboardingSheet(
                                arabic = arabic,
                                protectionOn = protectionOn,
                                historyRetentionDays = historyRetentionDays,
                                onLanguageChange = { next ->
                                    arabic = next
                                    saveLinks(arabicValue = next)
                                },
                                onFinish = { applyOnboarding(it) },
                                initialThemeId = activeStoreThemeId,
                            )
                        }
                        if (layout == WindowLayout.COMPACT_BOTTOM_BAR) {
                            ToolbarRow(
                                arabic = arabic,
                                activeTab = activeTab,
                                blockedCount = blockedCount,
                                danger = isOpaqueTabUrl(currentUrl) ||
                                    hostOfUrl(currentUrl) in sessionDangerHosts ||
                                    (warning?.tabId == activeTabId && warning?.kind == WarningKind.SAFE_BROWSING),
                                primary = Color(tokens.primaryArgb),
                                onNavigate = { url -> navigateTo(url) },
                                onShield = { overlay = Overlay.SHIELD },
                                onMenu = { overlay = Overlay.MENU },
                                tabCount = tabs.size,
                                onTabs = { openTabSwitcher() },
                                onHistory = { libraryTab = 1; overlay = Overlay.LIBRARY },
                                focusRequester = omniboxFocusRequester,
                                suggestionProvider = { query ->
                                    omniboxSuggestions(query, bookmarks, history, tabs)
                                },
                                onSuggestion = { suggestion ->
                                    if (suggestion.kind == SuggestionKind.TAB) {
                                        selectTab(suggestion.tabId)
                                    } else {
                                        navigateTo(suggestion.url, suggestion.title)
                                    }
                                },
                                suggestionsAbove = true,
                            )
                            PhoneTabBar(
                                tabs = tabs,
                                activeTabId = activeTabId,
                                arabic = arabic,
                                onSelect = { selectTab(it) },
                                onNewTab = { newTab() },
                                onCloseTab = { closeTab(it) },
                            )
                        }
                    }
                    // Phase 16.02: the menu is a true overlay above
                    // the whole chrome+page (not a Column child), so
                    // its transparent layer leaves page colours
                    // untouched and it anchors below the tablet
                    // chrome / above the phone chrome.
                    if (overlay == Overlay.MENU) {
                        MenuSheet(
                        arabic = arabic,
                        bookmarked = bookmarks.any { it.url == activeTab.url },
                        onClose = { overlay = Overlay.NONE },
                            tablet = layout == WindowLayout.TABLET_TOP_TWO_ROW,
                            onHome = {
                                openUrl(HOME_URL, if (arabic) "الرئيسية" else "Home")
                            },
                        onNewTab = { newTab() },
                        onBookmark = {
                            if (activeTab.url.startsWith("http")) {
                                toggleBookmark(
                                    bookmarks,
                                    LinkItem(
                                        activeTab.title,
                                        stripTrackingParameters(activeTab.url),
                                    ),
                                )
                                saveLinks()
                            }
                            overlay = Overlay.NONE
                        },
                        onShare = {
                            if (activeTab.url.startsWith("http")) {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, activeTab.title)
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        stripTrackingParameters(activeTab.url),
                                    )
                                }
                                context.startActivity(Intent.createChooser(intent, null))
                            }
                            overlay = Overlay.NONE
                        },
                        onLibrary = { libraryTab = it; overlay = Overlay.LIBRARY },
                        onShield = { overlay = Overlay.SHIELD },
                        onSync = { overlay = Overlay.SYNC },
                        onSettings = { overlay = Overlay.SETTINGS },
                        onFilterStore = { overlay = Overlay.FILTER_STORE },
                        onTabs = { openTabSwitcher() },
                        onDownloads = { libraryTab = 2; overlay = Overlay.LIBRARY },
                        onFind = {
                            if (currentUrl.startsWith("http")) overlay = Overlay.FIND
                            else {
                                statusLine = if (arabic) "افتح صفحة الأول عشان تبحث جواها."
                                else "Open a page first to search inside it."
                                overlay = Overlay.NONE
                            }
                        },
                        onReload = {
                            webViews[activeTab.id]?.reload(); overlay = Overlay.NONE
                        },
                        desktopMode = desktopMode,
                        onToggleDesktop = {
                            val next = !desktopMode; desktopMode = next
                            prefs.edit().putBoolean("desktop_mode", next).apply()
                            applyPageSettings(next, textZoom, reload = true)
                            overlay = Overlay.NONE
                        },
                        textZoom = textZoom,
                        onZoom = { delta ->
                            val next = stepTextZoom(textZoom, delta); textZoom = next
                            prefs.edit().putInt("text_zoom", next).apply()
                            applyPageSettings(desktopMode, next, reload = false)
                        },
                    )
                    }
                    if (overlay == Overlay.THEME_STORE) {
                        ThemeStoreScreen(
                            arabic = arabic,
                            themes = storeThemes,
                            previews = storePreviews,
                            activeThemeId = activeStoreThemeId,
                            catalogLoading = themeCatalogLoading,
                            catalogError = themeCatalogError,
                            downloadingThemeId = downloadingThemeId,
                            downloadProgress = themeDownloadProgress,
                            message = themeStoreMessage,
                            onClose = { overlay = Overlay.SETTINGS },
                            onRetryCatalog = { loadThemeCatalog() },
                            onApply = { applyStoreTheme(it) },
                            onRemoveActive = { removeStoreTheme() },
                        )
                    }
                    fullscreenView?.let { customView ->
                        FullscreenVideoLayer(
                            arabic = arabic,
                            customView = customView,
                            onExit = { exitFullscreen() },
                        )
                    }
                    pendingExternalApp?.let { pending ->
                        ExternalAppDialog(
                            arabic = arabic,
                            destinationText = pending.destinationText,
                            url = pending.url,
                            detailText = pending.detailText,
                            onCancel = { pendingExternalApp = null },
                            onOpen = { openPendingExternalApp() },
                        )
                    }
                    pendingSyncApproval?.let { pending ->
                        SyncSecurityApprovalDialog(
                            arabic = arabic,
                            changeLines = syncSecurityChangeLines(
                                pending.preview, arabic,
                            ),
                            onCancel = { cancelPendingSync() },
                            onConfirm = { approvePendingSync() },
                        )
                    }
                    pendingDownload?.let { pending ->
                        val assessment = pending.assessment
                        DownloadConfirmationDialog(
                            arabic = arabic,
                            scheme = assessment.scheme ?: "",
                            host = assessment.host ?: "",
                            fileName = assessment.fileName,
                            mimeType = assessment.mimeType,
                            sizeText = if (assessment.contentLength > 0) {
                                formatBytes(assessment.contentLength)
                            } else if (arabic) {
                                "غير معروف"
                            } else {
                                "unknown"
                            },
                            warningLines = downloadWarningLines(assessment),
                            chosenLocation = pending.destUri.isNotBlank(),
                            onChooseLocation = {
                                runCatching {
                                    downloadDestLauncher.launch(
                                        assessment.fileName,
                                    )
                                }.onFailure {
                                    statusLine = if (arabic) {
                                        "ما قدرناش نفتح اختيار المكان؛ هيتحفظ في التنزيلات."
                                    } else {
                                        "Could not open the location picker; it will save to Downloads."
                                    }
                                }
                            },
                            onCancel = { cancelPendingDownload() },
                            onConfirm = { confirmPendingDownload() },
                        )
                    }
                    pendingHttpsFallback?.let { pending ->
                        HttpsFallbackDialog(
                            arabic = arabic,
                            host = pending.host,
                            onCancel = { pendingHttpsFallback = null },
                            onOpenHttp = { openHttpsFallbackHttp() },
                        )
                    }
                    pendingPermissionPrompt?.let { pending ->
                        SitePermissionDialog(
                            arabic = arabic,
                            origin = pending.origin,
                            permissions = pending.undecided,
                            onChoice = { resolvePermissionPrompt(it) },
                            onDismiss = { resolvePermissionPrompt(null) },
                        )
                    }
                    pendingJsDialog?.let { pending ->
                        JsDialog(
                            arabic = arabic,
                            origin = pending.origin,
                            kind = pending.kind,
                            message = pending.message,
                            defaultValue = pending.defaultValue,
                            onResult = { confirmed, text ->
                                resolveJsDialog(confirmed, text)
                            },
                        )
                    }
                    val back = backAction(
                        overlayOpen = overlay != Overlay.NONE,
                        url = currentUrl,
                        canGoBack = webViews[activeTab.id]?.canGoBack() == true,
                        tabCount = tabs.size,
                    )
                    val visibleWarning = warning?.takeIf { it.tabId == activeTabId }
                    BackHandler(
                        enabled = fullscreenView != null ||
                            pendingSyncApproval != null ||
                            pendingDownload != null ||
                            pendingExternalApp != null ||
                            pendingHttpsFallback != null ||
                            visibleWarning != null || back != BackAction.EXIT,
                    ) {
                        if (pendingSyncApproval != null) {
                            // Back = cancel: nothing from the bundle.
                            cancelPendingSync()
                        } else if (pendingDownload != null) {
                            cancelPendingDownload()
                        } else if (pendingExternalApp != null) {
                            // Back = cancel: nothing opens, page stays.
                            pendingExternalApp = null
                        } else if (pendingHttpsFallback != null) {
                            pendingHttpsFallback = null
                        } else if (fullscreenView != null) {
                            // Back exits fullscreen before any page back.
                            exitFullscreen()
                        } else if (visibleWarning != null) {
                            dismissWarningToSafety(visibleWarning)
                        } else when (back) {
                            BackAction.CLOSE_OVERLAY -> overlay =
                                if (overlay == Overlay.THEME_STORE) Overlay.SETTINGS else Overlay.NONE
                            BackAction.PAGE_BACK -> webViews[activeTab.id]?.goBack()
                            BackAction.GO_HOME -> openUrl(HOME_URL, if (arabic) "الرئيسية" else "Home")
                            BackAction.CLOSE_TAB -> closeTab(activeTab.id)
                            BackAction.EXIT -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ToolbarRow(
    arabic: Boolean,
    activeTab: TabState,
    blockedCount: Int,
    primary: Color,
    danger: Boolean = false,
    onNavigate: (String) -> Unit,
    onShield: () -> Unit,
    onMenu: () -> Unit,
    tabCount: Int = 1,
    onTabs: () -> Unit = {},
    onHistory: () -> Unit = {},
    // Phase 14 local-only suggestions: the provider reads the user's
    // own bookmarks/history/open tabs on this device. Typed text is
    // never sent anywhere until the user submits a search.
    suggestionProvider: (String) -> List<OmniboxSuggestion> = { emptyList() },
    onSuggestion: (OmniboxSuggestion) -> Unit = {},
    suggestionsAbove: Boolean = false,
    focusRequester: FocusRequester? = null,
) {
    var text by remember(activeTab.id, activeTab.url, arabic) {
        mutableStateOf(displayAddressForTab(activeTab.url, arabic))
    }
    var edited by remember(activeTab.id, activeTab.url) { mutableStateOf(false) }
    var dismissedQuery by remember(activeTab.id) { mutableStateOf<String?>(null) }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val suggestions = if (!edited || text.isBlank() || dismissedQuery == text ||
        text == displayAddressForTab(activeTab.url, arabic)
    ) {
        emptyList()
    } else {
        suggestionProvider(text)
    }
    Column(modifier = Modifier.fillMaxWidth().background(primary)) {
    if (suggestionsAbove && suggestions.isNotEmpty()) {
        OmniboxSuggestionsList(
            arabic = arabic,
            suggestions = suggestions,
            onPick = { suggestion ->
                dismissedQuery = text
                keyboardController?.hide()
                focusManager.clearFocus()
                onSuggestion(suggestion)
            },
            onDismiss = { dismissedQuery = text },
        )
    }
    Row(
        // Phase 16.02 slim toolbar: exactly 52dp tall on phone and
        // tablet; the address bar itself is 40dp and every button
        // keeps a full 48dp touch area inside the row.
        modifier = Modifier.testTag("phase1602-toolbar")
            .fillMaxWidth().height(PHASE1602_TOOLBAR_DP.dp)
            .background(primary).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Phase 16.02: the simple-clock History button is FIXED in
        // this spot on the home screen and on every web page; it
        // never turns into PG/ش, and a tap always opens History.
        // Returning home moved to the Home row at the top of the
        // menu (owner-approved preview).
        Box(
            modifier = Modifier.testTag("phase1602-history-button")
                .size(PHASE1602_TOUCH_DP.dp).clip(CircleShape)
                .semantics {
                    contentDescription = if (arabic) "السجل" else "History"
                }
                .clickable { onHistory() },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier.size(PHASE1602_HISTORY_VISUAL_DP.dp)
                    .clip(CircleShape).background(Color(0xFFE8B33D)),
                contentAlignment = Alignment.Center,
            ) {
                HistoryClockIcon(
                    color = Color(0xFF17302E),
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        // Phase 16.02: the address bar itself is exactly 40dp.
        // Material3 OutlinedTextField cannot go below its 56dp
        // minimum without clipping the text (verified in the
        // golden screenshot), so the slim bar is a BasicTextField
        // with the same colours, placeholder, keyboard action and
        // local-suggestion behaviour as before.
        val omniboxInteraction = remember {
            androidx.compose.foundation.interaction
                .MutableInteractionSource()
        }
        val omniboxFocused by omniboxInteraction
            .collectIsFocusedAsState()
        BasicTextField(
            value = text,
            onValueChange = { text = it; edited = true },
            modifier = Modifier.weight(1f)
                .height(PHASE1602_OMNIBOX_DP.dp)
                .testTag("phase1602-omnibox")
                .then(
                    if (focusRequester != null) {
                        Modifier.focusRequester(focusRequester)
                    } else Modifier,
                )
                .semantics {
                    contentDescription = if (arabic) {
                        "شريط العنوان والبحث في Google"
                    } else {
                        "Address bar and Google search"
                    }
                },
            singleLine = true,
            textStyle = TextStyle(
                fontSize = 14.sp,
                color = if (danger) Color(0xFF7F1D1D)
                else Color(0xFF17302E),
            ),
            cursorBrush = SolidColor(
                if (danger) Color(0xFFB3261E) else Color(0xFF06424A),
            ),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Go,
            ),
            keyboardActions = KeyboardActions(onGo = {
                // The opaque identity label is display-only; pressing
                // Go without editing must not search for the label.
                if (!edited && isOpaqueTabUrl(activeTab.url)) {
                    keyboardController?.hide()
                    focusManager.clearFocus()
                    return@KeyboardActions
                }
                val target = parseOmnibox(text, arabic)
                keyboardController?.hide()
                focusManager.clearFocus()
                onNavigate(target)
            }),
            interactionSource = omniboxInteraction,
            decorationBox = { innerTextField ->
                Box(
                    modifier = Modifier.fillMaxSize()
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (danger) Color(0xFFFDECEA)
                            else Color(0xFFFFF1CF),
                        )
                        .border(
                            width = if (omniboxFocused) 2.dp else 1.dp,
                            color = when {
                                danger -> Color(0xFFB3261E)
                                omniboxFocused -> Color(0xFFE8B33D)
                                else -> Color(0xFFEAD9AC)
                            },
                            shape = RoundedCornerShape(50),
                        )
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (text.isEmpty()) {
                        Text(
                            if (arabic) {
                                "ابحث في Google أو اكتب عنوان موقع"
                            } else {
                                "Search Google or type a URL"
                            },
                            fontSize = 14.sp,
                            color = Color(0xFF68766F),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                }
            },
        )
        Box(
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                .background(Color(0x33FFFFFF))
                .semantics { contentDescription = if (arabic) "التبويبات، $tabCount مفتوح" else "Tabs, $tabCount open" }
                .clickable { onTabs() },
            contentAlignment = Alignment.Center,
        ) {
            Text("▦ $tabCount", color = Color(0xFFFFF3D6), fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Box(
            modifier = Modifier.size(48.dp).clip(CircleShape)
                .background(if (danger) Color(0xFFB3261E) else Color.Transparent)
                .semantics { contentDescription = if (arabic) "درع الحماية، اتحجب $blockedCount" else "Protection shield, $blockedCount blocked" }
                .clickable { onShield() },
            contentAlignment = Alignment.Center,
        ) {
            Text("⛨ $blockedCount", color = Color(0xFFFFF3D6), fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Box(
            modifier = Modifier.size(48.dp).clip(CircleShape)
                .semantics { contentDescription = if (arabic) "القائمة" else "Menu" }
                .clickable { onMenu() },
            contentAlignment = Alignment.Center,
        ) {
            Text("⋮", color = Color(0xFFFFF3D6), fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
    }
    if (!suggestionsAbove && suggestions.isNotEmpty()) {
        OmniboxSuggestionsList(
            arabic = arabic,
            suggestions = suggestions,
            onPick = { suggestion ->
                dismissedQuery = text
                keyboardController?.hide()
                focusManager.clearFocus()
                onSuggestion(suggestion)
            },
            onDismiss = { dismissedQuery = text },
        )
    }
    }
}

@Composable
private fun OmniboxSuggestionsList(
    arabic: Boolean,
    suggestions: List<OmniboxSuggestion>,
    onPick: (OmniboxSuggestion) -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFFFFFDF6))
            .padding(vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (arabic) "من علاماتك وسجلك وتبويباتك على الجهاز بس"
                else "From your bookmarks, history and tabs on this device only",
                fontSize = 11.sp, color = Color(0xFF68766F),
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier.size(48.dp).clip(CircleShape)
                    .semantics {
                        contentDescription =
                            if (arabic) "إخفاء الاقتراحات" else "Hide suggestions"
                    }
                    .clickable { onDismiss() },
                contentAlignment = Alignment.Center,
            ) {
                Text("×", fontSize = 20.sp, color = Color(0xFF68766F))
            }
        }
        suggestions.forEach { suggestion ->
            Row(
                modifier = Modifier.fillMaxWidth()
                    .clickable { onPick(suggestion) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    when (suggestion.kind) {
                        SuggestionKind.TAB -> "▦"
                        SuggestionKind.PINNED_BOOKMARK -> "📌"
                        SuggestionKind.BOOKMARK -> "🔖"
                        SuggestionKind.HISTORY -> "🕘"
                    },
                    fontSize = 17.sp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        suggestion.title, fontSize = 14.sp,
                        fontWeight = FontWeight.Bold, color = Color(0xFF17302E),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        suggestion.url, fontSize = 11.sp,
                        color = Color(0xFF68766F),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    when (suggestion.kind) {
                        SuggestionKind.TAB ->
                            if (arabic) "تبويب مفتوح" else "Open tab"
                        SuggestionKind.PINNED_BOOKMARK ->
                            if (arabic) "علامة مثبتة" else "Pinned"
                        SuggestionKind.BOOKMARK ->
                            if (arabic) "علامة" else "Bookmark"
                        SuggestionKind.HISTORY ->
                            if (arabic) "من السجل" else "History"
                    },
                    fontSize = 11.sp, color = Color(0xFF06424A),
                )
            }
        }
    }
}

/**
 * Phase 15 stability warning (old WebView / low storage): a small
 * dismissible card with one action. It never blocks browsing and
 * every button is wired by the caller.
 */
@Composable
internal fun StabilityWarningCard(
    arabic: Boolean,
    text: String,
    primaryLabel: String,
    onPrimary: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .widthIn(max = 560.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFFFFF4D6))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text, fontSize = 13.sp, color = Color(0xFF5C3D00))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onPrimary) { Text(primaryLabel) }
            TextButton(onClick = onDismiss) {
                Text(
                    if (arabic) "إغلاق" else "Dismiss",
                    color = Color(0xFF5C3D00), fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
internal fun PhoneTabBar(
    tabs: List<TabState>,
    activeTabId: Int,
    arabic: Boolean,
    onSelect: (Int) -> Unit,
    onNewTab: () -> Unit,
    onCloseTab: (Int) -> Unit,
) {
    // Phase 16: the strip scrolls sideways instead of squeezing
    // every tab smaller as tabs multiply or the font grows to 200%.
    // Phase 16.02 slim phone chrome: the bar is exactly 44dp
    // (toolbar 52 + tab bar 44 = 96dp), tab chips are 36dp, and
    // each close target stays 48dp wide.
    Row(
        modifier = Modifier.testTag("phase1602-phone-tab-bar")
            .fillMaxWidth().height(PHASE1602_PHONE_TAB_BAR_DP.dp)
            .background(Color(0xFFFFFDF6))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { tab ->
            val selected = tab.id == activeTabId
            Row(
                modifier = Modifier.widthIn(min = 132.dp, max = 190.dp)
                    .height(PHASE1602_TAB_CHIP_DP.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) Color(0xFF06424A) else Color(0xFFF2E3C6))
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.weight(1f)
                        .height(PHASE1602_TAB_CHIP_DP.dp)
                        .semantics(mergeDescendants = true) {
                            contentDescription = when {
                                arabic && selected -> "تبويب ${tab.title}، الحالي"
                                arabic -> "تبويب ${tab.title}"
                                selected -> "Tab ${tab.title}, current"
                                else -> "Tab ${tab.title}"
                            }
                            this.selected = selected
                            role = Role.Tab
                        }
                        .clickable { onSelect(tab.id) }
                        .pointerHoverIcon(PointerIcon.Hand),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        tab.title,
                        color = if (selected) Color(0xFFFFF3D6) else Color(0xFF17302E),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier.width(PHASE1602_TOUCH_DP.dp)
                        .height(PHASE1602_TAB_CHIP_DP.dp).clip(CircleShape)
                        .semantics(mergeDescendants = true) {
                            contentDescription = if (arabic) {
                                "إغلاق تبويب ${tab.title}"
                            } else {
                                "Close tab ${tab.title}"
                            }
                            role = Role.Button
                        }
                        .clickable { onCloseTab(tab.id) }
                        .pointerHoverIcon(PointerIcon.Hand),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "×",
                        color = if (selected) Color(0xFFFFF3D6) else Color(0xFF68766F),
                        fontSize = 16.sp,
                    )
                }
            }
        }
        Box(
            modifier = Modifier.height(PHASE1602_TAB_CHIP_DP.dp)
                .clip(RoundedCornerShape(12.dp))
                .semantics(mergeDescendants = true) {
                    contentDescription =
                        if (arabic) "تبويب جديد" else "New tab"
                    role = Role.Button
                }
                .clickable { onNewTab() }
                .pointerHoverIcon(PointerIcon.Hand)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (arabic) "+ جديد" else "+ New",
                color = Color(0xFF06424A), fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
internal fun TabletTabStrip(
    tabs: List<TabState>,
    activeTabId: Int,
    primary: Color,
    onSelect: (Int) -> Unit,
    onNewTab: () -> Unit,
    onCloseTab: (Int) -> Unit,
    arabic: Boolean = true,
) {
    // Chosen tablet option A: top tab strip, compact chips, smaller
    // titles. Phase 16: the strip scrolls sideways (many tabs, split
    // screen, 200% font) instead of overflowing, mouse hover shows a
    // hand, and every close target is 48dp wide with a bilingual
    // screen-reader label. Phase 16.02 slim tablet chrome: the
    // strip is exactly 40dp (tab strip 40 + toolbar 52 = 92dp) and
    // tab chips are 36dp, as in the owner-approved preview.
    Row(
        modifier = Modifier.testTag("phase1602-tablet-tab-strip")
            .fillMaxWidth().height(PHASE1602_TABLET_TAB_STRIP_DP.dp)
            .background(Color(0xFFEFE0BC))
            .horizontalScroll(rememberScrollState())
            .padding(start = 10.dp, end = 10.dp, top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        tabs.forEach { tab ->
            val selected = tab.id == activeTabId
            Row(
                modifier = Modifier.widthIn(min = 132.dp, max = 210.dp)
                    .height(PHASE1602_TAB_CHIP_DP.dp)
                    .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                    .background(if (selected) Color(0xFFFFFDF6) else Color(0xFFE3D2A4))
                    .padding(start = 12.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.weight(1f).height(PHASE1602_TAB_CHIP_DP.dp)
                        .semantics(mergeDescendants = true) {
                            contentDescription = when {
                                arabic && selected -> "تبويب ${tab.title}، الحالي"
                                arabic -> "تبويب ${tab.title}"
                                selected -> "Tab ${tab.title}, current"
                                else -> "Tab ${tab.title}"
                            }
                            this.selected = selected
                            role = Role.Tab
                        }
                        .clickable { onSelect(tab.id) }
                        .pointerHoverIcon(PointerIcon.Hand),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        tab.title,
                        fontSize = 11.sp, // compact smaller tab titles (owner decision)
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = Color(0xFF17302E),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier.width(PHASE1602_TOUCH_DP.dp)
                        .height(PHASE1602_TAB_CHIP_DP.dp).clip(CircleShape)
                        .semantics(mergeDescendants = true) {
                            contentDescription = if (arabic) {
                                "إغلاق تبويب ${tab.title}"
                            } else {
                                "Close tab ${tab.title}"
                            }
                            role = Role.Button
                        }
                        .clickable { onCloseTab(tab.id) }
                        .pointerHoverIcon(PointerIcon.Hand),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("×", fontSize = 16.sp, color = Color(0xFF68766F))
                }
            }
        }
        Box(
            modifier = Modifier.width(PHASE1602_TOUCH_DP.dp)
                .height(PHASE1602_TAB_CHIP_DP.dp)
                .clip(CircleShape)
                .semantics(mergeDescendants = true) {
                    contentDescription =
                        if (arabic) "تبويب جديد" else "New tab"
                    role = Role.Button
                }
                .clickable { onNewTab() }
                .pointerHoverIcon(PointerIcon.Hand),
            contentAlignment = Alignment.Center,
        ) { Text("+", color = primary, fontSize = 20.sp) }
    }
}


@Composable
internal fun Sheet(
    title: String,
    onClose: () -> Unit,
    arabic: Boolean = true,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(Color(0x66000000)).clickable { onClose() },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                .heightIn(max = 760.dp)
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .background(Color(0xFFFFF6DF))
                // Consume taps on the sheet itself (phase 16): only
                // the scrim, the close button, or Back closes it, so
                // a 200%-font scroll or a mouse click inside never
                // dismisses by accident.
                .clickable(
                    interactionSource = remember {
                        androidx.compose.foundation.interaction
                            .MutableInteractionSource()
                    },
                    indication = null,
                ) {}
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFF073B3A), modifier = Modifier.weight(1f))
                TextButton(
                    onClick = onClose,
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .semantics {
                            contentDescription =
                                if (arabic) "إغلاق" else "Close"
                        },
                ) { Text("×", fontSize = 22.sp) }
            }
            content()
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun MenuRow(
    icon: String,
    label: String,
    slim: Boolean = false,
    onClick: () -> Unit,
) {
    // One screen-reader stop per row (phase 16): the merged node
    // carries the label and button role, the icon glyph is not read
    // out on its own. Font size is the same slim or card (15sp) —
    // the approved menu change is width only.
    Row(
        modifier = Modifier.fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(
                if (slim) Modifier
                else Modifier.clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFFFFFDF6)),
            )
            .semantics(mergeDescendants = true) {
                contentDescription = label
                role = Role.Button
            }
            .clickable { onClick() }
            .pointerHoverIcon(PointerIcon.Hand)
            .padding(
                horizontal = if (slim) 16.dp else 14.dp,
                vertical = if (slim) 10.dp else 14.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            icon,
            fontSize = 19.sp,
            modifier = Modifier.widthIn(min = 28.dp),
        )
        Text(label, fontSize = PHASE16_MENU_LABEL_SP.sp, color = Color(0xFF17302E))
    }
}

@Composable
internal fun HomeScreen(
    themeBitmap: Bitmap? = null,
    arabic: Boolean,
    // Kept in the signature for callers/tests; the empty-home rule
    // below deliberately renders none of this data. Bookmarks,
    // history and downloads stay fully available from the menu and
    // library, and no data is deleted or changed by hiding them
    // from home.
    protectionOn: Boolean = true,
    bookmarks: List<LinkItem> = emptyList(),
    onOpen: (LinkItem) -> Unit = {},
    onLibrary: (Int) -> Unit = {},
    onSync: () -> Unit = {},
    onSettings: () -> Unit = {},
    filterSummary: String = "",
    onFilterStore: () -> Unit = {},
    onTabs: () -> Unit = {},
    onDownloads: () -> Unit = {},
    background: Color = Color(0xFFFFF6DF),
) {
    // Owner rule (2026-12-25, replacing the theme-only rule): the
    // home screen is empty and clean ALWAYS, with or without an
    // image theme. No heading, no shortcuts, no protection banner,
    // no Quick access, no text or cards over the background — only
    // the background itself (theme image when one is active and
    // decoded, otherwise the plain design background), the tab
    // strip and the search bar around it, and the simple-clock
    // History button in the toolbar. This also fixes the reported
    // tablet defect by construction: the old code keyed the empty
    // home (and the History button) on the theme bitmap having
    // decoded, so a theme whose tablet image was missing or failed
    // to decode silently brought back the full home and the gold
    // button. Nothing here depends on the bitmap any more.
    if (themeBitmap != null) {
        Image(
            bitmap = themeBitmap.asImageBitmap(),
            contentDescription = if (arabic) "خلفية الثيم" else "Theme background",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
    } else {
        Box(
            modifier = Modifier.fillMaxSize().background(background)
                .semantics {
                    contentDescription = if (arabic) {
                        "الشاشة الرئيسية"
                    } else {
                        "Home screen"
                    }
                },
        )
    }
}

@Composable
internal fun TabSwitcherSheet(
    arabic: Boolean,
    tabs: List<TabState>,
    activeTabId: Int,
    recentlyClosed: List<LinkItem>,
    onClose: () -> Unit,
    onSelect: (Int) -> Unit,
    onCloseTab: (Int) -> Unit,
    onNewTab: () -> Unit,
    onCloseAll: () -> Unit,
    onRestore: (LinkItem) -> Unit,
    onDeleteClosed: (LinkItem) -> Unit,
    thumbnails: Map<Int, Bitmap> = emptyMap(),
    favicons: Map<Int, Bitmap> = emptyMap(),
    nowMillis: Long = System.currentTimeMillis(),
) {
    var query by remember { mutableStateOf("") }
    var confirmCloseAll by remember { mutableStateOf(false) }
    var showInactive by remember { mutableStateOf(false) }
    val shown = searchTabs(tabs, query)
    // Inactive tabs (untouched 14+ days) are only grouped, never
    // closed or deleted; tapping one opens it and it leaves the
    // group. Searching shows matches from both groups.
    val (current, inactive) = partitionTabs(shown, activeTabId, nowMillis)
    Sheet(
        (if (arabic) "التبويبات" else "Tabs") + " · ${tabs.size}",
        onClose,
        arabic,
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(50),
            placeholder = {
                Text(if (arabic) "ابحث في التبويبات المفتوحة" else "Search open tabs")
            },
        )
        if (shown.isEmpty()) {
            Text(
                if (arabic) "مفيش تبويب مطابق لبحثك." else "No open tab matches your search.",
                color = Color(0xFF68766F),
            )
        }
        current.chunked(2).forEach { rowTabs ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                rowTabs.forEach { tab ->
                    TabCard(
                        arabic = arabic,
                        tab = tab,
                        selected = tab.id == activeTabId,
                        thumbnail = thumbnails[tab.id],
                        favicon = favicons[tab.id],
                        modifier = Modifier.weight(1f),
                        onSelect = { onSelect(tab.id) },
                        onCloseTab = { onCloseTab(tab.id) },
                    )
                }
                if (rowTabs.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (inactive.isNotEmpty()) {
            val expanded = showInactive || query.isNotBlank()
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFFF2E3C6))
                    .clickable { showInactive = !showInactive }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (arabic) {
                        "💤 خاملة من 14 يوم أو أكتر · ${inactive.size}"
                    } else {
                        "💤 Inactive for 14+ days · ${inactive.size}"
                    },
                    fontWeight = FontWeight.Bold, color = Color(0xFF073B3A),
                    modifier = Modifier.weight(1f),
                )
                Text(if (expanded) "▾" else "▸", fontSize = 18.sp, color = Color(0xFF073B3A))
            }
            if (expanded) {
                Text(
                    if (arabic) {
                        "الخاملة مش مقفولة ولا محذوفة، دوس على أي واحدة تفتح وترجع فوق."
                    } else {
                        "Inactive tabs are not closed or deleted; tap one to open it again."
                    },
                    fontSize = 12.sp, color = Color(0xFF68766F),
                )
                inactive.chunked(2).forEach { rowTabs ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        rowTabs.forEach { tab ->
                            TabCard(
                                arabic = arabic,
                                tab = tab,
                                selected = false,
                                thumbnail = thumbnails[tab.id],
                                favicon = favicons[tab.id],
                                modifier = Modifier.weight(1f),
                                onSelect = { onSelect(tab.id) },
                                onCloseTab = { onCloseTab(tab.id) },
                            )
                        }
                        if (rowTabs.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        Button(
            onClick = onNewTab,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(if (arabic) "+ تبويب جديد" else "+ New tab")
        }
        if (tabs.size > 1) {
            if (!confirmCloseAll) {
                TextButton(
                    onClick = { confirmCloseAll = true },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        if (arabic) "إغلاق كل التبويبات (${tabs.size})"
                        else "Close all tabs (${tabs.size})",
                        color = Color(0xFF8C1D18),
                    )
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onCloseAll,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(if (arabic) "أيوه، اقفل الكل" else "Yes, close all")
                    }
                    TextButton(
                        onClick = { confirmCloseAll = false },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(if (arabic) "إلغاء" else "Cancel")
                    }
                }
                Text(
                    if (arabic) "اللي اتقفل هتلاقيه في المغلقة حديثًا تحت."
                    else "Closed tabs stay under Recently closed below.",
                    fontSize = 12.sp, color = Color(0xFF68766F),
                )
            }
        }
        if (recentlyClosed.isNotEmpty()) {
            Text(
                if (arabic) "المغلقة حديثًا" else "Recently closed",
                fontWeight = FontWeight.Bold, color = Color(0xFF073B3A),
            )
            recentlyClosed.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFFFFFDF6)).clickable { onRestore(item) }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 13.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.title, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(item.url, fontSize = 11.sp, color = Color(0xFF68766F), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(
                        onClick = { onDeleteClosed(item) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(if (arabic) "حذف" else "Delete", color = Color(0xFF8C1D18))
                    }
                }
            }
        }
    }
}

@Composable
private fun TabCard(
    arabic: Boolean,
    tab: TabState,
    selected: Boolean,
    thumbnail: Bitmap?,
    favicon: Bitmap?,
    modifier: Modifier = Modifier,
    onSelect: () -> Unit,
    onCloseTab: () -> Unit,
) {
    Column(
        modifier = modifier.clip(RoundedCornerShape(18.dp))
            .background(if (selected) Color(0xFFEAF2EC) else Color(0xFFFFFDF6))
            .clickable { onSelect() }.padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Real page thumbnail captured on this device only; internal
        // pages and capture failures fall back to a clean placeholder.
        if (thumbnail != null && tab.url != HOME_URL) {
            Image(
                bitmap = thumbnail.asImageBitmap(),
                contentDescription = if (arabic) {
                    "صورة مصغرة لتبويب ${tab.title}"
                } else {
                    "Thumbnail of tab ${tab.title}"
                },
                modifier = Modifier.fillMaxWidth().height(92.dp)
                    .clip(RoundedCornerShape(12.dp)),
                contentScale = ContentScale.Crop,
            )
        } else {
            Box(
                modifier = Modifier.fillMaxWidth().height(92.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFFFF1CF)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (tab.url == HOME_URL) "👻" else "🌐",
                    fontSize = 34.sp,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (favicon != null && tab.url != HOME_URL) {
                Image(
                    bitmap = favicon.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Text(
                    if (tab.url == HOME_URL) "👻" else "🌐",
                    fontSize = 18.sp,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                tab.title, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier.size(48.dp).clip(CircleShape)
                    .semantics {
                        contentDescription =
                            if (arabic) "إغلاق تبويب ${tab.title}"
                            else "Close tab ${tab.title}"
                    }
                    .clickable { onCloseTab() },
                contentAlignment = Alignment.Center,
            ) { Text("×", fontSize = 20.sp, color = Color(0xFF8C1D18)) }
        }
        Text(
            if (tab.url == HOME_URL) {
                if (arabic) "الرئيسية" else "Home"
            } else tab.url,
            fontSize = 11.sp, color = Color(0xFF68766F),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (selected) {
            Text(
                if (arabic) "● الحالي" else "● Current",
                fontSize = 12.sp, fontWeight = FontWeight.Bold,
                color = Color(0xFF06424A),
            )
        }
    }
}


@Composable
internal fun FindSheet(
    arabic: Boolean,
    onClose: () -> Unit,
    onSearch: (String) -> Unit,
    onNext: (Boolean) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    Sheet(if (arabic) "بحث داخل الصفحة" else "Find in page", onClose, arabic) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it; onSearch(it) },
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = if (arabic) {
                    "كلمة البحث داخل الصفحة"
                } else {
                    "Word to find in page"
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(50),
            placeholder = { Text(if (arabic) "اكتب كلمة للبحث عنها" else "Type a word to find") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onNext(true) }),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onNext(false) }, modifier = Modifier.weight(1f)) {
                Text(if (arabic) "السابق ↑" else "Previous ↑")
            }
            Button(onClick = { onNext(true) }, modifier = Modifier.weight(1f)) {
                Text(if (arabic) "التالي ↓" else "Next ↓")
            }
        }
        Text(
            if (arabic) "النتيجة بتتظلل في الصفحة نفسها، والإغلاق بيمسح التظليل."
            else "Matches highlight in the page itself; closing clears the highlight.",
            fontSize = 12.sp, color = Color(0xFF68766F),
        )
    }
}

@Composable
internal fun MenuSheet(
    arabic: Boolean,
    bookmarked: Boolean,
    onClose: () -> Unit,
    tablet: Boolean = false,
    onHome: () -> Unit = {},
    onNewTab: () -> Unit,
    onBookmark: () -> Unit,
    onShare: () -> Unit,
    onLibrary: (Int) -> Unit,
    onShield: () -> Unit,
    onSync: () -> Unit,
    onSettings: () -> Unit,
    onFilterStore: () -> Unit = {},
    onTabs: () -> Unit = {},
    onDownloads: () -> Unit = {},
    onFind: () -> Unit = {},
    onReload: () -> Unit = {},
    desktopMode: Boolean = false,
    onToggleDesktop: () -> Unit = {},
    textZoom: Int = 100,
    onZoom: (Int) -> Unit = {},
) {
    // Approved slim menu (owner design 1, phase 16), slimmed again
    // in 16.02 per the owner-approved preview: tablet stays 252dp
    // wide with the font unchanged; phone is 224dp wide and at most
    // 58% of the screen tall with the rest scrolling inside. It
    // drops from the menu-button side (TopEnd/BottomEnd follow
    // layout direction, so it tracks the button in Arabic RTL and
    // English): below the 92dp tablet chrome, above the 96dp phone
    // chrome. The layer behind it is FULLY TRANSPARENT — the old
    // 20%-black layer (0x33000000) greyed the whole page — an
    // outside tap still closes it, and the menu carries shadow only,
    // so page colours never change.
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize()
            .background(Color(PHASE1602_MENU_SCRIM_ARGB))
            .testTag("phase1602-menu-scrim")
            .clickable(
                interactionSource = remember {
                    androidx.compose.foundation.interaction
                        .MutableInteractionSource()
                },
                indication = null,
            ) { onClose() },
    ) {
        // maxHeight here is the full screen, so the phone cap is a
        // true 58% of the screen (not of the padded area).
        val menuMaxHeight = if (tablet) {
            minOf(640.dp, (maxHeight - PHASE1602_TABLET_CHROME_DP.dp - 12.dp)
                .coerceAtLeast(120.dp))
        } else {
            maxHeight * PHASE1602_PHONE_MENU_MAX_HEIGHT_FRACTION
        }
        Box(
            modifier = Modifier.fillMaxSize().padding(
                top = if (tablet) {
                    (PHASE1602_TABLET_CHROME_DP + 6).dp
                } else 6.dp,
                start = 8.dp,
                end = 8.dp,
                bottom = if (tablet) 6.dp else {
                    (PHASE1602_PHONE_CHROME_DP + 6).dp
                },
            ),
            contentAlignment = if (tablet) {
                Alignment.TopEnd
            } else {
                Alignment.BottomEnd
            },
        ) {
        Column(
            modifier = Modifier.testTag("phase16-slim-menu")
                .width(phase1602MenuWidthDp(tablet).dp)
                .heightIn(max = menuMaxHeight)
                .shadow(12.dp, RoundedCornerShape(18.dp))
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFFFFF6DF))
                .clickable(
                    interactionSource = remember {
                        androidx.compose.foundation.interaction
                            .MutableInteractionSource()
                    },
                    indication = null,
                ) {}
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp)
                .semantics {
                    contentDescription =
                        if (arabic) "قائمة المتصفح" else "Browser menu"
                },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (arabic) "👻 الشبح الفرعوني" else "👻 Pharaoh Ghost",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF06424A),
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onClose,
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .semantics {
                            contentDescription =
                                if (arabic) "إغلاق القائمة" else "Close menu"
                        },
                ) { Text("×", fontSize = 22.sp, color = Color(0xFF06424A)) }
            }
            Box(
                Modifier.fillMaxWidth().height(2.dp)
                    .background(Color(0xFFE8B33D)),
            )
            // Phase 16.02: Home is the first row, so returning home
            // is never lost now that the toolbar clock no longer
            // turns into PG/ش on web pages.
            MenuRow("⌂", if (arabic) "الرئيسية" else "Home", slim = true, onClick = onHome)
            MenuRow("＋", if (arabic) "تبويب جديد" else "New tab", slim = true, onClick = onNewTab)
            MenuRow("🔖", when {
                arabic && bookmarked -> "إزالة العلامة"
                arabic -> "أضف علامة"
                bookmarked -> "Remove bookmark"
                else -> "Add bookmark"
            }, slim = true, onClick = onBookmark)
            MenuRow("↗", if (arabic) "مشاركة الرابط" else "Share link", slim = true, onClick = onShare)
            MenuRow("▦", if (arabic) "التبويبات" else "Tabs", slim = true, onClick = onTabs)
            MenuRow("⬇", if (arabic) "التنزيلات" else "Downloads", slim = true, onClick = onDownloads)
            MenuRow("🔎", if (arabic) "بحث داخل الصفحة" else "Find in page", slim = true, onClick = onFind)
            MenuRow("↻", if (arabic) "إعادة تحميل الصفحة" else "Reload page", slim = true, onClick = onReload)
            MenuRow(
                "🖥",
                when {
                    arabic && desktopMode -> "وضع سطح المكتب: شغال · اضغط للإيقاف"
                    arabic -> "وضع سطح المكتب: مقفول · اضغط للتشغيل"
                    desktopMode -> "Desktop site: on · tap to turn off"
                    else -> "Desktop site: off · tap to turn on"
                },
                slim = true,
                onClick = onToggleDesktop,
            )
            Row(
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (arabic) "حجم نص الصفحة: $textZoom٪" else "Page text size: $textZoom%",
                    fontSize = 15.sp, color = Color(0xFF17302E),
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { onZoom(-25) },
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .semantics {
                            contentDescription = if (arabic) {
                                "تصغير نص الصفحة"
                            } else {
                                "Decrease page text size"
                            }
                        },
                ) { Text("A−", fontSize = 17.sp) }
                TextButton(
                    onClick = { onZoom(25) },
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .semantics {
                            contentDescription = if (arabic) {
                                "تكبير نص الصفحة"
                            } else {
                                "Increase page text size"
                            }
                        },
                ) { Text("A+", fontSize = 17.sp) }
            }
            Box(
                Modifier.fillMaxWidth().height(1.dp)
                    .background(Color(0xFFEAD9AC)),
            )
            MenuRow("🛡️", if (arabic) "حماية هذا الموقع" else "Protection for this site", slim = true, onClick = onShield)
            MenuRow("🧱", if (arabic) "متجر قوائم الحجب" else "Block-list store", slim = true, onClick = onFilterStore)
            MenuRow("📚", if (arabic) "العلامات" else "Bookmarks", slim = true) { onLibrary(0) }
            MenuRow("🕘", if (arabic) "السجل" else "History", slim = true) { onLibrary(1) }
            MenuRow("🔄", if (arabic) "المزامنة المحلية · من غير حساب" else "Local sync · no account", slim = true, onClick = onSync)
            MenuRow("⚙️", if (arabic) "الإعدادات" else "Settings", slim = true, onClick = onSettings)
        }
        }
    }
}

@Composable
internal fun LibrarySheet(
    arabic: Boolean,
    tab: Int,
    onTab: (Int) -> Unit,
    bookmarks: List<LinkItem>,
    history: List<LinkItem>,
    onClose: () -> Unit,
    onOpen: (LinkItem) -> Unit,
    onDeleteBookmark: (LinkItem) -> Unit,
    onDeleteHistory: (LinkItem) -> Unit,
    onClearHistory: () -> Unit,
    downloads: List<DownloadRecord> = emptyList(),
    onRefreshDownloads: () -> Unit = {},
    onOpenDownload: (DownloadRecord) -> Unit = {},
    onDeleteDownload: (DownloadRecord) -> Unit = {},
    // Phase 14: folders/pins are local-only; the sheet computes the
    // next list with pure functions and the caller persists it.
    folders: List<String> = emptyList(),
    onUpdateBookmarks: (List<LinkItem>) -> Unit = {},
    onUpdateFolders: (List<String>) -> Unit = {},
    onImportBookmarks: () -> Unit = {},
    onExportBookmarks: () -> Unit = {},
    libraryMessage: String = "",
    onDeleteHistoryGroup: (List<LinkItem>) -> Unit = {},
    onShareDownload: (DownloadRecord) -> Unit = {},
    onCancelDownload: (DownloadRecord) -> Unit = {},
    onRetryDownload: (DownloadRecord) -> Unit = {},
    onDeleteDownloadFile: (DownloadRecord) -> Unit = {},
    onPauseDownload: (DownloadRecord) -> Unit = {},
    onResumeDownload: (DownloadRecord) -> Unit = {},
    sharedText: String? = null,
    onConsumeSharedText: () -> Unit = {},
    onGrabberDownloadLink: (com.pharaohghost.browser.core.GrabbedLink) -> Unit = {},
    onGrabberDownloadAsset: (String, String, String, Long, String) -> Unit =
        { _, _, _, _, _ -> },
) {
    // Download progress refreshes only while this sheet is open on
    // the downloads tab; closing it stops the polling entirely.
    DisposableEffect(tab) {
        if (tab != 2) {
            onDispose { }
        } else {
            val handler = Handler(Looper.getMainLooper())
            lateinit var tick: Runnable
            tick = Runnable {
                onRefreshDownloads()
                handler.postDelayed(tick, 1200)
            }
            handler.post(tick)
            onDispose { handler.removeCallbacks(tick) }
        }
    }
    Sheet(if (arabic) "المكتبة" else "Library", onClose, arabic) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                if (arabic) "العلامات" else "Bookmarks",
                if (arabic) "السجل" else "History",
                if (arabic) "التنزيلات" else "Downloads",
            ).forEachIndexed { index, label ->
                Box(
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(50))
                        .background(if (tab == index) Color(0xFF06424A) else Color(0xFFF2E3C6))
                        .semantics(mergeDescendants = true) {
                            contentDescription = label
                            this.selected = tab == index
                            role = Role.Tab
                        }
                        .clickable { onTab(index) }
                        .pointerHoverIcon(PointerIcon.Hand)
                        .heightIn(min = 48.dp)
                        .padding(12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, color = if (tab == index) Color(0xFFFFF3D6) else Color(0xFF17302E), fontWeight = FontWeight.Bold)
                }
            }
        }
        if (libraryMessage.isNotEmpty()) {
            Text(
                libraryMessage,
                fontSize = 13.sp, fontWeight = FontWeight.Bold,
                color = Color(0xFF06424A),
            )
        }
        when (tab) {
            0 -> BookmarksLibrary(
                arabic = arabic,
                bookmarks = bookmarks,
                folders = folders,
                onOpen = onOpen,
                onDeleteBookmark = onDeleteBookmark,
                onUpdateBookmarks = onUpdateBookmarks,
                onUpdateFolders = onUpdateFolders,
                onImportBookmarks = onImportBookmarks,
                onExportBookmarks = onExportBookmarks,
            )
            1 -> HistoryLibrary(
                arabic = arabic,
                history = history,
                onOpen = onOpen,
                onDeleteHistory = onDeleteHistory,
                onDeleteHistoryGroup = onDeleteHistoryGroup,
                onClearHistory = onClearHistory,
            )
            else -> DownloadsLibrary(
                arabic = arabic,
                downloads = downloads,
                onRefreshDownloads = onRefreshDownloads,
                onOpenDownload = onOpenDownload,
                onShareDownload = onShareDownload,
                onCancelDownload = onCancelDownload,
                onRetryDownload = onRetryDownload,
                onDeleteDownload = onDeleteDownload,
                onDeleteDownloadFile = onDeleteDownloadFile,
                onPauseDownload = onPauseDownload,
                onResumeDownload = onResumeDownload,
                sharedText = sharedText,
                onConsumeSharedText = onConsumeSharedText,
                onGrabberDownloadLink = onGrabberDownloadLink,
                onGrabberDownloadAsset = onGrabberDownloadAsset,
            )
        }
    }
}

@Composable
private fun LibrarySearchField(
    arabic: Boolean,
    query: String,
    onQuery: (String) -> Unit,
    placeholderAr: String,
    placeholderEn: String,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(50),
        placeholder = { Text(if (arabic) placeholderAr else placeholderEn) },
    )
}

@Composable
private fun BookmarksLibrary(
    arabic: Boolean,
    bookmarks: List<LinkItem>,
    folders: List<String>,
    onOpen: (LinkItem) -> Unit,
    onDeleteBookmark: (LinkItem) -> Unit,
    onUpdateBookmarks: (List<LinkItem>) -> Unit,
    onUpdateFolders: (List<String>) -> Unit,
    onImportBookmarks: () -> Unit,
    onExportBookmarks: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    // null = all, "" = unfiled, otherwise a folder name.
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<LinkItem?>(null) }
    var editTitle by remember { mutableStateOf("") }
    var editUrl by remember { mutableStateOf("") }
    var editFolder by remember { mutableStateOf("") }
    var editError by remember { mutableStateOf("") }
    var folderForm by remember { mutableStateOf<String?>(null) } // "" new, name = rename
    var folderName by remember { mutableStateOf("") }
    var confirmDeleteFolder by remember { mutableStateOf(false) }

    val allFolders = (folders + bookmarkFolders(bookmarks)).distinct().sorted()
    val visible = searchBookmarks(bookmarks, query).filter { item ->
        selectedFolder == null || item.folder == selectedFolder
    }

    LibrarySearchField(
        arabic, query, { query = it },
        "ابحث في العلامات بالاسم أو الرابط أو المجلد",
        "Search bookmarks by name, URL or folder",
    )
    Row(
        modifier = Modifier.fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val chips = mutableListOf<Pair<String, String?>>()
        chips.add((if (arabic) "الكل" else "All") to null)
        chips.add((if (arabic) "غير مصنفة" else "Unfiled") to "")
        allFolders.forEach { chips.add("📁 $it" to it) }
        chips.forEach { (label, value) ->
            val selected = selectedFolder == value
            Box(
                modifier = Modifier.clip(RoundedCornerShape(50))
                    .background(if (selected) Color(0xFF06424A) else Color(0xFFF2E3C6))
                    .clickable { selectedFolder = value; confirmDeleteFolder = false }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = if (selected) Color(0xFFFFF3D6) else Color(0xFF17302E),
                    fontWeight = FontWeight.Bold, fontSize = 13.sp,
                )
            }
        }
        TextButton(
            onClick = { folderForm = ""; folderName = "" },
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text(if (arabic) "+ مجلد جديد" else "+ New folder")
        }
    }
    val activeFolder = selectedFolder?.takeIf { it.isNotEmpty() }
    if (activeFolder != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                onClick = { folderForm = activeFolder; folderName = activeFolder },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(if (arabic) "إعادة تسمية المجلد" else "Rename folder")
            }
            if (!confirmDeleteFolder) {
                TextButton(
                    onClick = { confirmDeleteFolder = true },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        if (arabic) "حذف المجلد" else "Delete folder",
                        color = Color(0xFF8C1D18),
                    )
                }
            } else {
                TextButton(
                    onClick = {
                        // Deleting a folder never deletes its bookmarks.
                        onUpdateBookmarks(deleteBookmarkFolder(bookmarks, activeFolder))
                        onUpdateFolders(allFolders - activeFolder)
                        selectedFolder = null
                        confirmDeleteFolder = false
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        if (arabic) {
                            "متأكد؟ العلامات هترجع لغير مصنفة"
                        } else {
                            "Sure? Bookmarks become unfiled"
                        },
                        color = Color(0xFF8C1D18),
                    )
                }
            }
        }
    }
    if (folderForm != null) {
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(Color(0xFFFFFDF6)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                when {
                    folderForm!!.isEmpty() && arabic -> "مجلد جديد"
                    folderForm!!.isEmpty() -> "New folder"
                    arabic -> "إعادة تسمية «$folderForm»"
                    else -> "Rename “$folderForm”"
                },
                fontWeight = FontWeight.Bold, color = Color(0xFF073B3A),
            )
            OutlinedTextField(
                value = folderName,
                onValueChange = { folderName = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text(if (arabic) "اسم المجلد" else "Folder name") },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val name = folderName.trim().take(80)
                        if (name.isNotEmpty()) {
                            if (folderForm!!.isEmpty()) {
                                if (name !in allFolders) {
                                    onUpdateFolders(allFolders + name)
                                }
                                selectedFolder = name
                            } else {
                                onUpdateBookmarks(
                                    renameBookmarkFolder(bookmarks, folderForm!!, name),
                                )
                                onUpdateFolders(
                                    allFolders.map { if (it == folderForm) name else it },
                                )
                                selectedFolder = name
                            }
                        }
                        folderForm = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(if (arabic) "حفظ" else "Save")
                }
                TextButton(
                    onClick = { folderForm = null },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(if (arabic) "إلغاء" else "Cancel")
                }
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = onImportBookmarks,
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
        ) {
            Text(
                if (arabic) "استيراد من ملف Chrome" else "Import Chrome file",
                fontSize = 13.sp,
            )
        }
        OutlinedButton(
            onClick = onExportBookmarks,
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
        ) {
            Text(
                if (arabic) "تصدير العلامات" else "Export bookmarks",
                fontSize = 13.sp,
            )
        }
    }
    Text(
        if (arabic) {
            "المجلدات والتثبيت على الجهاز ده بس في المرحلة دي؛ " +
                "المزامنة والنسخة المشفرة بيبعتوا العلامة نفسها بالاسم والرابط."
        } else {
            "Folders and pins stay on this device in this phase; sync " +
                "and the encrypted backup carry the bookmark title and URL."
        },
        fontSize = 12.sp, color = Color(0xFF68766F),
    )
    if (editing != null) {
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(Color(0xFFFFFDF6)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                if (arabic) "تعديل العلامة" else "Edit bookmark",
                fontWeight = FontWeight.Bold, color = Color(0xFF073B3A),
            )
            OutlinedTextField(
                value = editTitle,
                onValueChange = { editTitle = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(if (arabic) "الاسم" else "Name") },
            )
            OutlinedTextField(
                value = editUrl,
                onValueChange = { editUrl = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(if (arabic) "الرابط" else "URL") },
            )
            OutlinedTextField(
                value = editFolder,
                onValueChange = { editFolder = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = {
                    Text(
                        if (arabic) "المجلد (فاضي = غير مصنفة)"
                        else "Folder (empty = unfiled)",
                    )
                },
            )
            if (allFolders.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    allFolders.forEach { folder ->
                        TextButton(
                            onClick = { editFolder = folder },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("📁 $folder", fontSize = 13.sp)
                        }
                    }
                }
            }
            if (editError.isNotEmpty()) {
                Text(editError, color = Color(0xFF8C1D18), fontSize = 13.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val original = editing!!
                        val normalized = normalizeBookmarkUrl(editUrl)
                        when {
                            normalized == null -> editError = if (arabic) {
                                "الرابط مش صالح: لازم موقع http أو https حقيقي."
                            } else {
                                "Invalid URL: it must be a real http/https site."
                            }
                            bookmarks.any {
                                it.url == normalized && it.url != original.url
                            } -> editError = if (arabic) {
                                "في علامة تانية بنفس الرابط ده."
                            } else {
                                "Another bookmark already has this URL."
                            }
                            else -> {
                                onUpdateBookmarks(
                                    bookmarks.map { item ->
                                        if (item.url == original.url) {
                                            item.copy(
                                                title = editTitle.trim()
                                                    .ifBlank { normalized },
                                                url = normalized,
                                                folder = editFolder.trim().take(80),
                                            )
                                        } else item
                                    },
                                )
                                editing = null
                                editError = ""
                            }
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(if (arabic) "حفظ" else "Save")
                }
                TextButton(
                    onClick = { editing = null; editError = "" },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(if (arabic) "إلغاء" else "Cancel")
                }
            }
        }
    }
    if (visible.isEmpty()) {
        Text(
            if (arabic) {
                "مفيش علامات هنا. زور موقع وأضف علامة من القائمة، أو استورد ملفك."
            } else {
                "No bookmarks here. Visit a site and bookmark it, or import your file."
            },
            color = Color(0xFF68766F),
        )
    }
    visible.forEach { item ->
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(Color(0xFFFFFDF6))
                .clickable { onOpen(item) }
                .padding(horizontal = 13.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        (if (item.pinned) "📌 " else "") + item.title,
                        fontSize = 14.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        item.url, fontSize = 11.sp, color = Color(0xFF68766F),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (item.folder.isNotEmpty() && selectedFolder == null) {
                        Text(
                            if (arabic) "📁 المجلد: ${item.folder}"
                            else "📁 Folder: ${item.folder}",
                            fontSize = 11.sp, color = Color(0xFF68766F),
                        )
                    }
                }
                TextButton(
                    onClick = {
                        onUpdateBookmarks(
                            bookmarks.map {
                                if (it.url == item.url) {
                                    it.copy(pinned = !it.pinned)
                                } else it
                            },
                        )
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                        .semantics {
                            contentDescription = when {
                                item.pinned && arabic -> "إلغاء تثبيت ${item.title}"
                                item.pinned -> "Unpin ${item.title}"
                                arabic -> "تثبيت ${item.title}"
                                else -> "Pin ${item.title}"
                            }
                        },
                ) {
                    Text(if (item.pinned) "📌" else "📍", fontSize = 16.sp)
                }
                TextButton(
                    onClick = {
                        editing = item
                        editTitle = item.title
                        editUrl = item.url
                        editFolder = item.folder
                        editError = ""
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                        .semantics {
                            contentDescription =
                                if (arabic) "تعديل ${item.title}"
                                else "Edit ${item.title}"
                        },
                ) {
                    Text("✎", fontSize = 17.sp, color = Color(0xFF06424A))
                }
                TextButton(
                    onClick = { onDeleteBookmark(item) },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(if (arabic) "حذف" else "Delete", color = Color(0xFF8C1D18))
                }
            }
        }
    }
}

@Composable
private fun HistoryLibrary(
    arabic: Boolean,
    history: List<LinkItem>,
    onOpen: (LinkItem) -> Unit,
    onDeleteHistory: (LinkItem) -> Unit,
    onDeleteHistoryGroup: (List<LinkItem>) -> Unit,
    onClearHistory: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    val filtered = searchHistory(history, query)
    val groups = groupedHistory(
        filtered, System.currentTimeMillis(), java.time.ZoneId.systemDefault(),
    )
    LibrarySearchField(
        arabic, query, { query = it },
        "ابحث في السجل بالعنوان أو الرابط",
        "Search history by title or URL",
    )
    if (filtered.isEmpty()) {
        Text(
            if (arabic) "السجل فاضي هنا. زور موقع وهيظهر في مكانه باليوم."
            else "Nothing here yet. Visit a site and it appears under its day.",
            color = Color(0xFF68766F),
        )
    }
    groups.forEach { (group, items) ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                when (group) {
                    HistoryGroup.TODAY -> if (arabic) "النهاردة" else "Today"
                    HistoryGroup.YESTERDAY -> if (arabic) "إمبارح" else "Yesterday"
                    HistoryGroup.THIS_WEEK -> if (arabic) "الأسبوع ده" else "This week"
                    HistoryGroup.OLDER -> if (arabic) "أقدم" else "Older"
                } + " · ${items.size}",
                fontWeight = FontWeight.Bold, color = Color(0xFF073B3A),
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = { onDeleteHistoryGroup(items) },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    if (arabic) "حذف القسم" else "Delete section",
                    color = Color(0xFF8C1D18), fontSize = 13.sp,
                )
            }
        }
        items.forEach { item ->
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFFFFFDF6)).clickable { onOpen(item) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 13.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.title, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(item.url, fontSize = 11.sp, color = Color(0xFF68766F), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                TextButton(
                    onClick = { onDeleteHistory(item) },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(if (arabic) "حذف" else "Delete", color = Color(0xFF8C1D18))
                }
            }
        }
    }
    if (history.isNotEmpty()) {
        if (!confirmClear) {
            TextButton(
                onClick = { confirmClear = true },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    if (arabic) "مسح السجل كله من هذا الجهاز"
                    else "Clear all history on this device",
                    color = Color(0xFF8C1D18),
                )
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { confirmClear = false; onClearHistory() },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(if (arabic) "أيوه، امسح السجل كله" else "Yes, clear all history")
                }
                TextButton(
                    onClick = { confirmClear = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(if (arabic) "إلغاء" else "Cancel")
                }
            }
        }
    }
}

@Composable
internal fun DownloadsLibrary(
    arabic: Boolean,
    downloads: List<DownloadRecord>,
    onRefreshDownloads: () -> Unit,
    onOpenDownload: (DownloadRecord) -> Unit,
    onShareDownload: (DownloadRecord) -> Unit,
    onCancelDownload: (DownloadRecord) -> Unit,
    onRetryDownload: (DownloadRecord) -> Unit,
    onDeleteDownload: (DownloadRecord) -> Unit,
    onDeleteDownloadFile: (DownloadRecord) -> Unit,
    onPauseDownload: (DownloadRecord) -> Unit = {},
    onResumeDownload: (DownloadRecord) -> Unit = {},
    sharedText: String? = null,
    onConsumeSharedText: () -> Unit = {},
    onGrabberDownloadLink: (com.pharaohghost.browser.core.GrabbedLink) -> Unit = {},
    onGrabberDownloadAsset: (String, String, String, Long, String) -> Unit =
        { _, _, _, _, _ -> },
) {
    val context = LocalContext.current
    var certReport by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var pendingDanger by remember { mutableStateOf<DownloadRecord?>(null) }
    var confirmDeleteFileId by remember { mutableStateOf<Long?>(null) }
    fun requestOpen(record: DownloadRecord) {
        if (record.status == DOWNLOAD_DONE &&
            isDangerousDownload(record.fileName, record.mimeType)
        ) {
            pendingDanger = record
        } else {
            onOpenDownload(record)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (arabic) {
                "محرك تنزيل الشبح الفرعوني: إيقاف واستكمال من نفس البايت، " +
                    "طابور، وتحقق SHA-256. الملفات بتتحفظ في التنزيلات أو " +
                    "المكان اللي اخترته."
            } else {
                "Pharaoh Ghost download engine: byte-exact pause/resume, " +
                    "a queue, and SHA-256 verification. Files save to " +
                    "Downloads or the location you picked."
            },
            fontSize = 12.sp, color = Color(0xFF68766F),
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = onRefreshDownloads,
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text(if (arabic) "تحديث الحالة" else "Refresh")
        }
    }
    LinkGrabberSection(
        arabic = arabic,
        downloadedUrls = downloads.map { it.sourceUrl }.toSet(),
        sharedText = sharedText,
        onConsumeSharedText = onConsumeSharedText,
        onDownloadLink = onGrabberDownloadLink,
        onDownloadAsset = onGrabberDownloadAsset,
    )
    pendingDanger?.let { record ->
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(Color(0xFFFDECEA)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                if (arabic) "⚠️ ملف ممكن يشغّل كود على جهازك"
                else "⚠️ This file can run code on your device",
                fontWeight = FontWeight.Bold, color = Color(0xFF8C1D18),
            )
            Text(
                if (arabic) {
                    "«${record.fileName}» من النوع اللي ممكن يثبّت أو يشغّل حاجة. " +
                        "الشبح الفرعوني مش هيثبّته تلقائيًا أبدًا. افتحه بس لو " +
                        "واثق في مصدره تمامًا."
                } else {
                    "“${record.fileName}” can install or run something. " +
                        "Pharaoh Ghost never installs it automatically. Open " +
                        "it only if you fully trust its source."
                },
                fontSize = 13.sp, color = Color(0xFF5F2120),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { pendingDanger = null },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(if (arabic) "إلغاء، ما تفتحش" else "Cancel, do not open")
                }
                TextButton(
                    onClick = {
                        val target = record
                        pendingDanger = null
                        onOpenDownload(target)
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        if (arabic) "فتح على مسؤوليتي" else "Open at my own risk",
                        color = Color(0xFF8C1D18),
                    )
                }
            }
        }
    }
    if (downloads.isEmpty()) {
        Text(
            if (arabic) "مفيش تنزيلات لسه من المتصفح ده."
            else "No downloads from this browser yet.",
            color = Color(0xFF68766F),
        )
    }
    downloads.forEach { record ->
        val statusText = when (record.status) {
            DOWNLOAD_DONE ->
                if (arabic) "خلص · اضغط للفتح" else "Done · tap to open"
            DOWNLOAD_RUNNING ->
                (if (arabic) "بينزّل" else "Downloading") +
                    (record.progressPercent?.let { " · $it٪" } ?: "…")
            DOWNLOAD_QUEUED ->
                if (arabic) "في الطابور…" else "Queued…"
            DOWNLOAD_PAUSED ->
                if (arabic) {
                    "متوقف مؤقتًا · الاستكمال بيكمل من نفس البايت"
                } else {
                    "Paused · resume continues from the same byte"
                }
            DOWNLOAD_FAILED ->
                if (arabic) {
                    "فشل التنزيل · الاستكمال بيكمل من مكان ما وقف"
                } else {
                    "Download failed · resume continues where it stopped"
                }
            DOWNLOAD_CANCELLED ->
                if (arabic) "اتلغى" else "Cancelled"
            else -> if (arabic) "اضغط تحديث الحالة" else "Tap Refresh for status"
        }
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(Color(0xFFFFFDF6))
                .clickable { requestOpen(record) }
                .padding(horizontal = 13.dp, vertical = 8.dp),
        ) {
            Text(record.fileName, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(statusText, fontSize = 11.sp, color = Color(0xFF68766F))
            if (record.totalBytes > 0) {
                Text(
                    if (arabic) {
                        "${formatBytes(record.downloadedBytes)} من " +
                            formatBytes(record.totalBytes)
                    } else {
                        "${formatBytes(record.downloadedBytes)} of " +
                            formatBytes(record.totalBytes)
                    },
                    fontSize = 11.sp, color = Color(0xFF68766F),
                )
            }
            if (isDangerousDownload(record.fileName, record.mimeType)) {
                Text(
                    if (arabic) "⚠️ نوع ملف ممكن يشغّل كود"
                    else "⚠️ File type that can run code",
                    fontSize = 11.sp, color = Color(0xFF8C1D18),
                )
            }
            if (record.errorMessage.isNotBlank() &&
                record.status == DOWNLOAD_FAILED
            ) {
                Text(
                    (if (arabic) "السبب: " else "Reason: ") +
                        record.errorMessage,
                    fontSize = 11.sp, color = Color(0xFF8C1D18),
                )
            }
            if (record.sha256.isNotBlank()) {
                Text(
                    "SHA-256: ${record.sha256.take(16)}…",
                    fontSize = 11.sp, color = Color(0xFF68766F),
                )
            }
            certReport?.takeIf { it.first == record.id }?.let { (_, report) ->
                Text(
                    report, fontSize = 11.sp, color = Color(0xFF17302E),
                )
            }
            record.progressPercent?.let { percent ->
                if (record.status == DOWNLOAD_RUNNING) {
                    LinearProgressIndicator(
                        progress = { percent / 100f },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        color = Color(0xFFE8B33D),
                        trackColor = Color(0xFFF2E3C6),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (record.status == DOWNLOAD_DONE) {
                    TextButton(
                        onClick = { requestOpen(record) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(if (arabic) "فتح" else "Open")
                    }
                    TextButton(
                        onClick = { onShareDownload(record) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(if (arabic) "مشاركة" else "Share")
                    }
                }
                if (canPauseDownload(record.status)) {
                    TextButton(
                        onClick = { onPauseDownload(record) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(if (arabic) "إيقاف مؤقت" else "Pause")
                    }
                }
                if (canResumeDownload(record.status)) {
                    TextButton(
                        onClick = { onResumeDownload(record) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(if (arabic) "استكمال" else "Resume")
                    }
                }
                if (record.status == DOWNLOAD_DONE &&
                    record.fileName.lowercase().endsWith(".apk")
                ) {
                    TextButton(
                        onClick = {
                            certReport = record.id to apkCertificateReport(
                                context, record, arabic,
                            )
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(
                            if (arabic) "فحص شهادة APK"
                            else "Check APK certificate",
                        )
                    }
                }
                if (canCancelDownload(record.status)) {
                    TextButton(
                        onClick = { onCancelDownload(record) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(
                            if (arabic) "إلغاء التنزيل" else "Cancel download",
                            color = Color(0xFF8C1D18),
                        )
                    }
                }
                if (canRetryDownload(record.status)) {
                    TextButton(
                        onClick = { onRetryDownload(record) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(if (arabic) "إعادة المحاولة" else "Retry")
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = { onDeleteDownload(record) },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        if (arabic) "حذف من القائمة بس" else "Remove from list only",
                        fontSize = 13.sp,
                    )
                }
                if (confirmDeleteFileId != record.id) {
                    TextButton(
                        onClick = { confirmDeleteFileId = record.id },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(
                            if (arabic) "حذف الملف نفسه" else "Delete the file",
                            color = Color(0xFF8C1D18), fontSize = 13.sp,
                        )
                    }
                } else {
                    TextButton(
                        onClick = {
                            confirmDeleteFileId = null
                            onDeleteDownloadFile(record)
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(
                            if (arabic) {
                                "متأكد؟ احذف الملف من الجهاز"
                            } else {
                                "Sure? Delete file from device"
                            },
                            color = Color(0xFF8C1D18), fontSize = 13.sp,
                        )
                    }
                    TextButton(
                        onClick = { confirmDeleteFileId = null },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(if (arabic) "إلغاء" else "Cancel", fontSize = 13.sp)
                    }
                }
            }
        }
    }
}


@Composable
internal fun SettingsSheet(
    arabic: Boolean,
    protectionOn: Boolean,
    deviceClass: DeviceClass,
    onClose: () -> Unit,
    onToggleLanguage: () -> Unit,
    onToggleProtection: (Boolean) -> Unit,
    onToggleDesign: () -> Unit,
    onSync: () -> Unit,
    onClearHistory: () -> Unit,
    filterSummary: String = "",
    onFilterStore: () -> Unit = {},
    onReplayOnboarding: () -> Unit = {},
    tokens: DesignTokens = DesignTokens(),
    onApplyPreset: (DesignTokens) -> Unit = {},
    onImportTheme: (ThemeFile, Boolean) -> Unit = { _, _ -> },
    exportThemeJson: String = "",
    onResetDesign: () -> Unit = {},
    popupBlockerOn: Boolean = true,
    onPopupBlockerChange: (Boolean) -> Unit = {},
    historyRetentionDays: Int = 0,
    onRetentionChange: (Int) -> Unit = {},
    onDownloads: () -> Unit = {},
    onThemeStore: () -> Unit = {},
    activeStoreThemeName: String? = null,
    onRemoveStoreTheme: () -> Unit = {},
    exportUserDataJson: () -> String = { "" },
) {
    val context = LocalContext.current
    var pendingTheme by remember { mutableStateOf<ThemeFile?>(null) }
    var themeMessage by remember { mutableStateOf("") }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val parsed = runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(64 * 1024)
                val out = java.io.ByteArrayOutputStream()
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    require(out.size() <= 256 * 1024) { "theme file too large" }
                }
                out.toByteArray()
            } ?: error("could not read file")
            parseThemeFile(bytes.decodeToString())
        }.getOrNull()
        if (parsed == null) {
            pendingTheme = null
            themeMessage = if (arabic)
                "الملف ده مش ملف تصميم صالح للشبح الفرعوني (.pgtheme.json)، فما اتطبقش حاجة."
            else "That is not a valid Pharaoh Ghost theme file (.pgtheme.json); nothing was applied."
        } else {
            pendingTheme = parsed
            themeMessage = ""
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null && exportThemeJson.isNotEmpty()) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { output ->
                    output.write(exportThemeJson.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                themeMessage = if (arabic) "اتصدّر تصميم الجهاز ده في ملف .pgtheme.json."
                else "This device's design was exported as a .pgtheme.json file."
            }.onFailure {
                themeMessage = if (arabic) "التصدير ما كملش، جرّب مكان تاني."
                else "Export did not finish; try another location."
            }
        }
    }
    // Phase 15 export-all-data: the user picks the destination file
    // with the system picker (SAF); nothing leaves the device except
    // into that file. The document is a readable JSON copy, not the
    // encrypted .pgsync backup, and the app does not import it back.
    var exportDataMessage by remember { mutableStateOf("") }
    val exportDataLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) {
            exportDataMessage = if (arabic) "اتلغى التصدير، ما اتكتبش أي ملف."
            else "Export cancelled; no file was written."
            return@rememberLauncherForActivityResult
        }
        runCatching {
            val json = exportUserDataJson()
            require(json.isNotEmpty()) { "nothing to export" }
            context.contentResolver.openOutputStream(uri)?.use { output ->
                output.write(json.toByteArray(Charsets.UTF_8))
            } ?: error("no output stream")
        }.onSuccess {
            exportDataMessage = if (arabic)
                "اتصدّرت بياناتك كلها في الملف اللي اخترته. احفظه في مكان آمن."
            else "All your data was exported to your file. Keep it somewhere safe."
        }.onFailure {
            exportDataMessage = if (arabic)
                "التصدير ما كملش، جرّب مكان تاني. بياناتك زي ما هي."
            else "Export did not finish; try another location. Your data is unchanged."
        }
    }
    Sheet(if (arabic) "الإعدادات" else "Settings", onClose, arabic) {
        Text(
            if (arabic) "اللغة والحماية" else "Language and protection",
            fontWeight = FontWeight.Bold, color = Color(0xFF073B3A),
        )
        MenuRow("🌐", if (arabic) "اللغة: العربية · اضغط للتبديل إلى English" else "Language: English · tap for العربية", onClick = onToggleLanguage)
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(Color(0xFFFFFDF6)).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(if (arabic) "حجب الإعلانات والمتتبعات" else "Block ads and trackers", fontSize = 15.sp)
                Text(filterSummary, fontSize = 11.sp, color = Color(0xFF68766F))
            }
            Switch(checked = protectionOn, onCheckedChange = onToggleProtection)
        }
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(Color(0xFFFFFDF6)).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    if (arabic) "AdGuard Popup Blocker الأصلي" else "Original AdGuard Popup Blocker",
                    fontSize = 15.sp,
                )
                Text(
                    if (arabic) "بيطبق من أول تحميل صفحة جاي" else "Applies from the next page load",
                    fontSize = 11.sp, color = Color(0xFF68766F),
                )
            }
            Switch(checked = popupBlockerOn, onCheckedChange = onPopupBlockerChange)
        }
        MenuRow("🧱", if (arabic) "متجر قوائم الحجب · مجاني" else "Block-list store · free", onClick = onFilterStore)
        DefaultBrowserButton(arabic = arabic)
        Text(
            if (arabic)
                "البحث بيروح لـ Google، فكلمات بحثك بتوصل له. مفيش اقتراحات بحث عن بُعد شغالة."
                else "Search goes to Google, so your queries reach Google. No remote search suggestions are on.",
            fontSize = 12.sp, color = Color(0xFF55665F),
        )
        Text(
            if (arabic) {
                if (deviceClass == DeviceClass.PHONE) "المظهر وتصميم الهاتف"
                else "المظهر وتصميم التابلت"
            } else {
                if (deviceClass == DeviceClass.PHONE) "Phone appearance and design"
                else "Tablet appearance and design"
            },
            fontWeight = FontWeight.Bold, color = Color(0xFF073B3A),
        )
        Text(
            if (arabic)
                "التصميم ده للجهاز ده بس، وتصميم الجهاز التاني محفوظ لوحده ومش هيتغير. ألوان التحذيرات والأمان مقفولة ومش بتتغير بأي تصميم."
                else "This design is for this device only; the other device's design is saved separately and will not change. Warning and safety colours are locked and no theme can change them.",
            fontSize = 12.sp, color = Color(0xFF55665F),
        )
        MenuRow(
            "🖼️",
            if (arabic) "متجر الثيمات · 16 خلفية مجانية" else "Theme store · 16 free backgrounds",
            onClick = onThemeStore,
        )
        if (activeStoreThemeName != null) {
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFFFFFDF6)).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (arabic) "الثيم المفعّل: $activeStoreThemeName"
                        else "Active theme: $activeStoreThemeName",
                        fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (arabic) "الرئيسية صورة بس، وزرار السجل مكان PG. الشيل بيرجّع الاختصارات."
                        else "Home shows the image only, with History instead of PG. Removing restores shortcuts.",
                        fontSize = 11.sp, color = Color(0xFF68766F),
                    )
                }
                TextButton(onClick = onRemoveStoreTheme) {
                    Text(
                        if (arabic) "شيل الثيم" else "Remove",
                        color = Color(0xFF8C1D18), fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        // Live mini preview of the current device profile.
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(tokens.cornerRadiusDp.dp))
                .background(Color(tokens.backgroundArgb)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                if (arabic) "هتروح فين النهاردة؟ 👻" else "Where to today? 👻",
                color = Color(tokens.textArgb), fontWeight = FontWeight.Bold,
            )
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50))
                    .background(Color(tokens.primaryArgb)).padding(10.dp),
            ) {
                Text(
                    if (arabic) "ابحث في Google أو اكتب عنوان موقع"
                    else "Search Google or type a URL",
                    color = Color(0xFFFFF3D6), fontSize = 12.sp,
                )
            }
        }
        if (themeHasLowTextContrast(tokens)) {
            Text(
                if (arabic) "تنبيه: تباين النص مع الخلفية في التصميم ده ضعيف وممكن يبقى صعب يقرأ."
                else "Warning: text contrast against the background is low in this design and may be hard to read.",
                fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF8C1D18),
            )
        }
        themePresets.forEach { preset ->
            val presetTokens = preset.profiles.forDevice(deviceClass)
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(Color(presetTokens.backgroundArgb))
                    .clickable { onApplyPreset(presetTokens) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier.size(28.dp).clip(CircleShape)
                        .background(Color(presetTokens.primaryArgb)),
                )
                Box(
                    modifier = Modifier.size(28.dp).clip(CircleShape)
                        .background(Color(presetTokens.accentArgb)),
                )
                Text(
                    if (arabic) preset.nameAr else preset.nameEn,
                    color = Color(presetTokens.textArgb),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    if (arabic) "طبّق" else "Apply",
                    color = Color(presetTokens.textArgb), fontSize = 12.sp,
                )
            }
        }
        MenuRow(
            "🎨",
            if (arabic) "بدّل لون الشريط بسرعة" else "Quick-toggle the bar colour",
            onClick = onToggleDesign,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            }) {
                Text(if (arabic) "استيراد تصميم" else "Import design")
            }
            TextButton(onClick = {
                exportLauncher.launch("my-design.pgtheme.json")
            }) {
                Text(if (arabic) "تصدير تصميم الجهاز ده" else "Export this device's design")
            }
        }
        pendingTheme?.let { theme ->
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFFFFF3D6)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    (if (arabic) "تصميم مستورد: ${theme.nameAr}" else "Imported theme: ${theme.nameEn}") +
                        if (theme.author.isNotEmpty()) " · ${theme.author}" else "",
                    fontWeight = FontWeight.Bold, color = Color(0xFF073B3A),
                )
                Text(
                    if (arabic)
                        "ملف بيانات بس، من غير كود ولا روابط خارجية. طبّقه على الجهاز ده بس أو على الهاتف والتابلت مع بعض."
                        else "Data only, with no code or external links. Apply it to this device only, or to phone and tablet together.",
                    fontSize = 12.sp, color = Color(0xFF55665F),
                )
                val previewTokens = theme.forDevice(deviceClass)
                if (previewTokens != null && themeHasLowTextContrast(previewTokens)) {
                    Text(
                        if (arabic) "تنبيه: تباين النص في التصميم ده ضعيف."
                        else "Warning: text contrast in this theme is low.",
                        fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        color = Color(0xFF8C1D18),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onImportTheme(theme, false); pendingTheme = null }) {
                        Text(if (arabic) "طبّق على الجهاز ده" else "Apply to this device")
                    }
                    TextButton(onClick = { onImportTheme(theme, true); pendingTheme = null }) {
                        Text(if (arabic) "طبّق على الاتنين" else "Apply to both")
                    }
                    TextButton(onClick = { pendingTheme = null }) {
                        Text(if (arabic) "إلغاء" else "Cancel")
                    }
                }
            }
        }
        if (themeMessage.isNotEmpty()) {
            Text(themeMessage, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF06424A))
        }
        TextButton(onClick = onResetDesign) {
            Text(
                if (arabic) "رجّع تصميم الجهاز ده للافتراضي" else "Reset this device's design",
                color = Color(0xFF8C1D18),
            )
        }
        Text(
            if (arabic) "البيانات والمزامنة" else "Data and sync",
            fontWeight = FontWeight.Bold, color = Color(0xFF073B3A),
        )
        Text(
            if (arabic) "الاحتفاظ بالسجل على الجهاز ده" else "History retention on this device",
            fontSize = 14.sp, fontWeight = FontWeight.Bold,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                0 to (if (arabic) "أبدًا · موصى به" else "Never · recommended"),
                30 to (if (arabic) "30 يوم" else "30 days"),
                90 to (if (arabic) "90 يوم" else "90 days"),
                365 to (if (arabic) "سنة" else "A year"),
            ).forEach { (days, label) ->
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(
                            if (historyRetentionDays == days) Color(0xFF06424A)
                            else Color(0xFFEAF2EC),
                        )
                        .clickable { onRetentionChange(days) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text(
                        label, fontSize = 12.sp,
                        color = if (historyRetentionDays == days) Color(0xFFFFF3D6)
                        else Color(0xFF17302E),
                    )
                }
            }
        }
        MenuRow("⬇️", if (arabic) "التنزيلات" else "Downloads", onClick = onDownloads)
        MenuRow("🔄", if (arabic) "المزامنة المحلية · من غير حساب ولا خادم" else "Local sync · no account, no server", onClick = onSync)
        Text(
            if (arabic)
                "تصدير كل بياناتي بيكتب ملف JSON مقروء فيه علاماتك وسجل تصفحك " +
                    "وتنزيلاتك وتبويباتك وإعداداتك، من غير أي باسوردات أو كوكيز. " +
                    "الملف ده مش مشفر، فاحفظه في مكان آمن. وهو غير النسخة " +
                    "المشفرة .pgsync، والتطبيق مش بيستورده تاني."
            else
                "Export all my data writes a readable JSON file with your " +
                    "bookmarks, browsing history, downloads, tabs and settings, " +
                    "with no passwords or cookies. The file is not encrypted, " +
                    "so keep it somewhere safe. It is not the encrypted " +
                    ".pgsync backup, and the app does not import it back.",
            fontSize = 12.sp, color = Color(0xFF55665F),
        )
        Button(onClick = {
            exportDataLauncher.launch("pharaoh-ghost-user-data.json")
        }) {
            Text(if (arabic) "تصدير كل بياناتي (JSON)" else "Export all my data (JSON)")
        }
        if (exportDataMessage.isNotEmpty()) {
            Text(
                exportDataMessage,
                fontSize = 12.sp, fontWeight = FontWeight.Bold,
                color = Color(0xFF06424A),
            )
        }
        MenuRow("🧹", if (arabic) "مسح السجل من هذا الجهاز" else "Clear history on this device", onClick = onClearHistory)
        MenuRow("👻", if (arabic) "إعادة شاشة الترحيب والاختيارات" else "Replay welcome and choices", onClick = onReplayOnboarding)
        Text(
            if (arabic) "الشبح الفرعوني 0.1.0 تجريبي · كل حاجة مجانية، من غير إعلانات ولا بيع بيانات ولا تبويبات خاصة."
            else "Pharaoh Ghost 0.1.0 experimental · everything free, no ads, no data sale, no private tabs.",
            fontSize = 12.sp, color = Color(0xFF68766F),
        )
    }
}

@Composable
internal fun ShieldSheet(
    arabic: Boolean,
    url: String,
    blockedCount: Int,
    protectionOn: Boolean,
    onClose: () -> Unit,
    onToggleProtection: (Boolean) -> Unit,
    onSync: () -> Unit,
    filterSummary: String = "",
    counts: BlockCounts = BlockCounts(),
    activeListNames: String = "",
    allowHosts: Set<String> = emptySet(),
    onFilterStore: () -> Unit = {},
    onToggleAllowHost: (String) -> Unit = {},
    siteOrigin: String? = null,
    siteDecisions: Map<SitePermission, StoredSiteDecision> = emptyMap(),
    onSetSiteDecision: (SitePermission, StoredSiteDecision?) -> Unit = { _, _ -> },
    onClearSiteData: (String) -> Unit = {},
) {
    var confirmClearSiteData by remember { mutableStateOf(false) }
    var clearedSiteHost by remember { mutableStateOf<String?>(null) }
    val host = remember(url, arabic) {
        if (isOpaqueTabUrl(url)) {
            opaqueTabTitle(url, arabic)
        } else {
            runCatching { Uri.parse(url).host }.getOrNull() ?: url
        }
    }
    Sheet(if (arabic) "درع شبحو" else "Shabahoo shield", onClose, arabic) {
        Text(host, fontWeight = FontWeight.Bold, color = Color(0xFF073B3A))
        Text(
            when (shieldStatus(url)) {
                ShieldStatus.HTTPS ->
                    if (arabic) "اتصال آمن HTTPS · الشهادة صالحة، وده مش معناه إن الموقع نفسه موثوق"
                    else "Secure HTTPS connection · valid certificate; that does not make the site itself trustworthy"
                ShieldStatus.HTTP_NOT_SECURE ->
                    if (arabic) "غير آمن HTTP · ما تدخلش باسورد أو بيانات دفع هنا"
                    else "Not secure HTTP · do not enter passwords or payment details"
                ShieldStatus.INTERNAL ->
                    if (arabic) "صفحة داخلية في المتصفح" else "Internal browser page"
                ShieldStatus.OPAQUE_UNTRUSTED ->
                    if (arabic) {
                        "هوية غير موثوقة: الصفحة دي عملها موقع، ومش واخدة اسم أو صلاحيات الموقع اللي قبلها. ما تدخلش باسورد أو بيانات دفع هنا."
                    } else {
                        "Untrusted identity: this page was created by a site and does not carry the previous site's name or permissions. Do not enter passwords or payment details here."
                    }
            },
            fontSize = 13.sp, color = Color(0xFF55665F),
        )
        Text(
            if (arabic) {
                "اتحجب في الصفحة دي: الإجمالي ${counts.total} " +
                    "(HaGeZi ${counts.hagezi} · TIF ${counts.tif} · " +
                    "القائمة الأساسية ${counts.builtIn})، وكل طلب بيتحسب مرة واحدة بس."
            } else {
                "Blocked on this page: ${counts.total} total " +
                    "(HaGeZi ${counts.hagezi} · TIF ${counts.tif} · " +
                    "built-in ${counts.builtIn}); each request counts once."
            },
            fontSize = 14.sp,
        )
        Text(
            if (arabic) "القوائم الشغالة: ${activeListNames.ifBlank { filterSummary }}"
            else "Active lists: ${activeListNames.ifBlank { filterSummary }}",
            fontSize = 13.sp, color = Color(0xFF55665F),
        )
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(Color(0xFFFFFDF6)).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (arabic) "الحماية شغالة" else "Protection on", modifier = Modifier.weight(1f))
            Switch(
                checked = protectionOn,
                onCheckedChange = onToggleProtection,
                modifier = Modifier.semantics {
                    contentDescription = if (arabic) {
                        "الحماية شغالة"
                    } else {
                        "Protection on"
                    }
                },
            )
        }
        Text(
            if (arabic) "الحجب جوه المتصفح بس، مش على باقي التطبيقات، وممكن نطاق متخفي ورا CNAME يعدي."
            else "Blocking works inside this browser only, not other apps, and a CNAME-cloaked domain can slip through.",
            fontSize = 12.sp, color = Color(0xFF68766F),
        )
        if (host.contains('.') &&
            (url.startsWith("http://") || url.startsWith("https://"))
        ) {
            MenuRow(
                "✅",
                when {
                    host in allowHosts && arabic ->
                        "الحماية مقفولة للموقع ده · اضغط لإعادة تفعيلها وإعادة التحميل"
                    host in allowHosts ->
                        "Protection is off for this site · tap to re-enable and reload"
                    arabic -> "إيقاف الحماية لهذا الموقع وإعادة تحميله لو الحجب كسره"
                    else -> "Turn off protection for this site and reload if blocking broke it"
                },
            ) { onToggleAllowHost(host) }
        }
        if (siteOrigin != null) {
            ShieldSitePermissions(
                arabic = arabic,
                origin = siteOrigin,
                decisions = siteDecisions,
                onSetDecision = onSetSiteDecision,
            )
        }
        if (host.contains('.') &&
            (url.startsWith("http://") || url.startsWith("https://"))
        ) {
            MenuRow(
                "🧹",
                if (arabic) {
                    "مسح بيانات هذا الموقع (كوكيز وتخزينه بس)"
                } else {
                    "Clear this site's data (its cookies and storage only)"
                },
            ) { confirmClearSiteData = true }
            if (clearedSiteHost == host) {
                Text(
                    if (arabic) {
                        "اتمسحت بيانات $host والصفحة بتتحدّث. لو لسه مسجل " +
                            "دخول، ممكن كوكيز بمسار تاني أو نطاق فرعي تكون " +
                            "فضلت — دي حدود WebView، ومفيش موقع تاني اتلمس."
                    } else {
                        "Cleared $host data; the page is reloading. If you " +
                            "are still signed in, a cookie under another path " +
                            "or a subdomain may remain — a WebView limit. No " +
                            "other site was touched."
                    },
                    fontSize = 12.sp, color = Color(0xFF31524C),
                )
            }
        }
        MenuRow("🧱", if (arabic) "متجر قوائم الحجب" else "Block-list store", onClick = onFilterStore)
        MenuRow("🔄", if (arabic) "المزامنة المحلية" else "Local sync", onClick = onSync)
    }
    if (confirmClearSiteData) {
        ClearSiteDataDialog(
            arabic = arabic,
            host = host,
            onCancel = { confirmClearSiteData = false },
            onConfirm = {
                confirmClearSiteData = false
                clearedSiteHost = host
                onClearSiteData(host)
            },
        )
    }
}

@Composable
internal fun SyncSheet(
    arabic: Boolean,
    bookmarks: List<LinkItem>,
    history: List<LinkItem>,
    onClose: () -> Unit,
    onImportBookmarks: (List<LinkItem>) -> Unit,
    onImportHistory: (List<LinkItem>) -> Unit,
    onStatus: (String) -> Unit,
    buildPayload: (Boolean) -> ByteArray = { include ->
        val lines = mutableListOf("PHARAOH-GHOST-SYNC-1")
        bookmarks.forEach { lines.add("B\t${it.title}\t${it.url}") }
        if (include) history.take(300).forEach { lines.add("H\t${it.title}\t${it.url}") }
        lines.joinToString("\n").toByteArray(Charsets.UTF_8)
    },
    applyPayload: (ByteArray, (String?, Boolean) -> Unit) -> Unit =
        { bytes, onResult ->
            val text = bytes.decodeToString()
            if (!text.startsWith("PHARAOH-GHOST-SYNC-1")) {
                onResult(null, false)
            } else {
                fun parse(prefix: String) = text.lineSequence()
                    .filter { it.startsWith(prefix) }.mapNotNull { line ->
                        val parts = line.split('\t')
                        if (parts.size >= 3) LinkItem(parts[1], parts[2]) else null
                    }.toList()
                val importedBookmarks = parse("B\t")
                val importedHistory = parse("H\t")
                onImportBookmarks(importedBookmarks)
                if (importedHistory.isNotEmpty()) onImportHistory(importedHistory)
                onResult(
                    if (arabic) {
                        "اتستوردت ${importedBookmarks.size} علامة و${importedHistory.size} سجل."
                    } else {
                        "Imported ${importedBookmarks.size} bookmarks and ${importedHistory.size} history items."
                    },
                    true,
                )
            }
        },
) {
    val context = LocalContext.current
    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    var passphrase by remember { mutableStateOf("") }
    var includeHistory by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    // Live Wi-Fi session state.
    var liveMode by remember { mutableStateOf("") } // "", "host", "join"
    var hostAddress by remember { mutableStateOf("") }
    var joinAddress by remember { mutableStateOf("") }
    var confirmation by remember {
        mutableStateOf<LiveSyncConfirmation?>(null)
    }
    var confirmed by remember { mutableStateOf(false) }
    val confirmLatch = remember {
        java.util.concurrent.atomic.AtomicReference(java.util.concurrent.CountDownLatch(1))
    }
    val confirmFlag = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    val hostSession = remember { java.util.concurrent.atomic.AtomicReference<LiveSyncHost?>(null) }
    val joinSession = remember { java.util.concurrent.atomic.AtomicReference<LiveSyncJoin?>(null) }

    fun resetConfirm() {
        confirmFlag.set(false)
        confirmLatch.set(java.util.concurrent.CountDownLatch(1))
        confirmed = false
        confirmation = null
    }
    fun awaitLocalConfirm(): Boolean {
        val latch = confirmLatch.get()
        return latch.await(90, java.util.concurrent.TimeUnit.SECONDS) && confirmFlag.get()
    }
    fun finishLive(remote: ByteArray?, failure: Throwable?) {
        mainHandler.post {
            liveMode = ""
            confirmation = null
            if (remote != null) {
                // May stop at the security-approval dialog; the
                // callback reports applied/cancelled exactly.
                applyPayload(remote) { summary, _ ->
                    message = summary ?: if (arabic) {
                        "وصلت بيانات مش صالحة، ما اتغيرش حاجة عندك."
                    } else {
                        "Received invalid data; nothing on this device changed."
                    }
                    onStatus(message)
                }
            } else {
                message = if (arabic) {
                    "المزامنة ما كملتش: البصمة ما اتأكدتش أو الوقت خلص أو اتلغت. ما اتنقلش أي بيانات."
                } else {
                    "Sync did not finish: fingerprint not confirmed, timeout, or cancelled. No data moved."
                }
                onStatus(message)
            }
        }
    }
    fun cancelLive() {
        confirmFlag.set(false)
        confirmLatch.get().countDown()
        hostSession.get()?.cancel()
        joinSession.get()?.cancel()
        liveMode = ""
        confirmation = null
    }
    DisposableEffect(Unit) {
        onDispose {
            confirmFlag.set(false)
            confirmLatch.get().countDown()
            hostSession.get()?.cancel()
            joinSession.get()?.cancel()
        }
    }
    fun localAddresses(): List<String> = runCatching {
        java.net.NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<java.net.Inet4Address>()
            .filter { it.isSiteLocalAddress }
            .mapNotNull { it.hostAddress }
            .distinct()
    }.getOrDefault(emptyList())

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val bytes = BackupCrypto.encrypt(buildPayload(includeHistory), passphrase.toCharArray())
            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: error("no output stream")
        }.onSuccess {
            passphrase = ""
            message = if (arabic) "اتحفظت النسخة المشفرة في المكان اللي اخترته. إحنا ما رفعناهاش لأي مكان."
            else "Encrypted backup saved where you chose. We uploaded it nowhere."
        }.onFailure {
            message = if (arabic) "ما قدرناش نحفظ النسخة: ${it.message}" else "Could not save backup: ${it.message}"
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("no input stream")
            BackupCrypto.decrypt(bytes, passphrase.toCharArray())
        }.onSuccess { plain ->
            applyPayload(plain) { summary, applied ->
                if (applied) passphrase = ""
                message = summary ?: if (arabic) {
                    "الملف اتفتح بس بياناته مش صالحة. ما اتغيرش أي بيانات."
                } else {
                    "The file opened but its data is invalid. Nothing was changed."
                }
                onStatus(message)
            }
        }.onFailure {
            message = if (arabic) "كلمة السر غلط أو الملف تالف. ما اتغيرش أي بيانات."
            else "Wrong passphrase or damaged file. Nothing was changed."
        }
    }

    Sheet(if (arabic) "المزامنة المحلية" else "Local sync", onClose, arabic) {
        Text(
            if (arabic) "من غير حساب جوجل ومن غير خادم. اربط جهاز تاني على نفس الواي فاي، أو احفظ ملف نسخة مشفرة بنفسك. مفيش باسورد جوجل ولا باسوردات مواقع في المزامنة أبدًا."
            else "No Google account and no server. Pair another device on the same Wi-Fi, or keep an encrypted backup file yourself. No Google password or website passwords ever sync.",
            fontSize = 13.sp, color = Color(0xFF55665F),
        )
        Text(
            if (arabic) "ربط مباشر على نفس الواي فاي" else "Direct link on the same Wi-Fi",
            fontWeight = FontWeight.Bold, color = Color(0xFF073B3A),
        )
        Text(
            if (arabic)
                "الجهازين بيبدّلوا العلامات والإعدادات والتصاميم مشفرة ويدمجوها من غير حذف. قوائم HaGeZi نفسها ما بتتنقلش، اختيارها بس وبتتنزّل رسميًا على الجهاز التاني."
                else "Both devices exchange bookmarks, settings and designs encrypted and merge without deleting. HaGeZi list files do not transfer; only the choice does, re-downloaded officially on the other device.",
            fontSize = 12.sp, color = Color(0xFF55665F),
        )
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(Color(0xFFFFFDF6)).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(if (arabic) "ضمّن السجل في المزامنة والنسخة" else "Include history in sync and backup", fontSize = 14.sp)
                Text(
                    if (arabic) "مقفول افتراضيًا. العلامات والإعدادات والتصاميم بس من غيره."
                    else "Off by default. Bookmarks, settings and designs only without it.",
                    fontSize = 11.sp, color = Color(0xFF68766F),
                )
            }
            Switch(checked = includeHistory, onCheckedChange = { includeHistory = it })
        }
        if (liveMode.isEmpty()) {
            Button(
                onClick = {
                    resetConfirm()
                    val host = LiveSyncHost(
                        payload = buildPayload(includeHistory),
                        onConfirmation = { value ->
                            mainHandler.post { confirmation = value }
                        },
                        awaitConfirm = { awaitLocalConfirm() },
                    )
                    hostSession.set(host)
                    val addresses = localAddresses()
                    hostAddress = if (addresses.isEmpty()) {
                        if (arabic) "مش لاقي عنوان واي فاي محلي، اتأكد إن الواي فاي شغال."
                        else "No local Wi-Fi address found; check Wi-Fi is on."
                    } else {
                        addresses.joinToString("  ·  ") { "$it:${host.port}" }
                    }
                    liveMode = "host"
                    message = ""
                    Thread {
                        runCatching { host.run() }
                            .onSuccess { finishLive(it, null) }
                            .onFailure { finishLive(null, it) }
                    }.start()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (arabic) "اعرض عنوان الربط على الجهاز ده" else "Show pairing address on this device")
            }
            OutlinedTextField(
                value = joinAddress,
                onValueChange = { joinAddress = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = {
                    Text(
                        if (arabic) "عنوان الجهاز التاني (مثال 192.168.1.5:54321)"
                        else "Other device address (e.g. 192.168.1.5:54321)",
                    )
                },
            )
            Button(
                onClick = {
                    val parts = joinAddress.trim().split(":")
                    val port = parts.getOrNull(1)?.toIntOrNull()
                    if (parts.size != 2 || port == null || port !in 1..65535) {
                        message = if (arabic) "اكتب العنوان بصيغة IP:port."
                        else "Enter the address as IP:port."
                        return@Button
                    }
                    if (!isPrivateLanIpv4(parts[0].trim())) {
                        message = if (arabic) {
                            "المزامنة على نفس الواي فاي بس: اكتب عنوان شبكة محلية خاصة زي 192.168.1.5، مش عنوان عام أو اسم موقع."
                        } else {
                            "Sync is same-Wi-Fi only: enter a private local address like 192.168.1.5, not a public address or hostname."
                        }
                        return@Button
                    }
                    resetConfirm()
                    val join = LiveSyncJoin(
                        hostAddress = parts[0].trim(),
                        port = port,
                        payload = buildPayload(includeHistory),
                        onConfirmation = { value ->
                            mainHandler.post { confirmation = value }
                        },
                        awaitConfirm = { awaitLocalConfirm() },
                    )
                    joinSession.set(join)
                    liveMode = "join"
                    message = if (arabic) "بنتصل بالجهاز التاني…" else "Connecting to the other device…"
                    Thread {
                        runCatching { join.run() }
                            .onSuccess { finishLive(it, null) }
                            .onFailure { finishLive(null, it) }
                    }.start()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (arabic) "اربط بالجهاز التاني وزامن" else "Connect to the other device and sync")
            }
        } else {
            if (liveMode == "host") {
                Text(
                    if (arabic) "على الجهاز التاني افتح المزامنة المحلية واكتب:" else "On the other device, open local sync and enter:",
                    fontSize = 13.sp,
                )
                Text(hostAddress, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color(0xFF073B3A))
                Text(
                    if (arabic) {
                        "مفيش كود ربط. الاتصال لمرة واحدة وبيتلغي بعد دقيقتين من غير اتصال. " +
                            "لما الجهاز التاني يتصل، هتظهر بصمة وعبارة هنا وهناك؛ لازم يطابقوا بالحرف قبل التأكيد. " +
                            "الجهازين لازم يكونوا على نفس الواي فاي، وبعض الراوترات بتعزل الأجهزة عن بعضها."
                    } else {
                        "There is no pairing code. The connection is one-time and expires after two minutes. " +
                            "When the other device connects, a fingerprint and phrase appear on both; they must match exactly before you confirm. " +
                            "Both devices must share the same Wi-Fi; some routers isolate devices."
                    },
                    fontSize = 12.sp, color = Color(0xFF68766F),
                )
            } else {
                Text(
                    if (arabic) "متصل، مستني تأكيد البصمة والعبارة على الجهازين…" else "Connected, waiting for fingerprint and phrase confirmation on both devices…",
                    fontSize = 13.sp,
                )
            }
            confirmation?.let { liveConfirmation ->
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFFFFF3D6)).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        if (arabic) {
                            "عبارة التأكيد: ${liveConfirmation.phrase}"
                        } else {
                            "Confirmation phrase: ${liveConfirmation.phrase}"
                        },
                        fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF073B3A),
                    )
                    Text(
                        if (arabic) "بصمة الجلسة:" else "Session fingerprint:",
                        fontSize = 12.sp, color = Color(0xFF55665F),
                    )
                    Text(
                        liveConfirmation.fingerprint,
                        fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        color = Color(0xFF073B3A),
                        style = TextStyle(textDirection = TextDirection.Ltr),
                    )
                    Text(
                        if (arabic) {
                            "قارن العبارة والبصمة مجموعة مجموعة مع الجهاز التاني. لو متطابقين بالحرف، أكّد على الجهازين. لو أي اختلاف، إلغي فورًا وما تأكدش."
                        } else {
                            "Compare the phrase and fingerprint group by group with the other device. If they match exactly, confirm on both. If anything differs, cancel immediately."
                        },
                        fontSize = 12.sp, color = Color(0xFF55665F),
                    )
                    Button(
                        onClick = {
                            confirmed = true
                            confirmFlag.set(true)
                            confirmLatch.get().countDown()
                        },
                        enabled = !confirmed,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            when {
                                confirmed && arabic -> "أكّدت هنا، مستني الجهاز التاني…"
                                confirmed -> "Confirmed here, waiting for the other device…"
                                arabic -> "البصمة والعبارة متطابقين، أكّد المزامنة"
                                else -> "Fingerprint and phrase match, confirm sync"
                            },
                        )
                    }
                }
            }
            TextButton(onClick = { cancelLive() }) {
                Text(if (arabic) "إلغاء الربط" else "Cancel pairing", color = Color(0xFF8C1D18))
            }
        }
        Text(
            if (arabic) "نسخة احتياطية مشفرة في ملف" else "Encrypted backup file",
            fontWeight = FontWeight.Bold, color = Color(0xFF073B3A),
        )
        OutlinedTextField(
            value = passphrase,
            onValueChange = { passphrase = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = {
                Text(
                    if (arabic) "كلمة سر ملف النسخة اللي تخترعها انت"
                    else "Backup-file passphrase you invent",
                )
            },
        )
        Text(
            if (arabic) "دي مش باسورد جوجل ولا باسورد موقع، وما بتتبعتش لأي مكان. لو نسيتها الملف ما يتفتحش."
            else "This is not a Google or website password and is sent nowhere. If you forget it, the file cannot be opened.",
            fontSize = 12.sp, color = Color(0xFF8C1D18),
        )
        Button(
            onClick = {
                if (checkExportPassphrase(passphrase) != PassphraseCheck.OK) {
                    message = if (arabic) "اختار كلمة سر ملف من ٨ حروف أو أكتر." else "Choose a file passphrase of 8+ characters."
                } else {
                    exportLauncher.launch("pharaoh-ghost-backup.pgsync")
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (arabic) "تصدير نسخة مشفرة .pgsync" else "Export encrypted backup .pgsync") }
        Button(
            onClick = {
                if (checkImportPassphrase(passphrase) != PassphraseCheck.OK) {
                    message = if (arabic) "اكتب كلمة سر الملف الأول، وبعدين اختار الملف."
                    else "Type the file passphrase first, then choose the file."
                } else {
                    importLauncher.launch(arrayOf("*/*"))
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (arabic) "استيراد نسخة مشفرة" else "Import encrypted backup") }
        if (message.isNotEmpty()) {
            Text(message, fontSize = 13.sp, color = Color(0xFF31524C))
        }
    }
}

private fun parseOmnibox(input: String, arabic: Boolean): String = parseOmniboxInput(input, arabic)

@SuppressLint("SetJavaScriptEnabled")
private fun createWebView(
    context: android.content.Context,
    onBlocked: (BlockSource) -> Unit,
    protectionEnabled: () -> Boolean,
    filterProvider: () -> MergedFilterEngine,
    onMainFrameBlocked: (String, Boolean) -> Unit,
    onWarning: (WarningPageState) -> Unit = {},
    isSessionDangerAllowed: (String?) -> Boolean = { false },
    onSafeBrowsingPending: (SafeBrowsingResponseCompat) -> Unit = {},
    onPage: (String?, String?) -> Unit,
    onStatus: (String) -> Unit,
    onRendererGone: () -> Unit,
    onShowFileChooser: (ValueCallback<Array<AndroidUri>>) -> Boolean,
    onSitePermissionRequest: (PermissionRequest) -> Unit = { it.deny() },
    onPermissionRequestCanceled: (PermissionRequest) -> Unit = {},
    onGeolocation: (String, GeolocationPermissions.Callback) -> Unit =
        { origin, callback -> callback.invoke(origin, false, false) },
    onJsDialog: (
        String?, JsDialogKind, String, String, (Boolean, String?) -> Unit,
    ) -> Unit = { _, _, _, _, finish -> finish(false, null) },
    onShowCustomView: (View, WebChromeClient.CustomViewCallback) -> Unit =
        { _, callback -> callback.onCustomViewHidden() },
    onHideCustomView: () -> Unit = {},
    onMainFrameStarted: () -> Unit = {},
    popupBlockerEnabled: () -> Boolean = { true },
    onPopupBlocked: () -> Unit = {},
    onOpenPopupTab: (String) -> Unit = {},
    popupFallbackScript: () -> String? = { null },
    initialDesktopMode: Boolean = false,
    initialTextZoom: Int = 100,
    onDownloadRequest: (
        String, String?, String?, String?, Long, WebView?, String?,
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onBlockedMainFrameData: () -> Unit = {},
    onFavicon: (Bitmap) -> Unit = {},
    onPageFinishedCapture: () -> Unit = {},
    // Phase 16: main-frame GET link taps are cleaned (tracking
    // parameters removed, HTTP upgraded) before loading; external
    // schemes stop at the caller's confirmation dialog; main-frame
    // connection errors are reported so an unanswered HTTPS upgrade
    // can offer its explicit plain-HTTP choice.
    navigationCleaner: (String) -> CleanedNavigation = { url ->
        CleanedNavigation(url, null, null)
    },
    onCleanedNavigation: (CleanedNavigation) -> Unit = {},
    onExternalApp: (String) -> Unit = {},
    onMainFrameError: (String?, Int) -> Unit = { _, _ -> },
): WebView {
    val webView = WebView(context)
    CookieManager.getInstance().setAcceptCookie(true)
    webView.layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
    )
    with(webView.settings) {
        javaScriptEnabled = true
        domStorageEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        setSupportMultipleWindows(true)
        setGeolocationEnabled(true)
        javaScriptCanOpenWindowsAutomatically = false
        textZoom = initialTextZoom
        useWideViewPort = initialDesktopMode
        loadWithOverviewMode = initialDesktopMode
        if (initialDesktopMode) userAgentString = DESKTOP_UA
    }
    if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
        WebSettingsCompat.setSafeBrowsingEnabled(webView.settings, true)
    }
    webView.webChromeClient = object : WebChromeClient() {
        override fun onCreateWindow(
            view: WebView,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message,
        ): Boolean {
            // Native popup guard: a window that opens without a real user
            // gesture is stopped; a link the user tapped opens as a tab.
            if (popupBlockerEnabled() && !isUserGesture) {
                onPopupBlocked()
                return false
            }
            val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
            val popup = WebView(view.context)
            var delivered = false
            fun deliver(url: String?) {
                if (delivered || url == null) return
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    delivered = true
                    onOpenPopupTab(url)
                    popup.post { popup.destroy() }
                } else if (mainFrameIdentity(url, isMainFrame = true) ==
                    MainFrameIdentity.OPAQUE_BLOB ||
                    mainFrameIdentity(url, isMainFrame = true) ==
                    MainFrameIdentity.OPAQUE_ABOUT ||
                    mainFrameIdentity(url, isMainFrame = true) ==
                    MainFrameIdentity.BLOCKED_DATA
                ) {
                    // A popup blob/about/data page has no trustworthy
                    // top-level identity in a new tab; destroy it
                    // instead of presenting the opener's identity.
                    delivered = true
                    onBlockedMainFrameData()
                    popup.post { popup.destroy() }
                } else if (classifyExternalScheme(
                        AndroidUri.parse(url).scheme,
                    ) != ExternalDestination.INTERNAL
                ) {
                    // A tapped link opening a window to another app
                    // still stops at the confirmation dialog.
                    delivered = true
                    onExternalApp(url)
                    popup.post { popup.destroy() }
                }
            }
            popup.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    v: WebView,
                    request: WebResourceRequest,
                ): Boolean {
                    deliver(request.url.toString())
                    return true
                }
                override fun onPageStarted(v: WebView, url: String?, favicon: Bitmap?) {
                    deliver(url)
                }
            }
            transport.webView = popup
            resultMsg.sendToTarget()
            return true
        }
        override fun onShowFileChooser(
            view: WebView,
            filePathCallback: ValueCallback<Array<AndroidUri>>,
            fileChooserParams: FileChooserParams,
        ): Boolean = onShowFileChooser(filePathCallback)

        // Phase 12: getUserMedia. Default deny; the app gate decides
        // per origin and grants only requested+approved resources
        // after the Android runtime permission is actually held.
        override fun onPermissionRequest(request: PermissionRequest) {
            onSitePermissionRequest(request)
        }

        override fun onPermissionRequestCanceled(request: PermissionRequest) {
            onPermissionRequestCanceled(request)
        }

        override fun onGeolocationPermissionsShowPrompt(
            origin: String,
            callback: GeolocationPermissions.Callback,
        ) {
            onGeolocation(origin, callback)
        }

        override fun onGeolocationPermissionsHidePrompt() {
            // The native dialog owns dismissal; nothing extra to hide.
        }

        // Phase 12: native JS dialogs with the origin isolated LTR,
        // so a page cannot imitate app UI. Returning true means we
        // handle the result ourselves, including cancel on back.
        override fun onJsAlert(
            view: WebView,
            url: String?,
            message: String?,
            result: JsResult,
        ): Boolean {
            onJsDialog(url, JsDialogKind.ALERT, message ?: "", "") { confirmed, _ ->
                if (confirmed) result.confirm() else result.cancel()
            }
            return true
        }

        override fun onJsConfirm(
            view: WebView,
            url: String?,
            message: String?,
            result: JsResult,
        ): Boolean {
            onJsDialog(url, JsDialogKind.CONFIRM, message ?: "", "") { confirmed, _ ->
                if (confirmed) result.confirm() else result.cancel()
            }
            return true
        }

        override fun onJsPrompt(
            view: WebView,
            url: String?,
            message: String?,
            defaultValue: String?,
            result: JsPromptResult,
        ): Boolean {
            onJsDialog(
                url, JsDialogKind.PROMPT, message ?: "", defaultValue ?: "",
            ) { confirmed, text ->
                if (confirmed) result.confirm(text ?: "") else result.cancel()
            }
            return true
        }

        // Phase 12: fullscreen video. The app hosts the custom view
        // above all browser chrome; hide restores the UI untouched.
        override fun onReceivedIcon(view: WebView, icon: Bitmap?) {
            // Site icon for the tab switcher; stored app-private by
            // the caller, never synced or backed up.
            if (icon != null) onFavicon(icon)
        }

        override fun onShowCustomView(
            view: View,
            callback: CustomViewCallback,
        ) {
            onShowCustomView(view, callback)
        }

        override fun onHideCustomView() {
            onHideCustomView()
        }
    }
    webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, contentLength ->
        // Phase 16.1: stop at the confirmation gate. Nothing is
        // enqueued here. The session cookie for the download origin
        // travels in memory only and is sent back to that exact
        // origin only; blob: bytes are fetched from this WebView
        // after confirmation.
        val cookie = if (url.startsWith("http://") ||
            url.startsWith("https://")
        ) {
            runCatching { CookieManager.getInstance().getCookie(url) }
                .getOrNull()
        } else {
            null
        }
        onDownloadRequest(
            url, userAgent, contentDisposition, mimeType, contentLength,
            webView, cookie,
        )
    }
    webView.webViewClient = object : WebViewClientCompat() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url
            val scheme = url.scheme?.lowercase()
            if ((scheme == "http" || scheme == "https") && request.isForMainFrame &&
                protectionEnabled() &&
                filterProvider().decide(url.host).decision == FilterDecision.BLOCK
            ) {
                // Link tap to a listed domain, stopped before loading:
                // previous page, tab title and address stay intact and
                // only the transient notice shows (14.1).
                onMainFrameBlocked(url.toString(), false)
                return true
            }
            if (scheme == "http" || scheme == "https") {
                // Phase 16: a user-tapped main-frame GET link loses
                // known tracking parameters and upgrades HTTP to
                // HTTPS. POST navigations and server redirects are
                // never rewritten, so login/payment flows keep their
                // exact addresses and bodies.
                if (request.isForMainFrame &&
                    request.method.equals("GET", ignoreCase = true) &&
                    !request.isRedirect
                ) {
                    val cleaned = navigationCleaner(url.toString())
                    if (cleaned.url != url.toString()) {
                        onCleanedNavigation(cleaned)
                        view.loadUrl(cleaned.url)
                        return true
                    }
                    onCleanedNavigation(cleaned)
                }
                return false
            }
            val identity = mainFrameIdentity(
                url.toString(), request.isForMainFrame,
            )
            if (identity == MainFrameIdentity.BLOCKED_DATA) {
                // Top-level data: is blocked so it can never present
                // the previous site's address/shield. Subframe data:
                // remains ordinary page content.
                onBlockedMainFrameData()
                return true
            }
            if (scheme == "about" || scheme == "data" || scheme == "blob") {
                // Main-frame blob/about loads, but onPageStarted
                // immediately replaces tab identity with the opaque
                // sentinel. Subframes do not change top identity.
                return false
            }
            // tel:, mailto:, sms:, geo:, intent: and friends leave the
            // browser only after the user's explicit confirmation in
            // the native dialog (phase 16); blocked schemes (file:,
            // content:, javascript:) are refused there outright.
            // Nothing is launched from here any more.
            onExternalApp(url.toString())
            return true
        }

        override fun shouldInterceptRequest(
            view: WebView,
            request: WebResourceRequest,
        ): WebResourceResponse? {
            if (!protectionEnabled()) return null
            val host = request.url.host
            if (request.isForMainFrame) {
                // Server redirects can land on a listed domain without
                // shouldOverrideUrlLoading firing. Answer empty, stop,
                // and let the caller go back to the previous page with
                // the transient notice; no blocked page is served and
                // there is no bypass (14.1).
                return if (filterProvider().decide(host).decision ==
                    FilterDecision.BLOCK
                ) {
                    val blockedUrl = request.url.toString()
                    view.post {
                        view.stopLoading()
                        onMainFrameBlocked(blockedUrl, true)
                    }
                    WebResourceResponse(
                        "text/plain", "utf-8", 204, "Blocked by Pharaoh Ghost",
                        mapOf("Cache-Control" to "no-store"),
                        ByteArrayInputStream(ByteArray(0)),
                    )
                } else null
            }
            // Subresource blocking stays silent apart from the
            // shield counter, attributed to its list source (14.1).
            val merged = filterProvider().decide(host)
            return if (merged.decision == FilterDecision.BLOCK) {
                val source = merged.source ?: BlockSource.BUILT_IN
                view.post { onBlocked(source) }
                WebResourceResponse(
                    "text/plain",
                    "utf-8",
                    204,
                    "Blocked by Pharaoh Ghost",
                    mapOf("Cache-Control" to "no-store"),
                    ByteArrayInputStream(ByteArray(0)),
                )
            } else {
                null
            }
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                onMainFrameStarted()
            }
            onStatus("")
            // Fallback only when this device's WebView cannot run
            // document-start scripts; later than document-start, so a
            // popup fired in the first moments can slip through.
            val fallback = popupFallbackScript()
            if (fallback != null && popupBlockerEnabled() && url != null &&
                (url.startsWith("http://") || url.startsWith("https://"))
            ) {
                view.evaluateJavascript(fallback, null)
            }
            // For blob/about, view.title may still be the previous
            // page's; the caller replaces identity from the URL.
            onPage(view.title, url)
        }

        override fun onPageFinished(view: WebView, url: String?) {
            CookieManager.getInstance().flush()
            onPage(view.title, url)
            // A finished main-frame load settles any HTTPS upgrade:
            // no fallback dialog may appear for it afterwards.
            if (url != null && url.startsWith("http")) {
                onCleanedNavigation(CleanedNavigation(url, null, null))
                onPageFinishedCapture()
            }
        }

        override fun onReceivedError(
            view: WebView,
            request: WebResourceRequest,
            error: androidx.webkit.WebResourceErrorCompat,
        ) {
            // Main frame only: the caller decides whether this was an
            // unanswered HTTPS upgrade that earns the explicit
            // plain-HTTP choice. Everything else keeps WebView's own
            // error page; SSL errors never arrive here.
            if (request.isForMainFrame) {
                val failingUrl = request.url?.toString()
                val errorCode = error.errorCode
                view.post { onMainFrameError(failingUrl, errorCode) }
            }
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            // Owner decision: SSL errors have NO proceed path at all,
            // for the main page or any subresource. Only a main-page
            // error earns the native red warning page; a subresource
            // error is cancelled silently so a page is not hijacked
            // by one bad embedded host.
            handler.cancel()
            val errorHost = hostOfUrl(error.url)
            val pageHost = hostOfUrl(view.url)
            if (errorHost != null && (pageHost == null || errorHost == pageHost)) {
                val state = WarningPageState(
                    kind = WarningKind.SSL,
                    tabId = 0, // caller stamps the real tab id
                    url = error.url ?: "",
                    host = errorHost,
                    sslReason = sslReasonForPrimaryError(error.primaryError),
                    returnToPreviousPage = true,
                )
                view.post {
                    view.stopLoading()
                    onWarning(state)
                }
            }
        }

        override fun onSafeBrowsingHit(
            view: WebView,
            request: WebResourceRequest,
            threatType: Int,
            callback: SafeBrowsingResponseCompat,
        ) {
            val url = request.url.toString()
            val host = request.url.host
            if (isSessionDangerAllowed(host)) {
                // User already proceeded past this exact domain in
                // this session; report=false keeps it private.
                callback.proceed(false)
                return
            }
            // Hold the response: the native red page decides. Back
            // calls backToSafety, proceed-after-details calls proceed.
            onSafeBrowsingPending(callback)
            val state = WarningPageState(
                kind = WarningKind.SAFE_BROWSING,
                tabId = 0, // caller stamps the real tab id
                url = url,
                host = host ?: url,
                safeThreat = safeThreatForType(threatType),
                returnToPreviousPage = true,
            )
            view.post { onWarning(state) }
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            onStatus("تعطلت عملية عرض الصفحة، رجعناك للرئيسية والتبويبات التانية سليمة.")
            view.post { onRendererGone() }
            return true
        }
    }
    return webView
}

@Composable
private fun OnboardingChoiceCard(
    title: String,
    body: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (selected) Color(0xFFEAF2EC) else Color(0xFFFFFDF6))
            .clickable { onClick() }.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            (if (selected) "● " else "○ ") + title,
            fontWeight = FontWeight.Bold, color = Color(0xFF073B3A),
        )
        Text(body, fontSize = 12.sp, color = Color(0xFF55665F))
    }
}

/**
 * "Make Pharaoh Ghost the default browser" button, shared by the
 * welcome flow and Settings.
 *
 * Phase 16.1 fix (owner device report: the button "does not work"
 * on Galaxy Tab A9+ / One UI 7): the old code fired
 * createRequestRoleIntent with plain startActivity and never read
 * a result, so a system refusal/decline was completely silent —
 * the tap looked dead. Now the role request goes through an
 * ActivityResult launcher, the held state is re-read afterwards,
 * and EVERY outcome ends in a visible Arabic/English message:
 * already default, became default, declined/refused (with a
 * one-tap fallback to the system default-apps settings), settings
 * opened, or a clear error with the manual path.
 */
@Composable
internal fun DefaultBrowserButton(arabic: Boolean) {
    val context = LocalContext.current
    var message by remember { mutableStateOf("") }
    var showSettingsFallback by remember { mutableStateOf(false) }

    fun openDefaultAppsSettings() {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            )
        }.onSuccess {
            showSettingsFallback = false
            message = if (arabic) {
                "فتحنا إعدادات الجهاز: اختار «المتصفح الافتراضي» وبعدين «الشبح الفرعوني»."
            } else {
                "Opened device settings: choose \u201cDefault browser app\u201d, then \u201cPharaoh Ghost\u201d."
            }
        }.onFailure {
            message = if (arabic) {
                "ما قدرناش نفتح إعدادات المتصفح الافتراضي على الجهاز ده. اعملها يدويًا: إعدادات الجهاز ← التطبيقات ← التطبيقات الافتراضية ← المتصفح ← الشبح الفرعوني."
            } else {
                "Could not open the default-browser settings on this device. Do it manually: device Settings \u2192 Apps \u2192 Default apps \u2192 Browser \u2192 Pharaoh Ghost."
            }
        }
    }

    fun roleHeldNow(): Boolean? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val held = runCatching {
                context.getSystemService(RoleManager::class.java)
                    ?.isRoleHeld(RoleManager.ROLE_BROWSER)
            }.getOrNull()
            if (held != null) return held
        }
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
                .addCategory(Intent.CATEGORY_BROWSABLE)
            val resolved = context.packageManager.resolveActivity(
                intent, PackageManager.MATCH_DEFAULT_ONLY,
            )
            resolved?.activityInfo?.packageName == context.packageName
        }.getOrNull()
    }

    val roleRequestLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        // Whatever the system dialog did, re-read reality and say it.
        when (roleHeldNow()) {
            true -> {
                showSettingsFallback = false
                message = if (arabic) {
                    "تمام 👻 الشبح الفرعوني بقى متصفحك الافتراضي."
                } else {
                    "Done 👻 Pharaoh Ghost is now your default browser."
                }
            }
            else -> {
                showSettingsFallback = true
                message = if (arabic) {
                    "لسه مش الافتراضي. ممكن تكون رفضت الطلب أو النظام ما كمّلوش. جرّب من إعدادات التطبيقات الافتراضية:"
                } else {
                    "Not the default yet. The request may have been declined or the system did not complete it. Try the default-apps settings:"
                }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Button(
            onClick = {
                showSettingsFallback = false
                launchDefaultBrowserRequest(
                    context, arabic,
                    onMessage = { message = it },
                    onRequestRole = { intent ->
                        runCatching { roleRequestLauncher.launch(intent) }
                            .onFailure {
                                showSettingsFallback = true
                                message = if (arabic) {
                                    "طلب النظام ما اتفتحش على الجهاز ده. جرّب من إعدادات التطبيقات الافتراضية:"
                                } else {
                                    "The system request could not open on this device. Try the default-apps settings:"
                                }
                            }
                    },
                    onOpenSettings = { openDefaultAppsSettings() },
                )
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .semantics {
                    contentDescription = if (arabic) {
                        "خلّي الشبح الفرعوني المتصفح الافتراضي"
                    } else {
                        "Make Pharaoh Ghost the default browser"
                    }
                },
        ) {
            Text(
                if (arabic) "خلّي الشبح الفرعوني المتصفح الافتراضي (اختياري)"
                else "Make Pharaoh Ghost the default browser (optional)",
            )
        }
        if (message.isNotEmpty()) {
            Text(
                message, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                color = Color(0xFF06424A),
            )
        }
        if (showSettingsFallback) {
            OutlinedButton(
                onClick = { openDefaultAppsSettings() },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(
                    if (arabic) {
                        "افتح إعدادات التطبيقات الافتراضية"
                    } else {
                        "Open default-apps settings"
                    },
                )
            }
        }
    }
}

private fun launchDefaultBrowserRequest(
    context: android.content.Context,
    arabic: Boolean,
    onMessage: (String) -> Unit,
    onRequestRole: (Intent) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val sdk = Build.VERSION.SDK_INT
    var roleManager: RoleManager? = null
    var roleAvailable: Boolean? = null
    var roleHeld: Boolean? = null
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        runCatching {
            roleManager = context.getSystemService(RoleManager::class.java)
            roleAvailable = roleManager?.isRoleAvailable(RoleManager.ROLE_BROWSER)
            roleHeld = roleManager?.isRoleHeld(RoleManager.ROLE_BROWSER)
        }
    }
    if (roleHeld == null) {
        roleHeld = runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
                .addCategory(Intent.CATEGORY_BROWSABLE)
            val resolved = context.packageManager.resolveActivity(
                intent, PackageManager.MATCH_DEFAULT_ONLY,
            )
            resolved?.activityInfo?.packageName == context.packageName
        }.getOrNull()
    }
    when (defaultBrowserAction(sdk, roleAvailable, roleHeld)) {
        DefaultBrowserAction.ALREADY_DEFAULT -> onMessage(
            if (arabic) "الشبح الفرعوني هو متصفحك الافتراضي بالفعل 👻"
            else "Pharaoh Ghost is already your default browser 👻",
        )
        DefaultBrowserAction.REQUEST_ROLE -> {
            val manager = roleManager
            if (manager == null ||
                Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
            ) {
                onOpenSettings()
            } else {
                // Started FOR RESULT by the caller (16.1): a silent
                // refusal can no longer look like a dead button.
                runCatching {
                    onRequestRole(
                        manager.createRequestRoleIntent(RoleManager.ROLE_BROWSER),
                    )
                }.onFailure { onOpenSettings() }
            }
        }
        DefaultBrowserAction.OPEN_SETTINGS -> onOpenSettings()
    }
}

@Composable
internal fun OnboardingSheet(
    arabic: Boolean,
    protectionOn: Boolean,
    historyRetentionDays: Int,
    onLanguageChange: (Boolean) -> Unit,
    onFinish: (OnboardingChoices) -> Unit,
    initialThemeId: String? = DEFAULT_THEME_ID,
) {
    var step by remember { mutableIntStateOf(0) }
    // Phase 16.2: welcome theme step, Pirate Phantom recommended
    // and pre-selected; skipping applies it (recommended path).
    var themeId by remember {
        mutableStateOf<String?>(
            initialThemeId?.takeIf { it in ONBOARDING_THEME_IDS }
                ?: DEFAULT_THEME_ID,
        )
    }
    var protection by remember {
        mutableStateOf(
            if (protectionOn) OnboardingProtection.STANDARD else OnboardingProtection.OFF,
        )
    }
    var downloadProMini by remember { mutableStateOf(true) }
    var retention by remember { mutableIntStateOf(historyRetentionDays) }
    val context = LocalContext.current
    Box(
        modifier = Modifier.fillMaxSize().background(Color(0xFFFFF6DF)),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 640.dp).fillMaxSize()
                .verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (arabic) "خطوة ${step + 1} من 5" else "Step ${step + 1} of 5",
                    fontSize = 12.sp, color = Color(0xFF68766F),
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { onFinish(recommendedOnboardingChoices(arabic)) }) {
                    Text(
                        if (arabic) "تخطي واستخدم الموصى به"
                        else "Skip and use recommended",
                        color = Color(0xFF06424A),
                    )
                }
            }
            when (step) {
                0 -> {
                    val welcomeBitmap = remember {
                        runCatching {
                            context.assets.open("shabahoo_welcome.png").use { input ->
                                BitmapFactory.decodeStream(input)
                            }
                        }.getOrNull()
                    }
                    if (welcomeBitmap != null) {
                        Image(
                            bitmap = welcomeBitmap.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.fillMaxWidth().height(260.dp)
                                .clip(RoundedCornerShape(24.dp)),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        Text("👻", fontSize = 72.sp)
                    }
                    Text(
                        if (arabic) "أهلًا بيك، أنا شبحو 👻" else "Welcome, I am Shabahoo 👻",
                        fontSize = 26.sp, fontWeight = FontWeight.Bold,
                        color = Color(0xFF073B3A),
                    )
                    Text(
                        if (arabic)
                            "شبح فرعوني صاحي من آلاف السنين عشان يطارد الإعلانات، مش يطاردك. كل حاجة مجانية، من غير حساب، ومن غير تبويبات خاصة. اختر لغتك ونكمل في دقيقة."
                        else
                            "A pharaoh ghost awake after thousands of years to haunt ads, not you. Everything is free, with no account and no private tabs. Pick your language and we will finish in a minute.",
                        color = Color(0xFF55665F),
                    )
                    OnboardingChoiceCard(
                        title = "العربية",
                        body = if (arabic) "واجهة عربية من اليمين لليسار، وتقدر تبدلها أي وقت من الإعدادات."
                        else "Arabic right-to-left interface; switch any time in settings.",
                        selected = arabic,
                        onClick = { onLanguageChange(true) },
                    )
                    OnboardingChoiceCard(
                        title = "English",
                        body = if (arabic) "واجهة إنجليزية من اليسار لليمين، وتقدر تبدلها أي وقت من الإعدادات."
                        else "English left-to-right interface; switch any time in settings.",
                        selected = !arabic,
                        onClick = { onLanguageChange(false) },
                    )
                }
                1 -> {
                    // Phase 16.2 welcome theme step (approved
                    // preview): thumbnail cards with a recommended
                    // badge and a selection mark over a live
                    // background preview of the chosen theme.
                    Text(
                        if (arabic) "اختار الثيم بتاعك 👻" else "Choose your theme 👻",
                        fontSize = 22.sp, fontWeight = FontWeight.Bold,
                        color = Color(0xFF073B3A),
                    )
                    Text(
                        if (arabic)
                            "شبح القراصنة موصى به وهو الافتراضي، وتقدر تغيّر الثيم في أي وقت من الإعدادات ← الثيمات. باقي الثيمات بتتنزّل من المتجر بعد الترحيب."
                        else
                            "Pirate Phantom is recommended and is the default; change the theme any time in Settings → Themes. Other themes download from the store after welcome.",
                        color = Color(0xFF55665F),
                    )
                    val previewBitmap = remember(themeId) {
                        themeId?.let { id ->
                            runCatching {
                                // Bundled Pirate Phantom previews at
                                // full quality; others use thumbnails.
                                val asset = if (id == DEFAULT_THEME_ID) {
                                    "themes/pirate-phantom-landscape.webp"
                                } else {
                                    "themes/$id-preview.jpg"
                                }
                                context.assets.open(asset)
                                    .use { BitmapFactory.decodeStream(it) }
                            }.getOrNull()
                        }
                    }
                    if (previewBitmap != null) {
                        Image(
                            bitmap = previewBitmap.asImageBitmap(),
                            contentDescription = themeId?.let {
                                onboardingThemeName(it, arabic)
                            },
                            modifier = Modifier.fillMaxWidth().height(220.dp)
                                .clip(RoundedCornerShape(20.dp)),
                            contentScale = ContentScale.Crop,
                        )
                    }
                    ONBOARDING_THEME_IDS.chunked(2).forEach { rowIds ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            rowIds.forEach { id ->
                                val selected = themeId == id
                                val thumb = remember(id) {
                                    runCatching {
                                        context.assets.open("themes/$id-preview.jpg")
                                            .use { BitmapFactory.decodeStream(it) }
                                    }.getOrNull()
                                }
                                Column(
                                    modifier = Modifier.weight(1f)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(
                                            if (selected) Color(0xFFEAF2EC)
                                            else Color(0xFFFFFDF6),
                                        )
                                        .clickable { themeId = id }
                                        .padding(8.dp)
                                        .semantics {
                                            contentDescription =
                                                onboardingThemeName(id, arabic) +
                                                    if (id == DEFAULT_THEME_ID) {
                                                        if (arabic) " · موصى به"
                                                        else " · recommended"
                                                    } else {
                                                        ""
                                                    }
                                        },
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (thumb != null) {
                                        Image(
                                            bitmap = thumb.asImageBitmap(),
                                            contentDescription = null,
                                            modifier = Modifier.fillMaxWidth()
                                                .height(84.dp)
                                                .clip(RoundedCornerShape(12.dp)),
                                            contentScale = ContentScale.Crop,
                                        )
                                    }
                                    Text(
                                        (if (selected) "✓ " else "") +
                                            onboardingThemeName(id, arabic) +
                                            if (id == DEFAULT_THEME_ID) {
                                                if (arabic) " · موصى به"
                                                else " · recommended"
                                            } else {
                                                ""
                                            },
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF073B3A),
                                    )
                                }
                            }
                            if (rowIds.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                    OnboardingChoiceCard(
                        title = if (arabic) "من غير ثيم" else "No theme",
                        body = if (arabic)
                            "الرئيسية بشكلها العادي من غير صورة خلفية."
                        else "Home in its normal layout with no background image.",
                        selected = themeId == null,
                        onClick = { themeId = null },
                    )
                }
                2 -> {
                    Text(
                        if (arabic) "الحماية على مزاجك" else "Protection your way",
                        fontSize = 22.sp, fontWeight = FontWeight.Bold,
                        color = Color(0xFF073B3A),
                    )
                    Text(
                        if (arabic)
                            "«موصى به» يعني الاختيار المتوازن اللي بنقترحه، مش إجباري ومش مخفي، وتقدر تغيّره أي وقت من الدرع والمتجر."
                        else
                            "“Recommended” means the balanced choice we suggest. It is not forced or hidden, and you can change it any time from the shield and store.",
                        color = Color(0xFF55665F),
                    )
                    OnboardingChoiceCard(
                        title = if (arabic) "حماية قياسية · موصى به" else "Standard protection · recommended",
                        body = if (arabic)
                            "حجب إعلانات ومتتبعات بقوائم HaGeZi وTIF + AdGuard Popup Blocker الأصلي. الدومين المحجوب مش هيفتح وهيفضل مكانك مع تنبيه صغير، وتقدر تعدّل القوائم من المتجر أو توقف الحماية لموقع مفتوح من الدرع."
                        else
                            "Ad and tracker blocking with HaGeZi and TIF lists plus the original AdGuard Popup Blocker. A blocked domain will not open and you stay put with a small notice; adjust the lists in the store, or pause protection for an open site from the shield.",
                        selected = protection == OnboardingProtection.STANDARD,
                        onClick = { protection = OnboardingProtection.STANDARD },
                    )
                    if (protection == OnboardingProtection.STANDARD) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    if (arabic) "نزّل HaGeZi Pro mini دلوقتي · موصى به"
                                    else "Download HaGeZi Pro mini now · recommended",
                                    fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    if (arabic)
                                        "قائمة كاملة مجانية من HaGeZi الرسمي على GitHub، هيشوف عنوان IP ووقت الطلب بس. لو قفلتها، الحماية الأساسية المدمجة شغالة وتقدر تنزّلها بعدين من المتجر."
                                        else "A full free list from official HaGeZi on GitHub, which sees only your IP and request time. If off, the built-in baseline still works and you can download it later from the store.",
                                    fontSize = 12.sp, color = Color(0xFF55665F),
                                )
                            }
                            Switch(
                                checked = downloadProMini,
                                onCheckedChange = { downloadProMini = it },
                            )
                        }
                    }
                    OnboardingChoiceCard(
                        title = if (arabic) "حماية خفيفة" else "Light protection",
                        body = if (arabic)
                            "القائمة الأساسية المدمجة وحاجب النوافذ بس، من غير تنزيل قوائم كاملة. أخف على المواقع، بس إعلانات أكتر هتعدي."
                        else
                            "Built-in baseline and popup blocker only, with no full-list download. Gentler on sites, but more ads get through.",
                        selected = protection == OnboardingProtection.LIGHT,
                        onClick = { protection = OnboardingProtection.LIGHT },
                    )
                    OnboardingChoiceCard(
                        title = if (arabic) "من غير حماية" else "No protection",
                        body = if (arabic)
                            "لا حجب إعلانات ولا حاجب نوافذ. المواقع هتشتغل زي ما هي، بإعلاناتها ونوافذها. تقدر تشغّل الحماية بعدين من الدرع."
                        else
                            "No ad blocking and no popup blocker. Sites work as they are, ads and popups included. You can turn protection on later from the shield.",
                        selected = protection == OnboardingProtection.OFF,
                        onClick = { protection = OnboardingProtection.OFF },
                    )
                }
                3 -> {
                    Text(
                        if (arabic) "سجل التصفح والبحث" else "History and search",
                        fontSize = 22.sp, fontWeight = FontWeight.Bold,
                        color = Color(0xFF073B3A),
                    )
                    Text(
                        if (arabic)
                            "البحث بيروح لـ Google، فكلمات بحثك بتوصل له وممكن يطلب تأكيد إنك مش روبوت حسب نظامه. السجل بيقعد على جهازك، ومش بيظهر في الرئيسية."
                        else
                            "Search goes to Google, so your queries reach Google and it may ask for robot verification under its own systems. History stays on your device and is not shown on Home.",
                        color = Color(0xFF55665F),
                    )
                    listOf(
                        0 to (if (arabic) "ما تمسحش السجل تلقائيًا · موصى به"
                        else "Never auto-delete history · recommended"),
                        30 to (if (arabic) "امسح الأقدم من 30 يوم" else "Delete older than 30 days"),
                        90 to (if (arabic) "امسح الأقدم من 90 يوم" else "Delete older than 90 days"),
                        365 to (if (arabic) "امسح الأقدم من سنة" else "Delete older than a year"),
                    ).forEach { (days, label) ->
                        OnboardingChoiceCard(
                            title = label,
                            body = if (days == 0) {
                                if (arabic) "السجل يفضل لحد ما تمسحه بنفسك من المكتبة أو الإعدادات."
                                else "History stays until you clear it yourself from the library or settings."
                            } else {
                                if (arabic) "اللي أقدم من كده بيتمسح من الجهاز تلقائيًا، ومفيش نسخة عندنا ترجع منه."
                                else "Older entries are deleted from the device automatically, with no copy on our side to restore."
                            },
                            selected = retention == days,
                            onClick = { retention = days },
                        )
                    }
                }
                else -> {
                    Text(
                        if (arabic) "جاهز يا بطل 👻" else "You are ready 👻",
                        fontSize = 22.sp, fontWeight = FontWeight.Bold,
                        color = Color(0xFF073B3A),
                    )
                    Text(
                        if (arabic)
                            "المزامنة محلية بالكامل واختيارية: ربط جهازين على نفس الواي فاي أو ملف نسخة احتياطية مشفر معاك، من غير حساب Google ومن غير خادم، ومفيهاش باسوردات مواقع أبدًا. تقدر تعملها بعدين من الإعدادات."
                            else
                            "Sync is fully local and optional: pair two devices on the same Wi-Fi or keep an encrypted backup file, with no Google account, no server, and never any website passwords. Set it up later in settings.",
                        color = Color(0xFF55665F),
                    )
                    DefaultBrowserButton(arabic = arabic)
                    Text(
                        if (arabic) "لو رفضت، مش هنزن عليك تاني؛ تقدر تعملها من الإعدادات أو إعدادات الجهاز أي وقت."
                        else "If you decline, we will not nag you again; you can do it later from Settings or device settings.",
                        fontSize = 12.sp, color = Color(0xFF68766F),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (step > 0) {
                    TextButton(onClick = { step-- }) {
                        Text(if (arabic) "رجوع" else "Back")
                    }
                }
                Spacer(Modifier.weight(1f))
                Button(onClick = {
                    if (step < 4) step++
                    else onFinish(
                        OnboardingChoices(
                            arabic = arabic,
                            protection = protection,
                            downloadProMini = protection == OnboardingProtection.STANDARD &&
                                downloadProMini,
                            historyRetentionDays = retention,
                            themeId = themeId,
                        ),
                    )
                }) {
                    Text(
                        when {
                            step < 4 && arabic -> "التالي"
                            step < 4 -> "Next"
                            arabic -> "ابدأ التصفح"
                            else -> "Start browsing"
                        },
                    )
                }
            }
        }
    }
}
