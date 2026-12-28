package com.pharaohghost.browser.core

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Phase 15 local database: platform SQLite only (SQLiteOpenHelper
 * ships with Android; no Room, no new library, nothing downloaded).
 *
 * What moved here from SharedPreferences text blobs: bookmarks with
 * folder/pin, bookmark folder names, history with visit times,
 * download records, open tabs + active tab (the session), per-site
 * allow exceptions, remembered site-permission decisions and the
 * recently-closed list.
 *
 * What deliberately stayed in SharedPreferences: simple key/value
 * settings (language, protection, popup blocker, retention, desktop
 * mode, text zoom, onboarding), filter-list choices and their
 * entry counts/update times, design profiles and the active store
 * theme id. Those are single values, not structured records, and
 * preferences are the right tool for them.
 *
 * Migration from 14.1 is one transaction: legacy rows are inserted,
 * counts are verified against the decoded legacy data, and only
 * then is the migration flag written — inside the same transaction,
 * so a crash or failure rolls everything back and the legacy
 * preferences stay untouched for the next attempt. Legacy keys are
 * removed only after that verified commit. If opening or migrating
 * the database fails for any reason, the app opens on the legacy
 * data and keeps saving there; it never crash-loops and never
 * silently wipes anything.
 *
 * Writes are small bounded transactions (history is capped at 300,
 * tabs/downloads/exceptions are handfuls of rows), so they run
 * synchronously without freezing the UI; this also means a session
 * save is durable the moment a navigation happens, which is what
 * makes restore-after-process-kill honest.
 *
 * No passwords, cookies, session tokens or autofill data ever enter
 * this database. Tabs store title/URL/last-used only; thumbnails
 * and favicons stay as capped local files, outside sync, backup and
 * export.
 */

const val BROWSER_DB_NAME = "pharaoh_ghost.db"
const val BROWSER_DB_VERSION = 2

/** Structured data as 14.1 kept it, decoded from legacy preferences. */
data class LegacyBrowserData(
    val bookmarks: List<BrowserLink> = emptyList(),
    val bookmarkFolders: List<String> = emptyList(),
    val history: List<BrowserLink> = emptyList(),
    val downloads: List<DownloadRecord> = emptyList(),
    val tabs: List<BrowserTab> = emptyList(),
    val activeTabId: Int = 0,
    val allowHosts: Set<String> = emptySet(),
    val sitePermissions: Map<Pair<String, SitePermission>, StoredSiteDecision> =
        emptyMap(),
    val recentlyClosed: List<BrowserLink> = emptyList(),
    /** True when any legacy structured key existed at all. */
    val hadLegacyData: Boolean = false,
)

/** What the app starts with, whichever store it came from. */
data class BrowserDataSnapshot(
    val bookmarks: List<BrowserLink>,
    val bookmarkFolders: List<String>,
    val history: List<BrowserLink>,
    val downloads: List<DownloadRecord>,
    val tabs: List<BrowserTab>,
    val activeTabId: Int,
    val allowHosts: Set<String>,
    val sitePermissions: Map<Pair<String, SitePermission>, StoredSiteDecision>,
    val recentlyClosed: List<BrowserLink>,
    /** Brand-new install: no database content and no legacy data. */
    val freshInstall: Boolean,
)

fun LegacyBrowserData.toSnapshot(freshInstall: Boolean): BrowserDataSnapshot =
    BrowserDataSnapshot(
        bookmarks, bookmarkFolders, history, downloads, tabs, activeTabId,
        allowHosts, sitePermissions, recentlyClosed, freshInstall,
    )

private val LEGACY_STRUCTURED_KEYS = listOf(
    "bookmarks", "bookmark_folders", "history", "history_times",
    "downloads", "tabs", "activeTab", "allow_hosts",
    "site_permissions_v1", "recently_closed",
)

