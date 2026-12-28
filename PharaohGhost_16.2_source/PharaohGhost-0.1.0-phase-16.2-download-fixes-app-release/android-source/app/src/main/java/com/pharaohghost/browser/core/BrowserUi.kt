package com.pharaohghost.browser.core

import java.io.File

/**
 * UI interaction logic extracted from Compose so it can be tested on
 * the JVM with only the libraries already in the project (no Compose
 * UI Test / Robolectric downloads). MainActivity calls these exact
 * functions from its click handlers, so the tests exercise the same
 * code paths the user's taps take.
 */

data class BrowserTab(
    val id: Int,
    var title: String,
    var url: String,
    var lastUsedAt: Long = 0L,
)

/**
 * A bookmark or history entry. [folder]/[pinned] (bookmarks) and
 * [visitedAt] (history, 0 = unknown) are local-only phase-14 fields;
 * sync and backup keep carrying title+URL only.
 */
data class BrowserLink(
    val title: String,
    val url: String,
    val folder: String = "",
    val pinned: Boolean = false,
    val visitedAt: Long = 0L,
)

const val HOME_URL_CORE = "about:home"

/** Tab strip / tab bar behaviour shared by phone and tablet chrome. */
class TabSession(
    val tabs: MutableList<BrowserTab>,
    initialActiveId: Int,
) {
    var activeId: Int = initialActiveId
        private set

    fun active(): BrowserTab = tabs.first { it.id == activeId }

    fun select(id: Int, nowMillis: Long = System.currentTimeMillis()) {
        val tab = tabs.firstOrNull { it.id == id } ?: return
        activeId = id
        tab.lastUsedAt = nowMillis
        val index = tabs.indexOfFirst { it.id == id }
        if (index >= 0) tabs[index] = tab.copy()
    }

    fun newTab(
        homeTitle: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): BrowserTab {
        val tab = BrowserTab(
            (tabs.maxOfOrNull { it.id } ?: 0) + 1, homeTitle, HOME_URL_CORE,
            lastUsedAt = nowMillis,
        )
        tabs.add(tab)
        activeId = tab.id
        return tab
    }

    /**
     * Close-button behaviour (the tablet × regression): the tab is
     * removed, focus moves to a remaining tab, and closing the last
     * tab opens Home instead of leaving an empty browser.
     */
    fun close(id: Int, homeTitle: String) {
        tabs.removeAll { it.id == id }
        if (tabs.isEmpty()) {
            tabs.add(
                BrowserTab(1, homeTitle, HOME_URL_CORE, System.currentTimeMillis()),
            )
        }
        if (tabs.none { it.id == activeId }) activeId = tabs.last().id
    }

    fun open(url: String, title: String, nowMillis: Long = System.currentTimeMillis()) {
        val tab = active()
        tab.url = url
        tab.title = title
        tab.lastUsedAt = nowMillis
        val index = tabs.indexOfFirst { it.id == tab.id }
        if (index >= 0) tabs[index] = tab.copy()
    }
}

enum class BackAction { CLOSE_OVERLAY, PAGE_BACK, GO_HOME, CLOSE_TAB, EXIT }

/** System Back order: overlay, page history, home, close tab, exit. */
fun backAction(overlayOpen: Boolean, url: String, canGoBack: Boolean, tabCount: Int): BackAction =
    when {
        overlayOpen -> BackAction.CLOSE_OVERLAY
        url != HOME_URL_CORE && canGoBack -> BackAction.PAGE_BACK
        url != HOME_URL_CORE -> BackAction.GO_HOME
        tabCount > 1 -> BackAction.CLOSE_TAB
        else -> BackAction.EXIT
    }

/** Menu bookmark toggle. Returns true if the bookmark was added. */
fun toggleBookmark(bookmarks: MutableList<BrowserLink>, item: BrowserLink): Boolean =
    if (bookmarks.any { it.url == item.url }) {
        bookmarks.removeAll { it.url == item.url }
        false
    } else {
        bookmarks.add(0, item)
        true
    }

/**
 * Home shortcuts: user bookmarks first, then starter defaults,
 * de-duplicated, capped. Recent/history is deliberately NOT part of
 * Home (owner decision 2026-12-24: remove Recent).
 */
