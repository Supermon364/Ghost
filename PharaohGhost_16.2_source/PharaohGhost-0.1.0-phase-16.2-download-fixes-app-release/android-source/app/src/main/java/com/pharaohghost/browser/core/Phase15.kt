package com.pharaohghost.browser.core

/**
 * Phase 15 pure logic: live-page cap by device RAM, LRU eviction
 * choice, old-WebView and low-storage warning decisions, and the
 * user-data export document. No Android types here, so every rule is
 * unit-tested on the JVM. The SQLite store itself lives in
 * BrowserDatabase.kt and uses only the platform SQLite that ships
 * with Android — no new library.
 */

// ------------------------------------------------------------------
// Live WebView cap by total device RAM.
//
// Tiers use the RAM Android reports (ActivityManager.MemoryInfo
// totalMem), which is a little below the marketed size, so the
// boundaries sit between the common device classes:
//   reported < 2.5 GB  -> 3 live pages  (2 GB-class devices)
//   reported < 3.5 GB  -> 4 live pages  (3 GB-class)
//   reported < 4.5 GB  -> 5 live pages  (4 GB-class)
//   reported < 6.5 GB  -> 6 live pages  (6 GB-class)
//   reported < 8.5 GB  -> 8 live pages  (8 GB-class)
//   otherwise          -> 10 live pages (12 GB-class and up)
// Unknown RAM (0 or negative) gets the smallest cap: never assume a
// strong device. The cap is only consulted when a tab is opened or
// selected; nothing monitors memory in the background.
// ------------------------------------------------------------------

private const val GIB = 1024L * 1024L * 1024L

fun livePageCapForRam(totalRamBytes: Long): Int = when {
    totalRamBytes <= 0L -> 3
    totalRamBytes < 5 * GIB / 2 -> 3
    totalRamBytes < 7 * GIB / 2 -> 4
    totalRamBytes < 9 * GIB / 2 -> 5
    totalRamBytes < 13 * GIB / 2 -> 6
    totalRamBytes < 17 * GIB / 2 -> 8
    else -> 10
}

/**
 * Which live pages to release so at most [cap] stay alive: the
 * least-recently-used non-active tabs first. The active tab is
 * never evicted, even if it is somehow the oldest. Released tabs
 * stay in the tab list with title/URL and reload when reselected.
 */
fun livePageEvictions(
    liveTabIds: Collection<Int>,
    lastUsedAtById: Map<Int, Long>,
    activeTabId: Int,
    cap: Int,
): List<Int> {
    val excess = liveTabIds.size - cap.coerceAtLeast(1)
    if (excess <= 0) return emptyList()
    return liveTabIds
        .filter { it != activeTabId }
        .sortedWith(compareBy({ lastUsedAtById[it] ?: 0L }, { it }))
        .take(excess)
}

// ------------------------------------------------------------------
// Stability warnings.
// ------------------------------------------------------------------

/**
 * Oldest WebView major version we stay quiet about. 120 shipped in
 * December 2023; anything older is years behind on engine security
 * fixes, so the user gets one dismissible warning per WebView
 * version (never a block, never a repeat nag for the same version).
 */
const val MIN_QUIET_WEBVIEW_MAJOR = 120

/** Major version from a WebView package versionName like "131.0.6778.39". */
fun webViewMajorVersion(versionName: String?): Int? =
    versionName?.trim()?.substringBefore('.')?.toIntOrNull()?.takeIf { it > 0 }

fun shouldWarnOldWebView(majorVersion: Int?, lastWarnedMajor: Int): Boolean =
    majorVersion != null &&
        majorVersion < MIN_QUIET_WEBVIEW_MAJOR &&
        majorVersion != lastWarnedMajor

/** Free-space floor: below 500 MB the user is warned (dismissible). */
const val LOW_STORAGE_BYTES: Long = 500L * 1024L * 1024L

/** After dismissal the storage warning stays quiet for 7 days. */
const val STORAGE_WARNING_SNOOZE_MILLIS: Long = 7L * 24L * 60L * 60L * 1000L

fun shouldWarnLowStorage(
    freeBytes: Long,
    lastDismissedAtMillis: Long,
    nowMillis: Long,
): Boolean {
    if (freeBytes < 0L || freeBytes >= LOW_STORAGE_BYTES) return false
    if (lastDismissedAtMillis > 0L &&
        nowMillis - lastDismissedAtMillis < STORAGE_WARNING_SNOOZE_MILLIS
    ) {
        return false
    }
    return true
}

fun oldWebViewWarningText(arabic: Boolean, majorVersion: Int): String =
    if (arabic) {
        "نسخة WebView على جهازك قديمة (إصدار $majorVersion). تحديث " +
            "Android System WebView أو Chrome من المتجر مهم لأمان " +
            "التصفح. تقدر تكمل استخدام التطبيق عادي."
    } else {
        "Your device's WebView is old (version $majorVersion). Updating " +
            "Android System WebView or Chrome from the store matters for " +
            "browsing safety. You can keep using the app normally."
    }

fun lowStorageWarningText(arabic: Boolean, freeBytes: Long): String {
    val mb = (freeBytes / (1024L * 1024L)).coerceAtLeast(0L)
    return if (arabic) {
        "مساحة التخزين الفاضية قليلة (حوالي $mb ميجا). التنزيلات " +
            "والمصغرات ممكن ما تتحفظش لحد ما تفضي مساحة."
    } else {
        "Free storage is low (about $mb MB). Downloads and thumbnails " +
            "may not save until you free some space."
    }
}