/** Decode the exact 14.1 preference formats, losslessly. */
fun decodeLegacyBrowserData(prefs: SharedPreferences, nowMillis: Long): LegacyBrowserData {
    val bookmarks = BookmarkCodec.decode(prefs.getString("bookmarks", null))
    val folders = prefs.getString("bookmark_folders", null).orEmpty()
        .lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
        .distinct().toMutableList()
    bookmarkFolders(bookmarks).forEach { if (it !in folders) folders.add(it) }
    val legacyTimes = (prefs.getStringSet("history_times", emptySet()) ?: emptySet())
        .mapNotNull { entry ->
            val parts = entry.split("\t")
            if (parts.size == 2) {
                parts[0] to (parts[1].toLongOrNull() ?: return@mapNotNull null)
            } else null
        }.toMap()
    val history = HistoryCodec.decode(prefs.getString("history", null)).map { item ->
        if (item.visitedAt > 0) item
        else item.copy(visitedAt = legacyTimes[item.url] ?: 0L)
    }
    val tabs = TabCodec.decode(prefs.getString("tabs", null), nowMillis)
    return LegacyBrowserData(
        bookmarks = bookmarks,
        bookmarkFolders = folders,
        history = history,
        downloads = DownloadCodec.decode(prefs.getString("downloads", null)),
        tabs = tabs,
        activeTabId = prefs.getInt("activeTab", tabs.firstOrNull()?.id ?: 0),
        allowHosts = prefs.getStringSet("allow_hosts", emptySet())?.toSet()
            ?: emptySet(),
        sitePermissions = SitePermissionStore.decode(
            prefs.getString("site_permissions_v1", null),
        ).snapshot(),
        recentlyClosed = LinkCodec.decode(prefs.getString("recently_closed", null))
            .map { BrowserLink(it.first, it.second) },
        hadLegacyData = LEGACY_STRUCTURED_KEYS.any { prefs.contains(it) },
    )
}

/**
 * The structured-store contract the app writes through. The real
 * implementation is [BrowserDatabase] (platform SQLite). The
 * interface exists so migration orchestration — verified commit,
 * legacy-key removal, failure fallback, idempotency — is unit
 * tested even where Robolectric's native SQLite runtime is not
 * available offline; the SQL itself is verified against a real
 * SQLite engine and on the owner's device.
 */
interface StructuredDataStore {
    fun isMigrated(): Boolean
    fun migrateLegacyIfNeeded(legacy: LegacyBrowserData): Boolean
    fun loadSnapshot(freshInstall: Boolean): BrowserDataSnapshot
    fun replaceLibrary(
        bookmarks: List<BrowserLink>,
        folders: List<String>,
        history: List<BrowserLink>,
    )
    fun replaceDownloads(downloads: List<DownloadRecord>)
    fun replaceTabs(tabs: List<BrowserTab>, activeTabId: Int)
    fun replaceAllowHosts(hosts: Set<String>)
    fun replaceSitePermissions(
        decisions: Map<Pair<String, SitePermission>, StoredSiteDecision>,
    )
    fun replaceRecentlyClosed(items: List<BrowserLink>)
    fun searchBookmarks(query: String): List<BrowserLink>
    fun searchHistory(query: String): List<BrowserLink>
}

