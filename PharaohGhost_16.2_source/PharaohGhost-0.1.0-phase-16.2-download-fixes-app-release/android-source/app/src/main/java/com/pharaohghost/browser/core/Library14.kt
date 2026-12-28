package com.pharaohghost.browser.core

import java.time.Instant
import java.time.ZoneId

/**
 * Phase 14 pure logic: tabs/library codecs with lossless upgrade from
 * the phase-13.1 formats, bookmark folders/pins, Netscape bookmark
 * import/export, history grouping, local omnibox suggestions and
 * download safety checks. No Android types here, so every rule is
 * unit-tested on the JVM. Folder/pin and visit times are local-only:
 * sync and the encrypted backup keep carrying title+URL only.
 */

private fun cleanField(value: String): String =
    value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()

/** Bookmark persistence: title, URL, folder, pinned. Old 2-field lines upgrade. */
object BookmarkCodec {
    fun encode(items: List<BrowserLink>): String = items.joinToString("\n") {
        listOf(
            cleanField(it.title), cleanField(it.url),
            cleanField(it.folder), if (it.pinned) "1" else "0",
        ).joinToString("\t")
    }

    fun decode(raw: String?): List<BrowserLink> =
        raw.orEmpty().lineSequence().mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size < 2 || parts[1].isBlank()) return@mapNotNull null
            BrowserLink(
                title = parts[0],
                url = parts[1],
                folder = parts.getOrNull(2)?.trim().orEmpty(),
                pinned = parts.getOrNull(3) == "1",
            )
        }.toList()
}

/** History persistence: title, URL, visited-at millis (0 = unknown/old). */
object HistoryCodec {
    fun encode(items: List<BrowserLink>): String = items.joinToString("\n") {
        listOf(cleanField(it.title), cleanField(it.url), it.visitedAt.toString())
            .joinToString("\t")
    }

    fun decode(raw: String?): List<BrowserLink> =
        raw.orEmpty().lineSequence().mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size < 2 || parts[1].isBlank()) return@mapNotNull null
            BrowserLink(
                title = parts[0],
                url = parts[1],
                visitedAt = parts.getOrNull(2)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
            )
        }.toList()
}

/**
 * Tab persistence: id, title, URL, last-used millis. Old title/URL
 * lines upgrade with fresh ids and [upgradeNow] as last-used, so an
 * upgraded tab never lands in the inactive group immediately.
 */
object TabCodec {
    fun encode(tabs: List<BrowserTab>): String = tabs.joinToString("\n") {
        listOf(
            it.id.toString(), cleanField(it.title),
            cleanField(it.url), it.lastUsedAt.toString(),
        ).joinToString("\t")
    }

    fun decode(raw: String?, upgradeNow: Long): List<BrowserTab> {
        val out = mutableListOf<BrowserTab>()
        var nextLegacyId = 1
        raw.orEmpty().lineSequence().forEach { line ->
            if (line.isBlank()) return@forEach
            val parts = line.split('\t')
            val asNew = parts.size >= 4 && parts[0].toIntOrNull() != null &&
                (parts[2].startsWith("http") || parts[2] == HOME_URL_CORE ||
                    isOpaqueTabUrl(parts[2]))
            if (asNew) {
                val id = parts[0].toInt()
                out.add(
                    BrowserTab(
                        id = id,
                        title = parts[1],
                        url = parts[2],
                        lastUsedAt = parts[3].toLongOrNull()?.takeIf { it > 0 } ?: upgradeNow,
                    ),
                )
                nextLegacyId = maxOf(nextLegacyId, id + 1)
            } else if (parts.size >= 2 && parts[1].isNotBlank() &&
                (parts[1].startsWith("http") || parts[1] == HOME_URL_CORE ||
                    isOpaqueTabUrl(parts[1]))
            ) {
                out.add(
                    BrowserTab(
                        id = nextLegacyId++,
                        title = parts[0],
                        url = parts[1],
                        lastUsedAt = upgradeNow,
                    ),
                )
            }
        }
        // Ids must stay unique even if a hand-edited file repeated one.
        val seen = mutableSetOf<Int>()
        var bump = (out.maxOfOrNull { it.id } ?: 0) + 1
        return out.map { tab ->
            if (seen.add(tab.id)) tab else tab.copy(id = bump++).also { seen.add(it.id) }
        }
    }
}