fun homeShortcuts(
    bookmarks: List<BrowserLink>,
    defaults: List<BrowserLink>,
    max: Int = 8,
): List<BrowserLink> =
    ((bookmarks.filter { it.pinned } + bookmarks.filter { !it.pinned }).take(4) +
        defaults).distinctBy { it.url }.take(max)

enum class ShieldStatus { HTTPS, HTTP_NOT_SECURE, INTERNAL, OPAQUE_UNTRUSTED }

fun shieldStatus(url: String): ShieldStatus = when {
    isOpaqueTabUrl(url) -> ShieldStatus.OPAQUE_UNTRUSTED
    url.startsWith("https://") -> ShieldStatus.HTTPS
    url.startsWith("http://") -> ShieldStatus.HTTP_NOT_SECURE
    else -> ShieldStatus.INTERNAL
}

enum class PassphraseCheck { OK, TOO_SHORT, EMPTY }

/** Backup-file passphrase rules shown in the local-sync sheet. */
fun checkExportPassphrase(passphrase: String): PassphraseCheck =
    if (passphrase.length >= 8) PassphraseCheck.OK else PassphraseCheck.TOO_SHORT

fun checkImportPassphrase(passphrase: String): PassphraseCheck =
    if (passphrase.isEmpty()) PassphraseCheck.EMPTY else PassphraseCheck.OK

/** Tab-switcher search: local only, matches title or URL. */
fun searchTabs(tabs: List<BrowserTab>, query: String): List<BrowserTab> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return tabs
    return tabs.filter { it.title.lowercase().contains(q) || it.url.lowercase().contains(q) }
}

/** Recently-closed stack: newest first, de-duplicated by URL, capped. */
fun pushRecentlyClosed(
    current: List<BrowserLink>,
    closed: BrowserLink,
    max: Int = 20,
): List<BrowserLink> =
    if (!closed.url.startsWith("http")) current
    else (listOf(closed) + current.filter { it.url != closed.url }).take(max)

/** Page text zoom steps, clamped to a readable range. */
fun stepTextZoom(current: Int, delta: Int): Int = (current + delta).coerceIn(50, 200)

/**
 * One download started by the browser. Phase 16.1: our own engine
 * owns the transfer; the record keeps display metadata, the final
 * destination URI (MediaStore/SAF), the verified SHA-256 and the
 * last error. Cookies are never part of a record. Legacy records
 * from the DownloadManager era have an empty [destUri] and open
 * through DownloadManager as before.
 */
data class DownloadRecord(
    val id: Long,
    val fileName: String,
    val sourceUrl: String,
    val mimeType: String,
    val startedAt: Long,
    val status: Int = 0,
    val downloadedBytes: Long = 0,
    val totalBytes: Long = -1,
    val destUri: String = "",
    val sha256: String = "",
    val expectedSha256: String = "",
    val errorMessage: String = "",
    val etag: String = "",
) {
    val progressPercent: Int?
        get() = if (totalBytes > 0) ((downloadedBytes * 100) / totalBytes).toInt().coerceIn(0, 100) else null
}

object DownloadCodec {
    private fun clean(value: String): String =
        value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()

    fun encode(items: List<DownloadRecord>): String = items.joinToString("\n") {
        listOf(
            it.id.toString(), clean(it.fileName), clean(it.sourceUrl),
            clean(it.mimeType), it.startedAt.toString(), it.status.toString(),
            it.downloadedBytes.toString(), it.totalBytes.toString(),
            clean(it.destUri), clean(it.sha256),
            clean(it.expectedSha256), clean(it.errorMessage),
            clean(it.etag),
        ).joinToString("\t")
    }

