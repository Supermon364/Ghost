package com.pharaohghost.browser.core

/**
 * Phase 12 site-permission decisions. Pure logic, no Android types, so
 * every rule is unit-testable: default deny, "once" is never stored,
 * "always"/"block" are stored per origin and per permission, and one
 * origin's decision can never leak to another origin.
 *
 * Only the decision itself is stored (origin + permission + allow/block)
 * as an ordinary setting. No passwords, cookies, tokens or page data
 * ever enter this store, and it is not part of local sync/backup.
 */

enum class SitePermission { CAMERA, MICROPHONE, LOCATION }

enum class SitePermissionChoice { ONCE, ALWAYS, BLOCK }

/** A remembered decision. Absence of an entry means "ask every time". */
enum class StoredSiteDecision { ALLOW, BLOCK }

/**
 * Normalizes a page URL or a WebView origin string to
 * `scheme://host[:port]`, or null when there is no usable web origin
 * (about:, data:, file:, blank, malformed). Userinfo, path, query and
 * fragment are dropped so decisions key on the origin alone. Default
 * ports are dropped so https://example.com and
 * https://example.com:443 are the same origin.
 */
fun normalizeOrigin(urlOrOrigin: String?): String? {
    if (urlOrOrigin.isNullOrBlank()) return null
    val trimmed = urlOrOrigin.trim()
    val schemeEnd = trimmed.indexOf("://")
    if (schemeEnd <= 0) return null
    val scheme = trimmed.substring(0, schemeEnd).lowercase()
    if (scheme != "https" && scheme != "http") return null
    val authority = trimmed.substring(schemeEnd + 3)
        .substringBefore('/').substringBefore('?').substringBefore('#')
        .substringAfterLast('@')
    if (authority.isBlank()) return null
    val hostPort = authority.lowercase()
    val host: String
    val port: Int?
    if (hostPort.startsWith("[")) { // IPv6 literal
        val close = hostPort.indexOf(']')
        if (close < 0) return null
        host = hostPort.substring(0, close + 1)
        val rest = hostPort.substring(close + 1)
        port = if (rest.startsWith(":")) rest.substring(1).toIntOrNull() else null
        if (rest.isNotEmpty() && !rest.startsWith(":")) return null
    } else {
        host = hostPort.substringBefore(':')
        val portText = hostPort.substringAfter(':', "")
        port = if (portText.isEmpty()) null else portText.toIntOrNull() ?: return null
    }
    if (host.isBlank() || host.any { it.isWhitespace() }) return null
    val defaultPort = if (scheme == "https") 443 else 80
    return if (port == null || port == defaultPort) "$scheme://$host"
    else "$scheme://$host:$port"
}

/**
 * Camera, microphone and location are only ever granted
 * to a secure (https) origin, matching the web platform's secure-context
 * rule. An http origin is denied without a prompt and without storing
 * anything.
 */
fun isGrantableOrigin(origin: String?): Boolean =
    origin != null && origin.startsWith("https://")