class BrowserDatabase(
    context: Context,
    name: String = BROWSER_DB_NAME,
) : SQLiteOpenHelper(context, name, null, BROWSER_DB_VERSION),
    StructuredDataStore {

    override fun onCreate(db: SQLiteDatabase) {
        SCHEMA_STATEMENTS.forEach { db.execSQL(it) }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Schema version 1 is the first database schema. Future
        // versions add their steps here as additive migrations keyed
        // on oldVersion; user rows are never dropped by an upgrade.
        var version = oldVersion
        while (version < newVersion) {
            when (version) {
                // 1 -> 2 (phase 16.1): download-engine state columns.
                // Additive only; existing rows keep their values and
                // get empty defaults for the new fields.
                1 -> listOf(
                    "dest_uri", "sha256", "expected_sha256",
                    "error_message", "etag",
                ).forEach { column ->
                    runCatching {
                        db.execSQL(
                            "ALTER TABLE downloads ADD COLUMN " +
                                "$column TEXT NOT NULL DEFAULT ''",
                        )
                    }
                }
                else -> Unit
            }
            version++
        }
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Opening an older build over a newer database must not wipe
        // or crash: keep the file as-is; unknown future columns are
        // simply not read by this build.
    }

    private fun metaValue(db: SQLiteDatabase, key: String): String? =
        db.query("meta", arrayOf("value"), "key = ?", arrayOf(key), null, null, null)
            .use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

    override fun isMigrated(): Boolean =
        metaValue(readableDatabase, META_MIGRATED) == "1"

    /**
     * One-transaction migration. Returns true when the database now
     * holds the data (migrated now or already migrated). Throws on
     * failure after rolling back, leaving tables and flag untouched
     * so a retry starts clean and cannot duplicate rows.
     */
    override fun migrateLegacyIfNeeded(legacy: LegacyBrowserData): Boolean {
        val db = writableDatabase
        if (metaValue(db, META_MIGRATED) == "1") return true
        db.beginTransaction()
        try {
            insertAll(db, legacy)
            verifyCounts(db, legacy)
            db.insertOrThrow(
                "meta", null,
                ContentValues().apply {
                    put("key", META_MIGRATED); put("value", "1")
                },
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return true
    }

    private fun insertAll(db: SQLiteDatabase, data: LegacyBrowserData) {
        // Clear first inside the same transaction: a retried
        // migration replaces, never duplicates.
        listOf(
            "bookmarks", "bookmark_folders", "history", "downloads",
            "tabs", "session_state", "allow_hosts", "site_permissions",
            "recently_closed",
        ).forEach { db.delete(it, null, null) }
        writeBookmarks(db, data.bookmarks, data.bookmarkFolders)
        writeHistory(db, data.history)
        writeDownloads(db, data.downloads)
        writeTabs(db, data.tabs, data.activeTabId)
        writeAllowHosts(db, data.allowHosts)
        writeSitePermissions(db, data.sitePermissions)
        writeRecentlyClosed(db, data.recentlyClosed)
    }

    private fun count(db: SQLiteDatabase, table: String): Int =
        db.rawQuery("SELECT COUNT(*) FROM $table", null).use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) else -1
        }

    private fun verifyCounts(db: SQLiteDatabase, data: LegacyBrowserData) {
        val expected = mapOf(
            "bookmarks" to data.bookmarks.size,
            "bookmark_folders" to data.bookmarkFolders.size,
            "history" to data.history.take(HISTORY_CAP).size,
            "downloads" to data.downloads.size,
            "tabs" to data.tabs.size,
            "allow_hosts" to data.allowHosts.size,
            "site_permissions" to data.sitePermissions.size,
            "recently_closed" to data.recentlyClosed.size,
        )
        for ((table, want) in expected) {
            val got = count(db, table)
            check(got == want) {
                "migration count mismatch in $table: wrote $got of $want"
            }
        }
    }

    override fun loadSnapshot(freshInstall: Boolean): BrowserDataSnapshot {
        val db = readableDatabase
        val bookmarks = mutableListOf<BrowserLink>()
        db.query(
            "bookmarks", arrayOf("title", "url", "folder", "pinned"),
            null, null, null, null, "position ASC",
        ).use { c ->
            while (c.moveToNext()) {
                bookmarks.add(
                    BrowserLink(
                        title = c.getString(0), url = c.getString(1),
                        folder = c.getString(2), pinned = c.getInt(3) == 1,
                    ),
                )
            }
        }
        val folders = mutableListOf<String>()
        db.query(
            "bookmark_folders", arrayOf("name"), null, null, null, null,
            "position ASC",
        ).use { c -> while (c.moveToNext()) folders.add(c.getString(0)) }
        val history = mutableListOf<BrowserLink>()
        db.query(
            "history", arrayOf("title", "url", "visited_at"),
            null, null, null, null, "position ASC",
        ).use { c ->
            while (c.moveToNext()) {
                history.add(
                    BrowserLink(
                        title = c.getString(0), url = c.getString(1),
                        visitedAt = c.getLong(2),
                    ),
                )
            }
        }
        val downloads = mutableListOf<DownloadRecord>()
        db.query(
            "downloads",
            arrayOf(
                "id", "file_name", "source_url", "mime_type", "started_at",
                "status", "downloaded_bytes", "total_bytes",
                "dest_uri", "sha256", "expected_sha256",
                "error_message", "etag",
            ),
            null, null, null, null, "position ASC",
        ).use { c ->
            while (c.moveToNext()) {
                downloads.add(
                    DownloadRecord(
                        id = c.getLong(0), fileName = c.getString(1),
                        sourceUrl = c.getString(2), mimeType = c.getString(3),
                        startedAt = c.getLong(4), status = c.getInt(5),
                        downloadedBytes = c.getLong(6), totalBytes = c.getLong(7),
                        destUri = c.getString(8).orEmpty(),
                        sha256 = c.getString(9).orEmpty(),
                        expectedSha256 = c.getString(10).orEmpty(),
                        errorMessage = c.getString(11).orEmpty(),
                        etag = c.getString(12).orEmpty(),
                    ),
                )
            }
        }
        val tabs = mutableListOf<BrowserTab>()
        db.query(
            "tabs", arrayOf("id", "title", "url", "last_used_at"),
            null, null, null, null, "position ASC",
        ).use { c ->
            while (c.moveToNext()) {
                tabs.add(
                    BrowserTab(
                        id = c.getInt(0), title = c.getString(1),
                        url = c.getString(2), lastUsedAt = c.getLong(3),
                    ),
                )
            }
        }
        val activeTabId = db.query(
            "session_state", arrayOf("value"), "key = ?",
            arrayOf(SESSION_ACTIVE_TAB), null, null, null,
        ).use { c ->
            if (c.moveToFirst()) c.getString(0).toIntOrNull() ?: 0 else 0
        }
        val allowHosts = mutableSetOf<String>()
        db.query("allow_hosts", arrayOf("host"), null, null, null, null, null)
            .use { c -> while (c.moveToNext()) allowHosts.add(c.getString(0)) }
        val sitePermissions =
            mutableMapOf<Pair<String, SitePermission>, StoredSiteDecision>()
        db.query(
            "site_permissions", arrayOf("origin", "permission", "decision"),
            null, null, null, null, null,
        ).use { c ->
            while (c.moveToNext()) {
                val permission = runCatching {
                    SitePermission.valueOf(c.getString(1))
                }.getOrNull() ?: continue
                val decision = runCatching {
                    StoredSiteDecision.valueOf(c.getString(2))
                }.getOrNull() ?: continue
                sitePermissions[c.getString(0) to permission] = decision
            }
        }
        val recentlyClosed = mutableListOf<BrowserLink>()
        db.query(
            "recently_closed", arrayOf("title", "url"),
            null, null, null, null, "position ASC",
        ).use { c ->
            while (c.moveToNext()) {
                recentlyClosed.add(BrowserLink(c.getString(0), c.getString(1)))
            }
        }
        return BrowserDataSnapshot(
            bookmarks, folders, history, downloads, tabs, activeTabId,
            allowHosts, sitePermissions, recentlyClosed, freshInstall,
        )
    }

    // -- write-through replacements (small bounded transactions) ----

    private fun replace(block: (SQLiteDatabase) -> Unit) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            block(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun writeBookmarks(
        db: SQLiteDatabase,
        bookmarks: List<BrowserLink>,
        folders: List<String>,
    ) {
        db.delete("bookmarks", null, null)
        bookmarks.forEachIndexed { index, item ->
            db.insertOrThrow(
                "bookmarks", null,
                ContentValues().apply {
                    put("position", index)
                    put("title", item.title)
                    put("url", item.url)
                    put("folder", item.folder)
                    put("pinned", if (item.pinned) 1 else 0)
                },
            )
        }
        db.delete("bookmark_folders", null, null)
        folders.distinct().forEachIndexed { index, name ->
            db.insertOrThrow(
                "bookmark_folders", null,
                ContentValues().apply {
                    put("name", name); put("position", index)
                },
            )
        }
    }

    private fun writeHistory(db: SQLiteDatabase, history: List<BrowserLink>) {
        db.delete("history", null, null)
        history.take(HISTORY_CAP).forEachIndexed { index, item ->
            db.insertOrThrow(
                "history", null,
                ContentValues().apply {
                    put("position", index)
                    put("title", item.title)
                    put("url", item.url)
                    put("visited_at", item.visitedAt)
                },
            )
        }
    }

    private fun writeDownloads(db: SQLiteDatabase, downloads: List<DownloadRecord>) {
        db.delete("downloads", null, null)
        downloads.forEachIndexed { index, record ->
            db.insertOrThrow(
                "downloads", null,
                ContentValues().apply {
                    put("id", record.id)
                    put("position", index)
                    put("file_name", record.fileName)
                    put("source_url", record.sourceUrl)
                    put("mime_type", record.mimeType)
                    put("started_at", record.startedAt)
                    put("status", record.status)
                    put("downloaded_bytes", record.downloadedBytes)
                    put("total_bytes", record.totalBytes)
                    put("dest_uri", record.destUri)
                    put("sha256", record.sha256)
                    put("expected_sha256", record.expectedSha256)
                    put("error_message", record.errorMessage)
                    put("etag", record.etag)
                },
            )
        }
    }

    private fun writeTabs(db: SQLiteDatabase, tabs: List<BrowserTab>, activeTabId: Int) {
        db.delete("tabs", null, null)
        tabs.forEachIndexed { index, tab ->
            db.insertOrThrow(
                "tabs", null,
                ContentValues().apply {
                    put("id", tab.id)
                    put("position", index)
                    put("title", tab.title)
                    put("url", tab.url)
                    put("last_used_at", tab.lastUsedAt)
                },
            )
        }
        db.insertWithOnConflict(
            "session_state", null,
            ContentValues().apply {
                put("key", SESSION_ACTIVE_TAB)
                put("value", activeTabId.toString())
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    private fun writeAllowHosts(db: SQLiteDatabase, hosts: Set<String>) {
        db.delete("allow_hosts", null, null)
        hosts.forEach { host ->
            db.insertOrThrow(
                "allow_hosts", null,
                ContentValues().apply { put("host", host) },
            )
        }
    }

    private fun writeSitePermissions(
        db: SQLiteDatabase,
        decisions: Map<Pair<String, SitePermission>, StoredSiteDecision>,
    ) {
        db.delete("site_permissions", null, null)
        decisions.forEach { (key, decision) ->
            db.insertOrThrow(
                "site_permissions", null,
                ContentValues().apply {
                    put("origin", key.first)
                    put("permission", key.second.name)
                    put("decision", decision.name)
                },
            )
        }
    }

    private fun writeRecentlyClosed(db: SQLiteDatabase, items: List<BrowserLink>) {
        db.delete("recently_closed", null, null)
        items.forEachIndexed { index, item ->
            db.insertOrThrow(
                "recently_closed", null,
                ContentValues().apply {
                    put("position", index)
                    put("title", item.title)
                    put("url", item.url)
                },
            )
        }
    }

    /** Bookmarks + folders + history in one transaction (saveLinks). */
    override fun replaceLibrary(
        bookmarks: List<BrowserLink>,
        folders: List<String>,
        history: List<BrowserLink>,
    ) = replace { db ->
        writeBookmarks(db, bookmarks, folders)
        writeHistory(db, history)
    }

    override fun replaceDownloads(downloads: List<DownloadRecord>) =
        replace { writeDownloads(it, downloads) }

    override fun replaceTabs(tabs: List<BrowserTab>, activeTabId: Int) =
        replace { writeTabs(it, tabs, activeTabId) }

    override fun replaceAllowHosts(hosts: Set<String>) =
        replace { writeAllowHosts(it, hosts) }

    override fun replaceSitePermissions(
        decisions: Map<Pair<String, SitePermission>, StoredSiteDecision>,
    ) = replace { writeSitePermissions(it, decisions) }

    override fun replaceRecentlyClosed(items: List<BrowserLink>) =
        replace { writeRecentlyClosed(it, items) }

    // -- indexed search over the stored rows -------------------------

    private fun likePattern(query: String): String =
        "%" + query.trim().lowercase()
            .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"

    override fun searchBookmarks(query: String): List<BrowserLink> {
        val pattern = likePattern(query)
        val out = mutableListOf<BrowserLink>()
        readableDatabase.query(
            "bookmarks", arrayOf("title", "url", "folder", "pinned"),
            "lower(title) LIKE ? ESCAPE '\\' OR lower(url) LIKE ? ESCAPE '\\' " +
                "OR lower(folder) LIKE ? ESCAPE '\\'",
            arrayOf(pattern, pattern, pattern), null, null,
            "pinned DESC, position ASC",
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    BrowserLink(
                        title = c.getString(0), url = c.getString(1),
                        folder = c.getString(2), pinned = c.getInt(3) == 1,
                    ),
                )
            }
        }
        return out
    }

    override fun searchHistory(query: String): List<BrowserLink> {
        val pattern = likePattern(query)
        val out = mutableListOf<BrowserLink>()
        readableDatabase.query(
            "history", arrayOf("title", "url", "visited_at"),
            "lower(title) LIKE ? ESCAPE '\\' OR lower(url) LIKE ? ESCAPE '\\'",
            arrayOf(pattern, pattern), null, null, "position ASC",
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    BrowserLink(
                        title = c.getString(0), url = c.getString(1),
                        visitedAt = c.getLong(2),
                    ),
                )
            }
        }
        return out
    }

    companion object {
        const val HISTORY_CAP = 300

        /** Schema v2 (16.1), executed verbatim by onCreate. */
        val SCHEMA_STATEMENTS: List<String> = listOf(
            "CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)",
            "CREATE TABLE bookmarks (" + "id INTEGER PRIMARY KEY AUTOINCREMENT, position INTEGER NOT NULL, " + "title TEXT NOT NULL, url TEXT NOT NULL, " + "folder TEXT NOT NULL DEFAULT '', pinned INTEGER NOT NULL DEFAULT 0)",
            "CREATE INDEX idx_bookmarks_url ON bookmarks(url)",
            "CREATE TABLE bookmark_folders (" + "name TEXT PRIMARY KEY, position INTEGER NOT NULL)",
            "CREATE TABLE history (" + "id INTEGER PRIMARY KEY AUTOINCREMENT, position INTEGER NOT NULL, " + "title TEXT NOT NULL, url TEXT NOT NULL, " + "visited_at INTEGER NOT NULL DEFAULT 0)",
            "CREATE INDEX idx_history_url ON history(url)",
            "CREATE INDEX idx_history_visited ON history(visited_at)",
            "CREATE TABLE downloads (" + "id INTEGER PRIMARY KEY, position INTEGER NOT NULL, " + "file_name TEXT NOT NULL, source_url TEXT NOT NULL, " + "mime_type TEXT NOT NULL, started_at INTEGER NOT NULL, " + "status INTEGER NOT NULL DEFAULT 0, " + "downloaded_bytes INTEGER NOT NULL DEFAULT 0, " + "total_bytes INTEGER NOT NULL DEFAULT -1, " + "dest_uri TEXT NOT NULL DEFAULT '', sha256 TEXT NOT NULL DEFAULT '', " + "expected_sha256 TEXT NOT NULL DEFAULT '', " + "error_message TEXT NOT NULL DEFAULT '', etag TEXT NOT NULL DEFAULT '')",
            "CREATE TABLE tabs (" + "id INTEGER PRIMARY KEY, position INTEGER NOT NULL, " + "title TEXT NOT NULL, url TEXT NOT NULL, " + "last_used_at INTEGER NOT NULL DEFAULT 0)",
            "CREATE TABLE session_state (key TEXT PRIMARY KEY, value TEXT NOT NULL)",
            "CREATE TABLE allow_hosts (host TEXT PRIMARY KEY)",
            "CREATE TABLE site_permissions (" + "origin TEXT NOT NULL, permission TEXT NOT NULL, " + "decision TEXT NOT NULL, PRIMARY KEY (origin, permission))",
            "CREATE TABLE recently_closed (" + "position INTEGER PRIMARY KEY, title TEXT NOT NULL, " + "url TEXT NOT NULL)",
        )
        private const val META_MIGRATED = "migrated_from_prefs_v1"
        private const val SESSION_ACTIVE_TAB = "active_tab_id"
    }
}

