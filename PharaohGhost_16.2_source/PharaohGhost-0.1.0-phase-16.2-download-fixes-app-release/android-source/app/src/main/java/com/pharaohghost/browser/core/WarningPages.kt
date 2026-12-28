package com.pharaohghost.browser.core

/**
 * Phase 11 warning-page decision logic, kept pure so the exact rules
 * the owner locked can be unit-tested on the JVM:
 *  - SSL errors have NO proceed path at all.
 *  - Safe Browsing proceed exists only after Details, and the
 *    exception lives in memory for this session only.
 *  - A domain on the block lists has NO warning page at all
 *    (owner decision, phase 14.1): the navigation is cancelled,
 *    the user stays on the current page, and a small transient
 *    notice names the blocked domain. There is no open-once and
 *    no always-allow button anywhere; recovery is only through
 *    the filter-store settings.
 */

enum class WarningKind { SSL, SAFE_BROWSING }

enum class SslReason {
    EXPIRED, NOT_YET_VALID, HOSTNAME_MISMATCH, UNTRUSTED,
    DATE_INVALID, INVALID, UNKNOWN,
}

/** Maps android.net.http.SslError primary-error codes (stable ints). */
fun sslReasonForPrimaryError(primaryError: Int): SslReason = when (primaryError) {
    0 -> SslReason.NOT_YET_VALID // SSL_NOTYETVALID
    1 -> SslReason.EXPIRED // SSL_EXPIRED
    2 -> SslReason.HOSTNAME_MISMATCH // SSL_IDMISMATCH
    3 -> SslReason.UNTRUSTED // SSL_UNTRUSTED
    4 -> SslReason.DATE_INVALID // SSL_DATE_INVALID
    5 -> SslReason.INVALID // SSL_INVALID
    else -> SslReason.UNKNOWN
}

enum class SafeThreat { PHISHING, MALWARE, UNWANTED_SOFTWARE, BILLING, UNKNOWN }

/** Maps WebViewClient SAFE_BROWSING_THREAT_* codes (stable ints). */
fun safeThreatForType(threatType: Int): SafeThreat = when (threatType) {
    1 -> SafeThreat.MALWARE
    2 -> SafeThreat.PHISHING
    3 -> SafeThreat.UNWANTED_SOFTWARE
    4 -> SafeThreat.BILLING
    else -> SafeThreat.UNKNOWN
}

data class WarningPageState(
    val kind: WarningKind,
    val tabId: Int,
    val url: String,
    val host: String,
    val sslReason: SslReason? = null,
    val safeThreat: SafeThreat? = null,
    /**
     * True when the dangerous load already replaced the page
     * (SSL cancel, Safe Browsing hit), so Back-to-safety must also
     * leave that page. False when the navigation was stopped before
     * it started and the previous page is still intact underneath.
     */
    val returnToPreviousPage: Boolean = false,
)

enum class WarningAction { BACK_TO_SAFETY, DETAILS, PROCEED_SESSION }

/**
 * The buttons a warning page may show. This is the locked rule set:
 * SSL gets Back only — there is deliberately no proceed/advanced
 * action to render. Safe Browsing proceed appears only once the
 * details (consequences) have been shown.
 */
fun availableWarningActions(kind: WarningKind, detailsShown: Boolean): List<WarningAction> =
    when (kind) {
        WarningKind.SSL -> listOf(WarningAction.BACK_TO_SAFETY)
        WarningKind.SAFE_BROWSING -> if (detailsShown) {
            listOf(
                WarningAction.BACK_TO_SAFETY,
                WarningAction.PROCEED_SESSION,
            )
        } else {
            listOf(WarningAction.BACK_TO_SAFETY, WarningAction.DETAILS)
        }
    }

/** Host of an http(s) URL without android.net.Uri, for pure tests. */
fun hostOfUrl(url: String?): String? {
    if (url.isNullOrBlank()) return null
    val afterScheme = url.substringAfter("://", "")
    if (afterScheme.isEmpty()) return null
    val authority = afterScheme.substringBefore('/').substringBefore('?')
        .substringBefore('#').substringAfterLast('@')
    return FilterSnapshot.normalizeHost(authority)
}

/**
 * Safe Browsing exceptions the user explicitly proceeded past.
 * In memory only: nothing here is written to prefs, sync, or backup,
 * so closing the app forgets every exception. The toolbar reads
 * [hosts] to keep a proceeded-to domain marked red for the session.
 */
class SessionDangerExceptions {
    private val allowed = LinkedHashSet<String>()

    val hosts: Set<String> get() = allowed.toSet()

    fun allow(host: String?): Boolean {
        val normalized = FilterSnapshot.normalizeHost(host) ?: return false
        return allowed.add(normalized)
    }

    fun isAllowed(host: String?): Boolean {
        val normalized = FilterSnapshot.normalizeHost(host) ?: return false
        return normalized in allowed
    }

    fun clear() = allowed.clear()
}

/**
 * The small transient notice shown when a main-frame navigation to
 * a listed domain is cancelled (phase 14.1). It names the domain
 * and says the block came from the lists; it has no button and
 * never lets the user through. Recovery is only through the
 * filter-store settings (turn TIF off, change the HaGeZi tier, or
 * turn protection off).
 */
fun blockedNoticeText(host: String, arabic: Boolean): String =
    if (arabic) {
        "اتمنع فتح $host: الدومين ده في قوائم الحجب الشغالة عندك، " +
            "ففضلت على صفحتك زي ما انت. لو اتحجب غلط، عدّل القوائم " +
            "من متجر قوائم الحجب."
    } else {
        "Blocked $host: this domain is on your active block lists, " +
            "so you stayed on your page. If it was blocked by mistake, " +
            "adjust the lists in the block-list store."
    }

/**
 * The one decision every main-frame navigation path shares since
 * 14.1 — typed address, link tap, server redirect, bookmark/history
 * open, and a link that would open a new tab: if protection is on
 * and the target domain is on the active lists, the navigation is
 * cancelled and the user stays on the current page with the
 * transient notice. Existing per-site allow exceptions win inside
 * the engine, so an excepted domain is never cancelled. Internal
 * pages (no http(s) host) are never cancelled.
 */
fun shouldCancelBlockedNavigation(
    protectionOn: Boolean,
    url: String,
    engine: MergedFilterEngine,
): Boolean {
    if (!protectionOn) return false
    val host = hostOfUrl(url) ?: return false
    return engine.decide(host).decision == FilterDecision.BLOCK
}