const val INACTIVE_TAB_DAYS = 14L
private const val DAY_MILLIS = 24L * 60L * 60L * 1000L

/** Inactive = untouched for 14+ days. The active tab is never inactive. */
fun isInactiveTab(tab: BrowserTab, activeTabId: Int, nowMillis: Long): Boolean =
    tab.id != activeTabId && tab.lastUsedAt > 0 &&
        nowMillis - tab.lastUsedAt >= INACTIVE_TAB_DAYS * DAY_MILLIS

fun partitionTabs(
    tabs: List<BrowserTab>,
    activeTabId: Int,
    nowMillis: Long,
): Pair<List<BrowserTab>, List<BrowserTab>> =
    tabs.partition { !isInactiveTab(it, activeTabId, nowMillis) }

/** Pinned first, otherwise the user's existing order is kept. */
fun sortedBookmarks(items: List<BrowserLink>): List<BrowserLink> =
    items.filter { it.pinned } + items.filter { !it.pinned }

fun bookmarkFolders(items: List<BrowserLink>): List<String> =
    items.map { it.folder.trim() }.filter { it.isNotEmpty() }.distinct().sorted()

fun searchBookmarks(items: List<BrowserLink>, query: String): List<BrowserLink> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return sortedBookmarks(items)
    return sortedBookmarks(
        items.filter {
            it.title.lowercase().contains(q) || it.url.lowercase().contains(q) ||
                it.folder.lowercase().contains(q)
        },
    )
}

/** Renaming a folder moves its bookmarks; deleting one unfiles them. */
fun renameBookmarkFolder(
    items: List<BrowserLink>,
    oldName: String,
    newName: String,
): List<BrowserLink> {
    val clean = cleanField(newName)
    if (clean.isEmpty() || clean == oldName) return items
    return items.map { if (it.folder == oldName) it.copy(folder = clean) else it }
}

fun deleteBookmarkFolder(items: List<BrowserLink>, name: String): List<BrowserLink> =
    items.map { if (it.folder == name) it.copy(folder = "") else it }

/**
 * A bookmark URL the user typed by hand: http/https only, a real host.
 * A bare host gets https://. Returns null when it cannot be a site.
 */
fun normalizeBookmarkUrl(input: String): String? {
    var text = input.trim()
    if (text.isEmpty() || text.any { it.isWhitespace() }) return null
    val lower = text.lowercase()
    if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
        if (text.contains("://")) return null
        text = "https://$text"
    }
    val host = text.substringAfter("://").substringBefore('/').substringBefore('?')
        .substringBefore('#').substringBefore(':').lowercase()
    if (host.isEmpty()) return null
    val looksLikeHost = host.contains('.') || host == "localhost" ||
        host.matches(Regex("""\d{1,3}(\.\d{1,3}){3}"""))
    return if (looksLikeHost) text else null
}

const val MAX_BOOKMARK_IMPORT_BYTES = 5_000_000
const val MAX_BOOKMARK_IMPORT_ITEMS = 5_000

data class BookmarkImportResult(
    val imported: List<BrowserLink>,
    val duplicatesSkipped: Int,
    val invalidSkipped: Int,
    val truncated: Boolean,
)

private fun decodeHtmlEntities(text: String): String {
    var out = text
    out = Regex("""&#x([0-9a-fA-F]+);""").replace(out) {
        it.groupValues[1].toIntOrNull(16)?.let { code ->
            if (code in 1..0x10FFFF) String(Character.toChars(code)) else ""
        } ?: ""
    }
    out = Regex("""&#(\d+);""").replace(out) {
        it.groupValues[1].toIntOrNull()?.let { code ->
            if (code in 1..0x10FFFF) String(Character.toChars(code)) else ""
        } ?: ""
    }
    return out
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
}