class SitePermissionStore(
    initial: Map<Pair<String, SitePermission>, StoredSiteDecision> = emptyMap(),
) {
    private val decisions = initial.toMutableMap()

    fun decision(origin: String?, permission: SitePermission): StoredSiteDecision? {
        val key = normalizeOrigin(origin) ?: return null
        return decisions[key to permission]
    }

    fun decisionsFor(origin: String?): Map<SitePermission, StoredSiteDecision> {
        val key = normalizeOrigin(origin) ?: return emptyMap()
        return SitePermission.entries.mapNotNull { permission ->
            decisions[key to permission]?.let { permission to it }
        }.toMap()
    }

    /**
     * Applies the user's answer to a prompt. Returns true when this
     * request may proceed (still subject to the Android runtime
     * permission). ONCE grants this request only and stores nothing.
     */
    fun applyChoice(
        origin: String?,
        permission: SitePermission,
        choice: SitePermissionChoice,
    ): Boolean {
        val key = normalizeOrigin(origin) ?: return false
        if (!isGrantableOrigin(key)) return false
        return when (choice) {
            SitePermissionChoice.ONCE -> true
            SitePermissionChoice.ALWAYS -> {
                decisions[key to permission] = StoredSiteDecision.ALLOW
                true
            }
            SitePermissionChoice.BLOCK -> {
                decisions[key to permission] = StoredSiteDecision.BLOCK
                false
            }
        }
    }

    /** Shield edit: set a remembered decision, or null to ask again. */
    fun setDecision(
        origin: String?,
        permission: SitePermission,
        decision: StoredSiteDecision?,
    ) {
        val key = normalizeOrigin(origin) ?: return
        if (decision == null) decisions.remove(key to permission)
        else decisions[key to permission] = decision
    }

    /** Shield revoke for one permission, or the whole origin. */
    fun revoke(origin: String?, permission: SitePermission? = null) {
        val key = normalizeOrigin(origin) ?: return
        if (permission != null) decisions.remove(key to permission)
        else SitePermission.entries.forEach { decisions.remove(key to it) }
    }

    fun snapshot(): Map<Pair<String, SitePermission>, StoredSiteDecision> =
        decisions.toMap()

    /** Stable text encoding for SharedPreferences: one decision per line. */
    fun encode(): String = decisions.entries
        .sortedWith(compareBy({ it.key.first }, { it.key.second.name }))
        .joinToString("\n") { (key, decision) ->
            "${key.first}\t${key.second.name}\t${decision.name}"
        }

    companion object {
        fun decode(text: String?): SitePermissionStore {
            if (text.isNullOrBlank()) return SitePermissionStore()
            val parsed = mutableMapOf<Pair<String, SitePermission>, StoredSiteDecision>()
            text.lineSequence().forEach { line ->
                val parts = line.split('\t')
                if (parts.size != 3) return@forEach
                val origin = normalizeOrigin(parts[0]) ?: return@forEach
                val permission = runCatching {
                    SitePermission.valueOf(parts[1])
                }.getOrNull() ?: return@forEach
                val decision = runCatching {
                    StoredSiteDecision.valueOf(parts[2])
                }.getOrNull() ?: return@forEach
                parsed[origin to permission] = decision
            }
            return SitePermissionStore(parsed)
        }
    }
}

/** What to do with a fresh request before any prompt is shown. */
enum class SitePermissionGate { GRANT_STORED, DENY_STORED, PROMPT, DENY_INSECURE }

fun sitePermissionGate(
    store: SitePermissionStore,
    origin: String?,
    permission: SitePermission,
): SitePermissionGate {
    val key = normalizeOrigin(origin)
    if (!isGrantableOrigin(key)) return SitePermissionGate.DENY_INSECURE
    return when (store.decision(key, permission)) {
        StoredSiteDecision.ALLOW -> SitePermissionGate.GRANT_STORED
        StoredSiteDecision.BLOCK -> SitePermissionGate.DENY_STORED
        null -> SitePermissionGate.PROMPT
    }
}

// WebView PermissionRequest resource names (android.webkit.PermissionRequest).
const val WEB_RESOURCE_VIDEO_CAPTURE = "android.webkit.resource.VIDEO_CAPTURE"
const val WEB_RESOURCE_AUDIO_CAPTURE = "android.webkit.resource.AUDIO_CAPTURE"

/** Maps requested WebView resources to site permissions; unknown
 *  resources (protected media, MIDI, ...) map to nothing and are
 *  therefore never granted. */
fun sitePermissionsForWebResources(resources: Collection<String>): Set<SitePermission> =
    resources.mapNotNull { resource ->
        when (resource) {
            WEB_RESOURCE_VIDEO_CAPTURE -> SitePermission.CAMERA
            WEB_RESOURCE_AUDIO_CAPTURE -> SitePermission.MICROPHONE
            else -> null
        }
    }.toSet()