/** Result of opening the phase-15 store at startup. */
sealed interface BrowserDataStore {
    val snapshot: BrowserDataSnapshot

    /** Database open and migrated; all structured writes go here. */
    data class Database(
        val database: StructuredDataStore,
        override val snapshot: BrowserDataSnapshot,
    ) : BrowserDataStore

    /**
     * Database unavailable: the app runs on the legacy preference
     * data and keeps saving there. Nothing was wiped; migration is
     * retried on the next start.
     */
    data class LegacyFallback(
        override val snapshot: BrowserDataSnapshot,
        val failure: String,
    ) : BrowserDataStore
}

/**
 * Startup entry point: decode legacy data, migrate it into SQLite
 * in one verified transaction, remove the legacy keys only after
 * that commit, and load the snapshot the UI starts from. Any
 * failure falls back to the legacy data untouched.
 */
fun openBrowserDataStore(
    context: Context,
    prefs: SharedPreferences,
    nowMillis: Long,
    databaseName: String = BROWSER_DB_NAME,
    storeFactory: () -> StructuredDataStore = {
        BrowserDatabase(context, databaseName)
    },
): BrowserDataStore {
    val legacy = decodeLegacyBrowserData(prefs, nowMillis)
    val freshInstall = !legacy.hadLegacyData && !prefs.contains("onboarding_done")
    return try {
        val database = storeFactory()
        val alreadyMigrated = database.isMigrated()
        database.migrateLegacyIfNeeded(legacy)
        if (!alreadyMigrated) {
            // Verified commit is done; the stale text blobs go so
            // deleted data can never resurrect from them.
            prefs.edit().apply {
                LEGACY_STRUCTURED_KEYS.forEach { remove(it) }
            }.apply()
        }
        BrowserDataStore.Database(
            database,
            database.loadSnapshot(freshInstall = freshInstall && !alreadyMigrated),
        )
    } catch (error: Exception) {
        BrowserDataStore.LegacyFallback(
            legacy.toSnapshot(freshInstall),
            error.message ?: error.javaClass.simpleName,
        )
    }
}