private fun stripTags(text: String): String =
    decodeHtmlEntities(text.replace(Regex("""<[^>]*>"""), "")).trim()

/**
 * Parses a Netscape bookmark file (Chrome/Firefox export) as inert
 * text: nothing is executed, only http/https links are kept, nested
 * folders flatten to "Parent / Child", and links already bookmarked
 * (or repeated inside the file) are skipped, never overwritten.
 */
fun parseNetscapeBookmarks(
    html: String,
    existingUrls: Set<String>,
    maxItems: Int = MAX_BOOKMARK_IMPORT_ITEMS,
): BookmarkImportResult {
    val imported = mutableListOf<BrowserLink>()
    val seen = existingUrls.toMutableSet()
    var duplicates = 0
    var invalid = 0
    var truncated = false
    val folderStack = mutableListOf<String>()
    var pendingFolder: String? = null

    val token = Regex(
        """(?is)<DT>\s*<H3[^>]*>(.*?)</H3>|<DL[^>]*>|</DL\s*>|<DT>\s*<A\s+([^>]*)>(.*?)</A>""",
    )
    val href = Regex("""(?is)HREF\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""")
    for (match in token.findAll(html)) {
        val whole = match.value
        when {
            whole.contains("<H3", ignoreCase = true) -> {
                pendingFolder = stripTags(match.groupValues[1]).take(80)
            }
            whole.startsWith("</DL", ignoreCase = true) -> {
                if (folderStack.isNotEmpty()) folderStack.removeAt(folderStack.lastIndex)
                pendingFolder = null
            }
            whole.startsWith("<DL", ignoreCase = true) -> {
                folderStack.add(pendingFolder.orEmpty())
                pendingFolder = null
            }
            else -> {
                val attrs = match.groupValues[2]
                val rawHref = href.find(attrs)?.let {
                    it.groupValues[1].ifEmpty { it.groupValues[2].ifEmpty { it.groupValues[3] } }
                }
                val url = rawHref?.let { decodeHtmlEntities(it).trim() }.orEmpty()
                val lower = url.lowercase()
                if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
                    invalid++
                    continue
                }
                if (url in seen) {
                    duplicates++
                    continue
                }
                if (imported.size >= maxItems) {
                    truncated = true
                    continue
                }
                seen.add(url)
                val title = stripTags(match.groupValues[3]).ifBlank { url }.take(200)
                val folder = folderStack.filter { it.isNotBlank() }
                    .joinToString(" / ").take(120)
                imported.add(BrowserLink(title = title, url = url, folder = folder))
            }
        }
    }
    return BookmarkImportResult(imported, duplicates, invalid, truncated)
}

private fun escapeHtml(text: String): String = text
    .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    .replace("\"", "&quot;")