    fun decode(raw: String?): List<DownloadRecord> =
        raw.orEmpty().lineSequence().mapNotNull { line ->
            val parts = line.split('\t')
            // Phase-14 lines carry status/bytes; older 5-field lines
            // upgrade with unknown status, refreshed from the system
            // the next time the downloads library opens.
            if (parts.size < 5) return@mapNotNull null
            val id = parts[0].toLongOrNull() ?: return@mapNotNull null
            DownloadRecord(
                id = id,
                fileName = parts[1],
                sourceUrl = parts[2],
                mimeType = parts[3],
                startedAt = parts[4].toLongOrNull() ?: 0L,
                status = parts.getOrNull(5)?.toIntOrNull() ?: 0,
                downloadedBytes = parts.getOrNull(6)?.toLongOrNull() ?: 0L,
                totalBytes = parts.getOrNull(7)?.toLongOrNull() ?: -1L,
                destUri = parts.getOrNull(8).orEmpty(),
                sha256 = parts.getOrNull(9).orEmpty(),
                expectedSha256 = parts.getOrNull(10).orEmpty(),
                errorMessage = parts.getOrNull(11).orEmpty(),
                etag = parts.getOrNull(12).orEmpty(),
            )
        }.toList()
}

enum class OnboardingProtection { STANDARD, LIGHT, OFF }

data class OnboardingChoices(
    val arabic: Boolean = true,
    val protection: OnboardingProtection = OnboardingProtection.STANDARD,
    val downloadProMini: Boolean = true,
    val historyRetentionDays: Int = 0,
    /** Phase 16.2: welcome theme choice; Pirate Phantom recommended. */
    val themeId: String? = DEFAULT_THEME_ID,
)

/** The labelled recommended path; skipping onboarding applies exactly this. */
fun recommendedOnboardingChoices(arabic: Boolean): OnboardingChoices =
    OnboardingChoices(arabic = arabic)

/**
 * URLs to drop from history under a retention choice. Retention 0 means
 * never auto-delete. Entries with no recorded time are kept, because
 * deleting data of unknown age would surprise the user.
 */
fun historyUrlsToPrune(
    urls: List<String>,
    visitedAtMillis: Map<String, Long>,
    retentionDays: Int,
    nowMillis: Long,
): Set<String> {
    if (retentionDays <= 0) return emptySet()
    val cutoff = nowMillis - retentionDays.toLong() * 24L * 60L * 60L * 1000L
    return urls.filter { url ->
        val visitedAt = visitedAtMillis[url]
        visitedAt != null && visitedAt < cutoff
    }.toSet()
}

/** What tapping "make Pharaoh Ghost the default browser" should do. */
enum class DefaultBrowserAction { ALREADY_DEFAULT, REQUEST_ROLE, OPEN_SETTINGS }

/**
 * Decision behind the default-browser button, kept pure so every
 * branch is unit-tested (the old code silently did nothing when the
 * role was held, unavailable, or Android was older than 10).
 * [roleAvailable]/[roleHeld] are null when they could not be read
 * (pre-Android-10, or no RoleManager on this device); unknown never
 * means silence: the caller opens the system default-apps settings.
 */
fun defaultBrowserAction(
    sdkInt: Int,
    roleAvailable: Boolean?,
    roleHeld: Boolean?,
): DefaultBrowserAction = when {
    roleHeld == true -> DefaultBrowserAction.ALREADY_DEFAULT
    sdkInt >= 29 && roleAvailable == true -> DefaultBrowserAction.REQUEST_ROLE
    else -> DefaultBrowserAction.OPEN_SETTINGS
}

/**
 * Preference keys left behind by a feature removed in the compliance
 * update (its toggle and its last-updated stamp). Matched by shape
 * only, so no removed-feature name lives on in the source. No current
 * setting key ends in "_ads" (list stamps are "updated_<list-id>" and
 * list ids never end that way), so nothing live can match.
 */
fun legacyRemovedFeaturePrefKeys(keys: Set<String>): Set<String> =
    keys.filter { it.endsWith("_ads") }.toSet()

/**
 * Deletes the removed feature's downloaded list file and its temp
 * file from the filters directory, once, on upgrade. Current store
 * lists are "<list-id>.txt" and never end in "-ads.txt", so they are
 * untouched; directories are never deleted. Returns how many files
 * were removed.
 */
fun deleteLegacyRemovedFeatureFiles(filterDir: File): Int {
    val files = filterDir.listFiles() ?: return 0
    var deleted = 0
    files.forEach { file ->
        val legacy = file.isFile && (
            file.name.endsWith("-ads.txt") ||
                file.name.endsWith("-ads.txt.tmp") ||
                file.name.endsWith("-ads.txt.bak")
            )
        if (legacy && file.delete()) deleted++
    }
    return deleted
}