/**
 * The exact resource subset that may be granted: only resources the
 * page actually requested AND the user approved. Nothing extra, ever.
 */
fun grantedWebResources(
    requested: Collection<String>,
    approved: Set<SitePermission>,
): List<String> = requested.filter { resource ->
    when (resource) {
        WEB_RESOURCE_VIDEO_CAPTURE -> SitePermission.CAMERA in approved
        WEB_RESOURCE_AUDIO_CAPTURE -> SitePermission.MICROPHONE in approved
        else -> false
    }
}

/** Android runtime permissions backing each site permission. */
fun androidPermissionsFor(permission: SitePermission): List<String> = when (permission) {
    SitePermission.CAMERA -> listOf("android.permission.CAMERA")
    SitePermission.MICROPHONE -> listOf("android.permission.RECORD_AUDIO")
    SitePermission.LOCATION -> listOf(
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.ACCESS_COARSE_LOCATION",
    )
}

/**
 * Whether the Android side is satisfied. Location is satisfied by
 * either precise or approximate grant (Android 12+ lets the user pick
 * approximate); every other permission needs its single grant.
 * Web notifications are deliberately absent: WebView does not support
 * them, so the app neither offers nor requests them.
 */
fun androidPermissionSatisfied(
    permission: SitePermission,
    granted: Map<String, Boolean>,
): Boolean = when (permission) {
    SitePermission.LOCATION -> androidPermissionsFor(permission)
        .any { granted[it] == true }
    else -> androidPermissionsFor(permission).all { granted[it] == true }
}

/** Android permissions still worth asking the system for. */
fun androidPermissionsToRequest(
    permissions: Set<SitePermission>,
    granted: Map<String, Boolean>,
): List<String> = permissions
    .filterNot { androidPermissionSatisfied(it, granted) }
    .flatMap { androidPermissionsFor(it) }
    .distinct()

// ---- JavaScript dialogs (phase 12 native, origin-labelled) ----

enum class JsDialogKind { ALERT, CONFIRM, PROMPT }

/**
 * Result handed back to the page. confirm=false is the cancel result:
 * confirm() returns false, prompt() returns null, alert() is dismissed.
 * Back/dismiss always maps to the cancel result, never to OK.
 */
data class JsDialogOutcome(val confirmed: Boolean, val text: String? = null)

fun jsDialogOutcome(
    kind: JsDialogKind,
    userConfirmed: Boolean,
    enteredText: String? = null,
): JsDialogOutcome = when {
    !userConfirmed -> JsDialogOutcome(confirmed = false, text = null)
    kind == JsDialogKind.PROMPT ->
        JsDialogOutcome(confirmed = true, text = enteredText ?: "")
    else -> JsDialogOutcome(confirmed = true, text = null)
}

// ---- Fullscreen video state (phase 12) ----

/**
 * Minimal fullscreen state machine so enter/exit/back behaviour is
 * testable without a real WebView: entering twice keeps the first
 * session, exiting when not fullscreen is a no-op, and system Back
 * exits fullscreen before it does anything else.
 */
class FullscreenState {
    var activeTabId: Int? = null
        private set
    val isActive: Boolean get() = activeTabId != null

    /** Returns true when this call actually entered fullscreen. */
    fun enter(tabId: Int): Boolean {
        if (isActive) return false
        activeTabId = tabId
        return true
    }

    /** Returns true when this call actually exited fullscreen. */
    fun exit(): Boolean {
        if (!isActive) return false
        activeTabId = null
        return true
    }

    /** System Back: consumed by fullscreen first, page history second. */
    fun consumeBack(): Boolean = exit()

    /** Closing the fullscreen tab ends the session; other tabs do not. */
    fun onTabClosed(tabId: Int): Boolean =
        if (activeTabId == tabId) exit() else false
}