/** Exports bookmarks (with folders) as a Netscape bookmark file. */
fun exportNetscapeBookmarks(items: List<BrowserLink>): String {
    val out = StringBuilder()
    out.append("<!DOCTYPE NETSCAPE-Bookmark-file-1>\n")
    out.append("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">\n")
    out.append("<TITLE>Bookmarks</TITLE>\n<H1>Bookmarks</H1>\n<DL><p>\n")
    fun appendItem(item: BrowserLink, indent: String) {
        out.append(indent)
            .append("<DT><A HREF=\"").append(escapeHtml(item.url)).append("\">")
            .append(escapeHtml(item.title.ifBlank { item.url })).append("</A>\n")
    }
    sortedBookmarks(items.filter { it.folder.isBlank() }).forEach { appendItem(it, "    ") }
    bookmarkFolders(items).forEach { folder ->
        out.append("    <DT><H3>").append(escapeHtml(folder)).append("</H3>\n")
        out.append("    <DL><p>\n")
        sortedBookmarks(items.filter { it.folder == folder })
            .forEach { appendItem(it, "        ") }
        out.append("    </DL><p>\n")
    }
    out.append("</DL><p>\n")
    return out.toString()
}

enum class HistoryGroup { TODAY, YESTERDAY, THIS_WEEK, OLDER }

/**
 * Groups history by local calendar day. Unknown-time entries (from
 * before phase 14) always land in OLDER and are never pruned by age.
 * THIS_WEEK is the rolling window of 2..7 days ago.
 */
fun historyGroupOf(visitedAt: Long, nowMillis: Long, zone: ZoneId): HistoryGroup {
    if (visitedAt <= 0) return HistoryGroup.OLDER
    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    val day = Instant.ofEpochMilli(visitedAt).atZone(zone).toLocalDate()
    val daysAgo = today.toEpochDay() - day.toEpochDay()
    return when {
        daysAgo <= 0L -> HistoryGroup.TODAY
        daysAgo == 1L -> HistoryGroup.YESTERDAY
        daysAgo in 2L..7L -> HistoryGroup.THIS_WEEK
        else -> HistoryGroup.OLDER
    }
}

fun groupedHistory(
    items: List<BrowserLink>,
    nowMillis: Long,
    zone: ZoneId,
): List<Pair<HistoryGroup, List<BrowserLink>>> =
    HistoryGroup.entries.mapNotNull { group ->
        val inGroup = items.filter { historyGroupOf(it.visitedAt, nowMillis, zone) == group }
        if (inGroup.isEmpty()) null else group to inGroup
    }

fun searchHistory(items: List<BrowserLink>, query: String): List<BrowserLink> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return items
    return items.filter {
        it.title.lowercase().contains(q) || it.url.lowercase().contains(q)
    }
}

enum class SuggestionKind { TAB, PINNED_BOOKMARK, BOOKMARK, HISTORY }

data class OmniboxSuggestion(
    val title: String,
    val url: String,
    val kind: SuggestionKind,
    val tabId: Int = -1,
)

private fun hostOf(url: String): String =
    url.substringAfter("://", url).substringBefore('/').substringBefore('?')
        .substringBefore('#').lowercase().removePrefix("www.")

/**
 * Local-only address-bar suggestions from the user's own bookmarks,
 * history and open tabs. Nothing here touches the network; the typed
 * text stays on the device until the user submits a search.
 * Ranking: stronger text match first (title/host prefix beats
 * containing), then pinned bookmarks and open tabs ahead of plain
 * bookmarks and history, then most recently visited.
 */
fun omniboxSuggestions(
    query: String,
    bookmarks: List<BrowserLink>,
    history: List<BrowserLink>,
    tabs: List<BrowserTab>,
    limit: Int = 6,
): List<OmniboxSuggestion> {
    val q = query.trim().lowercase()
    if (q.length < 2) return emptyList()
    data class Scored(
        val suggestion: OmniboxSuggestion,
        val match: Int,
        val kindRank: Int,
        val recency: Long,
        val order: Int,
    )
    fun matchScore(title: String, url: String): Int {
        val t = title.lowercase()
        val host = hostOf(url)
        val u = url.lowercase()
        return when {
            t.startsWith(q) -> 4
            host.startsWith(q) -> 3
            t.contains(q) -> 2
            u.contains(q) -> 1
            else -> 0
        }
    }
    val scored = mutableListOf<Scored>()
    tabs.forEachIndexed { index, tab ->
        if (!tab.url.startsWith("http")) return@forEachIndexed
        val score = matchScore(tab.title, tab.url)
        if (score > 0) {
            scored.add(
                Scored(
                    OmniboxSuggestion(tab.title, tab.url, SuggestionKind.TAB, tab.id),
                    score, 3, tab.lastUsedAt, index,
                ),
            )
        }
    }
    bookmarks.forEachIndexed { index, item ->
        val score = matchScore(item.title, item.url)
        if (score > 0) {
            scored.add(
                Scored(
                    OmniboxSuggestion(
                        item.title, item.url,
                        if (item.pinned) SuggestionKind.PINNED_BOOKMARK
                        else SuggestionKind.BOOKMARK,
                    ),
                    score, if (item.pinned) 4 else 2, 0L, index,
                ),
            )
        }
    }
    history.forEachIndexed { index, item ->
        val score = matchScore(item.title, item.url)
        if (score > 0) {
            scored.add(
                Scored(
                    OmniboxSuggestion(item.title, item.url, SuggestionKind.HISTORY),
                    score, 1, item.visitedAt, index,
                ),
            )
        }
    }
    val bestByUrl = scored
        .sortedWith(
            compareByDescending<Scored> { it.match }
                .thenByDescending { it.kindRank }
                .thenByDescending { it.recency }
                .thenBy { it.order },
        )
        .distinctBy { it.suggestion.url }
    return bestByUrl.take(limit).map { it.suggestion }
}

