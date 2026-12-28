package com.pharaohghost.browser.core

import java.io.File

/**
 * Phase 14.1 — the filter store is three groups only (owner
 * decision, 2026-12-25): HaGeZi Multi tiers (exactly one runs,
 * radio, Pro mini recommended), TIF mini/Medium (optional toggle
 * add-on, one variant at a time, TIF full does not exist in the
 * store at all), and the bundled original AdGuard Popup Blocker
 * (its row lives in the store UI; it is not a downloaded list).
 *
 * EasyList, EasyPrivacy, Liste AR, cosmetic element hiding and the
 * store filter chips were removed in 14.1. Their downloaded files
 * and settings are cleaned off upgraded devices at startup (see
 * [legacyPhase141PrefKeys] / [deleteLegacyPhase141Files]); the
 * user's HaGeZi tier, TIF choice, Popup Blocker switch and per-site
 * allow exceptions are preserved exactly.
 *
 * Engine scope, stated plainly: HaGeZi-format host rules
 * (`||domain^` blocks and `@@||domain^` exceptions) matched by host
 * suffix, plus the small built-in baseline. No cosmetic injection,
 * no scriptlets, no generic URL patterns. Every blocked request is
 * counted exactly once, attributed to exactly one source — TIF
 * first, then the HaGeZi tier, then the built-in baseline — so the
 * shield counter only ever reflects lists that actually exist.
 * Popup Blocker window stops are counted separately in the store
 * row (session windows, not page requests).
 */

/** Which remaining list source a blocked request is attributed to. */
enum class BlockSource { HAGEZI, TIF, BUILT_IN }

data class BlockCounts(
    val hagezi: Int = 0,
    val tif: Int = 0,
    val builtIn: Int = 0,
) {
    val total: Int get() = hagezi + tif + builtIn
    operator fun plus(source: BlockSource): BlockCounts = when (source) {
        BlockSource.HAGEZI -> copy(hagezi = hagezi + 1)
        BlockSource.TIF -> copy(tif = tif + 1)
        BlockSource.BUILT_IN -> copy(builtIn = builtIn + 1)
    }
}

enum class StoreControl { TOGGLE, RADIO }

data class StoreListDef(
    val id: String,
    val nameAr: String,
    val nameEn: String,
    val descAr: String,
    val descEn: String,
    val logo: String,
    val colorArgb: Long,
    val source: BlockSource,
    val control: StoreControl,
    val recommended: Boolean = false,
    val downloadUrl: String? = null,
    val allowedDownloadHosts: Set<String> = emptySet(),
    val licenceAr: String = "",
    val licenceEn: String = "",
    val sourceAr: String = "",
    val sourceEn: String = "",
    val minRules: Int = 0,
    val maxBytes: Int = 16 * 1024 * 1024,
) {
    val downloadable: Boolean get() = downloadUrl != null
    val isTif: Boolean get() = source == BlockSource.TIF
}

object MergedStoreCatalog {
    private fun haGeziDef(
        id: String,
        displayName: String,
        control: StoreControl,
    ): StoreListDef {
        val list = HaGeziCatalog.byId(id)!!
        val isTif = list.kind == HaGeziKind.TIF
        return StoreListDef(
            id = list.id,
            nameAr = displayName,
            nameEn = displayName,
            descAr = list.descAr,
            descEn = list.descEn,
            logo = if (isTif) "TIF" else "H",
            colorArgb = when {
                isTif -> 0xFFA93226
                list.recommended -> 0xFF0F4C4C
                id == "light" -> 0xFF8A9A5B
                id.startsWith("ultimate") || id.startsWith("pro-plus") -> 0xFF7A3B2E
                else -> 0xFF38618C
            },
            source = if (isTif) BlockSource.TIF else BlockSource.HAGEZI,
            control = control,
            recommended = list.recommended,
            downloadUrl = list.downloadUrl,
            allowedDownloadHosts = setOf("raw.githubusercontent.com"),
            licenceAr = "GPL-3.0",
            licenceEn = "GPL-3.0",
            sourceAr = "مستودع HaGeZi الرسمي على GitHub",
            sourceEn = "Official HaGeZi GitHub repository",
            minRules = 10_000,
            maxBytes = 16 * 1024 * 1024,
        )
    }