// ------------------------------------------------------------------
// User-data export (explicit user request, SAF file the user picks).
//
// Schema "pharaoh-ghost-user-data" version 1. This is a readable
// copy of the user's own data, NOT the encrypted .pgsync backup and
// NOT an import format: the app does not promise to read it back.
// It never contains passwords, cookies, session tokens, autofill
// data, filter-list files or tab thumbnails — filter choices only.
// ------------------------------------------------------------------

const val USER_DATA_EXPORT_SCHEMA = "pharaoh-ghost-user-data"
const val USER_DATA_EXPORT_SCHEMA_VERSION = 1

private fun jsonEscape(value: String): String = buildString {
    for (ch in value) {
        when (ch) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            '\b' -> append("\\b")
            '\u000C' -> append("\\f")
            else -> if (ch.code < 0x20) {
                append("\\u%04x".format(ch.code))
            } else {
                append(ch)
            }
        }
    }
}

private fun jsonString(value: String): String = "\"${jsonEscape(value)}\""

private fun linkJson(item: BrowserLink, bookmark: Boolean): String = buildString {
    append("{\"title\":").append(jsonString(item.title))
    append(",\"url\":").append(jsonString(item.url))
    if (bookmark) {
        append(",\"folder\":").append(jsonString(item.folder))
        append(",\"pinned\":").append(item.pinned)
    } else {
        append(",\"visitedAt\":").append(item.visitedAt)
    }
    append('}')
}

fun buildUserDataExportJson(
    exportedAtMillis: Long,
    appVersionName: String,
    bookmarks: List<BrowserLink>,
    bookmarkFolders: List<String>,
    history: List<BrowserLink>,
    downloads: List<DownloadRecord>,
    openTabs: List<BrowserTab>,
    activeTabId: Int,
    recentlyClosed: List<BrowserLink>,
    allowHosts: Set<String>,
    sitePermissions: Map<Pair<String, SitePermission>, StoredSiteDecision>,
    settings: Map<String, String>,
    designProfilesJson: String?,
    activeStoreThemeId: String?,
): String = buildString {
    append("{\n")
    append("  \"schema\": ").append(jsonString(USER_DATA_EXPORT_SCHEMA)).append(",\n")
    append("  \"schemaVersion\": ").append(USER_DATA_EXPORT_SCHEMA_VERSION).append(",\n")
    append("  \"exportedAt\": ").append(exportedAtMillis).append(",\n")
    append("  \"appVersion\": ").append(jsonString(appVersionName)).append(",\n")
    append("  \"bookmarks\": [")
    append(bookmarks.joinToString(",") { linkJson(it, bookmark = true) })
    append("],\n")
    append("  \"bookmarkFolders\": [")
    append(bookmarkFolders.joinToString(",") { jsonString(it) })
    append("],\n")
    append("  \"history\": [")
    append(history.joinToString(",") { linkJson(it, bookmark = false) })
    append("],\n")
    append("  \"downloads\": [")
    append(
        downloads.joinToString(",") { record ->
            "{\"fileName\":${jsonString(record.fileName)}," +
                "\"sourceUrl\":${jsonString(record.sourceUrl)}," +
                "\"mimeType\":${jsonString(record.mimeType)}," +
                "\"startedAt\":${record.startedAt}," +
                "\"status\":${record.status}," +
                "\"downloadedBytes\":${record.downloadedBytes}," +
                "\"totalBytes\":${record.totalBytes}}"
        },
    )
    append("],\n")
    append("  \"openTabs\": [")
    append(
        openTabs.joinToString(",") { tab ->
            "{\"title\":${jsonString(tab.title)},\"url\":${jsonString(tab.url)}," +
                "\"active\":${tab.id == activeTabId},\"lastUsedAt\":${tab.lastUsedAt}}"
        },
    )
    append("],\n")
    append("  \"recentlyClosed\": [")
    append(recentlyClosed.joinToString(",") { linkJson(it, bookmark = false) })
    append("],\n")
    append("  \"allowHosts\": [")
    append(allowHosts.sorted().joinToString(",") { jsonString(it) })
    append("],\n")
    append("  \"sitePermissions\": [")
    append(
        sitePermissions.entries
            .sortedWith(compareBy({ it.key.first }, { it.key.second.name }))
            .joinToString(",") { (key, decision) ->
                "{\"origin\":${jsonString(key.first)}," +
                    "\"permission\":${jsonString(key.second.name)}," +
                    "\"decision\":${jsonString(decision.name)}}"
            },
    )
    append("],\n")
    append("  \"settings\": {")
    append(
        settings.entries.sortedBy { it.key }
            .joinToString(",") { (key, value) ->
                "${jsonString(key)}:${jsonString(value)}"
            },
    )
    append("},\n")
    append("  \"activeStoreThemeId\": ")
    append(activeStoreThemeId?.let { jsonString(it) } ?: "null")
    append(",\n")
    // The design-profiles document is already JSON produced by the
    // app itself; embed it as an object when it looks like one.
    append("  \"designProfiles\": ")
    val design = designProfilesJson?.trim()
    append(if (!design.isNullOrEmpty() && design.startsWith("{")) design else "null")
    append("\n}\n")
}