private val dangerousExtensions = setOf(
    "apk", "aab", "exe", "msi", "bat", "cmd", "com", "scr", "pif",
    "sh", "bash", "zsh", "ps1", "vbs", "vbe", "js", "jse", "wsf", "wsh",
    "hta", "jar", "dex", "dll", "so", "dylib", "bin", "run", "deb",
    "rpm", "dmg", "pkg", "ipa", "reg", "gadget", "msc", "cpl", "inf",
)

/** Files that can run code get a warning before the user opens one. */
fun isDangerousDownload(fileName: String, mimeType: String): Boolean {
    val mime = mimeType.lowercase().substringBefore(';').trim()
    if (mime == "application/vnd.android.package-archive" ||
        mime == "application/x-msdownload" ||
        mime == "application/x-executable" ||
        mime == "application/x-sh" ||
        mime == "application/java-archive"
    ) return true
    val ext = fileName.substringAfterLast('.', "").lowercase()
        .substringBefore('?').trim()
    return ext in dangerousExtensions
}

/** Local pseudo-status for a download the user cancelled. */
const val DOWNLOAD_CANCELLED = -1

// Phase 16.1 engine statuses. The numeric values deliberately match
// the old DownloadManager constants so records written by 16.03 keep
// their meaning after upgrading: 1 queued/pending, 2 running,
// 4 paused (by the user now, resumable byte-for-byte), 8 successful,
// 16 failed.
const val DOWNLOAD_QUEUED = 1
const val DOWNLOAD_RUNNING = 2
const val DOWNLOAD_PAUSED = 4
const val DOWNLOAD_DONE = 8
const val DOWNLOAD_FAILED = 16

/** Retry/resume continues from the bytes already on disk (16.1). */
fun canRetryDownload(status: Int): Boolean =
    status == DOWNLOAD_CANCELLED || status == DOWNLOAD_FAILED ||
        status == DOWNLOAD_PAUSED

fun canCancelDownload(status: Int): Boolean =
    status == DOWNLOAD_QUEUED || status == DOWNLOAD_RUNNING ||
        status == DOWNLOAD_PAUSED

fun canPauseDownload(status: Int): Boolean =
    status == DOWNLOAD_RUNNING || status == DOWNLOAD_QUEUED

fun canResumeDownload(status: Int): Boolean =
    status == DOWNLOAD_PAUSED || status == DOWNLOAD_FAILED ||
        status == DOWNLOAD_CANCELLED

fun formatBytes(bytes: Long): String = when {
    bytes < 0 -> ""
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    bytes < 1024L * 1024 * 1024 ->
        String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    else -> String.format(java.util.Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024))
}

/**
 * Preference keys of the auto-update feature removed in phase 14 at
 * the owner's request. Deleted at startup so an old enabled value
 * can never keep updating lists with no switch left to stop it.
 */
fun legacyRemovedAutoUpdatePrefKeys(keys: Set<String>): Set<String> =
    keys.intersect(setOf("lists_auto_update", "lists_auto_check_at"))