    /**
     * The whole store, in display order: the recommended tier and
     * TIF mini first, then the remaining HaGeZi tiers, then TIF
     * Medium. The Popup Blocker row follows in the store UI.
     * No filter chips, no section headings.
     */
    val defs: List<StoreListDef> = listOf(
        haGeziDef("pro-mini", "HaGeZi Pro mini", StoreControl.RADIO),
        haGeziDef("tif-mini", "TIF mini", StoreControl.TOGGLE),
        haGeziDef("light", "HaGeZi Light", StoreControl.RADIO),
        haGeziDef("normal", "HaGeZi Normal", StoreControl.RADIO),
        haGeziDef("pro", "HaGeZi Pro", StoreControl.RADIO),
        haGeziDef("pro-plus", "HaGeZi Pro++", StoreControl.RADIO),
        haGeziDef("pro-plus-mini", "HaGeZi Pro++ mini", StoreControl.RADIO),
        haGeziDef("ultimate", "HaGeZi Ultimate", StoreControl.RADIO),
        haGeziDef("ultimate-mini", "HaGeZi Ultimate mini", StoreControl.RADIO),
        haGeziDef("tif-medium", "TIF Medium", StoreControl.TOGGLE),
    )

    fun byId(id: String?): StoreListDef? = defs.firstOrNull { it.id == id }
    val tifIds: List<String> = listOf("tif-mini", "tif-medium")
    val tierIds: List<String> =
        defs.filter { it.control == StoreControl.RADIO }.map { it.id }

    /** Active-list combo text for summaries, in store order. */
    fun comboText(activeIds: Set<String>, arabic: Boolean): String {
        val names = defs
            .filter { it.id in activeIds }
            .map { if (arabic) it.nameAr else it.nameEn }
        return if (names.isEmpty()) {
            if (arabic) "مفيش قوائم مفعّلة" else "No lists active"
        } else names.joinToString(" + ")
    }
}

/**
 * Lists removed in 14.1. These ids exist in the source only so the
 * upgrade cleanup and the sync legacy-key guard can recognise and
 * drop their leftovers; they have no store row, no download URL and
 * no engine rules.
 */
val removedPhase141ListIds: List<String> =
    listOf("easylist", "easyprivacy", "liste-ar")

/**
 * Preference keys left behind by the lists and cosmetic hiding
 * removed in 14.1: their enable set, the cosmetic switch, and the
 * per-list rule-count / updated stamps of the removed lists.
 * HaGeZi/TIF stamps ("entries_pro-mini", "updated_tif-mini", …),
 * the tier/TIF choices, the Popup Blocker switch and the per-site
 * allow exceptions never match and are preserved.
 */
fun legacyPhase141PrefKeys(keys: Set<String>): Set<String> {
    val removedStamps = removedPhase141ListIds.flatMap {
        listOf("entries_$it", "updated_$it")
    }.toSet()
    return keys.filter {
        it == "lists13_enabled" || it == "cosmetic_hiding" || it in removedStamps
    }.toSet()
}

/**
 * Deletes the removed lists' downloaded files (plus their .tmp/.bak
 * staging files) from the filters directory, once, on upgrade.
 * HaGeZi/TIF files are "<tier-or-tif-id>.txt" and never match;
 * directories are never deleted. Returns how many files went.
 */
fun deleteLegacyPhase141Files(filterDir: File): Int {
    val files = filterDir.listFiles() ?: return 0
    val legacyNames = removedPhase141ListIds.flatMap {
        listOf("$it.txt", "$it.txt.tmp", "$it.txt.bak")
    }.toSet()
    var deleted = 0
    files.forEach { file ->
        if (file.isFile && file.name in legacyNames && file.delete()) deleted++
    }
    return deleted
}

