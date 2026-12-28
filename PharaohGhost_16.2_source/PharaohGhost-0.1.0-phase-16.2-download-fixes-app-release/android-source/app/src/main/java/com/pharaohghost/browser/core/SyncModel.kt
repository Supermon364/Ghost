package com.pharaohghost.browser.core

/**
 * M0 sync prototype. Owner decisions:
 * - Sync is a launch condition for v1.
 * - Restore by Google sign-in only. NO recovery key, NO QR.
 * - Therefore server-side encryption at rest, NOT end-to-end encrypted.
 *   The server can decrypt to provide Google-only recovery; copy and
 *   Data Safety must say so plainly.
 *
 * This file models the record/merge rules only. Transport, Google ID
 * token verification, KMS wrapping, and account deletion are backend
 * work gated on a Google Cloud OAuth client + hosting choice.
 */
enum class SyncRecordType {
    BOOKMARK, SETTINGS, PHONE_DESIGN, TABLET_DESIGN,
    FILTER_SELECTION, PROTECTION_EXCEPTION, HISTORY, OPEN_TAB,
}

data class SyncRecord(
    val id: String,
    val type: SyncRecordType,
    val payloadJson: String,
    /** Lamport-style version: higher wins; deviceId breaks ties deterministically. */
    val version: Long,
    val deviceId: String,
    val deleted: Boolean = false, // tombstone
    val updatedAtEpochMs: Long = 0L,
)

object SyncMerge {
    /** Last-writer-wins per record id, tombstones participate like edits. */
    fun merge(local: Collection<SyncRecord>, remote: Collection<SyncRecord>): List<SyncRecord> {
        val byId = HashMap<String, SyncRecord>()
        for (record in local + remote) {
            val current = byId[record.id]
            if (current == null || wins(record, current)) byId[record.id] = record
        }
        return byId.values.sortedBy { it.id }
    }

    private fun wins(candidate: SyncRecord, current: SyncRecord): Boolean {
        if (candidate.version != current.version) return candidate.version > current.version
        return candidate.deviceId > current.deviceId
    }

    /** Records that must be uploaded: local winners the server does not have yet. */
    fun pendingUpload(local: Collection<SyncRecord>, remote: Collection<SyncRecord>): List<SyncRecord> {
        val remoteById = remote.associateBy { it.id }
        return merge(local, remote).filter { winner ->
            val server = remoteById[winner.id]
            server == null || wins(winner, server)
        }
    }
}

/** What syncs by default choice vs opt-in. Cookies/passwords/site data never sync. */
data class SyncChoices(
    val bookmarks: Boolean = true,
    val settingsAndDesign: Boolean = true,
    val filterSelectionAndExceptions: Boolean = true,
    val history: Boolean = false,   // explicit opt-in
    val openTabs: Boolean = false,  // explicit opt-in
) {
    fun allows(type: SyncRecordType): Boolean = when (type) {
        SyncRecordType.BOOKMARK -> bookmarks
        SyncRecordType.SETTINGS,
        SyncRecordType.PHONE_DESIGN,
        SyncRecordType.TABLET_DESIGN -> settingsAndDesign
        SyncRecordType.FILTER_SELECTION,
        SyncRecordType.PROTECTION_EXCEPTION -> filterSelectionAndExceptions
        SyncRecordType.HISTORY -> history
        SyncRecordType.OPEN_TAB -> openTabs
    }
}

sealed interface AccountState {
    data object SignedOut : AccountState
    data class SignedIn(val email: String, val displayName: String?) : AccountState
    data class SyncError(val messageAr: String) : AccountState
}