/** One compiled host-rule list (a HaGeZi tier, a TIF variant, or the baseline). */
data class CompiledFilterList(
    val id: String,
    val source: BlockSource,
    val blockedHosts: Set<String> = emptySet(),
    val exceptionHosts: Set<String> = emptySet(),
    val ruleCount: Int = 0,
    val unsupportedCount: Int = 0,
) {
    private fun matchesAny(hosts: Set<String>, host: String): Boolean {
        var suffix: String? = host
        while (suffix != null) {
            if (suffix in hosts) return true
            val dot = suffix.indexOf('.')
            suffix = if (dot < 0) null else suffix.substring(dot + 1)
            if (suffix != null && !suffix.contains('.')) {
                // Last label (TLD): only an explicit TLD rule matches.
                return suffix in hosts
            }
        }
        return false
    }

    fun blocks(host: String): Boolean = matchesAny(blockedHosts, host)

    fun allows(host: String): Boolean = matchesAny(exceptionHosts, host)

    fun isSane(def: StoreListDef): Boolean = ruleCount in def.minRules..2_000_000

    companion object {
        fun fromSnapshot(
            snapshot: FilterSnapshot,
            id: String,
            source: BlockSource,
        ): CompiledFilterList = CompiledFilterList(
            id = id,
            source = source,
            blockedHosts = snapshot.blockedHosts,
            exceptionHosts = snapshot.exceptionHosts,
            ruleCount = snapshot.blockedHosts.size + snapshot.exceptionHosts.size,
            unsupportedCount = snapshot.rejectedRules,
        )
    }
}

data class MergedDecision(
    val decision: FilterDecision,
    val source: BlockSource? = null,
    val listId: String? = null,
)

/**
 * One shield over the active HaGeZi tier, the optional TIF variant
 * and the built-in baseline. User per-site allow exceptions (made
 * before 14.1, or the shield's per-site protection pause) and list
 * exceptions win first; a blocked request is then attributed to
 * exactly one source (TIF, then HaGeZi, then baseline) so the
 * shield counter never double-counts a request matched twice.
 */
class MergedFilterEngine(
    val lists: List<CompiledFilterList>,
    val userAllowHosts: Set<String> = emptySet(),
) {
    val activeListIds: List<String> get() = lists.map { it.id }
    val totalRules: Int get() = lists.sumOf { it.ruleCount }

    fun isUserAllowed(host: String?): Boolean {
        val normalized = FilterSnapshot.normalizeHost(host) ?: return false
        return userAllowHosts.any { allowed ->
            // Phase 16.03 defense in depth: a legacy stored `com`
            // or `co.uk` exception is invalid and never matches,
            // even if it somehow reaches the engine.
            val a = normalizeAllowHost(allowed) ?: return@any false
            normalized == a || normalized.endsWith(".$a")
        }
    }

    fun decide(host: String?): MergedDecision {
        val normalized = FilterSnapshot.normalizeHost(host)
            ?: return MergedDecision(FilterDecision.NO_MATCH)
        if (isUserAllowed(normalized)) return MergedDecision(FilterDecision.ALLOW)
        if (lists.any { it.allows(normalized) }) {
            return MergedDecision(FilterDecision.ALLOW)
        }
        val priority = listOf(
            BlockSource.TIF, BlockSource.HAGEZI, BlockSource.BUILT_IN,
        )
        for (source in priority) {
            for (list in lists) {
                if (list.source == source && list.blocks(normalized)) {
                    return MergedDecision(FilterDecision.BLOCK, source, list.id)
                }
            }
        }
        return MergedDecision(FilterDecision.NO_MATCH)
    }

    companion object {
        fun builtInOnly(
            userAllowHosts: Set<String> = emptySet(),
        ): MergedFilterEngine = MergedFilterEngine(
            lists = listOf(
                CompiledFilterList.fromSnapshot(
                    builtInFilterSnapshot(), "built-in", BlockSource.BUILT_IN,
                ),
            ),
            userAllowHosts = userAllowHosts,
        )
    }
}
